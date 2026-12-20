#!/usr/bin/env python3
"""Generate checked-in notices from the resolved release inventory and Maven POMs."""
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
report = root / 'app/build/reports'
coordinates = (report / 'runtime-dependencies.txt').read_text().splitlines()
ns = {'m': 'http://maven.apache.org/POM/4.0.0'}
lines = ['Truesight — Open-source notices', '', 'Truesight is licensed under Apache License 2.0.',
         'The following libraries and their transitive dependencies are used in the Android release.',
         'BOMs and platform metadata are included for a complete dependency inventory.', '']
for coordinate in coordinates:
    pom = report / 'dependency-poms' / (coordinate.replace(':', '_') + '.pom')
    tree = ET.parse(pom).getroot()
    licenses = [node.findtext('m:name', namespaces=ns) or '' for node in tree.findall('m:licenses/m:license', ns)]
    # These POMs inherit their license declarations; upstream source licenses are linked below.
    if coordinate.startswith('org.slf4j:'):
        license_name = 'MIT (https://www.slf4j.org/license.html)'
    elif coordinate.startswith('com.google.guava:'):
        license_name = 'Apache-2.0 (https://github.com/google/guava/blob/master/COPYING)'
    elif licenses and all('apache' in name.lower() for name in licenses):
        license_name = 'Apache-2.0'
    else:
        raise SystemExit(f'Review license for {coordinate}: {licenses}')
    lines.append(f'{coordinate} — {license_name}')
lines += ['', 'Icon attribution: Google Material Symbols undereye — Google, Apache-2.0.',
          'https://github.com/google/material-design-icons',
          'The background is our original IconKitchen colors/Contour composition, Apache-2.0.',
          'The app uses exported PNGs; IconKitchen is not a build or runtime dependency.',
          'Google Material Symbols upstream license',
          (root / 'config/release/licenses/Google-Material-Symbols-Apache-2.0.txt').read_text(),
          '', 'AndroidX graphics-path includes Skia-derived native code under the BSD license reproduced below.',
          'https://github.com/google/skia/blob/main/LICENSE', '', 'Apache License 2.0', (root / 'LICENSE').read_text(),
          'SLF4J license', (root / 'config/release/licenses/SLF4J-MIT.txt').read_text(),
          'Skia license', (root / 'config/release/licenses/Skia-BSD.txt').read_text()]
content = '\n'.join(lines).rstrip() + '\n'
target = root / 'app/src/main/assets/notices.txt'
if '--check' in sys.argv:
    if not target.exists() or target.read_text() != content:
        raise SystemExit('Dependency notices are stale; run python3 scripts/refresh_notices.py')
else:
    target.write_text(content)
print(f'Open-source notices verified for {len(coordinates)} dependency components')
