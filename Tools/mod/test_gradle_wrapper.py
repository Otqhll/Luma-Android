"""Verify the checked-in wrapper before the personal build invokes gradlew."""
from hashlib import sha256
from pathlib import Path
import unittest


WRAPPER = Path(__file__).resolve().parents[2] / "gradle/wrapper"
# Update these together from https://gradle.org/release-checksums/ on upgrades.
VERSION = "9.9.2"
BINARY_SHA256 = "971fcd7150ca4ba04852c0b2ca0d2d0ab9468e14b03473eab19528809914c76b"
JAR_SHA256 = "621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8"


class GradleWrapperTest(unittest.TestCase):
    def test_wrapper_jar_is_official(self):
        jar = (WRAPPER / "gradle-wrapper.jar").read_bytes()
        self.assertEqual(sha256(jar).hexdigest(), JAR_SHA256)

    def test_distribution_pin_matches_release(self):
        lines = (WRAPPER / "gradle-wrapper.properties").read_text(encoding="utf-8").splitlines()
        expected = {
            "distributionUrl": rf"https\://services.gradle.org/distributions/gradle-{VERSION}-bin.zip",
            "distributionSha256Sum": BINARY_SHA256,
        }
        for key, value in expected.items():
            with self.subTest(key=key):
                entries = [line.strip() for line in lines if line.lstrip().startswith(key)]
                self.assertEqual(entries, [f"{key}={value}"])
