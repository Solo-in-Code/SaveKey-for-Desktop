#!/bin/sh
# SPDX-License-Identifier: AGPL-3.0-or-later
# Signs SaveKey.app "ad hoc" (no certificate) all the way through, inside out, and checks it.
# macOS keeps privacy permissions (Accessibility, for auto-type) by the app's signature: one that is
# missing or doesn't match the bundle can't be given them. Test builds only; a release is signed
# with the project's Developer ID.
#
#   sh tools/macos/sign-adhoc.sh path/to/SaveKey.app
set -eu
app="$1"
sign() { codesign --force --sign - --timestamp=none "$@"; }

echo "Signature as built:"
codesign -dv --verbose=2 "$app" 2>&1 || true
codesign --verify --deep --strict --verbose=2 "$app" 2>&1 || true

# Inside out: libraries and programs, the bundled Java runtime (a bundle of its own), then the app.
find "$app/Contents" -type f \( -name '*.dylib' -o -name '*.jnilib' \) -exec codesign --force --sign - --timestamp=none {} +
find "$app/Contents/runtime" -type f -perm -u+x ! -name '*.dylib' -exec codesign --force --sign - --timestamp=none {} +
sign "$app/Contents/runtime"
sign "$app"

echo "Signature now:"
codesign -dv --verbose=2 "$app" 2>&1
codesign --verify --deep --strict --verbose=2 "$app"
