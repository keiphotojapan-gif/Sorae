# Sorae update releases

The next prepared version is 1.12.1 (versionCode 49). Phone, Wear OS and TV share the root version values. For subsequent updates, increase both `soraeVersionCode` and `soraeVersionName` in root `build.gradle.kts`; keep the beta suffix empty for a stable release.

## One-time signing setup

Use the existing intended Sorae release key. Configure the four encrypted Actions secrets listed in [RELEASE_SIGNING.md](RELEASE_SIGNING.md). Do not commit a keystore or a password. A new release key cannot update an installation signed by another key.

The current Dev package (`com.dev.sorae`) is separate from production (`com.music.sorae`). Old CI debug builds may have been signed with a temporary runner-generated key; the original matching key is necessary to update one in place. If it is unavailable, keep the installed Dev app and its data; a separate production installation can coexist with it. Dev builds are not offered production update APKs. Do not uninstall an existing app solely to switch channels.

## Publish a stable update

1. Commit the intended changes and bumped version on main.
2. Verify Actions Check and Android Release APK builds.
3. Open Actions > Android Release APK > Run workflow on main. Select publish only when the version should be distributed. Manual runs require valid signing secrets.
4. The workflow runs unit tests for publication, builds all three products, verifies every APK signature/package/version/ABI, stages immutable version-named files and a SHA-256 manifest, and checks that the certificate and both version numbers are compatible with all existing stable releases.
5. It creates a draft release first and verifies the uploaded assets' sizes and GitHub SHA-256 digests. Only then does it publish the stable release. Push builds never publish automatically. If an earlier upload failed, inspect the draft; do not replace a published tag.

The in-app production updater queries this repository's GitHub Releases, chooses the correct package/ABI for the tag, requires a GitHub asset digest and size, verifies the downloaded file, checks the installed signing certificate and version code, then opens Android's package installer. User confirmation is still required. Normal APK updates preserve the app's private data. They are full signed APK downloads, not binary delta patches.

## Assets

`Sorae-v<version>.apk`, `Sorae-v<version>_<abi>.apk`, `SoraeTV-v<version>.apk`, corresponding TV ABI builds, and `SoraeWear-v<version>.apk`, plus `release-manifest.json` and `SHA256SUMS`. The phone still carries the matching watch APK internally. No app ID is changed.

Actual production signing, the first release, and real-device in-place update verification require the maintainer's key and device. Compilation without signing credentials is not a signed release. Kotlin metadata/R8 warnings still need separate toolchain work; no compatibility or lint checks are suppressed here.
