#!/bin/sh
# SPDX-License-Identifier: AGPL-3.0-or-later
# Makes the Flatpak bundle, dist/SaveKey-<arch>.flatpak, from the universal Linux package
# (dist/SaveKey-linux-<arch>.tar.gz, made first by tools/linux/package.sh): the same app folder,
# with its own Java runtime, on the Freedesktop runtime. Nothing is compiled, so no SDK is needed.
#
#   sh tools/flatpak/build.sh [x86_64|aarch64]
#
# The bundle is reproducible: the same package, the same SOURCE_DATE_EPOCH (the commit time; CI
# passes the git commit's) and the same Flatpak version give the same bytes. CI runs this in a
# debian:trixie container for that reason. Needs flatpak, librsvg2-common (Flatpak checks the SVG
# icon with it) and python3.
set -eu
cd "$(dirname "$0")/../.."
umask 022
arch="${1:-$(uname -m)}"
id=io.github.soloincode.SaveKey
runtime=26.08
branch=stable
when="${SOURCE_DATE_EPOCH:-$(git log -1 --format=%ct)}"

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
tar xzf "dist/SaveKey-linux-$arch.tar.gz" -C "$work"
pkg="$work/SaveKey-linux-$arch"
version=$(sed -n 's/.*-Djpackage.app-version=\([0-9.]*\).*/\1/p; s/^java-options=-Djpackage.app-version=//p' "$pkg/app/lib/app/SaveKey.cfg" | head -n 1)

build="$work/build"
mkdir -p "$build/files/lib" "$build/files/bin"
cp -a "$pkg/app" "$build/files/lib/savekey"
ln -s ../lib/savekey/bin/SaveKey "$build/files/bin/savekey"
cp -a "$pkg/share" "$build/files/share"
cp LICENSE "$build/files/lib/savekey/LICENSE"
printf '[Application]\nname=%s\nruntime=org.freedesktop.Platform/%s/%s\nsdk=org.freedesktop.Sdk/%s/%s\n' \
    "$id" "$arch" "$runtime" "$arch" "$runtime" > "$build/metadata"

# The sandbox: what SaveKey may reach. Each is for a feature the other packages have too.
# The window: Compose for Desktop draws through Java's AWT, which uses X11 (XWayland on Wayland
# desktops); the Wayland socket tells auto-type that it is on Wayland (and uses its portal).
set -- --socket=x11 --socket=wayland --share=ipc --device=dri
# Databases and key files wherever they are in the home folder; browser integration writes the
# browsers' manifests in ~/.mozilla and ~/.config.
set -- "$@" --filesystem=home
# Website icons (off by default).
set -- "$@" --share=network
# Quick unlock: the keyring and polkit.
set -- "$@" --talk-name=org.freedesktop.secrets --system-talk-name=org.freedesktop.PolicyKit1
flatpak build-finish --command=savekey "$@" "$build" > /dev/null

stamp=$(date -u -d "@$when" +%Y-%m-%dT%H:%M:%SZ)
flatpak build-export --arch="$arch" --timestamp="$stamp" --subject="SaveKey $version" "$work/repo" "$build" "$branch" > /dev/null
mkdir -p dist
out="dist/SaveKey-$arch.flatpak"
flatpak build-bundle --arch="$arch" --runtime-repo=https://dl.flathub.org/repo/flathub.flatpakrepo \
    "$work/repo" "$out" "$id" "$branch"
python3 tools/flatpak/fix-bundle-time.py "$out" "$(cat "$work/repo/refs/heads/app/$id/$arch/$branch")" "$when" > /dev/null
cd dist
sha256sum "SaveKey-$arch.flatpak" | tee "SaveKey-$arch.flatpak.sha256"
