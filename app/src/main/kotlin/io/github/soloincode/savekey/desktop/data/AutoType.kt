// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Action
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Modifier
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.SpecialKey
import io.github.soloincode.savekey.desktop.data.DBusConnection.ObjectPath
import io.github.soloincode.savekey.desktop.data.DBusConnection.Variant
import java.io.File
import java.io.IOException
import java.security.SecureRandom

/**
 * Types into another app, as KeePass and KeePassXC do. Slow (it waits for the person and types key
 * by key): call it off the UI thread.
 */
interface AutoTyper {
    /** STOPPED: the app being filled into left the front while SaveKey typed (macOS), so it stopped. */
    enum class Result { OK, NOT_ALLOWED, UNAVAILABLE, STOPPED }

    /**
     * Whether [type] moves SaveKey out of the way itself (macOS: hidden, as ⌘H does, which brings
     * back the app used before it). Otherwise SaveKey's window is minimized before [type].
     */
    val hidesSaveKey: Boolean get() = false

    /** Whether this desktop offers auto-type at all (cheap; no prompt). */
    fun isAvailable(): Boolean

    /** Gets the desktop's permission to type, asking the person the first time. */
    fun prepare(): Result

    /** Types [actions] into the app that has the keyboard now. */
    fun type(actions: List<Action>): Result

    /** Ends the desktop session (after typing, and when SaveKey quits). */
    fun close() {}

    companion object {
        /**
         * This desktop's auto-type: on Linux, the Remote Desktop portal on Wayland (SaveKey itself
         * runs through XWayland there, whose XTEST reaches only other X11 apps) and XTEST on X11;
         * SendInput on Windows; SaveKey's own helper on macOS.
         */
        fun forThisDesktop(): AutoTyper {
            val os = System.getProperty("os.name").lowercase()
            return when {
                os.startsWith("windows") -> WindowsAutoTyper()
                os.startsWith("mac") -> MacAutoTyper()
                !os.startsWith("linux") -> None
                System.getenv("WAYLAND_DISPLAY") != null -> PortalAutoTyper()
                System.getenv("DISPLAY") != null -> X11AutoTyper()
                else -> None
            }
        }
    }

    object None : AutoTyper {
        override fun isAvailable() = false
        override fun prepare() = Result.UNAVAILABLE
        override fun type(actions: List<Action>) = Result.UNAVAILABLE
    }
}

/**
 * Wayland: the desktop's Remote Desktop portal (org.freedesktop.portal.RemoteDesktop), keyboard
 * only. The desktop asks the person once ("Allow remote interaction"), and with portal version 2
 * remembers it: the restore token is kept in [tokenFile]. Keys are sent as keysyms, so the
 * desktop finds them on the person's keyboard layout.
 */
