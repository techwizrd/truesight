"""Release safety and actual ZIP comparison tests; all remote operations are mocked."""
import contextlib
import io
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import check_reproducibility as repro
import draft_release as draft
from release_common import checked_tag, configuration


class ReproducibilityTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)

    def apk(self, name, comment=b'', content=b'dex'):
        path = self.root / name
        with zipfile.ZipFile(path, 'w') as archive:
            archive.writestr('classes.dex', content)
            archive.comment = comment
        return path

    def test_equal_unsigned_archives_pass(self):
        result = repro.compare(self.apk('a.apk'), self.apk('b.apk'))
        self.assertTrue(result['verified'])
        self.assertEqual(result['reference_sha256'], result['rebuilt_sha256'])

    def test_content_difference_fails_with_diagnostic(self):
        with self.assertRaisesRegex(ValueError, 'classes.dex'):
            repro.compare(self.apk('a.apk'), self.apk('b.apk', content=b'changed'))

    def test_matching_extracted_contents_do_not_hide_zip_metadata_difference(self):
        with self.assertRaisesRegex(ValueError, 'ZIP metadata'):
            repro.compare(self.apk('a.apk'), self.apk('b.apk', comment=b'changed'))

    def test_same_artifact_is_not_an_independent_rebuild(self):
        path = self.apk('a.apk')
        with self.assertRaisesRegex(ValueError, 'independent'):
            repro.compare(path, path)

    def test_signature_copy_failure_never_reports_success(self):
        a, b = self.apk('a.apk'), self.apk('b.apk')
        with patch.object(repro, 'verify_apk') as verify, patch.object(repro, 'sdk_tools', return_value=Path('/sdk')), patch.object(repro.subprocess, 'run', side_effect=subprocess.CalledProcessError(1, 'apksigcopier')) as run:
            with self.assertRaises(subprocess.CalledProcessError):
                repro.compare(a, b, signed=True)
            verify.assert_called_once_with(a.resolve())
            self.assertEqual(run.call_args.args[0][:3], ['apksigcopier', 'compare', '--unsigned'])

    def test_wrong_certificate_stops_before_signature_copy(self):
        a, b = self.apk('a.apk'), self.apk('b.apk')
        with patch.object(repro, 'verify_apk', side_effect=ValueError('certificate differs')), patch.object(repro.subprocess, 'run') as run:
            with self.assertRaisesRegex(ValueError, 'certificate differs'):
                repro.compare(a, b, signed=True)
            run.assert_not_called()

    def test_failed_cli_removes_previous_success_report(self):
        a, b = self.apk('a.apk'), self.apk('b.apk', content=b'changed')
        report = self.root / 'report.json'
        report.write_text('{"verified":true}')
        with patch.object(sys, 'argv', ['check_reproducibility.py', str(a), str(b), '--report', str(report)]):
            with self.assertRaises(ValueError):
                repro.main()
        self.assertFalse(report.exists())


