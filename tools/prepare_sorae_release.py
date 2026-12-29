#!/usr/bin/env python3
"""Prepare and verify immutable, signed Sorae release files.

Run after a production build. A release manifest binds every APK to the app
version, application ID, ABI, byte digest and signing certificate. Publication
refuses changing the certificate or reusing a version/tag.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
VERSION = re.compile(r"[0-9]{1,8}(?:\.[0-9]{1,8}){1,3}")
GENERATION_VERSION = re.compile(r"([0-9])([A-Z])-([0-9])([0-9])([0-9])")
HEX = re.compile(r"[0-9a-f]{64}")
TARGETS = {
    "app": ("Sorae", "com.music.sorae"),
    "tv": ("SoraeTV", "com.music.sorae.tv"),
    "wearos": ("SoraeWear", "com.music.sorae"),
}
ABIS = {"arm64-v8a", "armeabi-v7a", "x86_64"}

def require(condition, message):
    if not condition:
        raise ValueError(message)

def run(*args):
    return subprocess.check_output(args, text=True, stderr=subprocess.STDOUT).strip()

def sha256(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()

def version_tuple(value):
    match = GENERATION_VERSION.fullmatch(value)
    if match:
        generation, letter, major, minor, patch = match.groups()
        return (1, ord(letter) - ord("A"), int(generation), int(major), int(minor), int(patch))
    require(VERSION.fullmatch(value), "Invalid release version")
    parts = tuple(int(x) for x in value.split("."))
    return (0,) + parts + (0,) * (4 - len(parts))

def next_generation_version(value, level):
    """Return a new stable name. Any component overflow promotes a generation."""
    match = GENERATION_VERSION.fullmatch(value)
    require(match is not None and level in ("generation", "major", "minor", "patch"),
            "Invalid generation version or update level")
    generation, letter, major, minor, patch = match.groups()
    generation = int(generation)
    parts = [int(major), int(minor), int(patch)]
    if level != "generation":
        index = ("major", "minor", "patch").index(level)
        if parts[index] < 9:
            parts[index] += 1
            parts[index + 1:] = [0] * (2 - index)
            return f"{generation}{letter}-" + "".join(map(str, parts))
    if generation < 9:
        return f"{generation + 1}{letter}-000"
    require(letter != "Z", "Version space exhausted; define a new scheme")
    return f"1{chr(ord(letter) + 1)}-000"

def source_version(*, allow_beta=False):
    text = (ROOT / "build.gradle.kts").read_text()
    name = re.search(r'extra\["soraeVersionName"\]\s*=\s*"([^"]+)"', text).group(1)
    code = int(re.search(r'extra\["soraeVersionCode"\]\s*=\s*(\d+)', text).group(1))
    suffix = re.search(r'extra\["soraeBetaSuffix"\]\s*=\s*"([^"]*)"', text).group(1)
    version_tuple(name)
    require(0 < code <= 2100000000, "Invalid version code")
    if suffix:
        require(allow_beta and re.fullmatch(r"beta[1-9][0-9]{0,5}", suffix),
                "Stable version name/code and empty beta suffix required")
        name += "-" + suffix
    return name, code

def verify_progress(previous, current):
    require(version_tuple(current["version"]) > version_tuple(previous["version"]),
            "Release version must increase")
    require(current["versionCode"] > previous["versionCode"], "Release versionCode must increase")
    require(current["certificateSha256"] == previous["certificateSha256"],
            "Release certificate changed: existing installations could not update")

def build_tools():
    sdk = Path(os.environ.get("ANDROID_HOME") or os.environ["ANDROID_SDK_ROOT"])
    candidates = [p for p in (sdk / "build-tools").iterdir()
                  if (p / "apksigner").is_file() and (p / "aapt").is_file()
                  and (p / "lib/apksigner.jar").is_file()]
    require(candidates, "Android build-tools not found")
    def order(p):
        return tuple(int(x) for x in re.findall(r"\d+", p.name))
    return max(candidates, key=order)

def verify_apk_signer(tools, apk):
    jar = tools / "lib/apksigner.jar"
    helper = ROOT / "tools/VerifyApkSigner.java"
    result = subprocess.run(["java", "-cp", str(jar), str(helper), str(apk)],
                            stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                            text=True, timeout=180)
    if result.returncode:
        reasons = {10: "invalid APK signature", 11: "not exactly one verified signer",
                   12: "unsupported certificate rotation"}
        raise ValueError(f"{apk.name}: {reasons.get(result.returncode, 'SDK signature verifier failed')} (exit {result.returncode})")
    matches = re.findall(r"^SoraeSignerSHA256=([0-9a-f]{64})$", result.stdout, re.MULTILINE)
    require(len(matches) == 1, f"{apk.name}: no unique certificate fingerprint from SDK verifier")
    return matches[0]

def require_signer(actual, expected, filename):
    require(HEX.fullmatch(expected), "Missing or invalid validated keystore certificate fingerprint")
    require(actual == expected, f"{filename}: APK certificate does not match the validated signing key")

def stage(dest):
    version, code = source_version()
    cert = os.environ.get("EXPECTED_SIGNER_SHA256", "")
    require(HEX.fullmatch(cert), "Missing validated keystore certificate fingerprint")
    require(not dest.exists(), "Release staging directory must be new")
    dest.mkdir(parents=True)
    tools = build_tools()
    files = []
    for module, (prefix, package) in TARGETS.items():
        folder = ROOT / module / "build/outputs/apk/prod/release"
        metadata = json.loads((folder / "output-metadata.json").read_text())
        require(metadata.get("applicationId") == package, f"Incorrect package metadata: {module}")
        seen = set()
        for item in metadata["elements"]:
            filters = item.get("filters", [])
            require(not filters or (len(filters) == 1 and filters[0]["filterType"] == "ABI"),
                    "Unexpected output filters")
            abi = filters[0]["value"] if filters else None
            require(abi is None or abi in ABIS, "Unexpected ABI")
            require(abi not in seen, f"Duplicate output for {module}/{abi}")
            seen.add(abi)
            filename = item["outputFile"]
            require(Path(filename).name == filename and filename.endswith(".apk"), "Invalid APK output name")
            require(item["versionCode"] == code and item["versionName"] == version, "APK metadata version mismatch")
            source = folder / filename
            badging = run(str(tools / "aapt"), "dump", "badging", str(source))
            expected = f"package: name='{package}' versionCode='{code}' versionName='{version}'"
            require(expected in badging, f"APK package/version mismatch: {module}")
            fingerprint = verify_apk_signer(tools, source)
            require_signer(fingerprint, cert, f"{module}/{filename}")
            print(f"Verified APK: {module}/{filename} (package, version, signing certificate)", flush=True)
            name = f"{prefix}-v{version}" + (f"_{abi}" if abi else "") + ".apk"
            target = dest / name
            shutil.copyfile(source, target)
            files.append({"name": name, "package": package, "abi": abi, "size": target.stat().st_size,
                          "sha256": sha256(target)})
        require(None in seen, f"Missing universal APK: {module}")
    manifest = {"schema": 1, "version": version, "versionCode": code, "certificateSha256": cert,
                "commit": os.environ.get("GITHUB_SHA", run("git", "rev-parse", "HEAD")),
                "assets": sorted(files, key=lambda x: x["name"])}
    (dest / "release-manifest.json").write_text(json.dumps(manifest, indent=2) + "\n")
    (dest / "SHA256SUMS").write_text("".join(x["sha256"] + "  " + x["name"] + "\n"
                                           for x in manifest["assets"]))
    print(f"Staged {len(files)} verified signed APKs for v{version} ({code}).")

def publish(dest):
    repo = os.environ["GITHUB_REPOSITORY"]
    require(repo == "keiphotojapan-gif/Sorae" and os.environ.get("GITHUB_REF") == "refs/heads/main",
            "Only Sorae main may publish a release")
    manifest = json.loads((dest / "release-manifest.json").read_text())
    version, code = source_version()
    require(manifest["version"] == version and manifest["versionCode"] == code and
            manifest["commit"] == os.environ["GITHUB_SHA"], "Release manifest does not match checked out commit")
    require(HEX.fullmatch(manifest["certificateSha256"]), "Invalid certificate fingerprint")
    names = set()
    for asset in manifest["assets"]:
        name = asset["name"]
        require(Path(name).name == name and name.endswith(".apk") and name not in names, "Invalid asset name")
        names.add(name)
        p = dest / name
        require(p.stat().st_size == asset["size"] and sha256(p) == asset["sha256"], "Staged APK differs from manifest")
    require(all(f"{p}-v{version}.apk" in names for p, _ in TARGETS.values()), "Missing universal APK")
    tag = "v" + version
    # Inspect existing releases before mutating the repository. A failed query
    # is fatal, not an excuse to act as if this were the first release.
    releases = run("gh", "api", "--paginate", f"repos/{repo}/releases",
                   "--jq", ".[] | [.tag_name, .draft, .prerelease] | @tsv")
    for line in releases.splitlines():
        old_tag, draft, pre = line.split("\t")
        require(old_tag != tag, "Release already exists; never overwrite a published version")
        if draft == "false" and pre == "false":
            with tempfile.TemporaryDirectory() as work:
                run("gh", "release", "download", old_tag, "--repo", repo,
                    "--pattern", "release-manifest.json", "--dir", work)
                previous = json.loads((Path(work) / "release-manifest.json").read_text())
                verify_progress(previous, manifest)
    require(not run("git", "ls-remote", "--tags", "origin", "refs/tags/" + tag),
            "Tag already exists; do not reuse a version")
    paths = [str(dest / name) for name in sorted(names)] + [
        str(dest / "release-manifest.json"), str(dest / "SHA256SUMS")]
    # Draft first; a failed or incomplete upload must never notify installations.
    run("gh", "release", "create", tag, *paths, "--repo", repo, "--draft",
        "--target", manifest["commit"], "--title", "Sorae " + version, "--generate-notes")
    # The by-tag API is for published releases; drafts must be found by ID.
    release_ids = run("gh", "api", "--paginate", f"repos/{repo}/releases",
                      "--jq", '.[] | select(.draft and .tag_name == "' + tag + '") | .id')
    require(release_ids.isdigit(), "Could not identify exactly one draft")
    endpoint = f"repos/{repo}/releases/{release_ids}"
    remote = json.loads(run("gh", "api", endpoint))
    require(remote["draft"], "Expected unpublished draft")
    expected = {Path(p).name: Path(p) for p in paths}
    require(set(a["name"] for a in remote["assets"]) == set(expected), "Draft assets incomplete")
    for asset in remote["assets"]:
        p = expected[asset["name"]]
        require(asset["state"] == "uploaded" and asset["size"] == p.stat().st_size, "Upload incomplete")
        require(asset.get("digest") == "sha256:" + sha256(p), "GitHub asset SHA-256 differs or is missing")
    published = json.loads(run("gh", "api", "--method", "PATCH", endpoint,
                               "-F", "draft=false", "-f", "make_latest=true"))
    require(not published["draft"] and published["tag_name"] == tag, "Release not published")
    print(f"Published verified Sorae {tag}.")

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("action", choices=("stage", "publish"))
    parser.add_argument("directory", type=Path)
    args = parser.parse_args()
    try:
        (stage if args.action == "stage" else publish)(args.directory)
    except (ValueError, OSError, subprocess.CalledProcessError, KeyError) as exc:
        raise SystemExit(f"Release validation failed: {exc}")
