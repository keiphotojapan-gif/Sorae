#!/usr/bin/env python3
"""Prepare release signing in CI without leaking or replacing signing keys."""
import argparse
import base64
import binascii
import os
from pathlib import Path
import subprocess
import tempfile

NAMES = ("KEYSTORE_BASE64", "KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")
JAVA = """
import java.io.File;
import java.security.KeyStore;
import java.security.PrivateKey;
class ReleaseSigningCheck {
    public static void main(String[] args) throws Exception {
        var store = KeyStore.getInstance(new File(args[0]),
            System.getenv("KEYSTORE_PASSWORD").toCharArray());
        var alias = System.getenv("KEY_ALIAS");
        if (!(store.getKey(alias, System.getenv("KEY_PASSWORD").toCharArray()) instanceof PrivateKey)
                || store.getCertificateChain(alias) == null
                || store.getCertificateChain(alias).length == 0) {
            throw new IllegalArgumentException("No usable private key or certificate chain");
        }
    }
}
"""

def property_value(value):
    # java.util.Properties.load(InputStream) expects ISO-8859-1 escapes.
    result = []
    for char in value:
        code = ord(char)
        if char in "\\ =:#!":
            result.append("\\" + char)
        elif 32 <= code < 127:
            result.append(char)
        else:
            raw = char.encode("utf-16-be")
            result.extend("\\u" + raw[i:i+2].hex() for i in range(0, len(raw), 2))
    return "".join(result)

def output(signed):
    path = os.environ.get("GITHUB_OUTPUT")
    if path:
        with open(path, "a", encoding="utf-8") as f:
            f.write("signed=" + ("true" if signed else "false") + "\n")

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--require", action="store_true")
    args = parser.parse_args()
    values = {name: os.environ.get(name, "") for name in NAMES}
    present = [name for name in NAMES if values[name].strip()]
    target = Path("sorae-release.jks")
    properties = Path("keystore.properties")
    if target.exists() or properties.exists():
        raise SystemExit("Refusing to overwrite an existing release signing file.")
    if not present and not args.require:
        output(False)
        print("No release signing secrets configured: validate release compilation only.")
        return
    missing = [name for name in NAMES if name not in present]
    if missing:
        raise SystemExit("Missing release signing secrets: " + ", ".join(missing))
    try:
        decoded = base64.b64decode("".join(values["KEYSTORE_BASE64"].split()), validate=True)
    except (ValueError, binascii.Error):
        raise SystemExit("KEYSTORE_BASE64 is not valid base64.")
    if not decoded or len(decoded) > 16 * 1024 * 1024:
        raise SystemExit("Decoded keystore is empty or unexpectedly large.")
    with tempfile.TemporaryDirectory(prefix="sorae-signing-") as tmp:
        work = Path(tmp)
        os.chmod(work, 0o700)
        key = work / "candidate.jks"
        key.write_bytes(decoded)
        key.chmod(0o600)
        source = work / "ReleaseSigningCheck.java"
        source.write_text(JAVA, encoding="utf-8")
        try:
            result = subprocess.run(["java", str(source), str(key)],
                                    stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                                    timeout=60, check=False)
        except (OSError, subprocess.TimeoutExpired):
            raise SystemExit("Could not run the release signing validator (JDK 17 required).")
        if result.returncode:
            raise SystemExit("Release signing validation failed: verify the keystore, store password, alias and key password.")
    # Only write Gradle signing configuration after testing the actual private key.
    os.umask(0o077)
    with target.open("xb") as f:
        f.write(decoded)
    with properties.open("x", encoding="ascii") as f:
        for name, value in (
            ("storeFile", target.name), ("storePassword", values["KEYSTORE_PASSWORD"]),
            ("keyAlias", values["KEY_ALIAS"]), ("keyPassword", values["KEY_PASSWORD"]),
        ):
            f.write(name + "=" + property_value(value) + "\n")
    output(True)
    print("Release signing credentials validated. Existing key will be used.")

if __name__ == "__main__":
    main()
