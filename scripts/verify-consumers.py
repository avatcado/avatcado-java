#!/usr/bin/env python3
"""Prove that ordinary builds work with installed candidate artifacts outside the source checkout."""

import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
MODULES = ("avatcado-parent", "avatcado-jvm-core", "avatcado-java", "avatcado-spring-boot-autoconfigure",
           "avatcado-spring-boot-starter", "avatcado-spring-boot-starter-test")
REQUIRED = {"avatcado-jvm-core": ("WireTest", "ApiTest", "SignatureTest", "ResponseLimitTest"),
            "avatcado-java": ("ContractTest", "ClientTest"),
            "avatcado-spring-boot-autoconfigure": ("AutoConfigurationTest", "ValidationTest"),
            "avatcado-spring-boot-starter-test": ("MockAvatcadoTest",)}


def check_tests(root):
    for module, suites in REQUIRED.items():
        for suite in suites:
            reports = list((root / module / "target/surefire-reports").glob(f"TEST-*.{suite}.xml"))
            if len(reports) != 1:
                raise RuntimeError(f"Missing test results for {suite}")
            report = ET.parse(reports[0]).getroot()
            minimum = {"ContractTest": 54, "SignatureTest": 6, "ApiTest": 24, "ResponseLimitTest": 12}.get(suite, 1)
            if int(report.attrib["tests"]) < minimum:
                raise RuntimeError(f"Incomplete tests in {suite}")
            if any(int(report.attrib[name]) for name in ("skipped", "errors", "failures")):
                raise RuntimeError(f"Skipped or failed tests in {suite}")


def copy_candidate(repository, destination):
    for module in MODULES:
        descriptor = ROOT / ("." if module == "avatcado-parent" else module) / "pom.xml"
        version = ET.parse(descriptor).getroot().findtext("{*}version")
        relative = Path("com/avatcado") / module / version
        target = destination / relative
        target.mkdir(parents=True)
        extensions = [".pom"] if module == "avatcado-parent" else [".pom", ".jar", "-sources.jar", "-javadoc.jar"]
        for extension in extensions:
            filename = f"{module}-{version}{extension}"
            source = repository / relative / filename
            if extension == ".pom" and source.read_bytes() != descriptor.read_bytes():
                raise RuntimeError(f"Stale installed POM for {module}")
            if extension.endswith(".jar"):
                expected = ROOT / module / "target" / filename
                if source.read_bytes() != expected.read_bytes():
                    raise RuntimeError(f"Stale installed artifact {module}")
                with zipfile.ZipFile(source) as jar:
                    if extension == ".jar" and "META-INF/LICENSE" not in jar.namelist():
                        raise RuntimeError(f"Missing license in {module}")
                    if extension == "-javadoc.jar" and "index.html" not in jar.namelist():
                        raise RuntimeError(f"Missing documentation in {module}")
                    if jar.testzip() is not None or any(
                        name.startswith(("tests/", "org/springframework/", "kotlin/", "scala/"))
                        or name.endswith((".key", ".pem", ".env")) for name in jar.namelist()
                    ):
                        raise RuntimeError(f"Unexpected candidate contents for {module}")
                print(filename, hashlib.sha256(source.read_bytes()).hexdigest(), flush=True)
            shutil.copyfile(source, target / filename)


def bundle(repository, output):
    """Archive only the verified Maven files with reproducible timestamps and order."""
    expected = []
    for module in MODULES:
        descriptor = ROOT / ("." if module == "avatcado-parent" else module) / "pom.xml"
        version = ET.parse(descriptor).getroot().findtext("{*}version")
        relative = Path("com/avatcado") / module / version
        suffixes = [".pom"] if module == "avatcado-parent" else [".pom", ".jar", "-sources.jar", "-javadoc.jar"]
        expected.extend(relative / f"{module}-{version}{suffix}" for suffix in suffixes)
    files = {path.relative_to(repository) for path in repository.rglob("*") if path.is_file() or path.is_symlink()}
    if files != set(expected) or any((repository / path).is_symlink() for path in files):
        raise RuntimeError("Unexpected candidate files")
    version = ET.parse(ROOT / "avatcado-java/pom.xml").getroot().findtext("{*}version")
    output.mkdir(parents=True, exist_ok=True)
    artifact = output / f"avatcado-java-{version}.zip"
    with zipfile.ZipFile(artifact, "x") as archive:
        for path in sorted(expected):
            entry = zipfile.ZipInfo(path.as_posix(), date_time=(1980, 1, 1, 0, 0, 0))
            entry.create_system = 3
            entry.external_attr = 0o100644 << 16
            archive.writestr(entry, (repository / path).read_bytes())
    return artifact


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--offline", action="store_true", help="Resolve all build dependencies from local caches")
    parser.add_argument("--repo", type=Path, default=ROOT / ".build/m2")
    parser.add_argument("--spring-boot", default="4.1.1")
    parser.add_argument("--out", type=Path, help="Save a deterministic candidate ZIP after the checks pass")
    options = parser.parse_args()
    options.repo = options.repo.resolve()
    check_tests(ROOT)
    with tempfile.TemporaryDirectory(prefix="avatcado-java-") as workdir:
        work = Path(workdir)
        repository = work / "repository"
        copy_candidate(options.repo, repository)
        if options.out:
            candidate = bundle(repository, work / "bundle")
        settings = work / "settings.xml"
        settings.write_text("<settings/>", encoding="utf-8")
        env = {k: os.environ[k] for k in ("PATH", "HOME", "JAVA_HOME", "TMPDIR", "LANG") if k in os.environ}
        maven = [os.environ.get("MVN", "mvn"), "-B", "-ntp", "-s", str(settings),
                 f"-Dmaven.repo.local={repository}",
                 f"-Dmaven.repo.local.tail={options.repo},{Path.home() / '.m2/repository'}"]
        gradle = [os.environ.get("GRADLE", "gradle"), "--no-daemon", "--console=plain",
                  "-g", str(work / "gradle-home"), f"-PcandidateRepo={repository}", f"-PdependencyRepo={options.repo}"]
        if options.offline:
            maven.append("-o")
            gradle.append("--offline")
        for example, main_class in (("java", "example.VerifyExamples"), ("spring-java", "example.Application"),
                                    ("spring-kotlin", "example.ApplicationKt")):
            consumer = work / example
            shutil.copytree(ROOT / "examples" / example, consumer,
                            ignore=shutil.ignore_patterns("target", "build", ".gradle", ".kotlin"))
            subprocess.run(maven + [f"-Dspring-boot.version={options.spring_boot}", "compile",
                                    "org.apache.maven.plugins:maven-dependency-plugin:3.10.0:build-classpath",
                                    "-Dmdep.outputFile=target/classpath"], cwd=consumer, env=env, check=True)
            classpath = (consumer / "target/classpath").read_text().strip()
            for module in MODULES[1:3 if example == "java" else 5]:
                if str(repository / "com/avatcado" / module / "") + os.sep not in classpath:
                    raise RuntimeError(f"Unexpected dependency location for {module}")
            subprocess.run(["java", "-cp", "target/classes" + os.pathsep + classpath, main_class],
                           cwd=consumer, env=env, check=True)
        subprocess.run(gradle + ["run"], cwd=work / "java", env=env, check=True)
        if options.out:
            options.out.mkdir(parents=True, exist_ok=True)
            with (options.out / candidate.name).open("xb") as target:
                target.write(candidate.read_bytes())
            print(candidate.name, hashlib.sha256(candidate.read_bytes()).hexdigest())


if __name__ == "__main__":
    main()
