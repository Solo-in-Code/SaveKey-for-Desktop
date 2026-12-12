// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.core.CustomIcon
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.ms_album
import io.github.soloincode.savekey.desktop.resources.ms_apps
import io.github.soloincode.savekey.desktop.resources.ms_archive
import io.github.soloincode.savekey.desktop.resources.ms_article
import io.github.soloincode.savekey.desktop.resources.ms_badge
import io.github.soloincode.savekey.desktop.resources.ms_bolt
import io.github.soloincode.savekey.desktop.resources.ms_build
import io.github.soloincode.savekey.desktop.resources.ms_cancel
import io.github.soloincode.savekey.desktop.resources.ms_check_circle
import io.github.soloincode.savekey.desktop.resources.ms_code
import io.github.soloincode.savekey.desktop.resources.ms_computer
import io.github.soloincode.savekey.desktop.resources.ms_content_paste
import io.github.soloincode.savekey.desktop.resources.ms_credit_card
import io.github.soloincode.savekey.desktop.resources.ms_delete
import io.github.soloincode.savekey.desktop.resources.ms_description
import io.github.soloincode.savekey.desktop.resources.ms_desktop_windows
import io.github.soloincode.savekey.desktop.resources.ms_dns
import io.github.soloincode.savekey.desktop.resources.ms_drafts
import io.github.soloincode.savekey.desktop.resources.ms_eco
import io.github.soloincode.savekey.desktop.resources.ms_edit
import io.github.soloincode.savekey.desktop.resources.ms_extension
import io.github.soloincode.savekey.desktop.resources.ms_find_in_page
import io.github.soloincode.savekey.desktop.resources.ms_flag
import io.github.soloincode.savekey.desktop.resources.ms_folder
import io.github.soloincode.savekey.desktop.resources.ms_folder_open
import io.github.soloincode.savekey.desktop.resources.ms_format_list_bulleted
import io.github.soloincode.savekey.desktop.resources.ms_forum
import io.github.soloincode.savekey.desktop.resources.ms_handyman
import io.github.soloincode.savekey.desktop.resources.ms_hard_drive
import io.github.soloincode.savekey.desktop.resources.ms_home
import io.github.soloincode.savekey.desktop.resources.ms_image
import io.github.soloincode.savekey.desktop.resources.ms_inbox
import io.github.soloincode.savekey.desktop.resources.ms_info
import io.github.soloincode.savekey.desktop.resources.ms_inventory_2
import io.github.soloincode.savekey.desktop.resources.ms_key
import io.github.soloincode.savekey.desktop.resources.ms_key_vertical
import io.github.soloincode.savekey.desktop.resources.ms_lan
import io.github.soloincode.savekey.desktop.resources.ms_language
import io.github.soloincode.savekey.desktop.resources.ms_lock
import io.github.soloincode.savekey.desktop.resources.ms_lock_open
import io.github.soloincode.savekey.desktop.resources.ms_mail
import io.github.soloincode.savekey.desktop.resources.ms_memory
import io.github.soloincode.savekey.desktop.resources.ms_menu_book
import io.github.soloincode.savekey.desktop.resources.ms_monetization_on
import io.github.soloincode.savekey.desktop.resources.ms_note_add
import io.github.soloincode.savekey.desktop.resources.ms_offline_bolt
import io.github.soloincode.savekey.desktop.resources.ms_package_2
import io.github.soloincode.savekey.desktop.resources.ms_passkey
import io.github.soloincode.savekey.desktop.resources.ms_pets
import io.github.soloincode.savekey.desktop.resources.ms_phone_iphone
import io.github.soloincode.savekey.desktop.resources.ms_photo_camera
import io.github.soloincode.savekey.desktop.resources.ms_print
import io.github.soloincode.savekey.desktop.resources.ms_public
import io.github.soloincode.savekey.desktop.resources.ms_push_pin
import io.github.soloincode.savekey.desktop.resources.ms_scanner
import io.github.soloincode.savekey.desktop.resources.ms_schedule
import io.github.soloincode.savekey.desktop.resources.ms_sensors
import io.github.soloincode.savekey.desktop.resources.ms_settings
import io.github.soloincode.savekey.desktop.resources.ms_smart_display
import io.github.soloincode.savekey.desktop.resources.ms_smartphone
import io.github.soloincode.savekey.desktop.resources.ms_star
import io.github.soloincode.savekey.desktop.resources.ms_stars
import io.github.soloincode.savekey.desktop.resources.ms_sticky_note_2
import io.github.soloincode.savekey.desktop.resources.ms_storage
import io.github.soloincode.savekey.desktop.resources.ms_terminal
import io.github.soloincode.savekey.desktop.resources.ms_usb
import io.github.soloincode.savekey.desktop.resources.ms_verified
import io.github.soloincode.savekey.desktop.resources.ms_warning
import io.github.soloincode.savekey.desktop.resources.ms_web_asset
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/**
 * The 69 standard KeePass icons, in the same order and with the same meaning as the iPhone app's
 * collection (Shared/Icons.swift), as SaveKey for Android draws them: the iPhone uses Apple's SF
 * Symbols, which Apple licenses only for Apple platforms, so these are the closest Material
 * Symbols (Apache License 2.0, see third_party/material-symbols/).
 */
