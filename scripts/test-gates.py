#!/usr/bin/env python3
"""Prove missing reports and corrupted packages cannot pass consumer verification."""

from importlib.util import module_from_spec, spec_from_file_location
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET

spec = spec_from_file_location("verification", Path(__file__).with_name("verify-consumers.py"))
verification = module_from_spec(spec)
spec.loader.exec_module(verification)


class GateTest(unittest.TestCase):
    def test_dependency_fanout_is_bounded_across_the_complete_matrix(self):
        workflow = (verification.ROOT / ".github/workflows/ci.yml").read_text()
        self.assertIn('java: ["17", "21", "25"]', workflow)
        self.assertIn('spring: ["3.5.16", "4.1.1"]', workflow)
        self.assertIn("fail-fast: false", workflow)
        self.assertIn("max-parallel: 1", workflow)
        tests, consumers = workflow.split("  consumers:")
        action = "55cc8345863c7cc4c66a329aec7e433d2d1c52a9"
        self.assertIn("needs: consumers", tests)
        self.assertIn("actions/cache/restore@" + action, tests)
        self.assertIn("actions/cache/save@" + action, consumers)
        self.assertIn("fail-on-cache-miss: true", tests)
        self.assertIn("key: maven-${{ github.run_id }}-${{ github.run_attempt }}-", consumers)
        self.assertIn("key: maven-${{ github.run_id }}-${{ github.run_attempt }}-", tests)
        self.assertNotIn("restore-keys", workflow)
        self.assertIn("needs.consumers.outputs.dependencies", tests)
        self.assertIn('! -path "./com/avatcado/*"', consumers)
        self.assertIn('-name "*.jar" -o -name "*.pom"', consumers)
        self.assertEqual(consumers.count('-Dmaven.repo.local="$PWD/.build/m2"'), 3)
        self.assertLess(consumers.index("-Dspring-boot.version=3.5.16 clean verify"),
                        consumers.index("-Pdistribution clean install"))
        self.assertLess(consumers.index("-Dspring-boot.version=4.1.1 clean verify"),
                        consumers.index("-Pdistribution clean install"))
        self.assertLess(tests.index("sha256sum"), tests.index("tar -xf"))
        self.assertIn("mvn -o -B -ntp", tests)
        self.assertIn("-Dspring-boot.version=${{ matrix.spring }} clean verify", tests)
        self.assertEqual(workflow.count("-Dmaven.artifact.threads=1"), 4)

    def test_dependabot_can_reach_the_public_repository_without_credentials(self):
        config = (verification.ROOT / ".github/dependabot.yml").read_text()
        self.assertIn("type: maven-repository\n    url: https://www.avatcado.com/maven", config)
        self.assertEqual(config.count("registries: [avatcado-maven]"), 2)
        self.assertNotRegex(config, r"(password|token|username|ignore|replaces-base):")

    def test_module_metadata_points_to_the_repository_root(self):
        project = ET.parse(verification.ROOT / "pom.xml").getroot()
        url = "https://github.com/avatcado/avatcado-java"
        self.assertEqual(project.findtext("{*}url"), url)
        self.assertEqual(project.get("child.project.url.inherit.append.path"), "false")
        scm = project.find("{*}scm")
        for field, expected in {
            "url": url,
            "connection": f"scm:git:{url}.git",
            "developerConnection": "scm:git:ssh://git@github.com/avatcado/avatcado-java.git",
        }.items():
            with self.subTest(field=field):
                self.assertEqual(scm.findtext("{*}" + field), expected)
                self.assertEqual(scm.get(f"child.scm.{field}.inherit.append.path"), "false")
        for module in verification.MODULES[1:]:
            with self.subTest(module=module):
                child = ET.parse(verification.ROOT / module / "pom.xml").getroot()
                for field in ("groupId", "artifactId", "version"):
                    self.assertEqual(child.findtext("{*}parent/{*}" + field), project.findtext("{*}" + field))
                self.assertIsNone(child.find("{*}url"))
                self.assertIsNone(child.find("{*}scm"))

    def test_official_repository_matches_the_consumer_examples(self):
        base = "https://www.avatcado.com/maven"
        readme = (verification.ROOT / "README.md").read_text()
        spring = (verification.ROOT / "SPRING_BOOT.md").read_text()
        self.assertIn("[Avatcado Maven](README.md#repository-setup)", spring)
        for example in ("java", "spring-java", "spring-kotlin"):
            raw = (verification.ROOT / "examples" / example / "pom.xml").read_text()
            project = ET.fromstring(raw)
            profiles = project.findall("{*}profiles/{*}profile")
            self.assertEqual(len(profiles), 1)
            self.assertEqual(profiles[0].findtext("{*}id"), "avatcado-releases")
            repository, = profiles[0].findall("{*}repositories/{*}repository")
            self.assertEqual(repository.findtext("{*}url"), base)
            self.assertEqual(repository.findtext("{*}releases/{*}checksumPolicy"), "fail")
            self.assertEqual(repository.findtext("{*}snapshots/{*}enabled"), "false")
            block = raw[raw.index("<repositories>"):raw.index("</repositories>") + len("</repositories>")]
            self.assertIn(block.replace("\n      ", "\n"), readme)
        gradle = (verification.ROOT / "examples/java/build.gradle").read_text()
        self.assertIn("url = uri('" + base + "')", gradle)
        self.assertEqual(gradle.count("filter { includeGroup 'com.avatcado' }"), 2)
        self.assertIn('filter { includeGroup("com.avatcado") }', readme)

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
