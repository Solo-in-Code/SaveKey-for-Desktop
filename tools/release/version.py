#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
"""SaveKey for Desktop's version, kept the same everywhere (see RELEASING.md).

    python3 tools/release/version.py               show the version of every part
    python3 tools/release/version.py set 1.0.1     set it everywhere, with today's date
    python3 tools/release/version.py check 1.0.1  fail unless every part and CHANGELOG.md have it
    python3 tools/release/version.py notes 1.0.1   print CHANGELOG.md's section (the release notes)

The parts: gradle.properties (savekey.version: the app, its packages and `SaveKey --version`) and
the Linux metainfo (the release list software centres show, also inside the Flatpak).
"""
import datetime
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent.parent
SEMVER = re.compile(r"^\d+\.\d+\.\d+(-[0-9A-Za-z.]+)?$")
GRADLE = "gradle.properties"
METAINFO = "packaging/linux/io.github.soloincode.SaveKey.metainfo.xml"
CHANGELOG = "CHANGELOG.md"

GRADLE_VERSION = re.compile(r"^savekey\.version=(\S+)$", re.M)
# The newest release in the metainfo: the first <release> after <releases>.
FIRST_RELEASE = re.compile(r"<releases>\s*(<release\b[^>]*?(/?)>)")


def read(path):
    return (ROOT / path).read_text(encoding="utf-8")


def write(path, text):
    (ROOT / path).write_text(text, encoding="utf-8")


def attribute(tag, name):
    m = re.search(rf'\b{name}="([^"]*)"', tag)
    return m.group(1) if m else None


def current():
    gradle = GRADLE_VERSION.search(read(GRADLE))
    release = FIRST_RELEASE.search(read(METAINFO))
    return {
        GRADLE: gradle.group(1) if gradle else None,
        METAINFO: attribute(release.group(1), "version") if release else None,
    }


def section(v):
    """CHANGELOG.md's section for version v, without its heading ("" if there is none)."""
    m = re.search(rf"^## {re.escape(v)}[ \t]*\n(.*?)(?=^## |\Z)", read(CHANGELOG), re.M | re.S)
    return m.group(1).strip() if m else ""


def set_version(v, date=None):
    if not SEMVER.match(v):
        raise SystemExit(f"Not a version (like 1.2.3, or 1.2.3-beta.1): {v}")
    date = date or datetime.date.today().isoformat()
    text = read(GRADLE)
    if not GRADLE_VERSION.search(text):
        raise SystemExit(f"{GRADLE} has no savekey.version line.")
    write(GRADLE, GRADLE_VERSION.sub(f"savekey.version={v}", text, count=1))

    text = read(METAINFO)
    m = FIRST_RELEASE.search(text)
    tag = f'<release version="{v}" date="{date}"'
    if m and attribute(m.group(1), "version") == v:
        # The same version (the one in development): it becomes the release, dated today.
        text = text[: m.start(1)] + tag + ("/>" if m.group(2) else ">") + text[m.end(1):]
    else:
        text = text.replace("<releases>", f"<releases>\n    {tag}/>", 1)
    write(METAINFO, text)
    print(f"Version {v} set ({GRADLE} and the metainfo, dated {date}).")
    if not section(v):
        print(f"Now write its notes in {CHANGELOG}, under “## {v}”.")


def check(v):
    problems = {path: f"has {got}" for path, got in current().items() if got != v}
    release = FIRST_RELEASE.search(read(METAINFO))
    if release and attribute(release.group(1), "version") == v:
        tag = release.group(1)
        if attribute(tag, "type") == "development":
            problems[METAINFO] = f'still marks {v} type="development" (run: python3 tools/release/version.py set {v})'
        elif not re.fullmatch(r"\d{4}-\d{2}-\d{2}", attribute(tag, "date") or ""):
            problems[METAINFO] = f"has no date for {v} (run: python3 tools/release/version.py set {v})"
    if not section(v):
        problems[CHANGELOG] = f"has no notes under “## {v}”"
    if problems:
        for path, what in problems.items():
            print(f"::error file={path}::{path} {what}, the tag says {v}")
        raise SystemExit(1)
    print(f"Every part is at {v}, and {CHANGELOG} has its notes.")


if __name__ == "__main__":
    args = sys.argv[1:]
    if not args:
        for path, got in current().items():
            print(f"{got or '?':12} {path}")
    elif args[0] == "set" and len(args) in (2, 3):
        set_version(args[1], args[2] if len(args) == 3 else None)
    elif args[0] == "check" and len(args) == 2:
        check(args[1])
    elif args[0] == "notes" and len(args) == 2:
        print(section(args[1]))
    else:
        raise SystemExit(__doc__)
