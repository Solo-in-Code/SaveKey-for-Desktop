#!/bin/sh
# SPDX-License-Identifier: AGPL-3.0-or-later
# Makes the universal Linux package, dist/SaveKey-linux-<arch>.tar.gz, from the app folder that
# "./gradlew :app:createDistributable" writes. The archive is reproducible: the same source and the
# same JDK give the same bytes (file order, times, owners and permissions are fixed).
set -eu
root=$(cd "$(dirname "$0")/../.." && pwd)
cd "$root"
arch="${1:-$(uname -m)}"
src=app/build/compose/binaries/main/app/SaveKey
[ -x "$src/bin/SaveKey" ] || { echo "Run ./gradlew :app:createDistributable first." >&2; exit 1; }
name="SaveKey-linux-$arch"
out="dist/$name"
id=io.github.soloincode.SaveKey

rm -rf "$out" "dist/$name.tar.gz"
mkdir -p "$out/share/applications" "$out/share/metainfo" "$out/share/icons/hicolor/scalable/apps"
cp -a "$src" "$out/app"
# jpackage lists the jars in the launcher's settings in the order the file system gives them. Keep
# the app's own jar and the main class first, and sort the rest, so the file is the same everywhere.
cfg="$out/app/lib/app/SaveKey.cfg"
sed -n 2p "$cfg" | grep -q '^app.classpath=\$APPDIR/app-' && sed -n 3p "$cfg" | grep -q '^app.mainclass=' \
    || { echo "Unexpected layout of $cfg" >&2; exit 1; }
{
    sed -n '1,3p' "$cfg"
    sed -n '4,$p' "$cfg" | grep '^app.classpath=' | LC_ALL=C sort
    sed -n '4,$p' "$cfg" | grep -v '^app.classpath='
} > "$cfg.sorted"
mv "$cfg.sorted" "$cfg"
cp packaging/linux/$id.desktop "$out/share/applications/"
cp packaging/linux/$id.metainfo.xml "$out/share/metainfo/"
cp branding/savekey-icon.svg "$out/share/icons/hicolor/scalable/apps/$id.svg"
cp packaging/linux/install.sh LICENSE "$out/"
cp branding/README.md "$out/LOGO.md"

SOURCE_DATE_EPOCH="${SOURCE_DATE_EPOCH:-$(git log -1 --format=%ct)}"
tar --sort=name --format=posix \
    --pax-option=exthdr.name=%d/PaxHeaders/%f,delete=atime,delete=ctime \
    --mtime="@$SOURCE_DATE_EPOCH" --owner=0 --group=0 --numeric-owner \
    --mode='u=rwX,go=rX' \
    -C dist -cf - "$name" | gzip -9n > "dist/$name.tar.gz"
(cd dist && sha256sum "$name.tar.gz" | tee "$name.tar.gz.sha256")
