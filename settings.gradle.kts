// SPDX-License-Identifier: AGPL-3.0-or-later
pluginManagement {
    // Maven Central first: every plugin is there, and its files are the ones whose checksums are in
    // gradle/verification-metadata.xml (the plugin portal serves other copies of some of them).
    repositories {
        mavenCentral()
        google()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        google()
    }
}

rootProject.name = "SaveKey-for-Desktop"

include(":core") // SaveKey for Android's KeePass engine, copied unchanged (tools/core-sync)
include(":app")  // the desktop app
