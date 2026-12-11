#!/bin/sh
# SPDX-License-Identifier: AGPL-3.0-or-later
# Two things come from SaveKey for Android unchanged, both from the commit in UPSTREAM:
#   core/                           the KeePass engine (:core). Changes to it are made in the
#                                   Android repo first (its tests and the iPhone <-> Android
#                                   cross-check run there), then copied.
#   tools/localization/from-android/  Android's English texts (strings.xml), its translations
#                                   (android_strings.py, android_nordic.py) and the iPhone app's
#                                   tables (tables/), which the desktop translations are built from.
#
#   sh tools/core-sync/sync.sh <commit>   copy both from that Android commit, record it in UPSTREAM
#   sh tools/core-sync/sync.sh --check    fail unless both are identical to the commit in UPSTREAM
set -eu
repo=https://github.com/Solo-in-Code/SaveKey-for-Android.git
root=$(cd "$(dirname "$0")/../.." && pwd)
upstream="$root/tools/core-sync/UPSTREAM"

mode=sync
if [ "${1:-}" = "--check" ]; then mode=check; shift; fi
commit="${1:-$(cat "$upstream")}"

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
git -C "$tmp" init -q
git -C "$tmp" fetch -q --depth 1 "$repo" "$commit"
full=$(git -C "$tmp" rev-parse FETCH_HEAD)
mkdir "$tmp/out" "$tmp/out/l10n"
git -C "$tmp" archive FETCH_HEAD core | tar -x -C "$tmp/out"
git -C "$tmp" archive FETCH_HEAD app/src/main/res/values/strings.xml tools/localization/android_strings.py \
    tools/localization/android_nordic.py tools/localization/tables | tar -x -C "$tmp/out"
mv "$tmp/out/app/src/main/res/values/strings.xml" "$tmp/out/tools/localization/android_strings.py" \
   "$tmp/out/tools/localization/android_nordic.py" "$tmp/out/tools/localization/tables" "$tmp/out/l10n/"
l10n="$root/tools/localization/from-android"

if [ "$mode" = check ]; then
    if diff -r -x build -x .gradle "$tmp/out/core" "$root/core" && diff -r "$tmp/out/l10n" "$l10n"; then
        echo "core/ and tools/localization/from-android/ are identical to SaveKey for Android at $full."
    else
        echo "They differ from SaveKey for Android at $full (see above)." >&2
        echo "Change them in the Android repo, then run: sh tools/core-sync/sync.sh <commit>" >&2
        exit 1
    fi
else
    rm -rf "$root/core" "$l10n"
    cp -a "$tmp/out/core" "$root/core"
    mkdir -p "$(dirname "$l10n")"
    cp -a "$tmp/out/l10n" "$l10n"
    echo "$full" > "$upstream"
    echo "core/ and tools/localization/from-android/ are now SaveKey for Android's, at $full."
fi
