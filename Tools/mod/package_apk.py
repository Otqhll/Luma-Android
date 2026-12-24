#!/usr/bin/env python3
"""Verify a signed APK and publish only a checked, header-encrypted 7-Zip archive."""

import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile


def password_line(password):
    # Keep the existing passphrase byte-for-byte, including internal spaces.
    # An empty line or a control character is ambiguous at the 7-Zip prompt.
    if not isinstance(password, str) or not password.strip() or not password.isprintable():
        raise ValueError("APK_PASSWORD must be a nonempty printable line")
    return password.encode("utf-8") + b"\n"


def sha256(stream):
    digest = hashlib.sha256()
    while chunk := stream.read(1024 * 1024):
        digest.update(chunk)
    return digest.digest()


def package(apk, output, password):
    line = password_line(password)
    if not apk.is_file() or apk.suffix.lower() != ".apk":
        raise ValueError("Expected a signed .apk file")
    if output.suffix.lower() != ".7z" or output.exists() or output.is_symlink():
        raise ValueError("Choose a new .7z output file")

    seven_zip = shutil.which("7zz") or shutil.which("7z")
    signer = shutil.which(os.environ.get("APKSIGNER") or "apksigner")
    if not seven_zip or not signer:
        raise ValueError("Install 7-Zip and Android SDK apksigner")
    # The child processes receive only tool paths and locale. A bare -p reads
    # from stdin. Older p7zip also prompts for confirmation during creation.
    env = {key: os.environ[key] for key in ("PATH", "JAVA_HOME") if key in os.environ}
    env["LC_ALL"] = "C.UTF-8"
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as temp:
        work = Path(temp)
        staged = work / "app.apk"
        archive = work / "package.7z"
        shutil.copyfile(apk, staged)
        options = dict(cwd=work, env=env, stderr=subprocess.DEVNULL)
        if subprocess.run([signer, "verify", staged.name], stdin=subprocess.DEVNULL,
                          stdout=subprocess.DEVNULL, **options).returncode:
            raise ValueError("APK signature verification failed")

        with staged.open("rb") as stream:
            expected = sha256(stream)
        create = [seven_zip, "a", "-t7z", "-mx=0", "-mhe=on", "-p", archive.name, staged.name]
        if subprocess.run(create, input=line * 2, stdout=subprocess.DEVNULL, **options).returncode:
            raise ValueError("Archive creation failed")
        staged.unlink()
        archive.chmod(0o600)

        listing = [seven_zip, "l", "-ba", "-slt", archive.name]
        if not subprocess.run(listing, input=b"\n", stdout=subprocess.DEVNULL, **options).returncode:
            raise ValueError("Archive headers are readable without the password")
        result = subprocess.run(listing, input=line, stdout=subprocess.PIPE, **options)
        fields = result.stdout.splitlines()
        # Some CLI versions print the prompt on the same line as the first field.
        if (result.returncode or result.stdout.count(b"Path = ") != 1
                or not any(field.endswith(b"Path = app.apk") for field in fields)
                or b"Encrypted = +" not in fields or b"7zAES" not in result.stdout):
            raise ValueError("Archive contents or encryption are incorrect")

        # Stream the decrypted bytes directly into SHA-256, never into CI logs.
        with subprocess.Popen([seven_zip, "x", "-so", archive.name], stdin=subprocess.PIPE,
                              stdout=subprocess.PIPE, **options) as extract:
            broken_pipe = False
            try:
                extract.stdin.write(line)
                extract.stdin.close()
            except BrokenPipeError:
                broken_pipe = True
            actual = sha256(extract.stdout)
            if broken_pipe or extract.wait() or actual != expected:
                raise ValueError("Archive round-trip verification failed")
        # Same filesystem, atomic publication, no overwriting an older build.
        os.link(archive, output)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    try:
        package(args.apk, args.output, os.environ.pop("APK_PASSWORD", ""))
    except ValueError as error:
        parser.exit(1, str(error) + "\n")
    except OSError:
        parser.exit(1, "Unable to run packaging tools or access archive files\n")
