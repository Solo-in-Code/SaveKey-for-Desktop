#!/bin/sh
# SPDX-License-Identifier: AGPL-3.0-or-later
# core/ is SaveKey for Android's KeePass engine (:core), copied unchanged. Changes to it are made in
# the Android repo first (its tests and the iPhone <-> Android cross-check run there), then copied.
#
#   sh tools/core-sync/sync.sh <commit>   copy core/ from that Android commit, record it in UPSTREAM
#   sh tools/core-sync/sync.sh --check    fail unless core/ is identical to the commit in UPSTREAM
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
mkdir "$tmp/out"
git -C "$tmp" archive FETCH_HEAD core | tar -x -C "$tmp/out"

if [ "$mode" = check ]; then
    if diff -r "$tmp/out/core" "$root/core"; then
        echo "core/ is identical to SaveKey for Android's core/ at $full."
    else
        echo "core/ differs from SaveKey for Android's core/ at $full (see above)." >&2
        echo "Change core/ in the Android repo, then run: sh tools/core-sync/sync.sh <commit>" >&2
        exit 1
    fi
else
    rm -rf "$root/core"
    cp -a "$tmp/out/core" "$root/core"
    echo "$full" > "$upstream"
    echo "core/ is now SaveKey for Android's core/ at $full."
fi
