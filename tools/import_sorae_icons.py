#!/usr/bin/env python3
"""One-time import of the maintainer's Sorae icon pack. Never extracts arbitrary paths."""
import argparse
import hashlib
import io
import math
from pathlib import Path
from statistics import median
import xml.etree.ElementTree as ET
import zipfile
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
SIZES = {
    "icon_master.png": 2048, "icon.png": 1024, "icon_dark.png": 1024,
    "icon_foreground.png": 1024, "icon_background.png": 1024,
    "icon_monochrome.png": 1024, "logo_transparent.png": 2048,
    "icon_google_play.png": 512,
}
NAMES = tuple(SIZES) + ("logo.svg",)
ADAPTIVE = """<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
"""

def load(archive):
    with zipfile.ZipFile(archive) as z:
        if len(z.infolist()) > 30 or len(set(z.namelist())) != len(z.namelist()):
            raise ValueError("Unexpected or duplicate ZIP entries")
        raw = {}
        for n in NAMES:
            entry = z.getinfo(n)
            if not 0 < entry.file_size <= 8 * 1024 * 1024:
                raise ValueError("Invalid asset size: " + n)
            raw[n] = z.read(n)
    images = {}
    for n, size in SIZES.items():
        with Image.open(io.BytesIO(raw[n])) as image:
            if image.format != "PNG" or image.size != (size, size):
                raise ValueError("Invalid PNG or dimensions: " + n)
            images[n] = image.convert("RGBA")
    for n in ("icon.png", "icon_dark.png", "icon_background.png", "icon_google_play.png"):
        if images[n].getchannel("A").getextrema() != (255, 255):
            raise ValueError("Expected opaque artwork: " + n)
    # Android's central safe circle has diameter 66 of 108 dp.
    for n in ("icon_foreground.png", "icon_monochrome.png"):
        alpha = images[n].getchannel("A")
        if alpha.getextrema() != (0, 255) or not alpha.getbbox():
            raise ValueError("Expected transparent foreground: " + n)
        # 1024px * 33/108 = 312.89px radius, with a small antialias tolerance.
        for i, v in enumerate(alpha.getdata()):
            if v >= 128:
                x, y = i % 1024, i // 1024
                if math.hypot(x - 511.5, y - 511.5) > 315:
                    raise ValueError("Foreground exceeds adaptive safe circle: " + n)
    silhouette = ET.fromstring(raw["logo.svg"])
    if not silhouette.tag.endswith("svg"):
        raise ValueError("Invalid SVG root")
    view = [float(x) for x in silhouette.attrib["viewBox"].split()]
    if len(view) != 4 or any(not math.isfinite(v) for v in view) or min(view[2:]) <= 0:
        raise ValueError("Invalid SVG viewBox")
    path = next(x.attrib["d"] for x in silhouette.iter()
                if x.attrib.get("id") == "silhouette" and x.tag.endswith("path"))
    if any(c not in "0123456789., +-eEMCZ\n\t\r" for c in path) or len(path) > 30000:
        raise ValueError("Unsupported SVG path")
    return raw, images, view, path

def dark_background(normal, dark):
    """Recover the dark background's per-channel tone mapping from the supplied
    flattened dark image's outer 100px, away from the ribbon. Keep the original
    dark image unchanged in branding/assets; reuse the approved adaptive foreground.
    """
    normal, dark = normal.convert("RGB"), dark.convert("RGB")
    a, b = normal.load(), dark.load()
    buckets = [{}, {}, {}]
    for y in range(1024):
        for x in range(1024):
            if 100 <= x < 924 and 100 <= y < 924:
                continue
            for channel in range(3):
                buckets[channel].setdefault(a[x, y][channel], []).append(b[x, y][channel])
    lut = []
    for bucket in buckets:
        values = {k: round(median(v)) for k, v in bucket.items()}
        lut.extend(values[min(values, key=lambda k: abs(k-v))] for v in range(256))
    output = normal.point(lut)
    result = io.BytesIO()
    output.save(result, format="PNG", optimize=True)
    return result.getvalue()

def vector(view, path, w, h, vw, vh):
    scale = min(vw / view[2], vh / view[3])
    tx = (vw - view[2] * scale) / 2 - view[0] * scale
    ty = (vh - view[3] * scale) / 2 - view[1] * scale
    return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Monochrome silhouette from the maintainer's supplied Sorae logo.svg. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="{w}dp" android:height="{h}dp"
    android:viewportWidth="{vw}" android:viewportHeight="{vh}">
    <group android:scaleX="{scale:.8f}" android:scaleY="{scale:.8f}"
        android:translateX="{tx:.8f}" android:translateY="{ty:.8f}">
        <path android:fillColor="#FFFFFFFF" android:pathData="{path}" />
    </group>
</vector>
'''.encode()

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("archive", type=Path)
    parser.add_argument("--check", action="store_true", help="Validate and calculate output without writing")
    args = parser.parse_args()
    raw, images, view, path = load(args.archive)
    dark = dark_background(images["icon_background.png"], images["icon_dark.png"])
    outputs = {"branding/assets/" + name: data for name, data in raw.items()}
    outputs["branding/assets/SHA256SUMS"] = "".join(
        hashlib.sha256(raw[n]).hexdigest() + "  " + n + "\n" for n in sorted(raw)).encode()
    remove = []
    for module, icon_dir, notice in [
        ("app", "mipmap-anydpi", "ic_notification_logo.xml"),
        ("wearos", "mipmap-anydpi-v26", "ic_notification.xml"),
    ]:
        res = module + "/src/main/res/"
        for dst, src in [
            ("ic_launcher_foreground", "icon_foreground.png"),
            ("ic_launcher_background", "icon_background.png"),
            ("ic_launcher_monochrome", "icon_monochrome.png"),
        ]:
            outputs[res + "drawable-nodpi/" + dst + ".png"] = raw[src]
            remove.append(res + "drawable/" + dst + ".xml")
        outputs[res + "drawable-night-nodpi/ic_launcher_background.png"] = dark
        outputs[res + icon_dir + "/ic_launcher.xml"] = ADAPTIVE.encode()
        if module == "app":
            outputs[res + icon_dir + "/ic_launcher_round.xml"] = ADAPTIVE.encode()
        outputs[res + "drawable/ic_logo.xml"] = vector(view, path, 28, 18, 36, 24)
        outputs[res + "drawable/" + notice] = vector(view, path, 24, 24, 24, 24)
    outputs["sharedUi/src/commonMain/composeResources/drawable/ic_logo.xml"] = vector(view, path, 28, 18, 36, 24)
    outputs["app/src/main/assets/Logo.svg"] = raw["logo.svg"]
    outputs["app/src/main/assets/LogoTransparent.svg"] = raw["logo.svg"]
    outputs["app/src/main/ic_launcher-playstore.png"] = raw["icon_google_play.png"]
    for name, data in outputs.items():
        if name.endswith(".xml"):
            ET.fromstring(data)
    print(f"Validated {len(raw)} source assets; {len(outputs)} output files; safe-zone and XML checks passed.")
    if args.check:
        return
    for name in remove:
        (ROOT / name).unlink(missing_ok=True)
    for name, data in outputs.items():
        dest = ROOT / name
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(data)
    print("Imported Sorae icons. Source PNG/SVG bytes are preserved in branding/assets.")

if __name__ == "__main__":
    main()
