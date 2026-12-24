#!/usr/bin/env python3
"""Sign the personal release on an ephemeral CI runner. Never export the signing key."""
from datetime import datetime, timezone
from hashlib import pbkdf2_hmac
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import zipfile

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import NameOID

try:
    from package_apk import password_line
except ImportError:
    from Tools.mod.package_apk import password_line


def identity(password, repo_id):
    # For single-owner builds only. This passphrase is also the signing credential.
    # Preserve the domain, repo number and certificate fields across upgrades.
    if not repo_id.isascii() or not repo_id.isdecimal():
        raise ValueError("Missing repository ID")
    domain = b"org.telegram.messenger.personalmod/arm64/signing/v1/" + repo_id.encode()
    seed = pbkdf2_hmac("sha256", password_line(password)[:-1], domain, 1200000)
    key = ec.derive_private_key(int.from_bytes(seed, "big"), ec.SECP256R1())
    name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "Personal Android Build")])
    cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name)
            .public_key(key.public_key()).serial_number(1)
            .not_valid_before(datetime(2025, 1, 1, tzinfo=timezone.utc))
            .not_valid_after(datetime(2075, 1, 1, tzinfo=timezone.utc))
            .sign(key, hashes.SHA256(), ecdsa_deterministic=True))
    return key, cert


def sign(unsigned, signed, password, repo_id):
    if not unsigned.is_file() or unsigned.suffix.lower() != ".apk":
        raise ValueError("Expected an unsigned .apk file")
    if signed.suffix.lower() != ".apk" or signed.exists() or signed.is_symlink():
        raise ValueError("Choose a new .apk output file")
    with zipfile.ZipFile(unsigned) as apk:
        if 'lib/arm64-v8a/libpersonal_client.so' not in apk.namelist():
            raise ValueError("Missing personal client library")
    key, cert = identity(password, repo_id)
    sdk = Path(os.environ["ANDROID_HOME"]) / "build-tools/36.0.0"
    env = {k: os.environ[k] for k in ("PATH", "JAVA_HOME") if k in os.environ}
    signed.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=signed.parent) as temp:
        private = Path(temp) / "signing.pk8"
        public = Path(temp) / "certificate.der"
        aligned = Path(temp) / "aligned.apk"
        staged_signed = Path(temp) / "signed.apk"
        fd = os.open(private, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        try:
            os.write(fd, key.private_bytes(serialization.Encoding.DER, serialization.PrivateFormat.PKCS8,
                                           serialization.NoEncryption()))
        finally:
            os.close(fd)
        public.write_bytes(cert.public_bytes(serialization.Encoding.DER))
        subprocess.run([sdk / "zipalign", "-P", "16", "4", unsigned, aligned],
                       stdin=subprocess.DEVNULL, env=env, check=True)
        subprocess.run([sdk / "apksigner", "sign", "--key", private, "--cert", public,
                        "--out", staged_signed, aligned],
                       stdin=subprocess.DEVNULL, env=env, check=True)
        subprocess.run([sdk / "apksigner", "verify", staged_signed],
                       stdin=subprocess.DEVNULL, env=env, check=True)
        subprocess.run([sdk / "zipalign", "-c", "-P", "16", "4", staged_signed],
                       stdin=subprocess.DEVNULL, env=env, check=True)
        os.link(staged_signed, signed)


if __name__ == "__main__":
    os.umask(0o077)
    if len(sys.argv) != 3:
        sys.exit("Usage: sign_apk.py <unsigned.apk> <signed.apk>")
    try:
        sign(Path(sys.argv[1]), Path(sys.argv[2]), os.environ.pop("APK_PASSWORD", ""),
             os.environ.get("GITHUB_REPOSITORY_ID", ""))
    except (OSError, KeyError, ValueError, zipfile.BadZipFile, subprocess.CalledProcessError):
        sys.exit("Unable to validate or sign the personal APK")
