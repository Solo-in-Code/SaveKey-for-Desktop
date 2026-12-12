#!/bin/sh
# SPDX-License-Identifier: AGPL-3.0-or-later
#
# Run by CI after a failed Gradle step: shows what Maven Central and Google's Maven repository
# answer this machine right now, so a failed download says why (429 Too Many Requests, a block,
# an outage) instead of only "could not resolve". Always succeeds: it only reports.

root=$(cd "$(dirname "$0")/../.." && pwd)
kotlin=$(sed -n 's/^kotlin = "\(.*\)"/\1/p' "$root/gradle/libs.versions.toml")
marker="org/jetbrains/kotlin/jvm/org.jetbrains.kotlin.jvm.gradle.plugin/$kotlin/org.jetbrains.kotlin.jvm.gradle.plugin-$kotlin.pom"

ask() {
    echo "== $1"
    # Only the status line and the headers that explain a refusal.
    curl -sS -o /dev/null -D - --max-time 30 "$1" 2>&1 |
        grep -iE '^(HTTP/|curl:|retry-after|x-ratelimit|x-cache|via|server|date)' || true
}

ask "https://repo.maven.apache.org/maven2/$marker"
ask "https://dl.google.com/dl/android/maven2/androidx/annotation/annotation/maven-metadata.xml"
exit 0
