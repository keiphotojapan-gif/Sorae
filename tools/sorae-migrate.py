#!/usr/bin/env python3
"""One-time Sorae namespace migration. Run from a clean checkout of main."""
import argparse
import re
import subprocess
import sys
from pathlib import Path
import zipfile
import io

ROOT = Path(__file__).resolve().parents[1]
OLD = "bit" + "chord"
BRAND = re.compile(OLD, re.IGNORECASE)
EXTENSIONS = {".kt", ".kts", ".java", ".xml", ".cpp", ".cc", ".c", ".h",
              ".map", ".pro", ".gradle", ".go", ".mod", ".sh", ".service",
              ".yaml", ".yml", ".json", ".properties", ".config", ".md", ".txt",
              ".py", ".svg", ".bat", ".example"}
OLD_MODULE = "github.com/KabirSinghBhatia/" + "Bit" + "Chord/backend"
NEW_MODULE = "github.com/keiphotojapan-gif/Sorae/backend"
OLD_RELEASE = "https://github.com/Team" + "Bit" + "Chord/" + "Bit" + "Chord"
OLD_DEFAULT = "https://" + OLD + "-listen-together.onrender.com"
NEW_DEFAULT = "https://sorae-unconfigured.invalid"
URL = re.compile(r"""https?://[^\s"'<>\\)]+""")
# Real third-party endpoints and externally defined addon protocol fields
# are not new Sorae services or credentials. Keep these spellings intact.
EXTERNAL_HOST = re.compile(
    r"(?:[a-z0-9-]+\.)*(?:jam\.|api\.)?" + OLD +
    r"(?:\.kushagrasingh\.in|-listen-together\.onrender\.com)", re.I)
WIRE = re.compile(
    r"X-Bit" + r"Chord-(?:Token|Proof)|" + OLD + 
    r"-addon-proof/v1|" + OLD + r"Auth", re.I)
ATTRIBUTION = re.compile(
    r"copyright|spdx-license|licen[cs]e|attribution|modified for|adapted from|"
    r"derived from|original author|upstream credit|all rights reserved", re.I)
COMMENT = re.compile(r"^\s*(?://|/\*|\*|#|<!--)")
PROTECTED_NAMES = {"LICENSE", "COPYING", "NOTICE", "COPYRIGHT", "AUTHORS"}

def git(*args):
    return subprocess.check_output(["git", "-C", str(ROOT), *args])

def replace_brand(match):
    word = match.group(0)
    if word.isupper():
        return "SORAE"
    if word.islower():
        return "sorae"
    return "Sorae"

def rename(text):
    return BRAND.sub(replace_brand, text)

def protected(path):
    upper = path.name.upper()
    return (path.parts[0] in {"licenses", ".github"}
            or upper.startswith(tuple(PROTECTED_NAMES))
            or path.as_posix() == "native/third_party/README.md"
            or path.as_posix() == "tools/sorae-migrate.py"
            or path.as_posix() == "docs/SORAE_MIGRATION.md")

def update_line(line, path):
    if COMMENT.match(line) and ATTRIBUTION.search(line):
        return line
    # Go module and deployment refer to this repository after migration.
    line = line.replace(OLD_MODULE, NEW_MODULE)
    if path.as_posix().startswith("backend/deploy/"):
        line = line.replace(OLD_RELEASE + ".git",
                            "https://github.com/keiphotojapan-gif/Sorae.git")
    if path.name == "build.gradle.kts":
        line = line.replace(OLD_DEFAULT, NEW_DEFAULT)
    # Keep URLs intact (dependencies, provider domains, original credits).
    # Protect bare external hostnames and the addon verification wire format.
    spans = [(m.start(), m.end()) for pattern in (URL, EXTERNAL_HOST, WIRE)
             for m in pattern.finditer(line)]
    if "WWW-Authenticate" in line or (
        path.name in {"AddonAuth.kt", "AddonClient.kt", "AddonModels.kt"}
        and re.search(r'["\x27]Bit' + r'Chord["\x27]', line)
    ):
        spans += [(m.start(), m.end()) for m in BRAND.finditer(line)
                  if not line[max(0, m.start()-10):m.start()].endswith("com.music.")]
    merged = []
    for start, end in sorted(spans):
        if merged and start <= merged[-1][1]:
            merged[-1] = (merged[-1][0], max(end, merged[-1][1]))
        else:
            merged.append((start, end))
    result, pos = [], 0
    for start, end in merged:
        result.extend((rename(line[pos:start]), line[start:end]))
        pos = end
    result.append(rename(line[pos:]))
    return "".join(result)

def update_text(text, path):
    result = "".join(update_line(line, path)
                     for line in text.splitlines(keepends=True))
    # A blank CI property must not crash URL validation or select an
    # upstream server. Keep a deliberately non-resolving default instead.
    if path.as_posix() in {"app/build.gradle.kts", "tv/build.gradle.kts"}:
        result = result.replace(
            ').trim().trimEnd(\'/\')', ').trim().trimEnd(\'/\')',
        )
        # Only attach the fallback to the expression containing our placeholder.
        marker = '?: "' + NEW_DEFAULT + '"'
        if marker in result:
            start = result.index(marker)
            tail = result[start:]
            tail = re.sub(r"(\)\.trim\(\)\.trimEnd\('/'\))(?!\.ifBlank)",
                          r'\1.ifBlank { "' + NEW_DEFAULT + '" }',
                          tail, count=1)
            result = result[:start] + tail
    return result

