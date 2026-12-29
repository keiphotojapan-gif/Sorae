# Sorae versioning

The stable display version begins at **0A-000**. Its five positions are generation number, generation letter, major, minor and patch. The hyphen is part of the stable name.

- Patch: 0A-000 -> 0A-001.
- Minor: 0A-019 -> 0A-020 (reset patch).
- Major: 0A-199 -> 0A-200 (reset minor and patch).
- Large generation: 0A-999 -> 1A-000; also promote directly when the requested digit would exceed 9, e.g. 0A-009 -> 1A-000.
- After 9A the next generation is 1B-000, through 9Z. Never silently wrap Z to A. Revisit the scheme once that range is exhausted.
- Android versionCode remains an independently increasing integer for phone, TV and Wear. Do not reset it to zero or derive it from the display version. Increment it for each distributed build.
- Release tags and APKs retain the v prefix (v0A-000, Sorae-v0A-000.apk). Optional beta suffix follows the complete name (0A-000-beta2).
- Version sorting accepts legacy dotted versions and sorts all generation-era versions after them. Existing pre-migration APKs do not understand the new tag; install the first new-format APK manually as an in-place update using the same signing key.
- `tools/prepare_sorae_release.py` provides `next_generation_version(value, level)` and validation. Release signing, hash, app ID, monotonic versionCode and publication verification remain mandatory.
