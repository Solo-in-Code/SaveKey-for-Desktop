// SPDX-License-Identifier: AGPL-3.0-or-later
pluginManagement {
    // Plugins come from Maven Central only, not the Gradle plugin portal: every plugin this build
    // uses is there, and the portal serves different copies of some files (plugin markers, the
    // Compose plugin), which gradle/verification-metadata.xml would reject.
    repositories {
        mavenCentral()
        google()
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
