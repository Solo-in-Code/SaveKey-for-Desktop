// SPDX-License-Identifier: AGPL-3.0-or-later

// Each library comes from exactly one place, so its files always have the checksums in
// gradle/verification-metadata.xml: androidx from Google's Maven, everything else from Maven
// Central. Some files exist in both places (or on the Gradle plugin portal) with other bytes; with
// a fallback, a moment when Maven Central does not answer would fail the check.
pluginManagement {
    repositories {
        exclusiveContent {
            forRepository { google() }
            filter { includeGroupByRegex("androidx\\..*") }
        }
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        exclusiveContent {
            forRepository { google() }
            filter { includeGroupByRegex("androidx\\..*") }
        }
        mavenCentral()
    }
}

rootProject.name = "SaveKey-for-Desktop"

include(":core") // SaveKey for Android's KeePass engine, copied unchanged (tools/core-sync)
include(":app")  // the desktop app
