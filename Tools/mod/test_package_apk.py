"""Use synthetic payloads and a mock signature verifier. Exercise the real 7-Zip CLI."""

import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest

MOD_TOOLS = Path(__file__).resolve().parent
if str(MOD_TOOLS) not in sys.path:
    sys.path.insert(0, str(MOD_TOOLS))

from package_apk import package, password_line


PASSWORD = "Synthetic пароль #45% ! 2026"
PAYLOAD = b"synthetic-check-only\0" * 10000
SEVEN_ZIP = shutil.which("7zz") or shutil.which("7z")


class PasswordTest(unittest.TestCase):
    def test_reject_empty_or_ambiguous_values(self):
        for value in (None, "", "  ", PASSWORD + "\0", PASSWORD + "\n", PASSWORD + "\rX"):
            with self.subTest(value=repr(value)), self.assertRaises(ValueError):
                password_line(value)


class PackageValidationTest(unittest.TestCase):
    def test_rejects_dangling_output_symlink_and_bad_extensions(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            apk = root / "sample.apk"
            apk.write_bytes(PAYLOAD)
            not_apk = root / "sample.zip"
            not_apk.write_bytes(PAYLOAD)

            with self.assertRaises(ValueError):
                package(not_apk, root / "out.7z", PASSWORD)
            with self.assertRaises(ValueError):
                package(apk, root / "out.zip", PASSWORD)

            dangling = root / "dangling.7z"
            dangling.symlink_to(root / "missing.7z")
            with self.assertRaises(ValueError):
                package(apk, dangling, PASSWORD)
            self.assertTrue(dangling.is_symlink())


@unittest.skipUnless(SEVEN_ZIP, "Install 7-Zip for the archive integration tests")
class ArchiveTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.apk = self.root / "sample input.apk"
        self.apk.write_bytes(PAYLOAD)
        self.output = self.root / "out" / "personal-arm64.7z"
        self.signer = self.root / "apksigner"
        self.tool(self.signer, 'assert sys.argv[1:] == ["verify", "app.apk"]')
        self.wrapper = self.root / "7zz"
        self.tool(self.wrapper, "os.execv(real, [real, *sys.argv[1:]])")

    def tool(self, path, body):
        path.write_text(f"""#!{sys.executable}
import os, sys
assert not ({{"APK_PASSWORD", "APP_ID", "APP_HASH"}} & os.environ.keys())
assert {PASSWORD!r} not in " ".join(sys.argv)
real = {SEVEN_ZIP!r}
{body}
""")
        path.chmod(0o700)

    def run_package(self, success):
        env = dict(PATH=str(self.root) + os.pathsep + os.environ["PATH"],
                   APK_PASSWORD=PASSWORD, APP_ID="synthetic", APP_HASH="synthetic")
        result = subprocess.run([sys.executable, "-B", Path(__file__).with_name("package_apk.py"),
                                 self.apk, self.output], capture_output=True, env=env, timeout=30)
        self.assertNotIn(PASSWORD.encode(), result.stdout + result.stderr)
        self.assertEqual(result.returncode == 0, success, result.stderr)
        self.assertEqual(self.apk.read_bytes(), PAYLOAD)
        self.assertEqual(list(self.output.parent.iterdir()), [self.output] if self.output.exists() else [])

    def test_encrypted_single_file_round_trip(self):
        self.run_package(True)
        self.assertEqual(self.output.stat().st_mode & 0o777, 0o600)
        self.assertNotIn(PAYLOAD[:50], self.output.read_bytes())
        hidden = subprocess.run([SEVEN_ZIP, "l", self.output], input=b"wrong\n", capture_output=True)
        self.assertNotEqual(hidden.returncode, 0)
        self.assertNotIn(b"app.apk", hidden.stdout)
        result = subprocess.run([SEVEN_ZIP, "x", "-so", self.output, "app.apk"],
                                input=PASSWORD.encode() + b"\n", capture_output=True, check=True)
        self.assertEqual(result.stdout, PAYLOAD)
        original = self.output.read_bytes()
        self.run_package(False)
        self.assertEqual(self.output.read_bytes(), original)

    def test_failed_signature_is_not_published(self):
        self.tool(self.signer, "sys.exit(1)")
        self.run_package(False)
        self.assertFalse(self.output.exists())

    def test_unprotected_headers_are_not_published(self):
        self.tool(self.wrapper, 'os.execv(real, [real, *(x for x in sys.argv[1:] if x != "-mhe=on")])')
        self.run_package(False)
        self.assertFalse(self.output.exists())

    def test_wrong_payload_is_not_published(self):
        self.tool(self.wrapper, """if sys.argv[1] == "x":
    sys.stdin.buffer.readline()
    sys.stdout.buffer.write(b"altered")
else:
    os.execv(real, [real, *sys.argv[1:]])""")
        self.run_package(False)
        self.assertFalse(self.output.exists())

    def test_broken_pipe_in_extract_surfaces_value_error(self):
        self.tool(self.wrapper, """if sys.argv[1] == "x":
    sys.exit(2)
else:
    os.execv(real, [real, *sys.argv[1:]])""")
        self.run_package(False)
        self.assertFalse(self.output.exists())

    def test_empty_apksigner_env_falls_back_to_default(self):
        env = dict(PATH=str(self.root) + os.pathsep + os.environ["PATH"],
                   APK_PASSWORD=PASSWORD, APKSIGNER="")
        result = subprocess.run([sys.executable, "-B", Path(__file__).with_name("package_apk.py"),
                                 self.apk, self.output], capture_output=True, env=env, timeout=30)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertTrue(self.output.is_file())


if __name__ == "__main__":
    unittest.main()
