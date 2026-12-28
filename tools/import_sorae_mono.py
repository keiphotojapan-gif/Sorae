#!/usr/bin/env python3
"""Optional byte-for-byte raster import of the approved Mono pack.

The supplied SVG already works as the native Mono launcher icon. This one-time
import installs the original PNG layers instead, without changing Default.
"""
import hashlib
from pathlib import Path
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
MONO = ROOT / "branding/mono"

def main():
    if len(sys.argv) != 2:
        raise SystemExit("Usage: import_sorae_mono.py <approved ZIP>")
    expected = dict(line.split()[::-1] for line in
                    (MONO / "APPROVED_SHA256SUMS").read_text().splitlines() if line.strip())
    raw = {}
    with zipfile.ZipFile(sys.argv[1]) as archive:
        names = archive.namelist()
        if len(names) != len(expected) or set(names) != set(expected):
            raise SystemExit("Unexpected entries in the Mono archive")
        for name, checksum in expected.items():
            if archive.getinfo(name).file_size > 8 * 1024 * 1024:
                raise SystemExit("Unexpected asset size")
            data = archive.read(name)
            if hashlib.sha256(data).hexdigest() != checksum:
                raise SystemExit("Asset differs from approved artwork: " + name)
            raw[name] = data
    for name, data in raw.items():
        (MONO / name).write_bytes(data)
    res = ROOT / "app/src/main/res"
    for resource, name in (("ic_mono_foreground", "icon_foreground.png"),
                           ("ic_mono_mask", "icon_monochrome.png"),
                           ("ic_mono_background", "icon_background.png")):
        dest = res / "drawable-nodpi" / (resource + ".png")
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(raw[name])
        (res / "drawable" / (resource + ".xml")).unlink(missing_ok=True)
    icon = res / "mipmap-anydpi/ic_mono.xml"
    icon.write_text(icon.read_text().replace("@android:color/white", "@drawable/ic_mono_background"))
    print("Verified and installed the exact approved Mono PNG and SVG files.")

if __name__ == "__main__":
    main()
