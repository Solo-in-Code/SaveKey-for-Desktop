#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
# (This script is AGPL; the logo it draws is not: see branding/README.md.)
"""Makes the app icons for macOS and Windows from branding/savekey-icon.svg:

    branding/macos/SaveKey.icns    the Mac's shape: a rounded square with the standard margin
                                   (Apple's 1024 grid: an 824 square, corners of 185)
    branding/windows/SaveKey.ico   a rounded square filling the icon, 16 to 256 pixels

Each size is drawn from the SVG itself (rsvg-convert), so small sizes stay sharp. The files are
committed: run this again only when the logo changes. Needs rsvg-convert and Pillow.

    python3 tools/branding/make_icons.py
"""
import io
import os
import struct
import subprocess
import tempfile

from PIL import Image, ImageDraw

ROOT = os.path.normpath(os.path.join(os.path.dirname(__file__), "..", ".."))
SVG = os.path.join(ROOT, "branding", "savekey-icon.svg")


def render(size):
    """The logo, a full square, at size x size."""
    with tempfile.TemporaryDirectory() as tmp:
        out = os.path.join(tmp, "logo.png")
        subprocess.run(["rsvg-convert", "-w", str(size), "-h", str(size), "-o", out, SVG], check=True)
        return Image.open(out).convert("RGBA")


def rounded(size, body, radius):
    """The logo as a rounded square of `body` pixels, centred on a transparent size x size canvas."""
    logo = render(body)
    # The corners, drawn four times larger and reduced, so they are smooth.
    scale = 4
    mask = Image.new("L", (body * scale, body * scale), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, body * scale - 1, body * scale - 1), radius=radius * scale, fill=255)
    mask = mask.resize((body, body), Image.LANCZOS)
    logo.putalpha(Image.composite(logo.getchannel("A"), Image.new("L", (body, body), 0), mask))
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    offset = (size - body) // 2
    canvas.alpha_composite(logo, (offset, offset))
    return canvas


def png(image):
    data = io.BytesIO()
    image.save(data, "PNG", optimize=False)
    return data.getvalue()


def mac_icon(size):
    # Apple's grid at 1024: an 824 rounded square (corner radius 185) with 100 pixels around it.
    body = round(size * 824 / 1024)
    return rounded(size, body, max(1, round(size * 185 / 1024)))


def icns(path):
    # Each type is a PNG of one size: 16, 32, 64, 128, 256, 512, 1024 (and the @2x types).
    types = [("icp4", 16), ("ic11", 32), ("icp5", 32), ("ic12", 64), ("icp6", 64), ("ic07", 128),
             ("ic13", 256), ("ic08", 256), ("ic14", 512), ("ic09", 512), ("ic10", 1024)]
    cache = {}
    body = b""
    for kind, size in types:
        if size not in cache:
            cache[size] = png(mac_icon(size))
        data = cache[size]
        body += kind.encode() + struct.pack(">I", 8 + len(data)) + data
    with open(path, "wb") as f:
        f.write(b"icns" + struct.pack(">I", 8 + len(body)) + body)


def ico(path):
    sizes = [16, 24, 32, 48, 64, 128, 256]
    images = [png(rounded(s, s, max(1, round(s * 0.18)))) for s in sizes]
    header = struct.pack("<HHH", 0, 1, len(sizes))
    offset = 6 + 16 * len(sizes)
    entries = b""
    for s, data in zip(sizes, images):
        entries += struct.pack("<BBBBHHII", s % 256, s % 256, 0, 0, 1, 32, len(data), offset)
        offset += len(data)
    with open(path, "wb") as f:
        f.write(header + entries + b"".join(images))


if __name__ == "__main__":
    for folder in ("macos", "windows"):
        os.makedirs(os.path.join(ROOT, "branding", folder), exist_ok=True)
    icns(os.path.join(ROOT, "branding", "macos", "SaveKey.icns"))
    ico(os.path.join(ROOT, "branding", "windows", "SaveKey.ico"))
    print("wrote branding/macos/SaveKey.icns and branding/windows/SaveKey.ico")
