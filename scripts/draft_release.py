#!/usr/bin/env python3
"""Create/update a draft only, after verifying its exact tag, assets, and certificates."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

from release_common import ROOT, checked_tag, identity, sha256, validate_build_manifest, verify_apk


def gh(*args):
    return subprocess.check_output(['gh', *args], text=True).strip()


def remote_commit(repository, tag):
    obj = json.loads(gh('api', f'repos/{repository}/git/ref/tags/{tag}'))['object']
    for _ in range(10):
        if obj['type'] == 'commit':
            return obj['sha']
        if obj['type'] != 'tag':
            break
        obj = json.loads(gh('api', f'repos/{repository}/git/tags/{obj["sha"]}'))['object']
    raise ValueError('Remote release tag does not resolve to a commit')


def existing_draft(repository, tag):
    pages = json.loads(gh('api', '--paginate', '--slurp', f'repos/{repository}/releases?per_page=100'))
    releases = [release for page in pages for release in page if release['tag_name'] == tag]
    if len(releases) > 1:
        raise ValueError('Multiple releases use this tag')
    release = releases[0] if releases else None
    if release and not release['draft']:
        raise ValueError('Refusing to change an already published release')
    return release


def validate_assets(directory, commit):
    names = ['app-release.apk', 'app-release.aab', 'SHA256SUMS', 'reproducibility.json', 'signed-reproducibility.json', 'build-a.json', 'build-b.json']
    paths = [directory / name for name in names]
    if not all(path.is_file() and not path.is_symlink() for path in paths):
        raise ValueError('Missing verified release assets')
    sums = (directory / 'SHA256SUMS').read_text()
    expected = ''.join(f'{sha256(directory / name)}  {name}\n' for name in names[:2])
    if sums != expected:
        raise ValueError('Release checksums differ from the distribution copies')
    apk_hash = sha256(directory / 'app-release.apk')
    signed_report = json.loads((directory / 'signed-reproducibility.json').read_text())
    repeat_report = json.loads((directory / 'reproducibility.json').read_text())
    for report, mode in [(repeat_report, 'unsigned-byte-comparison'), (signed_report, 'signature-copy-verification')]:
        if report.get('verified') is not True or report.get('mode') != mode or report.get('source_commit') != commit:
            raise ValueError('Reproducibility evidence does not match the release commit')
        if any(report.get(key) != value for key, value in identity().items()):
            raise ValueError('Reproducibility evidence does not match the release version')
    if signed_report['reference_sha256'] != apk_hash:
        raise ValueError('Signed APK does not match its reproducibility evidence')
    if not (repeat_report['reference_sha256'] == repeat_report['rebuilt_sha256'] == signed_report['rebuilt_sha256']):
        raise ValueError('Signed APK was not verified against the independently reproduced APK')
    for name in ['build-a.json', 'build-b.json']:
        validate_build_manifest(directory / name, repeat_report['reference_sha256'], commit)
    verify_apk(directory / 'app-release.apk')
    return paths


def prepare(tag, directory, repository):
    if not re.fullmatch(r'[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+', repository):
        raise ValueError('Expected an owner/repository identifier')
    commit = checked_tag(tag)
    if remote_commit(repository, tag) != commit:
        raise ValueError('The remote tag moved or differs from the verified checkout')
    release = existing_draft(repository, tag)
    assets = validate_assets(directory, commit)
    app = identity()
    notes = (ROOT / f'fastlane/metadata/android/en-US/changelogs/{app["version_code"]}.txt').read_text().strip()
    notes += f'\n\nSource: `{commit}`\n\nInstall `app-release.apk`; `app-release.aab` is for store uploads. '
    notes += 'The unsigned builds match byte for byte, and signature-copy verification passed. '
    notes += 'F-Droid acceptance and its clean-environment check remain separate; review that workflow before publishing.\n'
    with tempfile.TemporaryDirectory(prefix='truesight-notes-') as temp:
        body = Path(temp) / 'notes.txt'
        body.write_text(notes)
        if release:
            gh('release', 'upload', tag, *map(str, assets), '--clobber', '--repo', repository)
            gh('release', 'edit', tag, '--draft=true', '--notes-file', str(body), '--repo', repository)
        else:
            gh('release', 'create', tag, *map(str, assets), '--draft', '--verify-tag', '--title', f'Truesight {tag}', '--notes-file', str(body), '--repo', repository)
    print(f'Draft prepared: {tag}. Nothing was published.')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--tag', required=True)
    parser.add_argument('--artifacts', required=True, type=Path)
    parser.add_argument('--repo', default=os.environ.get('GITHUB_REPOSITORY', 'techwizrd/truesight'))
    args = parser.parse_args()
    prepare(args.tag, args.artifacts.resolve(), args.repo)


if __name__ == '__main__':
    main()
