#!/usr/bin/env python3
"""Build an unsigned APK from a fresh source snapshot, without Gradle build caches."""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import sys

from release_common import ROOT, configuration, identity, sdk_tools, sha256


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=False)
    # Include pending source edits for local checks; CI uses a clean tagged checkout.
    source_commit = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip()
    dirty_source = bool(subprocess.check_output(['git', 'status', '--porcelain'], cwd=ROOT))
    files = subprocess.check_output(['git', 'ls-files', '-z', '--cached', '--others', '--exclude-standard'], cwd=ROOT).decode().split('\0')
    environment = {k: v for k, v in os.environ.items() if not k.startswith('TRUESIGHT_')}
    environment.pop('KEYSTORE_BASE64', None)
    tools = sdk_tools()
    environment['ANDROID_HOME'] = str(tools.parent.parent)
    environment['ANDROID_SDK_ROOT'] = environment['ANDROID_HOME']
    with tempfile.TemporaryDirectory(prefix='truesight-rebuild-') as temp:
        checkout = Path(temp) / 'source'
        checkout.mkdir()
        for name in filter(None, files):
            source = ROOT / name
            if not source.exists():
                continue
            if source.is_symlink():
                raise ValueError(f'Source snapshot must not follow symlinks: {name}')
            target = checkout / name
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(source, target)
        # Record the snapshot's inputs, not files a local editor might change during the build.
        report = {
            **identity(checkout), **configuration(checkout),
            'source_commit': source_commit, 'dirty_source': dirty_source,
            'java': subprocess.check_output(['java', '-version'], stderr=subprocess.STDOUT, text=True).strip(),
            'gradle_wrapper_sha256': sha256(checkout / 'gradle/wrapper/gradle-wrapper.properties'),
            'dependency_verification_sha256': sha256(checkout / 'gradle/verification-metadata.xml'),
        }
        command = [str(checkout / 'gradlew'), '--no-daemon', '--no-build-cache', '--no-configuration-cache', ':app:assembleRelease']
        if os.environ.get('GITHUB_ACTIONS') == 'true':
            command[:1] = [sys.executable, str(checkout / 'scripts/gradle_ci.py')]
        with (output / 'build.log').open('w') as log:
            subprocess.run(command, cwd=checkout, env=environment, stdout=log, stderr=subprocess.STDOUT, check=True)
        apk = output / 'app-release-unsigned.apk'
        shutil.copy2(checkout / 'app/build/outputs/apk/release/app-release-unsigned.apk', apk)
        report['apk_sha256'] = sha256(apk)
        (output / 'environment.json').write_text(json.dumps(report, indent=2) + '\n')


if __name__ == '__main__':
    main()
