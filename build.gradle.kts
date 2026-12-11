// SPDX-License-Identifier: AGPL-3.0-or-later
plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.compose) apply false
}

// Archives (jars) come out the same, byte for byte, wherever they are built: fixed order, times
// and permissions (not the ones of the checkout, which depend on the umask).
subprojects {
    tasks.withType<AbstractArchiveTask>().configureEach {
        isPreserveFileTimestamps = false
        isReproducibleFileOrder = true
        filePermissions { unix("rw-r--r--") }
        dirPermissions { unix("rwxr-xr-x") }
    }
}