class DraftReleaseTest(unittest.TestCase):
    def test_remote_lookup_errors_cannot_be_treated_as_a_missing_release(self):
        with patch.object(draft, 'gh', side_effect=subprocess.CalledProcessError(1, 'gh')):
            with self.assertRaises(subprocess.CalledProcessError):
                draft.existing_draft('owner/repo', 'v0.1.1')

    def test_published_releases_are_never_overwritten(self):
        with patch.object(draft, 'gh', return_value=json.dumps([[{'tag_name': 'v0.1.1', 'draft': False}]])):
            with self.assertRaisesRegex(ValueError, 'published'):
                draft.existing_draft('owner/repo', 'v0.1.1')

    def test_annotated_tags_are_resolved_to_the_actual_commit(self):
        with patch.object(draft, 'gh', side_effect=[json.dumps({'object': {'type': 'tag', 'sha': 'tag'}}), json.dumps({'object': {'type': 'commit', 'sha': 'commit'}})]):
            self.assertEqual(draft.remote_commit('owner/repo', 'v0.1.1'), 'commit')

    def test_moved_remote_tag_blocks_all_release_mutations(self):
        with patch.object(draft, 'checked_tag', return_value='before'), patch.object(draft, 'remote_commit', return_value='after'), patch.object(draft, 'gh') as gh:
            with self.assertRaisesRegex(ValueError, 'remote tag moved'):
                draft.prepare('v0.1.1', Path('/unused'), 'owner/repo')
            gh.assert_not_called()

    def test_create_and_rerun_only_operate_on_drafts(self):
        for existing in [None, {'draft': True}]:
            with self.subTest(existing=existing), tempfile.TemporaryDirectory() as temp:
                root = Path(temp)
                notes = root / 'fastlane/metadata/android/en-US/changelogs'
                notes.mkdir(parents=True)
                (notes / f'{draft.identity()["version_code"]}.txt').write_text('Release notes\n')
                with patch.object(draft, 'ROOT', root), patch.object(draft, 'checked_tag', return_value='commit'), patch.object(draft, 'remote_commit', return_value='commit'), patch.object(draft, 'existing_draft', return_value=existing), patch.object(draft, 'validate_assets', return_value=[root / 'app-release.apk']), patch.object(draft, 'gh', return_value='') as gh, contextlib.redirect_stdout(io.StringIO()):
                    draft.prepare('v0.1.1', root, 'owner/repo')
                calls = [call.args for call in gh.call_args_list]
                if existing is None:
                    self.assertEqual(calls[0][:2], ('release', 'create'))
                    self.assertIn('--draft', calls[0])
                    self.assertIn('--verify-tag', calls[0])
                else:
                    self.assertEqual(calls[0][:2], ('release', 'upload'))
                    self.assertIn('--draft=true', calls[1])

    def test_assets_must_bind_rebuilds_to_release_commit_and_bytes(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            for name in ['app-release.apk', 'app-release.aab']:
                (root / name).write_bytes(b'test artifact')
            checksum = draft.sha256(root / 'app-release.apk')
            (root / 'SHA256SUMS').write_text(''.join(f'{checksum}  {name}\n' for name in ['app-release.apk', 'app-release.aab']))
            report = {**draft.identity(), 'source_commit': 'commit', 'verified': True, 'reference_sha256': checksum, 'rebuilt_sha256': checksum}
            (root / 'reproducibility.json').write_text(json.dumps({**report, 'mode': 'unsigned-byte-comparison'}))
            (root / 'signed-reproducibility.json').write_text(json.dumps({**report, 'mode': 'signature-copy-verification'}))
            for name in ['build-a.json', 'build-b.json']:
                (root / name).write_text(json.dumps({**draft.identity(), 'build_tools': configuration()['build_tools'], 'source_commit': 'commit', 'dirty_source': False, 'apk_sha256': checksum}))
            with patch.object(draft, 'verify_apk'):
                self.assertEqual(len(draft.validate_assets(root, 'commit')), 7)
                with self.assertRaisesRegex(ValueError, 'release commit'):
                    draft.validate_assets(root, 'other')
                build_path = root / 'build-b.json'
                build = json.loads(build_path.read_text())
                build_path.write_text(json.dumps({**build, 'dirty_source': True}))
                with self.assertRaisesRegex(ValueError, 'dirty source'):
                    draft.validate_assets(root, 'commit')
                build_path.write_text(json.dumps({**build, 'apk_sha256': 'different'}))
                with self.assertRaisesRegex(ValueError, 'does not match its APK'):
                    draft.validate_assets(root, 'commit')
                build_path.write_text(json.dumps(build))
                (root / 'app-release.apk').write_bytes(b'tampered')
                with self.assertRaisesRegex(ValueError, 'checksums'):
                    draft.validate_assets(root, 'commit')


class TaggedSourceTest(unittest.TestCase):
    def test_orchestration_tooling_can_bind_to_a_separate_source_checkout(self):
        with tempfile.TemporaryDirectory() as temp:
            scripts = Path(__file__).resolve().parents[1]
            code = f"import sys; sys.path.insert(0, {str(scripts)!r}); from release_common import ROOT, TOOL_ROOT; print(ROOT); print(TOOL_ROOT)"
            output = subprocess.check_output([sys.executable, '-c', code], env={**os.environ, 'TRUESIGHT_RELEASE_SOURCE': temp}, text=True).splitlines()
            self.assertEqual(output, [str(Path(temp).resolve()), str(scripts.parent)])

    def test_tagged_operations_reject_uncommitted_source(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            app = root / 'app'
            app.mkdir()
            source = app / 'build.gradle.kts'
            source.write_text('applicationId = "org.sarkhel.truesight"\nversionName = "1.2.3"\nversionCode = 123\n')
            def git(*args):
                return subprocess.check_output(['git', '-C', str(root), *args], stderr=subprocess.DEVNULL)
            git('init')
            git('add', '.')
            git('-c', 'user.name=Release Test', '-c', 'user.email=release-test@example.invalid', '-c', 'commit.gpgSign=false', 'commit', '-m', 'Fixture')
            git('-c', 'tag.gpgSign=false', 'tag', 'v1.2.3')
            self.assertTrue(checked_tag('v1.2.3', root))
            source.write_text(source.read_text() + '// Modified after tagging\n')
            with self.assertRaisesRegex(ValueError, 'clean source checkout'):
                checked_tag('v1.2.3', root)


if __name__ == '__main__':
    unittest.main()
