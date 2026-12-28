# Sorae icon import

Upload exactly one original AppIcon_AssetPack ZIP (including a name such as AppIcon_AssetPack(1).zip) to this directory on main. The dedicated GitHub Actions job validates the PNGs/SVG, installs native resource files, builds/tests the phone app, uploads a debug APK, then commits the validated resources. It removes the temporary incoming archive after success; application builds never depend on an archive or the importer.

Keep the provided artwork unchanged. Original files and SHA256 checksums live in branding/assets after import. The dark adaptive background is derived only from the provided dark and standard background tones; the ribbon itself is the supplied foreground. A launcher may or may not use the Android night-qualified background. Android's monochrome themed icon uses the supplied monochrome layer, and the notification/in-app symbol uses the supplied SVG silhouette. The full normal/dark icons remain as originals. No brand accent, wordmark, TV banner, iOS target or other UI is changed in this step.

Manual local validation (Pillow installed):
`python tools/import_sorae_icons.py /path/to/AppIcon_AssetPack.zip --check`

Original legal notices remain untouched.

## Mono variant

The approved Mono SVG is already installed. To replace its native vector rendering with the exact raster layers, upload the original `AppIcon_Monochrome_AssetPack(1).zip` to this directory. The separate Mono workflow checks every source file against the approved SHA-256 manifest, validates/builds, and commits the original PNG resources. Default is not modified. No archive is required at runtime.
