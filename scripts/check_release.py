#!/usr/bin/env python3
"""Validate the source release identity; --publish also checks owner-supplied details."""
from pathlib import Path
import os
import re
import subprocess
import sys

from release_common import configuration

root = Path(__file__).resolve().parents[1]
gradle = (root / 'app/build.gradle.kts').read_text()
metadata = (root / 'fdroid/org.sarkhel.truesight.yml').read_text()
version = re.search(r'versionName = "([^"]+)"', gradle)[1]
code = re.search(r'versionCode = (\d+)', gradle)[1]
app_id = re.search(r'applicationId = "([^"]+)"', gradle)[1]
assert app_id == 'org.sarkhel.truesight', 'Application ID changed'
assert f'CurrentVersion: {version}\n' in metadata, 'F-Droid version mismatch'
assert f'CurrentVersionCode: {code}\n' in metadata, 'F-Droid version code mismatch'
assert f'commit: v{version}\n' in metadata, 'F-Droid tag mismatch'
assert f'versionCode: {code}\n' in metadata, 'F-Droid build code mismatch'
tools = configuration(root)['build_tools']
for module in ('app', 'shared'):
    source = (root / module / 'build.gradle.kts').read_text()
    assert f'buildToolsVersion = "{tools}"' in source, f'{module}: unpinned or mismatched build tools'
tag = os.environ.get('RELEASE_TAG')
if tag:
    assert tag == f'v{version}', f'Tag {tag} does not match v{version}'
    commit = subprocess.check_output(['git', 'rev-parse', '--verify', f'refs/tags/{tag}^{{commit}}'], cwd=root, text=True).strip()
    head = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=root, text=True).strip()
    assert commit == head, 'Release checkout does not match the named tag'
elif os.environ.get('GITHUB_REF_TYPE') == 'tag':
    assert os.environ.get('GITHUB_REF_NAME') == f'v{version}', 'Tag version mismatch' 
changelog = root / f'fastlane/metadata/android/en-US/changelogs/{code}.txt'
assert changelog.is_file() and changelog.read_text().strip(), 'Missing release notes'
listing = root / 'fastlane/metadata/android/en-US'
assert len((listing / 'title.txt').read_text().strip()) <= 30
assert len((listing / 'short_description.txt').read_text().strip()) <= 80
subprocess.run([sys.executable, str(root / 'scripts/render_privacy.py'), '--check'], check=True)
if '--publish' in sys.argv:
    policy = (root / 'app/src/main/assets/privacy.txt').read_text()
    assert 'will be added before store publication' not in policy, 'Public support contact is unfinished'
    assert 'https://github.com/techwizrd/truesight/issues' in policy, 'Public support issue tracker is missing'
    fingerprint = os.environ.get('TRUESIGHT_SIGNING_SHA256', (root / 'config/release/signing-certificate.sha256').read_text().strip()).replace(':', '').lower()
    assert re.fullmatch('[0-9a-f]{64}', fingerprint), 'Expected signing certificate SHA-256 is required'
    assert 'AllowedAPKSigningKeys:' in metadata and fingerprint in metadata.lower().replace(':', ''), 'F-Droid signature configuration is pending'
print(f'Release identity OK: {app_id} {version} ({code})')