object KeePassIcons {
    private val icons: List<DrawableResource> = listOf(
        Res.drawable.ms_key_vertical, // 0 Key — key.fill
        Res.drawable.ms_language, // 1 World — globe
        Res.drawable.ms_warning, // 2 Warning — exclamationmark.triangle.fill
        Res.drawable.ms_dns, // 3 Network server — server.rack
        Res.drawable.ms_push_pin, // 4 Marked directory — pin.fill
        Res.drawable.ms_forum, // 5 User communication — bubble.left.and.bubble.right.fill
        Res.drawable.ms_extension, // 6 Parts — puzzlepiece.fill
        Res.drawable.ms_sticky_note_2, // 7 Notepad — note.text
        Res.drawable.ms_lan, // 8 World socket — network
        Res.drawable.ms_badge, // 9 Identity — person.text.rectangle.fill
        Res.drawable.ms_description, // 10 Paper ready — doc.text.fill
        Res.drawable.ms_photo_camera, // 11 Digicam — camera.fill
        Res.drawable.ms_sensors, // 12 IR communication — antenna.radiowaves.left.and.right
        Res.drawable.ms_key, // 13 Multi keys — key.horizontal.fill
        Res.drawable.ms_bolt, // 14 Energy — bolt.fill
        Res.drawable.ms_scanner, // 15 Scanner — scanner.fill
        Res.drawable.ms_stars, // 16 World star — star.circle.fill
        Res.drawable.ms_album, // 17 CD-ROM — opticaldisc
        Res.drawable.ms_desktop_windows, // 18 Monitor — display
        Res.drawable.ms_mail, // 19 E-mail — envelope.fill
        Res.drawable.ms_settings, // 20 Configuration — gearshape.fill
        Res.drawable.ms_content_paste, // 21 Clipboard ready — doc.on.clipboard.fill
        Res.drawable.ms_note_add, // 22 Paper new — doc.badge.plus
        Res.drawable.ms_web_asset, // 23 Screen — macwindow
        Res.drawable.ms_offline_bolt, // 24 Energy careful — bolt.trianglebadge.exclamationmark.fill
        Res.drawable.ms_inbox, // 25 E-mail box — tray.full.fill
        Res.drawable.ms_hard_drive, // 26 Disk — internaldrive.fill
        Res.drawable.ms_storage, // 27 Drive — externaldrive.fill
        Res.drawable.ms_find_in_page, // 28 Paper Q — doc.text.magnifyingglass
        Res.drawable.ms_terminal, // 29 Terminal encrypted — terminal.fill
        Res.drawable.ms_code, // 30 Console — chevron.left.forwardslash.chevron.right
        Res.drawable.ms_print, // 31 Printer — printer.fill
        Res.drawable.ms_apps, // 32 Program icons — square.grid.3x3.fill
        Res.drawable.ms_smart_display, // 33 Run — play.rectangle.fill
        Res.drawable.ms_build, // 34 Settings — wrench.and.screwdriver.fill
        Res.drawable.ms_computer, // 35 World computer — desktopcomputer
        Res.drawable.ms_archive, // 36 Archive — archivebox.fill
        Res.drawable.ms_credit_card, // 37 Home banking — creditcard.fill
        Res.drawable.ms_usb, // 38 Drive Windows — externaldrive.connected.to.line.below.fill
        Res.drawable.ms_schedule, // 39 Clock — clock.fill
        Res.drawable.ms_drafts, // 40 E-mail search — envelope.open.fill
        Res.drawable.ms_flag, // 41 Paper flag — flag.fill
        Res.drawable.ms_memory, // 42 Memory — memorychip.fill
        Res.drawable.ms_delete, // 43 Recycle bin — trash.fill
        Res.drawable.ms_article, // 44 Note — note
        Res.drawable.ms_cancel, // 45 Expired — xmark.circle.fill
        Res.drawable.ms_info, // 46 Info — info.circle.fill
        Res.drawable.ms_package_2, // 47 Package — shippingbox.fill
        Res.drawable.ms_folder, // 48 Folder — folder.fill
        Res.drawable.ms_folder_open, // 49 Folder open — folder
        Res.drawable.ms_inventory_2, // 50 Folder package — archivebox
        Res.drawable.ms_lock_open, // 51 Lock open — lock.open.fill
        Res.drawable.ms_lock, // 52 Paper locked — lock.doc.fill
        Res.drawable.ms_check_circle, // 53 Checked — checkmark.circle.fill
        Res.drawable.ms_edit, // 54 Pen — pencil
        Res.drawable.ms_image, // 55 Thumbnail — photo.fill
        Res.drawable.ms_menu_book, // 56 Book — book.fill
        Res.drawable.ms_format_list_bulleted, // 57 List — list.bullet
        Res.drawable.ms_passkey, // 58 User key — person.badge.key.fill
        Res.drawable.ms_handyman, // 59 Tool — hammer.fill
        Res.drawable.ms_home, // 60 Home — house.fill
        Res.drawable.ms_star, // 61 Star — star.fill
        Res.drawable.ms_pets, // 62 Tux — pawprint.fill
        Res.drawable.ms_eco, // 63 Feather — leaf.fill
        Res.drawable.ms_phone_iphone, // 64 Apple — applelogo (Apple's logo can't be used; a phone instead)
        Res.drawable.ms_public, // 65 Wiki — w.circle.fill
        Res.drawable.ms_monetization_on, // 66 Money — dollarsign.circle.fill
        Res.drawable.ms_verified, // 67 Certificate — checkmark.seal.fill
        Res.drawable.ms_smartphone, // 68 BlackBerry — candybarphone
    )

