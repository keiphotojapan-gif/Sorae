#!/usr/bin/env python3
"""Prepare release signing in CI without leaking or replacing signing keys."""
import argparse
import base64
import binascii
import getpass
import re
import os
from pathlib import Path
import subprocess
import tempfile

NAMES = ("KEYSTORE_BASE64", "KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")
# Only fixed, non-secret diagnostics leave the Java validator. Never print
# exception messages, aliases, file bytes or passwords from GitHub Secrets.
JAVA = """
import java.io.InputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.UnrecoverableKeyException;

class ReleaseSigningCheck {
    public static void main(String[] args) {
        int status = check(args);
        System.exit(status);
    }

    private static int check(String[] args) {
        KeyStore store;
        try {
            store = KeyStore.getInstance(args[1]);
            try (InputStream input = Files.newInputStream(Path.of(args[0]))) {
                store.load(input, System.getenv("KEYSTORE_PASSWORD").toCharArray());
            }
        } catch (IOException e) {
            // Both a wrong password and damaged bytes can cause an integrity error.
            return e.getCause() instanceof UnrecoverableKeyException ? 11 : 10;
        } catch (Exception e) {
            return 15;
        }
        try {
            String alias = System.getenv("KEY_ALIAS");
            if (!store.containsAlias(alias)) return 12;
            if (!store.isKeyEntry(alias)) return 14;
            var key = store.getKey(alias, System.getenv("KEY_PASSWORD").toCharArray());
            var chain = store.getCertificateChain(alias);
            if (!(key instanceof PrivateKey) || chain == null || chain.length == 0) return 14;
            var digest = java.security.MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded());
            System.out.println(java.util.HexFormat.of().formatHex(digest));
            return 0;
        } catch (UnrecoverableKeyException e) {
            return 13;
        } catch (Exception e) {
            return 15;
        }
    }
}
"""

DIAGNOSTICS = {
    10: "KEYSTORE_BASE64: decoded keystore cannot be opened (file is damaged, incomplete, or store password does not match).",
    11: "KEYSTORE_PASSWORD: keystore integrity/password check failed. Verify the original store password and exact Base64 file.",
    12: "KEY_ALIAS: the requested alias does not exist in the keystore. Check the alias in Codespaces (expected sorae if created using our instructions).",
    13: "KEY_PASSWORD: could not recover the private key. If Enter was pressed at key generation, use the same value as KEYSTORE_PASSWORD.",
    14: "KEY_ALIAS: the selected entry has no usable private key and certificate chain.",
    15: "Keystore provider/format is unsupported by this JDK or could not be read.",
}

def store_type(decoded):
    if decoded.startswith(bytes.fromhex("feedfeed")):
        if len(decoded) < 32:
            raise ValueError("KEYSTORE_BASE64: incomplete JKS file.")
        return "JKS"
    if decoded.startswith(bytes.fromhex("30")):
        return "PKCS12"
    raise ValueError("KEYSTORE_BASE64: decoded bytes are not a JKS/PKCS12 file. Copy only the complete Base64 string, not a command, prompt or double-encoded text.")

def check_key(decoded, values, *, include_fingerprint=False):
    kind = store_type(decoded)
    with tempfile.TemporaryDirectory(prefix="sorae-signing-") as tmp:
        work = Path(tmp)
        os.chmod(work, 0o700)
        key = work / "candidate.jks"
        key.write_bytes(decoded)
        key.chmod(0o600)
        source = work / "ReleaseSigningCheck.java"
        source.write_text(JAVA, encoding="utf-8")
        # Compile explicitly to distinguish validator/JDK failures from bad
        # credentials. Pass credentials only as environment variables.
        env = os.environ.copy()
        env.update({name: values[name] for name in ("KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")})
        env.pop("KEYSTORE_BASE64", None)
        try:
            result = subprocess.run(["javac", "-d", str(work), str(source)],
                                    stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                                    timeout=60, check=False, env=env)
            if result.returncode:
                raise ValueError("Release signing validator could not compile (JDK 17+ is required). This is not a keystore/password error.")
            result = subprocess.run(["java", "-cp", str(work), "ReleaseSigningCheck", str(key), kind],
                                    stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                                    timeout=60, check=False, env=env)
        except (OSError, subprocess.TimeoutExpired) as exc:
            raise ValueError("Could not run the release signing validator (JDK 17+ required).") from exc
        if result.returncode:
            raise ValueError(DIAGNOSTICS.get(result.returncode,
                             "Release signing validator failed to start. Check the Java runtime."))
        fingerprint = result.stdout.decode("ascii", errors="replace").strip()
        if not re.fullmatch(r"[0-9a-f]{64}", fingerprint):
            raise ValueError("Could not read the validated signing certificate fingerprint.")
    return (kind, fingerprint) if include_fingerprint else kind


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

def output(signed, certificate=None):
    path = os.environ.get("GITHUB_OUTPUT")
    if path:
        with open(path, "a", encoding="utf-8") as f:
            f.write("signed=" + ("true" if signed else "false") + "\n")
            if certificate:
                f.write("certificate_sha256=" + certificate + "\n")

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--require", action="store_true")
    parser.add_argument("--check-local", type=Path, help="Validate an existing keystore interactively without writing or uploading it.")
    parser.add_argument("--alias", default="sorae", help="Alias for --check-local")
    args = parser.parse_args()
    if args.check_local:
        try:
            password = getpass.getpass("Keystore password: ")
            key_password = getpass.getpass("Key password (Enter if same): ") or password
            kind = check_key(args.check_local.read_bytes(), {
                "KEYSTORE_PASSWORD": password, "KEY_ALIAS": args.alias, "KEY_PASSWORD": key_password,
            })
        except (ValueError, OSError) as exc:
            raise SystemExit(str(exc))
        print("Local keystore and private key verified (" + kind + "). Nothing was uploaded.")
        return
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
    try:
        kind, fingerprint = check_key(decoded, values, include_fingerprint=True)
    except ValueError as exc:
        raise SystemExit(str(exc))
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
    output(True, fingerprint)
    print("Release signing credentials validated (" + kind + "). Existing key will be used.")

if __name__ == "__main__":
    main()
