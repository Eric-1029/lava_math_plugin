#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""
P8-2: writes app/src/main/assets/licenses/THIRD_PARTY_NOTICES.txt, the notices shipped in the plugin APK.

For every module on the release runtime classpath it records the version, the license its POM declares
(parent POMs followed; the license used for a dual-licensed module is elected in ELECTED below), the
project URL, and copies verbatim every license/notice file the module's own jar carries. The license
texts referenced by name and SOURCE.txt (where the corresponding source is) are written next to it; the
license texts are copied from LICENSES/.

    tools/third_party_notices.py            regenerate
    tools/third_party_notices.py --check    fail when the committed file is out of date
"""
import glob
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "app/src/main/assets/licenses/THIRD_PARTY_NOTICES.txt"
CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"
NOTICE_FILE = re.compile(r"(^|/)(licen[cs]e|notice|copying)[^/]*$", re.IGNORECASE)

# Modules offered under more than one license: the one this GPL-3.0 application uses.
ELECTED = {
    "org.jgrapht": "LGPL-2.1 (offered as LGPL-2.1 or EPL-2.0)",
    "org.organicdesign:Paguro": "Apache-2.0 (offered as EPL-1.0 or Apache-2.0)",
    "jakarta.annotation:jakarta.annotation-api": "GPL-2.0 with Classpath Exception (offered as EPL-2.0 or GPL-2.0 with Classpath Exception)",
}
# Modules whose jars carry no license file: the license as published upstream (LICENSES/third-party/, with
# its source URL), so MIT/BSD copyright notices are reproduced.
UPSTREAM = {
    "com.esotericsoftware:kryo": "kryo", "com.esotericsoftware:minlog": "minlog", "com.esotericsoftware:reflectasm": "reflectasm",
    "com.github.freva:ascii-table": "ascii-table", "io.pebbletemplates:pebble": "pebble", "org.antlr:antlr4-runtime": "antlr4-runtime",
    "org.apfloat:apfloat": "apfloat", "org.choco-solver:choco-solver": "choco-solver", "dk.brics.automaton:automaton": "automaton",
    "org.codehaus.janino:janino": "janino", "org.codehaus.janino:commons-compiler": "janino",
}
# License texts shipped in the APK next to the notices.
TEXTS = ["GPL-3.0-only.txt", "LGPL-3.0-only.txt", "LGPL-2.1-only.txt", "Apache-2.0.txt"]
SOURCE = """Lava Math plugin — corresponding source

This application is free software under the GNU General Public License version 3 only
(GPL-3.0-only.txt). It contains Symja (matheclipse-core, -parser, -external 3.2.0) under the GNU Lesser
General Public License version 3 (LGPL-3.0-only.txt) and other modules listed in THIRD_PARTY_NOTICES.txt.

The complete corresponding source of this build is:

- the plugin: https://github.com/Eric-1029/lava_math_plugin at the commit shown on the plugin's
  screen ("source") and in its version name;
- the protocol library it is built with: https://github.com/Eric-1029/lava_plugin_api at the commit
  recorded for that plugin commit (the two repositories are checked out side by side);
- every other module: the exact versions in THIRD_PARTY_NOTICES.txt, from Maven Central; Symja's own
  source is https://github.com/axkr/symja_android_library (tag v3.2.0).

