#!/usr/bin/env python3
"""Check package identity, native alignment, and (for distribution) both artifact signatures."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import struct
import shutil
import subprocess
import zipfile

parser = argparse.ArgumentParser()
parser.add_argument('--unsigned', action='store_true', help='Validate CI/F-Droid source outputs without signing')
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
sdk = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
if not sdk:
    properties = (root / 'local.properties').read_text()
    sdk = re.search(r'^sdk.dir=(.+)$', properties, re.M)[1]
versions = sorted((Path(sdk) / 'build-tools').iterdir(), key=lambda p: tuple(int(n) for n in re.findall(r'\d+', p.name)))
tools = versions[-1]
apk = root / ('app/build/outputs/apk/release/app-release-unsigned.apk' if args.unsigned else 'app/build/outputs/apk/release/app-release.apk')
aab = root / 'app/build/outputs/bundle/release/app-release.aab'
badging = subprocess.check_output([str(tools / 'aapt'), 'dump', 'badging', str(apk)], text=True)
gradle = (root / 'app/build.gradle.kts').read_text()
for field, pattern in [('name', 'applicationId = "([^"]+)"'), ('versionCode', r'versionCode = (\d+)'), ('versionName', 'versionName = "([^"]+)"')]:
    value = re.search(pattern, gradle)[1]
    assert f"{field}='{value}'" in badging, f'Artifact {field} differs from source' 
assert 'application-debuggable' not in badging
subprocess.run([str(tools / 'zipalign'), '-c', '-P', '16', '4', str(apk)], check=True)
for artifact in (apk, aab):
    with zipfile.ZipFile(artifact) as archive:
        prefix = "assets/" if artifact.suffix == ".apk" else "base/assets/"
        for asset in ("privacy.txt", "notices.txt"):
            assert archive.read(prefix + asset) == (root / "app/src/main/assets" / asset).read_bytes(), f"{artifact.name}: stale {asset}"
        for name in archive.namelist():
            if not name.endswith('.so'):
                continue
            data = archive.read(name)
            is64 = data[4] == 2
            endian = '<' if data[5] == 1 else '>'
            offset = struct.unpack_from(endian + ('Q' if is64 else 'I'), data, 32 if is64 else 28)[0]
            size, count = struct.unpack_from(endian + 'HH', data, 54 if is64 else 42)
            for i in range(count):
                start = offset + i * size
                if struct.unpack_from(endian + 'I', data, start)[0] == 1:
                    alignment = struct.unpack_from(endian + ('Q' if is64 else 'I'), data, start + (48 if is64 else 28))[0]
                    assert alignment >= 16384, f'{artifact.name}: {name} is not 16 KB aligned'
if not args.unsigned:
    expected = os.environ.get('TRUESIGHT_SIGNING_SHA256', (root / 'config/release/signing-certificate.sha256').read_text().strip()).replace(':', '').lower()
    assert re.fullmatch('[0-9a-f]{64}', expected), 'Expected certificate fingerprint is required'
    signature = subprocess.check_output([str(tools / 'apksigner'), 'verify', '--verbose', '--print-certs', str(apk)], text=True)
    assert f'certificate SHA-256 digest: {expected}' in signature, 'APK signing certificate differs'
    verification = subprocess.check_output(['jarsigner', '-J-Duser.language=en', '-verify', str(aab)], text=True)
    assert 'jar verified.' in verification and 'jar is unsigned' not in verification, 'AAB signature failed'
    certificate = subprocess.check_output(['keytool', '-J-Duser.language=en', '-printcert', '-jarfile', str(aab)], text=True)
    assert expected in certificate.replace(':', '').replace(' ', '').lower(), 'AAB signing certificate differs'
output = root / 'app/build/outputs/distribution'
if not args.unsigned:
    version = re.search('versionName = "([^"]+)"', gradle)[1]
    output = root / 'dist/releases' / f'v{version}'
    output.mkdir(parents=True, exist_ok=True)
    for artifact in (apk, aab):
        shutil.copy2(artifact, output / artifact.name)
output.mkdir(parents=True, exist_ok=True)
(output / 'SHA256SUMS').write_text(''.join(f'{hashlib.sha256(p.read_bytes()).hexdigest()}  {p.name}\n' for p in (apk, aab)))
if not args.unsigned:
    print(f'Verified signed copies saved in {output.relative_to(root)}')
print('Artifact identity and 16 KB alignment verified' + ('' if args.unsigned else '; signing certificates match'))
