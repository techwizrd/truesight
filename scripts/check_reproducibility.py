#!/usr/bin/env python3
"""Compare whole unsigned APKs, or verify a signed release against an unsigned rebuild."""
import argparse
import json
import os
from pathlib import Path
import subprocess
import sys
import zipfile

from release_common import ROOT, identity, sdk_tools, sha256, validate_build_manifest, verify_apk


def zip_differences(first, second):
    """Diagnostic only: matching extracted contents is NOT a reproducibility pass."""
    with zipfile.ZipFile(first) as a, zipfile.ZipFile(second) as b:
        names = sorted(set(a.namelist()) | set(b.namelist()))
        return [name for name in names if name not in a.namelist() or name not in b.namelist() or a.read(name) != b.read(name)]


def compare(first, second, signed=False):
    first, second = Path(first).resolve(), Path(second).resolve()
    if first == second or os.path.samefile(first, second):
        raise ValueError('Two independent artifacts are required')
    report = {'mode': 'signature-copy-verification' if signed else 'unsigned-byte-comparison',
              'reference_sha256': sha256(first), 'rebuilt_sha256': sha256(second), **identity()}
    if signed:
        verify_apk(first)
        environment = {k: v for k, v in os.environ.items() if not k.startswith('APKSIGCOPIER_')}
        environment['PATH'] = str(sdk_tools()) + os.pathsep + environment.get('PATH', '')
        # Standard F-Droid-compatible verification. No normalization or signature bypass.
        subprocess.run(['apksigcopier', 'compare', '--unsigned', str(first), str(second)], env=environment, check=True)
    elif report['reference_sha256'] != report['rebuilt_sha256']:
        changed = zip_differences(first, second)
        detail = ', '.join(changed[:30]) if changed else 'ZIP metadata, ordering, or padding differs'
        raise ValueError(f'Unsigned APKs differ: {detail}')
    report['verified'] = True
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('reference', type=Path)
    parser.add_argument('rebuilt', type=Path)
    parser.add_argument('--signed', action='store_true', help='Require the configured release certificate and verify signature copying')
    parser.add_argument('--report', type=Path, required=True)
    parser.add_argument('--build-manifests', nargs=2, type=Path, help='Require clean tagged-source provenance for both unsigned builds')
    args = parser.parse_args()
    if args.report.resolve() in (args.reference.resolve(), args.rebuilt.resolve()):
        parser.error('The report must not replace either APK')
    # Never leave an old success report after a failed rerun.
    args.report.unlink(missing_ok=True)
    report = compare(args.reference, args.rebuilt, args.signed)
    report['source_commit'] = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip()
    if args.build_manifests:
        for manifest, artifact in zip(args.build_manifests, (args.reference, args.rebuilt)):
            validate_build_manifest(manifest, sha256(artifact), report['source_commit'])
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report, indent=2) + '\n')
    print(f"Reproducibility verified: {report['mode']}")


if __name__ == '__main__':
    try:
        main()
    except (ValueError, OSError, subprocess.CalledProcessError, zipfile.BadZipFile) as error:
        sys.exit(f'Reproducibility check failed: {error}')
