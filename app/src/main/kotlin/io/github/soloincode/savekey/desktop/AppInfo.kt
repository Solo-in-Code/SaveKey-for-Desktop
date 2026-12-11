// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

object AppInfo {
    /** The version from the app jar's manifest; "dev" when run from the build folders. */
    val version: String = AppInfo::class.java.`package`?.implementationVersion ?: "dev"
}
