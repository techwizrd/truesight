#!/usr/bin/env python3
"""Shared release identity and SDK discovery; never reads signing credentials."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess

TOOL_ROOT = Path(__file__).resolve().parents[1]
# F-Droid orchestration can evolve independently of an immutable app-source tag.
ROOT = Path(os.environ.get('TRUESIGHT_RELEASE_SOURCE', TOOL_ROOT)).resolve()


def identity(root=ROOT):
    text = (root / 'app/build.gradle.kts').read_text()
    return {
        'application_id': re.search(r'applicationId = "([^"]+)"', text)[1],
        'version': re.search(r'versionName = "([^"]+)"', text)[1],
        'version_code': int(re.search(r'versionCode = (\d+)', text)[1]),
    }


def configuration(root=ROOT):
    return json.loads((root / 'config/release/reproducibility.json').read_text())


def sdk_tools(root=ROOT):
    sdk = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
    if not sdk:
        properties = (root / 'local.properties').read_text()
        sdk = re.search(r'^sdk.dir=(.+)$', properties, re.M)[1]
    tools = Path(sdk) / 'build-tools' / configuration(root)['build_tools']
    if not tools.is_dir():
        raise ValueError(f'Install the pinned Android build tools: {tools.name}')
    return tools


def sha256(path):
    with Path(path).open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def fingerprint(root=ROOT):
    value = os.environ.get('TRUESIGHT_SIGNING_SHA256') or (
        root / 'config/release/signing-certificate.sha256'
    ).read_text().strip()
    value = value.replace(':', '').lower()
    if not re.fullmatch(r'[0-9a-f]{64}', value):
        raise ValueError('Expected signing certificate SHA-256 is required')
    return value


def verify_apk(path, root=ROOT):
    tools = sdk_tools(root)
    signature = subprocess.check_output(
        [str(tools / 'apksigner'), 'verify', '--verbose', '--print-certs', str(path)], text=True
    )
    certificates = re.findall(r'^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]+)$', signature, re.M)
    if certificates != [fingerprint(root)]:
        raise ValueError('APK signing certificate differs from the configured release identity')
    badging = subprocess.check_output([str(tools / 'aapt'), 'dump', 'badging', str(path)], text=True)
    app = identity(root)
    for key, value in [('name', app['application_id']), ('versionCode', app['version_code']), ('versionName', app['version'])]:
        if f"{key}='{value}'" not in badging:
            raise ValueError(f'APK {key} differs from release source')
    if 'application-debuggable' in badging:
        raise ValueError('Debuggable APK cannot be distributed as a release')


def checked_tag(tag, root=ROOT):
    if tag != 'v' + identity(root)['version']:
        raise ValueError('Tag does not match the source version')
    commit = subprocess.check_output(['git', 'rev-parse', '--verify', f'refs/tags/{tag}^{{commit}}'], cwd=root, text=True).strip()
    head = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=root, text=True).strip()
    if head != commit:
        raise ValueError('Checkout does not match the release tag')
    if subprocess.check_output(['git', 'status', '--porcelain'], cwd=root):
        raise ValueError('Tagged release operations require a clean source checkout')
    return commit


def validate_build_manifest(path, apk_hash, commit):
    manifest = json.loads(Path(path).read_text())
    if manifest.get('source_commit') != commit or manifest.get('dirty_source') is not False:
        raise ValueError('Independent build used different or dirty source')
    if manifest.get('apk_sha256') != apk_hash:
        raise ValueError('Independent build manifest does not match its APK')
    if any(manifest.get(key) != value for key, value in identity().items()):
        raise ValueError('Independent build manifest has a different application version')
    if manifest.get('build_tools') != configuration()['build_tools']:
        raise ValueError('Independent build did not use the pinned SDK build tools')
