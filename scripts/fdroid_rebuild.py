#!/usr/bin/env python3
"""Rebuild a tagged release using pinned official F-Droid tools, then verify its APK."""
import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess

from check_reproducibility import compare, zip_differences
from release_common import ROOT, TOOL_ROOT, checked_tag, configuration, fingerprint, identity, sha256, verify_apk


def clone_revision(url, commit, destination, sparse=False):
    if not re.fullmatch(r'[0-9a-f]{40}', commit):
        raise ValueError('F-Droid source revisions must be immutable commits')
    subprocess.run(['git', 'init', str(destination)], check=True)
    subprocess.run(['git', '-C', str(destination), 'remote', 'add', 'origin', url], check=True)
    if sparse:
        subprocess.run(['git', '-C', str(destination), 'sparse-checkout', 'set', 'config'], check=True)
    subprocess.run(['git', '-C', str(destination), 'fetch', '--depth=1', 'origin', commit], check=True)
    subprocess.run(['git', '-C', str(destination), 'checkout', '--detach', 'FETCH_HEAD'], check=True)
    actual = subprocess.check_output(['git', '-C', str(destination), 'rev-parse', 'HEAD'], text=True).strip()
    if actual != commit:
        raise ValueError('F-Droid dependency must be pinned to a commit, not a tag object')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--tag', required=True)
    parser.add_argument('--signed-apk', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--public-reference', action='store_true',
                        help='Keep Binaries and require F-Droid to download and verify the public APK')
    args = parser.parse_args()
    commit = checked_tag(args.tag)
    verify_apk(args.signed_apk.resolve())
    config = configuration(TOOL_ROOT)
    if not re.fullmatch(r'registry\.gitlab\.com/fdroid/fdroidserver@sha256:[0-9a-f]{64}', config['fdroid_image']):
        raise ValueError('Expected a digest-pinned official F-Droid build image')
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=False)
    tools = output / 'fdroidserver'
    data = output / 'fdroiddata'
    launcher = output / 'gradlew-fdroid'
    clone_revision('https://gitlab.com/fdroid/fdroidserver.git', config['fdroidserver_commit'], tools)
    clone_revision('https://gitlab.com/fdroid/fdroiddata.git', config['fdroiddata_commit'], data, sparse=True)
    clone_revision('https://gitlab.com/fdroid/gradlew-fdroid.git', config['gradlew_fdroid_commit'], launcher)
    app = identity()
    upstream_metadata = ROOT / f'fdroid/{app["application_id"]}.yml'
    metadata = TOOL_ROOT / f'fdroid/{app["application_id"]}.yml'
    recipe = metadata.read_text()
    if f'commit: {args.tag}\n' not in recipe:
        raise ValueError('F-Droid recipe must use the requested tag')
    allowed = re.search(r'^AllowedAPKSigningKeys:\n((?:[ \t]+[^\n]*\n)+)', recipe, re.M)
    keys = re.findall(r'^\s+- ([0-9a-fA-F:]+)\s*$', allowed[1], re.M) if allowed else []
    if fingerprint() not in [key.replace(':', '').lower() for key in keys]:
        raise ValueError('Reference certificate is not allowed by the F-Droid recipe')
    # Draft release downloads require a GitHub token. Do not pass that token to the
    # source build. Change only the reference-download field; compare explicitly below.
    if args.public_reference:
        if not re.search(r'^Binaries: https://', recipe, re.M):
            raise ValueError('Public verification requires an HTTPS Binaries URL')
    else:
        recipe = re.sub(r'^Binaries:.*\n', '', recipe, flags=re.M)
    (data / 'metadata').mkdir(exist_ok=True)
    (data / f'metadata/{app["application_id"]}.yml').write_text(recipe)
    # F-Droid reads the recipe's Git timestamp before cloning the app. An
    # uncommitted import has no history and older fdroidserver versions export
    # an empty SOURCE_DATE_EPOCH, which Gradle correctly rejects. Model a real
    # metadata checkout, using the app commit time for a deterministic import.
    epoch = subprocess.check_output(['git', 'show', '-s', '--format=%ct', commit], cwd=ROOT, text=True).strip()
    git_environment = dict(os.environ, GIT_AUTHOR_DATE=f'@{epoch} +0000', GIT_COMMITTER_DATE=f'@{epoch} +0000')
    subprocess.run(['git', '-C', str(data), 'add', '--sparse', f'metadata/{app["application_id"]}.yml'], check=True)
    subprocess.run(['git', '-C', str(data), '-c', 'user.name=Truesight reproducibility check',
                    '-c', 'user.email=reproducibility@localhost', '-c', 'commit.gpgsign=false',
                    'commit', '-m', f'Import {app["application_id"]} {args.tag} for reproducibility'],
                   env=git_environment, check=True)
    shutil.copy2(tools / 'buildserver/config.buildserver.yml', data / 'config.yml')
    with (data / 'config.yml').open('a') as config_file:
        config_file.write('\ngradle: /home/vagrant/gradlew-fdroid/gradlew-fdroid\n')
    # The image builds under its normal unprivileged account. No signing secrets,
    # GitHub credentials, Docker socket, or host source checkout are mounted.
    for path in [data, *data.rglob('*')]:
        if not path.is_symlink():
            path.chmod(path.stat().st_mode | 0o022)
    command = [
        'docker', 'run', '--rm', '--user', 'vagrant', '--entrypoint', '/bin/bash',
        '--volume', f'{data}:/build:rw', '--volume', f'{tools}:/home/vagrant/fdroidserver:ro',
        '--volume', f'{launcher}:/home/vagrant/gradlew-fdroid:ro',
        '--env', f'TRUESIGHT_APP={app["application_id"]}:{app["version_code"]}',
        '--env', f'TRUESIGHT_BUILD_TOOLS={config["build_tools"]}',
        config['fdroid_image'], '-lc',
        'set -euo pipefail; source /etc/profile; '
        'export PATH="/home/vagrant/fdroidserver:$PATH" PYTHONPATH=/home/vagrant/fdroidserver; '
        'export GRADLE_USER_HOME=/home/vagrant/truesight-gradle-home; '
        'mkdir -p "$GRADLE_USER_HOME"; '
        'git config --global --add safe.directory /build; '
        'git config --global --add safe.directory /home/vagrant/fdroidserver; '
        'cd /build; sdkmanager "platforms;android-36" "build-tools;$TRUESIGHT_BUILD_TOOLS"; '
        'fdroid readmeta; fdroid lint "${TRUESIGHT_APP%:*}"; '
        'fdroid build --stop --test --no-tarball "$TRUESIGHT_APP"'
    ]
    with (output / 'build.log').open('w') as log:
        subprocess.run(command, stdout=log, stderr=subprocess.STDOUT, check=True)
    rebuilt = data / f'tmp/{app["application_id"]}_{app["version_code"]}.apk'
    # Prove F-Droid checked out this exact commit, even if an upstream tag moved.
    built_source = data / 'build' / app['application_id']
    actual = subprocess.check_output(['git', '-c', f'safe.directory={built_source}', '-C', str(built_source), 'rev-parse', 'HEAD'], text=True).strip()
    if actual != commit:
        raise ValueError('F-Droid rebuilt a different source commit')
    # Preserve the independent output even if verification fails, so differences
    # can be diagnosed without replacing or relaxing the signature-copy check.
    shutil.copy2(rebuilt, output / 'fdroid-release-unsigned.apk')
    try:
        report = compare(args.signed_apk, rebuilt, signed=True)
    except subprocess.CalledProcessError:
        (output / 'fdroid-comparison-diagnostics.json').write_text(json.dumps({
            'verified': False, 'reference_sha256': sha256(args.signed_apk),
            'rebuilt_sha256': sha256(rebuilt),
            'changed_zip_entries': zip_differences(args.signed_apk, rebuilt),
        }, indent=2) + '\n')
        raise
    report.update(config, source_commit=commit,
                  orchestration_commit=subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=TOOL_ROOT, text=True).strip(),
                  orchestration_config_sha256=sha256(TOOL_ROOT / 'config/release/reproducibility.json'), upstream_recipe_sha256=sha256(upstream_metadata),
                  orchestration_recipe_sha256=sha256(metadata),
                  build_recipe_sha256=sha256(data / f'metadata/{app["application_id"]}.yml'),
                  gradle_cache='fresh per-container Gradle user home',
                  recipe_import_epoch=epoch,
                  reference_transport=('Public Binaries download and F-Droid verification; APK also compared separately'
                                       if args.public_reference else
                                       'Binaries omitted for authenticated draft; APK compared separately'))
    (output / 'fdroid-reproducibility.json').write_text(json.dumps(report, indent=2) + '\n')
    print('F-Droid rebuild and signature-copy verification passed. Nothing was published.')


if __name__ == '__main__':
    main()
