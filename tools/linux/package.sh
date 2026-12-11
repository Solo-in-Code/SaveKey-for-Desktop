#!/bin/sh
# SPDX-License-Identifier: AGPL-3.0-or-later
# Makes the universal Linux package, dist/SaveKey-linux-<arch>.tar.gz, with Gradle (the task
# :app:linuxPackage in app/build.gradle.kts). The archive is reproducible: the same source and the
# same JDKs give the same bytes, whatever tar or gzip the computer has.
#
#   sh tools/linux/package.sh [x86_64|aarch64]    (default: this computer's)
set -eu
cd "$(dirname "$0")/../.."
gradle="${GRADLE:-./gradlew}"
if [ -n "${1:-}" ]; then
    $gradle --no-daemon -q :app:linuxPackage -Psavekey.linuxArch="$1"
else
    $gradle --no-daemon -q :app:linuxPackage
fi
cd dist
for f in SaveKey-linux-*.tar.gz; do sha256sum "$f" | tee "$f.sha256"; done
