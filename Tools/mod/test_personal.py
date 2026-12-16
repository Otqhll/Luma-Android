"""Exercise the JNI boundary, signature identity and archive using synthetic data only."""
import os
from pathlib import Path
import secrets
import subprocess
import tempfile
import unittest
import zipfile

from cryptography.hazmat.primitives import serialization
from native_api import client_source, compile_client
from package_apk import package
from sign_apk import identity, sign


class PersonalBuildTest(unittest.TestCase):
    def test_bad_input_rejected(self):
        for identifier, digest in [("", "f" * 32), ("0", "a" * 32), ("2147483648", "a" * 32),
                                   ("23", ""), ("23", "z" * 32), ("23", "a" * 32 + "\n")]:
            with self.assertRaises(ValueError):
                client_source(identifier, digest)

    def test_jni_round_trip(self):
        with tempfile.TemporaryDirectory() as temp:
            work = Path(temp)
            include = Path(os.environ["JAVA_HOME"]) / "include"
            digest = secrets.token_hex(16)
            compile_client("g++", [f"-I{include}", f"-I{include}/linux"], work / "libpersonal_client.so",
                           "237", digest)
            bridge = Path(__file__).resolve().parents[2] / "TMessagesProj/src/mod/java/org/telegram/messenger/ModClientApi.java"
            (work / "Check.java").write_text("""
                package org.telegram.messenger;
                class Check {
                    public static void main(String[] args) throws Exception {
                        if (ModClientApi.id() != 237 || !ModClientApi.hash().equals(
                                new java.io.BufferedReader(new java.io.InputStreamReader(System.in)).readLine())) {
                            throw new AssertionError();
                        }
                    }
                }
            """)
            subprocess.run(["javac", "-d", work, bridge, work / "Check.java"], check=True)
            subprocess.run(["java", f"-Djava.library.path={work}", "-cp", work,
                            "org.telegram.messenger.Check"], input=digest.encode(), check=True)

    def test_identity_across_updates(self):
        password = secrets.token_hex(32)
        def certificate(repository):
            return identity(password, repository)[1].public_bytes(serialization.Encoding.DER)
        self.assertEqual(certificate("123"), certificate("123"))
        self.assertNotEqual(certificate("123"), certificate("456"))

    def test_signature_and_archive(self):
        tools = Path(os.environ["ANDROID_HOME"]) / "build-tools/36.0.0"
        with tempfile.TemporaryDirectory() as temp:
            work = Path(temp)
            manifest = work / "AndroidManifest.xml"
            manifest.write_text('<manifest xmlns:android="http://schemas.android.com/apk/res/android" '
                                'package="org.example.synthetic"><uses-sdk android:minSdkVersion="23" '
                                'android:targetSdkVersion="36"/><application android:hasCode="false"/></manifest>')
            unsigned, signed = work / "fixture.apk", work / "signed.apk"
            subprocess.run([tools / "aapt2", "link", "-o", unsigned, "--manifest", manifest, "-I",
                            tools.parents[1] / "platforms/android-36/android.jar"], check=True)
            with zipfile.ZipFile(unsigned, "a") as archive:
                archive.writestr("lib/arm64-v8a/libpersonal_client.so", b"fixture")
            password = secrets.token_hex(32)
            sign(unsigned, signed, password, "123")
            package(signed, work / "test.7z", password)
            self.assertTrue((work / "test.7z").is_file())
