// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import java.io.File

/** Where SaveKey keeps its own files (the list of databases, settings), per operating system. */
object AppDirs {
    /** Tests point this elsewhere. */
    var override: File? = null

    val config: File
        get() = override ?: run {
            val home = System.getProperty("user.home")
            val os = System.getProperty("os.name").lowercase()
            when {
                os.startsWith("windows") -> File(System.getenv("APPDATA") ?: "$home\\AppData\\Roaming", "SaveKey")
                os.startsWith("mac") -> File(home, "Library/Application Support/SaveKey")
                else -> File(System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.config", "savekey")
            }
        }

    /** Files SaveKey can download again (website icons): the system's cache folder. */
    val cache: File
        get() = override?.let { File(it, "cache") } ?: run {
            val home = System.getProperty("user.home")
            val os = System.getProperty("os.name").lowercase()
            when {
                os.startsWith("windows") -> File(System.getenv("LOCALAPPDATA") ?: "$home\\AppData\\Local", "SaveKey\\Cache")
                os.startsWith("mac") -> File(home, "Library/Caches/SaveKey")
                else -> File(System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.cache", "savekey")
            }
        }
}