To rebuild, including with a modified version of Symja or any other module: check out both
repositories side by side, change the dependency in app/build.gradle.kts if wanted, and run
./gradlew assembleRelease (JDK 17, Android SDK 37). A rebuilt plugin pairs with lava_note only when both
are signed with the same key.
"""
# Not from Maven: the sibling build of lava_plugin_api.
SIBLING = {"com.lavacrafter.plugins:math": ("Apache-2.0", "https://github.com/Eric-1029/lava_plugin_api")}


def runtime_modules():
    text = subprocess.run(["./gradlew", "-q", ":app:dependencies", "--configuration", "releaseRuntimeClasspath"],
                          cwd=ROOT, check=True, capture_output=True, text=True).stdout
    modules = set()
    for line in text.splitlines():
        m = re.search(r"--- ([\w.\-]+):([\w.\-]+)(?::([^ ]+))?(?: -> ([^ ]+))?", line)
        if not m:
            continue
        group, name, version, resolved = m.groups()
        if group == "project":
            continue
        version = resolved or version
        if version is None:
            continue
        modules.add((group, name, version))
    # The math artifact is substituted by the sibling build (shown as "project :math").
    return sorted(modules)


def strip(tag):
    return tag.split("}")[-1]


def child(element, name):
    for c in element:
        if strip(c.tag) == name:
            return c
    return None


def pom_path(group, name, version):
    hits = sorted(glob.glob(str(CACHE / group / name / version / "*" / f"{name}-{version}.pom")))
    return Path(hits[0]) if hits else None


def pom_info(group, name, version, depth=0):
    """(licenses as [(name, url)], project url, packaging) following parent POMs for missing fields."""
    path = pom_path(group, name, version)
    if path is None or depth > 6:
        return [], None, "jar"
    root = ET.parse(path).getroot()
    licenses = []
    found = child(root, "licenses")
    if found is not None:
        for lic in found:
            n, u = child(lic, "name"), child(lic, "url")
            licenses.append(((n.text or "").strip() if n is not None else "", (u.text or "").strip() if u is not None else ""))
    url = child(root, "url")
    url = url.text.strip() if url is not None and url.text else None
    packaging = child(root, "packaging")
    packaging = packaging.text.strip() if packaging is not None and packaging.text else "jar"
    if (not licenses or not url) and child(root, "parent") is not None:
        parent = child(root, "parent")
        pl, pu, _ = pom_info(*(child(parent, k).text.strip() for k in ("groupId", "artifactId", "version")), depth + 1)
        licenses = licenses or pl
        url = url or pu
    return licenses, url, packaging


def archive(group, name, version):
    for ext in ("jar", "aar"):
        hits = sorted(glob.glob(str(CACHE / group / name / version / "*" / f"{name}-{version}.{ext}")))
        if hits:
            return Path(hits[0])
    return None


def embedded_notices(path):
    out = []
    with zipfile.ZipFile(path) as z:
        for entry in sorted(z.namelist()):
            if entry.endswith("/") or not NOTICE_FILE.search(entry) or entry.endswith((".class", ".html")):
                continue
            data = z.read(entry)
            try:
                text = data.decode("utf-8")
            except UnicodeDecodeError:
                text = data.decode("latin-1")
            out.append((entry, text.replace("\r\n", "\n").replace("\r", "\n").strip()))
    return out


def render():
    lines = [
        "Lava Math plugin — third-party notices",
        "",
        "The plugin's own code is GPL-3.0-only (licenses/GPL-3.0-only.txt). It is distributed with the",
        "modules below. Symja (matheclipse-*) is LGPL-3.0 (licenses/LGPL-3.0-only.txt, which supplements",
        "the GPL-3.0); the complete corresponding source of this build, including how to rebuild it with",
        "modified modules, is described in licenses/SOURCE.txt. License texts named below are in licenses/.",
        "Generated by tools/third_party_notices.py from the release runtime classpath; do not edit by hand.",
        "",
    ]
    for group, name, version in runtime_modules():
        key = f"{group}:{name}"
        licenses, url, packaging = pom_info(group, name, version)
        if packaging == "pom":
            continue
        if key in SIBLING:
            declared, url = SIBLING[key]
            version = "built from source with this plugin"
        else:
            declared = " | ".join(n for n, _ in licenses) or "(no license in POM)"
        elected = ELECTED.get(key) or ELECTED.get(group)
        lines.append("=" * 78)
        lines.append(f"{key} {version}")
        lines.append(f"License: {declared}" + (f"\nUsed under: {elected}" if elected else ""))
        if url:
            lines.append(f"Project: {url}")
        path = archive(group, name, version)
        for entry, text in (embedded_notices(path) if path else []):
            lines.append("")
            lines.append(f"--- {entry} (from the module) ---")
            lines.append(text)
        if key in UPSTREAM:
            upstream = ROOT / "LICENSES/third-party" / f"{UPSTREAM[key]}.txt"
            lines.append("")
            lines.append(f"--- license as published by the project (LICENSES/third-party/{upstream.name}) ---")
            lines.append(upstream.read_text(encoding="utf-8").strip())
        lines.append("")
    return "\n".join(lines) + "\n"


def outputs():
    files = {OUT: render(), OUT.parent / "SOURCE.txt": SOURCE}
    for name in TEXTS:
        files[OUT.parent / name] = (ROOT / "LICENSES" / name).read_text(encoding="utf-8")
    return files


def main():
    files = outputs()
    if "--check" in sys.argv:
        stale = [str(p.relative_to(ROOT)) for p, text in files.items() if not p.exists() or p.read_bytes() != text.encode("utf-8")]
        if stale:
            sys.exit("out of date (run tools/third_party_notices.py): " + ", ".join(stale))
        print("third-party notices and license texts are up to date")
        return
    OUT.parent.mkdir(parents=True, exist_ok=True)
    for path, text in files.items():
        path.write_text(text, encoding="utf-8")
        print(f"wrote {path.relative_to(ROOT)} ({len(text)} chars)")


if __name__ == "__main__":
    main()