    /** How many standard icons there are (ids 0 until count). */
    val count: Int get() = icons.size

    fun forId(id: Int): DrawableResource = icons.getOrElse(id) { icons[0] }
}

/**
 * An entry or group icon on a rounded tile, like `KeePassIconView` on iPhone: an orange symbol on
 * slate in light mode, slate on orange in dark mode. Custom icons keep a neutral backdrop.
 */
@Composable
fun KeePassIcon(iconId: Int, customIcon: CustomIcon?, size: Dp = 28.dp, dimmed: Boolean = false) {
    val c = SK.colors
    val image: ImageBitmap? = remember(customIcon) {
        customIcon?.let { icon ->
            try {
                org.jetbrains.skia.Image.makeFromEncoded(icon.data).toComposeImageBitmap()
            } catch (_: Exception) {
                null
            }
        }
    }
    val shape = RoundedCornerShape(size * 0.26f)
    Box(
        Modifier.size(size).alpha(if (dimmed) 0.45f else 1f)
            .background(if (image != null) c.text.copy(alpha = 0.06f) else c.iconTile, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(image, contentDescription = null, modifier = Modifier.size(size * 0.78f))
        } else {
            Icon(painterResource(KeePassIcons.forId(iconId)), contentDescription = null, tint = c.iconSymbol,
                modifier = Modifier.size(size * 0.6f))
        }
    }
}
