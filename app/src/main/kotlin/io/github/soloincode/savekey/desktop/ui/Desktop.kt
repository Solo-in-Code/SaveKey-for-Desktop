// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.net.URI

/** The system's own file chooser (GTK on Linux, native on Windows and macOS). Null if cancelled. */
fun chooseFile(title: String, extension: String? = null): File? {
    val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
    if (extension != null) {
        dialog.setFilenameFilter { _, name -> name.lowercase().endsWith(".$extension") }
        if (System.getProperty("os.name").lowercase().startsWith("windows")) dialog.file = "*.$extension"
    }
    dialog.isVisible = true
    val name = dialog.file ?: return null
    return File(dialog.directory, name)
}

/** Opens a web address in the default browser. False if nothing could open it. */
fun openInBrowser(address: String): Boolean {
    val uri = try {
        URI(if ("://" in address) address else "https://$address")
    } catch (_: Exception) {
        return false
    }
    return try {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(uri)
        } else {
            // Linux desktops without the GNOME libraries AWT looks for.
            ProcessBuilder("xdg-open", uri.toString()).start()
        }
        true
    } catch (_: Exception) {
        false
    }
}

/** Several files at once (attachments). Empty if cancelled. */
fun chooseFiles(title: String): List<File> {
    val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
    dialog.isMultipleMode = true
    dialog.isVisible = true
    return dialog.files.orEmpty().toList()
}

/** Where to save a file, starting with [name]. Null if cancelled. */
fun chooseSaveFile(title: String, name: String): File? {
    val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE)
    dialog.file = name
    dialog.isVisible = true
    val chosen = dialog.file ?: return null
    return File(dialog.directory, chosen)
}

/** Opens a file in the app the system uses for it (xdg-open on Linux). False if nothing opens it. */
fun openFile(file: File): Boolean = try {
    if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
        Desktop.getDesktop().open(file)
    } else {
        ProcessBuilder("xdg-open", file.path).start()
    }
    true
} catch (_: Exception) {
    false
}
