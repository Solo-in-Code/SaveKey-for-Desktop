// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import javax.swing.UIManager

/**
 * Swing's look, used by its dialogs. Compose sets the system's look while it starts, where a failure
 * can't be caught: on GNOME that is GTK's, which in Java 27 asks for GNOME Shell's version, and inside
 * the Flatpak (no gnome-shell in the sandbox) it failed and SaveKey never opened. So SaveKey sets it
 * first, keeps Swing's own look if the system's fails, and tells Compose not to set it again.
 */
object SwingLook {
    /** Compose's (Skiko's) switch for setting the system's look itself. */
    private const val COMPOSE_SETS_IT = "skiko.rendering.laf.global"

    /** Sets the look; returns the system's look class, or null when Swing keeps its own. */
    fun setUp(): String? {
        System.setProperty(COMPOSE_SETS_IT, "false")
        val system = UIManager.getSystemLookAndFeelClassName()
        return try {
            UIManager.setLookAndFeel(system)
            system
        } catch (e: Exception) {
            // Back to Swing's own look, over whatever the failed one left half set.
            runCatching { UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName()) }
            null
        }
    }
}