def tracked():
    return [Path(p.decode("utf-8")) for p in
            git("ls-files", "-z").split(b"\x00") if p]

def candidate(path):
    return not protected(path) and (
        path.suffix.lower() in EXTENSIONS
        or path.name in {"CMakeLists.txt", "Caddyfile", "gradlew"}
        or BRAND.search(path.as_posix()) is not None)

def check_prebuilt(paths):
    # A compiled bridge cannot be renamed by editing source text alone.
    # Block rather than silently shipping an incompatible JNI library.
    for path in paths:
        if path.suffix in {".so", ".aar", ".jar"}:
            data = (ROOT / path).read_bytes()
            if path.suffix == ".so":
                if ("Java_com_music_" + OLD).encode() in data:
                    raise RuntimeError(f"Prebuilt JNI binding requires rebuild: {path}")
            else:
                with zipfile.ZipFile(io.BytesIO(data)) as archive:
                    names = archive.namelist()
                    if any("com/music/" + OLD + "/" in x for x in names):
                        raise RuntimeError(f"Prebuilt package requires rebuild: {path}")
                    for member in (x for x in names if x.endswith(".jar")):
                        with zipfile.ZipFile(io.BytesIO(archive.read(member))) as jar:
                            if any("com/music/" + OLD + "/" in x for x in jar.namelist()):
                                raise RuntimeError(f"Prebuilt package requires rebuild: {path}:{member}")

def self_test():
    p = Path("app/src/main/java/example.kt")
    assert update_line("package com.music." + OLD + "\n", p) == "package com.music.sorae\n"
    assert update_line("Java_com_music_" + OLD + "_Native", p) == "Java_com_music_sorae_Native"
    assert update_line("class Bit" + "ChordApplication", p) == "class SoraeApplication"
    assert update_line("const val k = \"BIT" + "CHORD_NATIVE_DIR\"", p) == 'const val k = "SORAE_NATIVE_DIR"'
    assert update_line("// Copyright Bit" + "Chord", p) == "// Copyright Bit" + "Chord"
    assert update_line('val url = "' + OLD_RELEASE + '"', p) == 'val url = "' + OLD_RELEASE + '"'
    assert update_line('val key = "X-Bit' + 'Chord-Token"', p) == 'val key = "X-Bit' + 'Chord-Token"'
    assert update_line(OLD_MODULE, Path("backend/go.mod")) == NEW_MODULE
    print("Migration transform self-tests passed.")

def main():
    parser = argparse.ArgumentParser()
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--plan", action="store_true")
    mode.add_argument("--apply", action="store_true")
    mode.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    self_test()
    if args.self_test:
        return
    if git("status", "--porcelain").strip():
        raise RuntimeError("Refusing to migrate a dirty checkout.")
    paths = tracked()
    check_prebuilt(paths)
    operations = []
    targets = set()
    for path in paths:
        target = Path(rename(path.as_posix())) if not protected(path) else path
        if target in targets:
            raise RuntimeError(f"Destination collision: {target}")
        targets.add(target)
        data = (ROOT / path).read_bytes()
        updated = data
        if candidate(path):
            try:
                text = data.decode("utf-8")
            except UnicodeDecodeError:
                if target != path:
                    raise RuntimeError(f"Non-text renamed file requires review: {path}")
            else:
                updated = update_text(text, path).encode("utf-8")
        if updated != data or target != path:
            operations.append((path, target, updated))
    print(f"Plan: {len(operations)} modified/moved files; "
          f"{sum(a != b for a,b,_ in operations)} renamed files.")
    for path, target, _ in operations:
        if path != target:
            print(f"{path} -> {target}")
    if not args.apply:
        return
    for path, target, data in operations:
        src, dst = ROOT / path, ROOT / target
        if path != target:
            dst.parent.mkdir(parents=True, exist_ok=True)
            src.rename(dst)
        dst.write_bytes(data)
    # Empty directories are not tracked by Git. Stage all moves and contents.
    subprocess.run(["git", "-C", str(ROOT), "add", "-A"], check=True)
    subprocess.run(["git", "-C", str(ROOT), "diff", "--cached", "--check"], check=True)
    # All protected legal files must be byte-for-byte unchanged.
    changed = [Path(p.decode("utf-8")) for p in
               git("diff", "--cached", "--name-only", "-z").split(b"\x00") if p]
    if any(protected(p) for p in changed):
        raise RuntimeError("A protected file changed.")
    for path in tracked():
        if not protected(path) and BRAND.search(path.as_posix()):
            raise RuntimeError(f"Unmigrated tracked path: {path}")
    print("Static rename and protected-file checks passed.")

if __name__ == "__main__":
    main()
