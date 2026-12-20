"""Signing setup must verify credentials before uploads and keep values off command lines."""
import contextlib
import getpass
import hashlib
import io
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import upload_signing_secrets as setup


class SigningSetupTest(unittest.TestCase):
    def test_expected_certificate_and_private_key_are_checked(self):
        cert = b'test certificate'
        expected = hashlib.sha256(cert).hexdigest()
        with patch.object(setup, 'keytool', return_value=cert) as keytool:
            setup.verify_credentials(Path('/key.jks'), 'alias', 'store-secret', 'key-secret', expected)
        self.assertEqual([call.args[0] for call in keytool.call_args_list], ['-exportcert', '-certreq'])
        self.assertEqual(keytool.call_args_list[1].args[-1], 'key-secret')

    def test_wrong_certificate_stops_before_accessing_private_key(self):
        with patch.object(setup, 'keytool', return_value=b'wrong') as keytool:
            with self.assertRaisesRegex(ValueError, 'differs'):
                setup.verify_credentials(Path('/key.jks'), 'alias', 'store-secret', 'key-secret', '0' * 64)
        self.assertEqual(keytool.call_count, 1)

    def test_keytool_passwords_use_environment_not_arguments(self):
        result = subprocess.CompletedProcess([], 0, stdout=b'certificate', stderr=b'')
        with patch.object(setup.subprocess, 'run', return_value=result) as run:
            setup.keytool('-certreq', Path('/key.jks'), 'alias', 'store-secret', 'key-secret')
        args = run.call_args.args[0]
        self.assertNotIn('store-secret', args)
        self.assertNotIn('key-secret', args)
        self.assertIn('-storepass:env', args)
        self.assertIn('-keypass:env', args)
        self.assertEqual(run.call_args.kwargs['env']['TRUESIGHT_SETUP_STORE_PASSWORD'], 'store-secret')

    def test_upload_values_travel_only_over_stdin(self):
        values = {'TRUESIGHT_STORE_PASSWORD': b'sensitive-password', 'TRUESIGHT_KEYSTORE_BASE64': b'sensitive-keystore'}
        output = io.StringIO()
        with patch.object(setup.subprocess, 'run') as run, contextlib.redirect_stdout(output):
            setup.upload('owner/repo', 'release', values, '0' * 64)
        for call in run.call_args_list:
            self.assertNotIn('sensitive', ' '.join(call.args[0]))
        self.assertEqual(run.call_args_list[0].kwargs['input'], b'sensitive-password')
        self.assertEqual(run.call_args_list[1].kwargs['input'], b'sensitive-keystore')
        self.assertNotIn('sensitive-password', output.getvalue())
        self.assertNotIn('sensitive-keystore', output.getvalue())

    def test_unprotected_environment_is_rejected_before_prompting(self):
        with patch.object(setup, 'api', return_value={'protection_rules': []}):
            with self.assertRaisesRegex(ValueError, 'required reviewer'):
                setup.check_environment('owner/repo', 'release')

    def test_admin_bypass_and_missing_deployment_restrictions_are_rejected(self):
        protected = {'protection_rules': [{'type': 'required_reviewers', 'reviewers': [{'type': 'User'}]}],
                     'can_admins_bypass': False, 'deployment_branch_policy': {'custom_branch_policies': True}}
        for response in [{**protected, 'can_admins_bypass': True}, {**protected, 'deployment_branch_policy': None}]:
            with self.subTest(response=response), patch.object(setup, 'api', return_value=response):
                with self.assertRaises(ValueError):
                    setup.check_environment('owner/repo', 'release')
        with patch.object(setup, 'api', side_effect=[protected, {'branch_policies': [{'name': 'main'}]}]):
            setup.check_environment('owner/repo', 'release')

    def test_cancelling_confirmation_uploads_nothing(self):
        with tempfile.TemporaryDirectory() as temp:
            key = Path(temp) / 'key.jks'
            key.write_bytes(b'fixture')
            with patch.object(sys, 'argv', ['upload_signing_secrets.py', '--keystore', str(key)]), patch.object(sys.stdin, 'isatty', return_value=True), patch.object(setup, 'check_environment'), patch.object(setup, 'public_fingerprint', return_value='0' * 64), patch.object(setup, 'hidden_prompt', return_value='test-password'), patch.object(setup, 'verify_credentials'), patch.object(setup, 'create_verified_backup', return_value=Path('/verified/backup.tar.gpg')), patch('builtins.input', return_value='cancel'), patch.object(setup, 'upload') as upload, contextlib.redirect_stdout(io.StringIO()):
                setup.main()
            upload.assert_not_called()

    def test_noninteractive_input_is_rejected(self):
        with patch.object(sys, 'argv', ['upload_signing_secrets.py']), patch.object(sys.stdin, 'isatty', return_value=False), patch.object(setup, 'check_environment') as environment, contextlib.redirect_stderr(io.StringIO()):
            with self.assertRaises(SystemExit):
                setup.main()
            environment.assert_not_called()

    def test_warning_about_echo_aborts_before_a_password_can_be_read(self):
        with patch.object(setup.getpass, 'getpass', side_effect=getpass.GetPassWarning('cannot hide input')):
            with self.assertRaises(getpass.GetPassWarning):
                setup.hidden_prompt('Password: ')


if __name__ == '__main__':
    unittest.main()
