import contextlib
import io
import os
from pathlib import Path
import subprocess
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import gradle_ci

MARKER = 'org.jetbrains.kotlin.android.gradle.plugin'
MISSING = f"""FAILURE: Build failed with an exception.
Plugin was not found (could not resolve plugin artifact 'org.jetbrains.kotlin.android:{MARKER}:2.3.21')"""
BUSY = f'Failed to get resource: HEAD. [HTTP HTTP/1.1 429 Too Many Requests: https://repo/{MARKER}.pom]\n{MISSING}'


class GradleCiTest(unittest.TestCase):
    def test_requires_matching_transient_evidence(self):
        self.assertTrue(gradle_ci.retryable(BUSY))
        self.assertFalse(gradle_ci.retryable(MISSING))
        self.assertFalse(gradle_ci.retryable(BUSY.replace('429', '404')))
        self.assertFalse(gradle_ci.retryable(BUSY.replace(MARKER, 'other', 1)))
        for error in ('HTTP/1.1 503', 'Read timed out', 'Connection reset'):
            self.assertTrue(gradle_ci.retryable('FAILURE: Build failed\nCould not GET url: ' + error))

    def test_permanent_failures_take_precedence(self):
        for failure in ('Dependency verification failed', 'checksum mismatch', 'Compilation error',
                        'There were failing tests', 'Lint found errors'):
            self.assertFalse(gradle_ci.retryable(BUSY + '\n' + failure))

    def test_no_signing_diagnostics(self):
        with patch.dict(os.environ, {'TRUESIGHT_KEYSTORE': 'test'}), patch('subprocess.run') as run:
            with self.assertRaises(SystemExit):
                gradle_ci.main(['help'])
            run.assert_not_called()

    def test_bounded_backoff(self):
        def fail(command, stdout, **kwargs):
            self.assertIn('--info', command)
            stdout.write(BUSY)
            return subprocess.CompletedProcess(command, 1)

        with patch.dict(os.environ, {}, clear=True), patch('subprocess.run', side_effect=fail) as run, \
                patch('time.sleep') as sleep, patch('random.uniform', return_value=1), \
                contextlib.redirect_stdout(io.StringIO()):
            self.assertEqual(1, gradle_ci.main(['help']))
            self.assertEqual(3, run.call_count)
            self.assertEqual([11, 21], [call.args[0] for call in sleep.call_args_list])
