#!/usr/bin/env python3
"""Verify, encrypt-backup, and optionally upload the existing signing identity from a local terminal."""
import argparse
import base64
import getpass
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
import warnings
import os

from release_common import ROOT
from signing_backup import create_verified_backup, default_backup_directory, require_gpg

DEFAULT_REPO = 'techwizrd/truesight'
MAX_SECRET_BYTES = 48 * 1024


def public_fingerprint():
    value = (ROOT / 'config/release/signing-certificate.sha256').read_text().strip().replace(':', '').lower()
    if not re.fullmatch(r'[0-9a-f]{64}', value):
        raise ValueError('The repository signing-certificate fingerprint is invalid')
    return value


def api(path):
    return json.loads(subprocess.check_output(['gh', 'api', '--hostname', 'github.com', path], text=True))


def check_environment(repo, environment):
    result = api(f'repos/{repo}/environments/{environment}')
    if not any(rule.get('type') == 'required_reviewers' and rule.get('reviewers') for rule in result['protection_rules']):
        raise ValueError('The release environment must have a required reviewer before secrets are uploaded')
    if result.get('can_admins_bypass', True):
        raise ValueError('Administrator bypass must be disabled for the release environment')
    if not (result.get('deployment_branch_policy') or {}).get('custom_branch_policies'):
        raise ValueError('The release environment must restrict deployment branches/tags')
    policies = api(f'repos/{repo}/environments/{environment}/deployment-branch-policies')
    if not policies.get('branch_policies'):
        raise ValueError('The release environment has no allowed deployment branches/tags')


def keytool(command, keystore, alias, store_password, key_password=None):
    environment = dict(os.environ, TRUESIGHT_SETUP_STORE_PASSWORD=store_password)
    args = ['keytool', command, '-keystore', str(keystore), '-alias', alias,
            '-storepass:env', 'TRUESIGHT_SETUP_STORE_PASSWORD']
    if key_password is not None:
        environment['TRUESIGHT_SETUP_KEY_PASSWORD'] = key_password
        args += ['-keypass:env', 'TRUESIGHT_SETUP_KEY_PASSWORD']
    result = subprocess.run(args, env=environment, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if result.returncode:
        # Keytool diagnostics and passwords are deliberately not forwarded to logs.
        raise ValueError('Keystore, alias, or password verification failed; no secrets were uploaded')
    return result.stdout


def verify_credentials(keystore, alias, store_password, key_password, expected):
    certificate = keytool('-exportcert', keystore, alias, store_password)
    if hashlib.sha256(certificate).hexdigest() != expected:
        raise ValueError('Keystore certificate differs from the verified release identity; no secrets were uploaded')
    # A certificate-only alias is insufficient. Prove the private key and its
    # password work using a CSR emitted to a captured pipe, never a disk file.
    keytool('-certreq', keystore, alias, store_password, key_password)


def upload(repo, environment, values, fingerprint):
    target = f'github.com/{repo}'
    for name, value in values.items():
        # gh encrypts environment secrets using GitHub's established implementation.
        # Values travel over stdin, never shell arguments, files, or console output.
        subprocess.run(['gh', 'secret', 'set', name, '--repo', target, '--env', environment],
                       input=value, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=True)
        print(f'Uploaded {name}')
    subprocess.run(['gh', 'variable', 'set', 'TRUESIGHT_SIGNING_SHA256', '--repo', target, '--env', environment],
                   input=fingerprint.encode(), stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=True)


def hidden_prompt(prompt):
    with warnings.catch_warnings():
        warnings.simplefilter('error', getpass.GetPassWarning)
        return getpass.getpass(prompt)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--repo', default=DEFAULT_REPO)
    parser.add_argument('--environment', default='release')
    parser.add_argument('--keystore', type=Path, help='Existing keystore path; passwords are always prompted privately')
    parser.add_argument('--alias', default='truesight-release')
    parser.add_argument('--backup-dir', type=Path, default=default_backup_directory(), help='Private directory for encrypted, verified backups (outside the repository)')
    parser.add_argument('--backup-only', action='store_true', help='Verify and back up locally without accessing GitHub')
    args = parser.parse_args()
    if not sys.stdin.isatty():
        parser.error('Run this helper yourself in an interactive terminal; do not pipe passwords into it')
    if not re.fullmatch(r'[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+', args.repo) or not re.fullmatch(r'[A-Za-z0-9_.-]+', args.environment):
        parser.error('Expected a GitHub owner/repository and a simple environment name')
    require_gpg()
    if not args.backup_only:
        check_environment(args.repo, args.environment)
    default = '~/Dropbox/PGP/release-keystore.jks'
    entered = args.keystore or input(f'Existing release keystore [{default}]: ').strip() or default
    keystore = Path(entered).expanduser().resolve(strict=True)
    if not keystore.is_file():
        raise ValueError('Expected a keystore file')
    expected = public_fingerprint()
    print(f'Local keystore: {keystore}; alias: {args.alias}')
    if not args.backup_only:
        print(f'Destination: https://github.com/{args.repo}/settings/environments ({args.environment})')
    print(f'Expected public certificate SHA-256: {expected}')
    store_password = hidden_prompt('Keystore password (hidden): ')
    if not store_password:
        raise ValueError('A nonempty keystore password is required')
    key_password = hidden_prompt('Key password (hidden; Enter to reuse keystore password): ') or store_password
    keystore_bytes = keystore.read_bytes()
    verify_credentials(keystore, args.alias, store_password, key_password, expected)
    if keystore.read_bytes() != keystore_bytes:
        raise ValueError('The keystore changed during verification; rerun before backing up or uploading')
    backup_passphrase = hidden_prompt('Backup encryption passphrase (save in your password manager): ')
    if hidden_prompt('Confirm backup encryption passphrase: ') != backup_passphrase:
        raise ValueError('Backup passphrases do not match; nothing was uploaded')
    backup = create_verified_backup(keystore_bytes, keystore, args.alias, expected, backup_passphrase, args.backup_dir)
    print(f'Encrypted backup saved and restore-verified: {backup}')
    if args.backup_only:
        print('Local signing identity verified and backed up. Nothing was uploaded or published.')
        return
    encoded = base64.b64encode(keystore_bytes)
    if len(encoded) > MAX_SECRET_BYTES:
        raise ValueError('Encoded keystore exceeds GitHub’s 48 KiB secret limit; nothing was uploaded')
    confirm = f'{args.repo}/{args.environment}'
    if input(f'Certificate and private-key access verified. Type {confirm} to upload: ').strip() != confirm:
        print('Upload cancelled; the verified encrypted backup has been retained.')
        return
    values = {
        'TRUESIGHT_STORE_PASSWORD': store_password.encode(),
        'TRUESIGHT_KEY_PASSWORD': key_password.encode(),
        'TRUESIGHT_KEY_ALIAS': args.alias.encode(),
        'TRUESIGHT_KEYSTORE_BASE64': encoded,
    }
    upload(args.repo, args.environment, values, expected)
    print('Signing setup complete. No release workflow was started and nothing was published.')


if __name__ == '__main__':
    try:
        main()
    except subprocess.CalledProcessError:
        sys.exit('GitHub setup/upload failed. Any completed verified backup is retained. If uploads started, rerun to complete them after checking gh authentication. Secret values were not printed.')
    except (ValueError, OSError) as error:
        sys.exit(f'Signing setup stopped: {error}')
    except getpass.GetPassWarning:
        sys.exit('This terminal cannot hide password entry. No credentials were uploaded.')
    except (EOFError, KeyboardInterrupt):
        sys.exit('\nSigning setup cancelled.')
