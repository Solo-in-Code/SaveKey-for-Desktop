#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Makes a Flatpak bundle reproducible: `flatpak build-bundle` stamps the time it ran into the bundle
(the static delta's 64-bit big-endian timestamp, just before the commit's checksum). This sets it
to the commit's own time, so the same commit always gives the same bundle. Nothing in the bundle
covers that field: Flatpak checks the commit itself, by its checksum.

    fix-bundle-time.py BUNDLE COMMIT-CHECKSUM UNIX-TIME
"""
import sys

path, commit, when = sys.argv[1], bytes.fromhex(sys.argv[2]), int(sys.argv[3])
data = bytearray(open(path, "rb").read())
at = data.find(commit)
if len(commit) != 32 or at < 8 or data.find(commit, at + 1) != -1:
    sys.exit(f"{path}: the commit {sys.argv[2]} is not in it exactly once")
old = int.from_bytes(data[at - 8:at], "big")
# A plausible creation time (2020 to 2100), or this isn't the field.
if not 1577836800 <= old <= 4102444800:
    sys.exit(f"{path}: no timestamp before the commit (found {old})")
data[at - 8:at] = when.to_bytes(8, "big")
open(path, "wb").write(data)
print(f"{path}: creation time {old} -> {when}")
