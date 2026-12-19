#!/usr/bin/env python3
"""Prove missing reports and corrupted packages cannot pass consumer verification."""

from importlib.util import module_from_spec, spec_from_file_location
from pathlib import Path
import tempfile
import unittest

spec = spec_from_file_location("verification", Path(__file__).with_name("verify-consumers.py"))
verification = module_from_spec(spec)
spec.loader.exec_module(verification)


class GateTest(unittest.TestCase):
    def test_quickstart_matches_compiled_example(self):
        readme = (verification.ROOT / "README.md").read_text()
        quickstart = (verification.ROOT / "examples/java/src/main/java/example/Quickstart.java").read_text()
        self.assertIn("```java\n" + quickstart + "```", readme)

    def test_missing_check(self):
        with tempfile.TemporaryDirectory() as work:
            with self.assertRaisesRegex(RuntimeError, "Missing test"):
                verification.check_tests(Path(work))

    def test_missing_or_incomplete_limit_and_retry_regressions(self):
        with tempfile.TemporaryDirectory() as work:
            root = Path(work)
            for module, suites in verification.REQUIRED.items():
                reports = root / module / "target/surefire-reports"
                reports.mkdir(parents=True)
                for suite in suites:
                    if suite != "ResponseLimitTest":
                        (reports / f"TEST-com.avatcado.{suite}.xml").write_text(
                            '<testsuite tests="54" errors="0" failures="0" skipped="0"/>'
                        )
            with self.assertRaisesRegex(RuntimeError, "Missing test results for ResponseLimitTest"):
                verification.check_tests(root)
            reports = root / "avatcado-jvm-core/target/surefire-reports"
            (reports / "TEST-com.avatcado.ResponseLimitTest.xml").write_text(
                '<testsuite tests="3" errors="0" failures="0" skipped="0"/>'
            )
            with self.assertRaisesRegex(RuntimeError, "Incomplete tests in ResponseLimitTest"):
                verification.check_tests(root)

    def test_skipped_check(self):
        with tempfile.TemporaryDirectory() as work:
            reports = Path(work) / "avatcado-jvm-core/target/surefire-reports"
            reports.mkdir(parents=True)
            (reports / "TEST-com.avatcado.core.WireTest.xml").write_text(
                '<testsuite tests="3" errors="0" failures="0" skipped="1"/>'
            )
            with self.assertRaisesRegex(RuntimeError, "Skipped"):
                verification.check_tests(Path(work))

    def test_bundle_reproduces_the_installed_maven_layout(self):
        import zipfile
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            repo = folder / "maven"
            verification.copy_candidate(verification.ROOT / ".build/m2", repo)
            first = verification.bundle(repo, folder / "one")
            second = verification.bundle(repo, folder / "two")
            self.assertEqual(first.read_bytes(), second.read_bytes())
            with zipfile.ZipFile(first) as archive:
                self.assertEqual(len(archive.namelist()), 21)
                for name in archive.namelist():
                    self.assertTrue(name.startswith("com/avatcado/"))
                    self.assertEqual(archive.read(name), (repo / name).read_bytes())
            (repo / "unrelated").write_bytes(b"debug")
            with self.assertRaises(RuntimeError):
                verification.bundle(repo, folder / "unexpected")

    def test_broken_artifact(self):
        with tempfile.TemporaryDirectory() as work:
            repo = Path(work) / "repo"
            verification.copy_candidate(verification.ROOT / ".build/m2", repo)
            jar = next((repo / "com/avatcado/avatcado-java").glob("*/*[0-9].jar"))
            jar.write_bytes(b"corrupted")
            with self.assertRaisesRegex(RuntimeError, "Stale installed artifact"):
                verification.copy_candidate(repo, Path(work) / "destination")


if __name__ == "__main__":
    unittest.main()
