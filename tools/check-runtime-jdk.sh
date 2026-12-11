#!/bin/sh
# SPDX-License-Identifier: AGPL-3.0-or-later
# Fails unless the JDK at $1 is the one the app bundles: Eclipse Temurin, the version in
# tools/jdk-version.txt. The bundled runtime is part of the package, so "any JDK 27" is not enough
# for a reproducible build.
set -eu
jdk="$1"
want=$(cat "$(dirname "$0")/jdk-version.txt")
. "$jdk/release"
echo "Runtime JDK: $IMPLEMENTOR $JAVA_VERSION ($JAVA_RUNTIME_VERSION)"
if [ "$IMPLEMENTOR" != "Eclipse Adoptium" ] || [ "$JAVA_VERSION" != "$want" ]; then
    echo "::error::The app bundles Eclipse Temurin $want (tools/jdk-version.txt), not $IMPLEMENTOR $JAVA_VERSION." >&2
    echo "Update tools/jdk-version.txt to move to a newer JDK." >&2
    exit 1
fi
