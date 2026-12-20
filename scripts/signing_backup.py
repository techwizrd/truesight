#!/usr/bin/env python3
"""Create and round-trip verify encrypted signing backups using installed GnuPG."""
import datetime
import io
import json
import os
from pathlib import Path
import shutil
import stat
import subprocess
import tarfile
import tempfile
import uuid

from release_common import ROOT


def default_backup_directory():
    return Path.home() / 'Dropbox' / 'Truesight Signing Backups'


def require_gpg():
    if shutil.which('gpg') is None or shutil.which('gpgconf') is None:
        raise ValueError('Install GnuPG (gpg) before creating a signing backup')


def gpg_bytes(data, passphrase, home, decrypt=False):
    encoded = passphrase.encode('utf-8')
    if not encoded or len(encoded) > 1024 or b'\n' in encoded or b'\r' in encoded:
        raise ValueError('Use a nonempty, single-line backup passphrase of at most 1024 UTF-8 bytes')
    read_fd, write_fd = os.pipe()
    try:
        # Only the anonymous descriptor carries the passphrase; stdin carries data.
        os.write(write_fd, encoded + b'\n')
        os.close(write_fd)
        write_fd = None
        command = ['gpg', '--no-options', '--homedir', str(home), '--batch', '--yes',
                   '--pinentry-mode', 'loopback', '--no-symkey-cache',
                   '--passphrase-fd', str(read_fd)]
        command += ['--decrypt'] if decrypt else ['--cipher-algo', 'AES256', '--symmetric']
        result = subprocess.run(command, input=data, pass_fds=(read_fd,),
                                stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        if result.returncode:
            raise ValueError('GnuPG backup encryption/verification failed; no secrets were uploaded')
        return result.stdout
    finally:
        os.close(read_fd)
        if write_fd is not None:
            os.close(write_fd)
        # GnuPG 2.x needs an agent even with batch passphrase input. Terminate
        # only this temporary home's agent; never touch the user's GPG home.
        cleanup = subprocess.run(['gpgconf', '--homedir', str(home), '--kill', 'gpg-agent'],
                                 stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        if cleanup.returncode:
            raise ValueError('Could not stop the isolated backup GnuPG agent; no secrets were uploaded')


def backup_payload(keystore_bytes, source, alias, fingerprint, created):
    metadata = {'format_version': 1, 'created_utc': created.isoformat(),
                'original_keystore': str(source), 'alias': alias,
                'certificate_sha256': fingerprint}
    guide = ('Truesight signing recovery\n\n'
             'release-keystore.jks is the verified original keystore.\n'
             'metadata.json records its source location, alias, and public certificate fingerprint.\n'
             'Keystore, private-key, and backup passphrases are NOT included. Keep them in your password manager.\n'
             'Verify the certificate against config/release/signing-certificate.sha256 before signing.\n'
             'For manual releases, see fdroid/README.md in the Truesight source repository.\n')
    files = {'release-keystore.jks': keystore_bytes,
             'metadata.json': (json.dumps(metadata, indent=2) + '\n').encode(),
             'README.txt': guide.encode()}
    output = io.BytesIO()
    with tarfile.open(fileobj=output, mode='w') as archive:
        for name, content in files.items():
            entry = tarfile.TarInfo(name)
            entry.mode = 0o600
            entry.size = len(content)
            entry.mtime = int(created.timestamp())
            archive.addfile(entry, io.BytesIO(content))
    return output.getvalue()


def create_verified_backup(keystore_bytes, source, alias, fingerprint, passphrase, directory):
    require_gpg()
    requested = Path(directory).expanduser()
    if requested.is_symlink():
        raise ValueError('The signing backup directory must not be a symlink')
    directory = requested.resolve()
    if directory == ROOT.resolve() or ROOT.resolve() in directory.parents:
        raise ValueError('Keep signing backups outside the source repository')
    created = datetime.datetime.now(datetime.timezone.utc)
    payload = backup_payload(keystore_bytes, source, alias, fingerprint, created)
    with tempfile.TemporaryDirectory(prefix='truesight-backup-gpg-') as home:
        encrypted = gpg_bytes(payload, passphrase, home)
        try:
            directory.mkdir(mode=0o700, parents=True)
        except FileExistsError:
            pass
        else:
            directory.chmod(0o700)
        info = directory.stat()
        if not stat.S_ISDIR(info.st_mode) or info.st_uid != os.getuid() or stat.S_IMODE(info.st_mode) != 0o700:
            raise ValueError('Use a backup directory owned by you with permissions 700')
        name = f'truesight-signing-{created:%Y%m%dT%H%M%SZ}-{uuid.uuid4().hex[:12]}.tar.gpg'
        path = directory / name
        descriptor = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW, 0o600)
        try:
            with os.fdopen(descriptor, 'wb') as stream:
                os.fchmod(stream.fileno(), 0o600)
                stream.write(encrypted)
                stream.flush()
                os.fsync(stream.fileno())
            # Check the saved file, not just the in-memory encryption result.
            restored = gpg_bytes(path.read_bytes(), passphrase, home, decrypt=True)
            if restored != payload:
                raise ValueError('Backup round-trip verification failed; no secrets were uploaded')
        except BaseException:
            path.unlink(missing_ok=True)
            raise
    return path
