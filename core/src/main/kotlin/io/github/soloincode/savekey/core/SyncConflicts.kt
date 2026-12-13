// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

/**
 * Recognises the copies sync tools leave next to a file when two devices changed it before syncing
 * (the iPhone app's SyncConflictCopies):
 * - rclone bisync: `Passwords.kdbx.conflict1`, `Passwords.conflict1.kdbx` (with `--suffix-keep-extension`),
 *   `Passwords.kdbx.path1` and the older `Passwords.kdbx..path1`;
 * - Syncthing: `Passwords.sync-conflict-20251124-101530-ABCDEFG.kdbx`;
 * - Dropbox and Nextcloud: `Passwords (Alex's conflicted copy 2025-11-24).kdbx`;
 * - InLines: `Passwords (conflict 1a2b3c4d 9f8e7d6c).kdbx`.
 */
object SyncConflictCopies {
    private val bisyncSuffix = Regex("""^(\.?path[12]|[A-Za-z0-9_.{}-]*conflict[0-9]*)$""", RegexOption.IGNORE_CASE)
    private val syncthingSuffix = Regex("""^sync-conflict-[0-9]{8}-[0-9]{6}-[A-Za-z0-9]+$""", RegexOption.IGNORE_CASE)

    /** Whether [candidate], a file in the same folder, is a conflict copy of [fileName]. */
    fun isConflictCopy(candidate: String, fileName: String): Boolean {
        if (fileName.isEmpty() || candidate == fileName) return false
        val dot = fileName.lastIndexOf('.')
        val ext = if (dot > 0 && dot < fileName.length - 1) fileName.substring(dot + 1) else ""
        val base = if (ext.isEmpty()) fileName else fileName.substring(0, dot)

        // Suffix after the whole name: rclone bisync, or Syncthing for files without an extension.
        if (candidate.length > fileName.length + 1 && candidate.startsWith("$fileName.")) {
            val rest = candidate.substring(fileName.length + 1)
            if (bisyncSuffix.matches(rest) || (ext.isEmpty() && syncthingSuffix.matches(rest))) return true
        }

        // Marker between the name and the extension: rclone bisync with --suffix-keep-extension, Syncthing.
        if (ext.isNotEmpty() && candidate.length > base.length + ext.length + 2 &&
            candidate.startsWith("$base.") && candidate.endsWith(".$ext")
        ) {
            val middle = candidate.substring(base.length + 1, candidate.length - ext.length - 1)
            if (bisyncSuffix.matches(middle) || syncthingSuffix.matches(middle)) return true
        }

        // Dropbox, Nextcloud, InLines and others: "Name (… conflict …).ext", in several languages.
        val tail = if (ext.isEmpty()) ")" else ").$ext"
        if (candidate.length > base.length + 2 + tail.length && candidate.startsWith("$base (") && candidate.endsWith(tail)) {
            val inside = candidate.substring(base.length + 2, candidate.length - tail.length).lowercase()
            if ("confli" in inside || "konflikt" in inside) return true
        }
        return false
    }
}
