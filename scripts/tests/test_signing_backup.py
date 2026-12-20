"""Encrypted signing backups must restore exactly and gate secret uploads."""
import contextlib
import io
import json
from pathlib import Path
import shutil
import stat
import sys
import tarfile
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import signing_backup as backup
import upload_signing_secrets as setup


class SigningBackupTest(unittest.TestCase):
    def test_default_is_easy_to_find_in_dropbox(self):
        self.assertEqual(backup.default_backup_directory(), Path.home() / 'Dropbox' / 'Truesight Signing Backups')

    @unittest.skipUnless(shutil.which('gpg'), 'GnuPG not installed')
    def test_real_encryption_restores_keystore_and_recovery_metadata(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            original = b'private-keystore-fixture-do-not-print'
            target = backup.create_verified_backup(original, root / 'original.jks', 'release-alias', 'a' * 64,
                                                   'separate-backup-passphrase', root / 'backups')
            self.assertEqual(stat.S_IMODE(target.parent.stat().st_mode), 0o700)
            self.assertEqual(stat.S_IMODE(target.stat().st_mode), 0o600)
            self.assertNotIn(original, target.read_bytes())
            self.assertEqual(list(target.parent.iterdir()), [target])
            with tempfile.TemporaryDirectory() as home:
                restored = backup.gpg_bytes(target.read_bytes(), 'separate-backup-passphrase', home, decrypt=True)
            with tarfile.open(fileobj=io.BytesIO(restored)) as archive:
                self.assertEqual(set(archive.getnames()), {'release-keystore.jks', 'metadata.json', 'README.txt'})
                self.assertEqual(archive.extractfile('release-keystore.jks').read(), original)
                metadata = json.load(archive.extractfile('metadata.json'))
                self.assertEqual(metadata['alias'], 'release-alias')
                self.assertEqual(metadata['certificate_sha256'], 'a' * 64)
                self.assertNotIn(b'separate-backup-passphrase', restored)
            with tempfile.TemporaryDirectory() as home:
                with self.assertRaisesRegex(ValueError, 'verification failed'):
                    backup.gpg_bytes(target.read_bytes(), 'wrong-passphrase', home, decrypt=True)

    def test_failed_restore_check_removes_unverified_backup(self):
        with tempfile.TemporaryDirectory() as temp, patch.object(backup, 'require_gpg'), patch.object(backup, 'gpg_bytes', side_effect=[b'ciphertext', b'wrong restored bytes']):
            target = Path(temp) / 'backups'
            with self.assertRaisesRegex(ValueError, 'round-trip'):
                backup.create_verified_backup(b'key', Path('/original.jks'), 'alias', 'a' * 64, 'passphrase', target)
            self.assertEqual(list(target.iterdir()), [])

    def test_backups_inside_repository_and_symlink_destinations_are_rejected(self):
        with patch.object(backup, 'require_gpg'):
            with self.assertRaisesRegex(ValueError, 'outside'):
                backup.create_verified_backup(b'key', Path('/original.jks'), 'alias', 'a' * 64, 'passphrase', backup.ROOT / 'backups')
            with tempfile.TemporaryDirectory() as temp:
                target = Path(temp) / 'target'
                target.mkdir(mode=0o700)
                link = Path(temp) / 'link'
                link.symlink_to(target, target_is_directory=True)
                with self.assertRaisesRegex(ValueError, 'symlink'):
                    backup.create_verified_backup(b'key', Path('/original.jks'), 'alias', 'a' * 64, 'passphrase', link)

    def test_existing_shared_directory_is_not_silently_repermissioned(self):
        with tempfile.TemporaryDirectory() as temp, patch.object(backup, 'require_gpg'), patch.object(backup, 'gpg_bytes', return_value=b'ciphertext'):
            folder = Path(temp) / 'shared'
            folder.mkdir(mode=0o755)
            folder.chmod(0o755)
            with self.assertRaisesRegex(ValueError, 'permissions 700'):
                backup.create_verified_backup(b'key', Path('/original.jks'), 'alias', 'a' * 64, 'passphrase', folder)
            self.assertEqual(stat.S_IMODE(folder.stat().st_mode), 0o755)
            self.assertEqual(list(folder.iterdir()), [])

    def test_passphrase_is_sent_via_anonymous_descriptor_not_command_or_environment(self):
        import os
        import subprocess
        def fake_run(command, **kwargs):
            if command[0] == 'gpgconf':
                self.assertEqual(command, ['gpgconf', '--homedir', '/unused-home', '--kill', 'gpg-agent'])
                return subprocess.CompletedProcess(command, 0)
            self.assertNotIn('backup-secret', ' '.join(command))
            self.assertNotIn('env', kwargs)
            self.assertEqual(kwargs['input'], b'archive')
            self.assertEqual(os.read(kwargs['pass_fds'][0], 1024), b'backup-secret\n')
            return subprocess.CompletedProcess(command, 0, stdout=b'ciphertext')
        with patch.object(backup.subprocess, 'run', side_effect=fake_run):
            self.assertEqual(backup.gpg_bytes(b'archive', 'backup-secret', '/unused-home'), b'ciphertext')

    def run_main(self, extra, backup_effect=None):
        with tempfile.TemporaryDirectory() as temp:
            key = Path(temp) / 'source.jks'
            key.write_bytes(b'key-fixture')
            with patch.object(sys, 'argv', ['upload_signing_secrets.py', '--keystore', str(key), *extra]), patch.object(sys.stdin, 'isatty', return_value=True), patch.object(setup, 'require_gpg'), patch.object(setup, 'check_environment') as environment, patch.object(setup, 'public_fingerprint', return_value='a' * 64), patch.object(setup, 'hidden_prompt', side_effect=['store-password', 'key-password', 'backup-password', 'backup-password']), patch.object(setup, 'verify_credentials'), patch.object(setup, 'create_verified_backup', side_effect=backup_effect, return_value=Path(temp) / 'backup.gpg') as create, patch('builtins.input', return_value='techwizrd/truesight/release'), patch.object(setup, 'upload') as upload, contextlib.redirect_stdout(io.StringIO()):
                if backup_effect:
                    with self.assertRaises(ValueError):
                        setup.main()
                else:
                    setup.main()
                return environment.call_count, create.call_count, upload.call_count

    def test_existing_backup_is_not_overwritten_or_deleted_on_name_collision(self):
        import os
        original_open = os.open
        def collision(path, flags, mode=0o777, **kwargs):
            if not str(path).endswith('.tar.gpg'):
                return original_open(path, flags, mode, **kwargs)
            self.assertTrue(flags & os.O_EXCL)
            Path(path).write_bytes(b'existing encrypted backup')
            raise FileExistsError('backup already exists')
        with tempfile.TemporaryDirectory() as temp, patch.object(backup, 'require_gpg'), patch.object(backup, 'gpg_bytes', return_value=b'new ciphertext'), patch.object(backup.os, 'open', side_effect=collision):
            directory = Path(temp) / 'backups'
            with self.assertRaises(FileExistsError):
                backup.create_verified_backup(b'key', Path('/original.jks'), 'alias', 'a' * 64, 'passphrase', directory)
            self.assertEqual([p.read_bytes() for p in directory.iterdir()], [b'existing encrypted backup'])

    def test_backup_only_does_not_access_github(self):
        self.assertEqual(self.run_main(['--backup-only']), (0, 1, 0))

    def test_backup_failure_prevents_all_uploads(self):
        self.assertEqual(self.run_main([], ValueError('backup failed')), (1, 1, 0))

    def test_verified_backup_precedes_upload(self):
        events = []
        def backed_up(*args):
            events.append('backup-verified')
            return Path('/backup.gpg')
        def uploaded(*args):
            self.assertEqual(events, ['backup-verified'])
            events.append('uploaded')
        with tempfile.TemporaryDirectory() as temp:
            key = Path(temp) / 'key.jks'
            key.write_bytes(b'fixture')
            with patch.object(sys, 'argv', ['upload_signing_secrets.py', '--keystore', str(key)]), patch.object(sys.stdin, 'isatty', return_value=True), patch.object(setup, 'require_gpg'), patch.object(setup, 'check_environment'), patch.object(setup, 'public_fingerprint', return_value='a' * 64), patch.object(setup, 'hidden_prompt', side_effect=['store', 'key', 'backup', 'backup']), patch.object(setup, 'verify_credentials'), patch.object(setup, 'create_verified_backup', side_effect=backed_up), patch('builtins.input', return_value='techwizrd/truesight/release'), patch.object(setup, 'upload', side_effect=uploaded), contextlib.redirect_stdout(io.StringIO()):
                setup.main()
        self.assertEqual(events, ['backup-verified', 'uploaded'])


if __name__ == '__main__':
    unittest.main()
