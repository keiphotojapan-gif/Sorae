# Release signing

Android dev APKs and production build validation are separate from production signing. No new production key is generated automatically.

For a signed production build, configure all four GitHub Actions secrets:

- KEYSTORE_BASE64: base64 of the existing intended Sorae keystore.
- KEYSTORE_PASSWORD: keystore password.
- KEY_ALIAS: private-key alias.
- KEY_PASSWORD: private-key password.

Never put keys or passwords in a commit, issue or chat. Back up the release key and keep using the same certificate for updates and phone/watch pairing.

On a main push, if all four secrets are absent, the release workflow builds the production variants without publishing any artifact labelled signed. A partial or invalid configuration fails early. Manual workflow dispatch requires valid signing credentials. The validator opens the keystore and reads its private key with the provided passwords before creating Gradle's temporary signing properties. Secrets are not printed. A successful compilation without credentials is not a signed release.

The previous failure occurred while packaging the watch APK because its release key could not be read. Kotlin metadata/R8 diagnostics were also present; they are a separate toolchain issue and should be investigated without disabling compatibility or shrinking checks.

See [UPDATES.md](UPDATES.md) for versioned release publication and update compatibility.

## Troubleshooting without replacing the key

A valid Base64 string alone does not prove the file and passwords match. The validator now separates format, store-password/integrity, missing alias, private-key password, and JDK failures without exposing secret values. Check the original key in Codespaces:

```bash
python3 tools/prepare_release_signing.py --check-local ~/.sorae-signing/sorae-release.jks --alias sorae
```

Type the original store password and press Enter for the key password if it was set equal to the store password. This command never uploads the key or writes signing properties. If local validation succeeds, correct only the secret identified by CI in the repository's Actions secret settings. If the exact Base64 file or store password is uncertain, recopy the original file and check the password rather than generate a new key. Do not share the Base64 string or passwords in logs or chat.

APK staging uses Android SDK apksig verification directly rather than parsing human-readable command output. Every APK must verify with exactly one signer and match the SHA-256 fingerprint extracted from the validated keystore. Temporary signed and unsigned APK fixtures test the same SDK verifier before a production build. No signing checks are bypassed.
