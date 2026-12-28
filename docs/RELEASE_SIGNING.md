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
