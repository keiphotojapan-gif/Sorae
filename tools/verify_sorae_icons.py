#!/usr/bin/env python3
"""Verify the app has exactly two approved launcher choices."""
import hashlib
from pathlib import Path
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "app/src/main/res"
A = "{http://schemas.android.com/apk/res/android}"
LEGACY = re.compile(r"ic_(?:monochrome|liquid_glass|glass|samsung_glass|pixel_glass|(?:samsung_|pixel_)?neon)(?:[_.]|$)")

manifest = ET.parse(ROOT / "app/src/main/AndroidManifest.xml").getroot()
app = manifest.find("application")
launchers = {
    alias.get(A + "name"): (alias.get(A + "icon"), alias.get(A + "enabled"))
    for alias in app.findall("activity-alias")
    if any(c.get(A + "name") == "android.intent.category.LAUNCHER"
           for c in alias.findall("intent-filter/category"))
}
assert launchers == {
    ".LauncherDefault": ("@mipmap/ic_launcher", "true"),
    ".LauncherMonochrome": ("@mipmap/ic_mono", "false"),
}, launchers
assert not [p for p in RES.rglob("*") if p.is_file() and LEGACY.match(p.name)]
mono = ROOT / "branding/mono"
expected = dict(line.split()[::-1] for line in
                (mono / "APPROVED_SHA256SUMS").read_text().splitlines() if line.strip())
assert hashlib.sha256((mono / "logo.svg").read_bytes()).hexdigest() == expected["logo.svg"]
adaptive = ET.parse(RES / "mipmap-anydpi/ic_mono.xml").getroot()
assert adaptive.find("foreground").get(A + "drawable") == "@drawable/ic_mono_foreground"
assert adaptive.find("monochrome").get(A + "drawable") == "@drawable/ic_mono_mask"
if (RES / "drawable-nodpi/ic_mono_foreground.png").exists():
    for name, checksum in expected.items():
        assert hashlib.sha256((mono / name).read_bytes()).hexdigest() == checksum, name
    for resource, name in (("ic_mono_foreground", "icon_foreground.png"),
                           ("ic_mono_mask", "icon_monochrome.png"),
                           ("ic_mono_background", "icon_background.png")):
        assert (RES / "drawable-nodpi" / (resource + ".png")).read_bytes() == (mono / name).read_bytes()
        assert not (RES / "drawable" / (resource + ".xml")).exists()
    assert adaptive.find("background").get(A + "drawable") == "@drawable/ic_mono_background"
    print("Verified Default and Mono; all original Mono raster files match.")
else:
    assert adaptive.find("background").get(A + "drawable") == "@android:color/white"
    for name in ("ic_mono_foreground", "ic_mono_mask"):
        ET.parse(RES / "drawable" / (name + ".xml"))
    print("Verified Default and Mono; exact approved Mono SVG installed as native vector.")
