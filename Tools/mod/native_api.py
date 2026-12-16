#!/usr/bin/env python3
"""Build a tiny login library without putting API values in Gradle, argv or a source file."""
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys


def client_source(identifier, digest):
    if not re.fullmatch(r"[1-9][0-9]{0,9}", identifier) or int(identifier) > 2147483647:
        raise ValueError("APP_ID is missing or invalid")
    if not re.fullmatch(r"[0-9a-fA-F]{32}", digest):
        raise ValueError("APP_HASH is missing or invalid")
    mask = secrets.randbits(32)
    left = secrets.token_bytes(32)
    right = bytes(x ^ y for x, y in zip(left, digest.encode("ascii")))
    template = Path(__file__).with_name("client_api.cpp").read_text()
    return (template.replace("ID_SHARES", f"{mask}u, {mask ^ int(identifier)}u")
            .replace("HASH_SHARES", ", ".join(map(str, left + right)))).encode()


def compile_client(compiler, flags, output, identifier, digest):
    source = client_source(identifier, digest)
    output.parent.mkdir(parents=True, exist_ok=True)
    # No compiler diagnostics containing substituted data may reach the job log.
    result = subprocess.run([compiler, *flags, "-std=c++17", "-shared", "-fPIC", "-O2",
                             "-fvisibility=hidden", "-fno-exceptions", "-fno-rtti",
                             "-Wl,-z,relro,-z,now,-z,max-page-size=16384", "-s",
                             "-x", "c++", "-", "-o", output],
                            input=source, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                            env={"PATH": os.environ["PATH"]})
    if result.returncode:
        raise ValueError("Native client compilation failed")
    blob = output.read_bytes()
    if digest.encode() in blob or digest.encode("utf-16le") in blob:
        output.unlink()
        raise ValueError("Refusing to package a plaintext client hash")


if __name__ == "__main__":
    try:
        toolchain = Path(os.environ["ANDROID_HOME"]) / "ndk/27.2.12479018/toolchains/llvm/prebuilt/linux-x86_64/bin"
        library = Path("TMessagesProj/build/personal/jniLibs/arm64-v8a/libpersonal_client.so")
        compile_client(toolchain / "aarch64-linux-android23-clang++", ["-nostdlib++"], library,
                       os.environ.pop("APP_ID", ""), os.environ.pop("APP_HASH", ""))
    except ValueError as exc:
        sys.exit(str(exc))
    except (OSError, KeyError):
        sys.exit("Android NDK not available or output path not writable")
