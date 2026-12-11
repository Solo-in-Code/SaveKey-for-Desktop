// SPDX-License-Identifier: AGPL-3.0-or-later
pluginManagement {
    repositories {
        gradlePluginPortal()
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