class PortalAutoTyper(
    private val connect: () -> DBusConnection? = { DBusConnection.session() },
    private val tokenFile: File = File(AppDirs.config, "auto-type-permission"),
    /** Pause between key presses, in milliseconds. */
    private val keyDelay: Long = 12,
    private val sleep: (Long) -> Unit = { Thread.sleep(it) },
) : AutoTyper {
    private var bus: DBusConnection? = null
    private var session: String? = null

    override fun isAvailable(): Boolean {
        val connection = connect() ?: return false
        return connection.use { (deviceTypes(it) and KEYBOARD) != 0L }
    }

    private fun deviceTypes(c: DBusConnection): Long = try {
        val reply = c.call(PORTAL, PATH, "org.freedesktop.DBus.Properties", "Get", "ss", listOf(REMOTE_DESKTOP, "AvailableDeviceTypes"))
        ((reply.body.first() as Variant).value as Number).toLong()
    } catch (_: IOException) {
        0
    }

    private fun version(c: DBusConnection): Long = try {
        val reply = c.call(PORTAL, PATH, "org.freedesktop.DBus.Properties", "Get", "ss", listOf(REMOTE_DESKTOP, "version"))
        ((reply.body.first() as Variant).value as Number).toLong()
    } catch (_: IOException) {
        1
    }

    @Synchronized
    override fun prepare(): AutoTyper.Result {
        if (session != null && bus != null) return AutoTyper.Result.OK
        val c = connect() ?: return AutoTyper.Result.UNAVAILABLE
        try {
            // A program outside Flatpak tells the portal who it is (its menu entry's name), when the portal can be told.
            runCatching {
                c.call(PORTAL, PATH, "org.freedesktop.host.portal.Registry", "Register", "sa{sv}", listOf(APP_ID, emptyMap<String, Variant>()))
            }
            if ((deviceTypes(c) and KEYBOARD) == 0L) { c.close(); return AutoTyper.Result.UNAVAILABLE }
            val created = request(c, "CreateSession", "a{sv}", mapOf("session_handle_token" to Variant("s", token()))) { listOf(it) }
                ?: run { c.close(); return AutoTyper.Result.NOT_ALLOWED }
            val handle = when (val h = created["session_handle"]?.value) {
                is String -> h
                is ObjectPath -> h.path
                else -> { c.close(); return AutoTyper.Result.UNAVAILABLE }
            }
            val select = mutableMapOf<String, Variant>("types" to Variant("u", KEYBOARD))
            if (version(c) >= 2) {
                select["persist_mode"] = Variant("u", 2L) // remembered until the person takes it back
                readToken()?.let { select["restore_token"] = Variant("s", it) }
            }
            request(c, "SelectDevices", "oa{sv}", select) { listOf(ObjectPath(handle), it) }
                ?: run { c.close(); return AutoTyper.Result.NOT_ALLOWED }
            val started = request(c, "Start", "osa{sv}", emptyMap()) { listOf(ObjectPath(handle), "", it) }
                ?: run { c.close(); return AutoTyper.Result.NOT_ALLOWED }
            val devices = (started["devices"]?.value as? Number)?.toLong() ?: 0L
            if ((devices and KEYBOARD) == 0L) { c.close(); return AutoTyper.Result.NOT_ALLOWED }
            (started["restore_token"]?.value as? String)?.let(::saveToken)
            bus = c
            session = handle
            return AutoTyper.Result.OK
        } catch (_: IOException) {
            c.close()
            return AutoTyper.Result.UNAVAILABLE
        }
    }

    /**
     * Calls a portal method that answers through a Request object: the "Response" signal's results,
     * or null when the person said no (or closed the dialog). [args] builds the call's arguments from
     * [options] with the handle_token added.
     */
    private fun request(
        c: DBusConnection,
        method: String,
        signature: String,
        options: Map<String, Variant>,
        args: (Map<String, Variant>) -> List<Any?>,
    ): Map<String, Variant>? {
        val handleToken = token()
        val sender = c.uniqueName.removePrefix(":").replace('.', '_')
        val requestPath = "/org/freedesktop/portal/desktop/request/$sender/$handleToken"
        c.addMatch("type='signal',interface='org.freedesktop.portal.Request',member='Response',path='$requestPath'")
        c.call(PORTAL, PATH, REMOTE_DESKTOP, method, signature, args(options + ("handle_token" to Variant("s", handleToken))))
        // The person may take a while to answer the desktop's dialog.
        val response = c.awaitSignal(5 * 60_000L) { it.path == requestPath && it.member == "Response" } ?: return null
        val code = (response.body.getOrNull(0) as? Number)?.toLong() ?: 2
        if (code != 0L) return null
        @Suppress("UNCHECKED_CAST")
        return (response.body.getOrNull(1) as? Map<String, Variant>) ?: emptyMap()
    }

    override fun type(actions: List<Action>): AutoTyper.Result {
        val c = bus ?: return AutoTyper.Result.UNAVAILABLE
        val s = session ?: return AutoTyper.Result.UNAVAILABLE
        return try {
            for (action in actions) {
                when (action) {
                    is Action.Text -> action.text.codePoints().forEach { tap(c, s, keysymForChar(it), emptySet()) }
                    is Action.Key -> tap(c, s, keysym(action.key), action.modifiers)
                    is Action.Chord -> tap(c, s, keysymForChar(action.char.code), action.modifiers)
                    is Action.Delay -> sleep(action.millis)
                }
            }
            AutoTyper.Result.OK
        } catch (_: IOException) {
            close()
            AutoTyper.Result.UNAVAILABLE
        }
    }

    private fun tap(c: DBusConnection, s: String, sym: Int, modifiers: Set<Modifier>) {
        val held = modifiers.map { modifierKeysym(it) }
        for (m in held) key(c, s, m, true)
        key(c, s, sym, true)
        key(c, s, sym, false)
        for (m in held.reversed()) key(c, s, m, false)
        sleep(keyDelay)
    }

    private fun key(c: DBusConnection, s: String, sym: Int, pressed: Boolean) {
        // A call with a reply keeps the keys in order and shows if the session has ended.
        c.call(PORTAL, PATH, REMOTE_DESKTOP, "NotifyKeyboardKeysym", "oa{sv}iu",
            listOf(ObjectPath(s), emptyMap<String, Variant>(), sym, if (pressed) 1L else 0L))
    }

    @Synchronized
    override fun close() {
        val c = bus
        val s = session
        bus = null
        session = null
        if (c != null && s != null) runCatching { c.callNoReply(PORTAL, s, "org.freedesktop.portal.Session", "Close") }
        c?.close()
    }

    /** Forgets the desktop's permission: it asks again next time. */
    fun forgetPermission() {
        close()
        tokenFile.delete()
    }

    private fun readToken(): String? = runCatching { tokenFile.readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }

    private fun saveToken(token: String) {
        runCatching {
            tokenFile.parentFile?.mkdirs()
            tokenFile.writeText(token)
        }
    }

    private fun token() = "savekey" + (1..8).joinToString("") { "%02x".format(random.nextInt(256)) }

    companion object {
        const val PORTAL = "org.freedesktop.portal.Desktop"
        const val PATH = "/org/freedesktop/portal/desktop"
        const val REMOTE_DESKTOP = "org.freedesktop.portal.RemoteDesktop"
        const val APP_ID = "io.github.soloincode.SaveKey"
        const val KEYBOARD = 1L
        private val random = SecureRandom()

        /** X11 keysyms: Latin-1 as itself, other characters as 0x01000000 + code point; control characters as keys. */
        fun keysymForChar(codePoint: Int): Int = when (codePoint) {
            '\n'.code, '\r'.code -> 0xff0d
            '\t'.code -> 0xff09
            in 0x20..0x7e, in 0xa0..0xff -> codePoint
            else -> 0x01000000 + codePoint
        }

        fun keysym(key: SpecialKey): Int = when (key) {
            SpecialKey.TAB -> 0xff09
            SpecialKey.ENTER -> 0xff0d
            SpecialKey.SPACE -> 0x20
            SpecialKey.BACKSPACE -> 0xff08
            SpecialKey.DELETE -> 0xffff
            SpecialKey.INSERT -> 0xff63
            SpecialKey.ESCAPE -> 0xff1b
            SpecialKey.UP -> 0xff52
            SpecialKey.DOWN -> 0xff54
            SpecialKey.LEFT -> 0xff51
            SpecialKey.RIGHT -> 0xff53
            SpecialKey.HOME -> 0xff50
            SpecialKey.END -> 0xff57
            SpecialKey.PAGE_UP -> 0xff55
            SpecialKey.PAGE_DOWN -> 0xff56
            else -> 0xffbe + (key.ordinal - SpecialKey.F1.ordinal) // F1 … F16
        }

        fun modifierKeysym(m: Modifier): Int = when (m) {
            Modifier.SHIFT -> 0xffe1
            Modifier.CTRL -> 0xffe3
            Modifier.ALT -> 0xffe9
        }
    }
}
