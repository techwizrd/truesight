#!/usr/bin/env python3
"""Configure only the public certificate fingerprint; never reads a private key."""
from pathlib import Path
import argparse
import re

parser = argparse.ArgumentParser()
parser.add_argument('sha256', help='Verified app-signing certificate SHA-256 fingerprint')
args = parser.parse_args()
fingerprint = args.sha256.replace(':', '').strip().lower()
if not re.fullmatch('[0-9a-f]{64}', fingerprint):
    parser.error('Expected a 64-digit SHA-256 certificate fingerprint')
root = Path(__file__).resolve().parents[1]
path = root / 'fdroid/org.sarkhel.truesight.yml'
text = path.read_text()
text = re.sub(r'^Binaries:.*\n', '', text, flags=re.M)
text = re.sub(r'^AllowedAPKSigningKeys:\n(?:  - .*\n)+', '', text, flags=re.M)
text += f'\nBinaries: https://github.com/techwizrd/truesight/releases/download/v%v/app-release.apk\nAllowedAPKSigningKeys:\n  - {fingerprint}\n'
path.write_text(text)
print('F-Droid signature configuration written. Reproducibility still requires a clean F-Droid build.')
