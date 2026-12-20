// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import io.github.soloincode.savekey.desktop.resources.ok
import io.github.soloincode.savekey.desktop.resources.open_privacy_settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.EntryDraft
import io.github.soloincode.savekey.core.KPGroup
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.DatabaseRef
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.database_top_group
import io.github.soloincode.savekey.desktop.resources.clear_search
import io.github.soloincode.savekey.desktop.resources.delete
import io.github.soloincode.savekey.desktop.resources.delete_entry_permanent
import io.github.soloincode.savekey.desktop.resources.delete_entry_title
import io.github.soloincode.savekey.desktop.resources.delete_entry_to_bin
import io.github.soloincode.savekey.desktop.resources.delete_group_permanent
import io.github.soloincode.savekey.desktop.resources.delete_group_title
import io.github.soloincode.savekey.desktop.resources.delete_group_to_bin
import io.github.soloincode.savekey.desktop.resources.discard_changes
import io.github.soloincode.savekey.desktop.resources.discard_changes_title
import io.github.soloincode.savekey.desktop.resources.edit
import io.github.soloincode.savekey.desktop.resources.edit_entry
import io.github.soloincode.savekey.desktop.resources.empty_recycle_bin
import io.github.soloincode.savekey.desktop.resources.empty_recycle_bin_text
import io.github.soloincode.savekey.desktop.resources.empty_recycle_bin_title
import io.github.soloincode.savekey.desktop.resources.entries
import io.github.soloincode.savekey.desktop.resources.group_name
import io.github.soloincode.savekey.desktop.resources.groups
import io.github.soloincode.savekey.desktop.resources.keep_editing
import io.github.soloincode.savekey.desktop.resources.lock
import io.github.soloincode.savekey.desktop.resources.n_results
import io.github.soloincode.savekey.desktop.resources.new_entry
import io.github.soloincode.savekey.desktop.resources.new_group
import io.github.soloincode.savekey.desktop.resources.no_matching_entries
import io.github.soloincode.savekey.desktop.resources.no_title
import io.github.soloincode.savekey.desktop.resources.one_result
import io.github.soloincode.savekey.desktop.resources.recycle_bin_is_empty
import io.github.soloincode.savekey.desktop.resources.save
import io.github.soloincode.savekey.desktop.resources.search_all_entries
import io.github.soloincode.savekey.desktop.resources.settings
import io.github.soloincode.savekey.desktop.resources.this_group_is_empty
import io.github.soloincode.savekey.desktop.resources.unnamed
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.OTPConfig
import io.github.soloincode.savekey.core.PaymentCard
import io.github.soloincode.savekey.core.SpecialFolder
import io.github.soloincode.savekey.desktop.resources.generator
import io.github.soloincode.savekey.desktop.resources.one_time_code
import io.github.soloincode.savekey.desktop.resources.password
import io.github.soloincode.savekey.desktop.resources.username
import io.github.soloincode.savekey.desktop.resources.database_settings
import io.github.soloincode.savekey.desktop.resources.copy_of
import io.github.soloincode.savekey.desktop.resources.previous_version
import io.github.soloincode.savekey.desktop.resources.restore
import io.github.soloincode.savekey.desktop.resources.restore_version_title
import io.github.soloincode.savekey.desktop.resources.restore_version_text
import io.github.soloincode.savekey.desktop.resources.duplicate
import io.github.soloincode.savekey.desktop.resources.move
import io.github.soloincode.savekey.desktop.resources.move_to
import io.github.soloincode.savekey.desktop.resources.done
import io.github.soloincode.savekey.desktop.resources.new_note
import io.github.soloincode.savekey.desktop.resources.new_note_in_notes
import io.github.soloincode.savekey.desktop.resources.no_notes_yet
import io.github.soloincode.savekey.desktop.resources.notes
import io.github.soloincode.savekey.desktop.resources.edit_note
import io.github.soloincode.savekey.desktop.data.CardForm
import io.github.soloincode.savekey.desktop.resources.group_banking
import io.github.soloincode.savekey.desktop.resources.card_word
import io.github.soloincode.savekey.desktop.resources.new_card
import io.github.soloincode.savekey.desktop.resources.new_card_in_banking
import io.github.soloincode.savekey.desktop.resources.edit_card
import io.github.soloincode.savekey.desktop.resources.edit_all_fields
import io.github.soloincode.savekey.desktop.resources.edit_group
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence
import io.github.soloincode.savekey.desktop.data.AutoTyper
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import io.github.soloincode.savekey.desktop.resources.auto_type
import io.github.soloincode.savekey.desktop.resources.auto_type_not_allowed
import io.github.soloincode.savekey.desktop.resources.auto_type_not_allowed_mac
import io.github.soloincode.savekey.desktop.resources.auto_type_not_allowed_mac_app
import io.github.soloincode.savekey.desktop.resources.auto_type_stopped_mac
import io.github.soloincode.savekey.desktop.data.MacAutoTyper
import io.github.soloincode.savekey.desktop.resources.auto_type_unavailable
import io.github.soloincode.savekey.desktop.resources.fill
import io.github.soloincode.savekey.desktop.resources.fill_password
import io.github.soloincode.savekey.desktop.resources.fill_username
import io.github.soloincode.savekey.desktop.resources.recycle_bin
import java.util.UUID
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import io.github.soloincode.savekey.desktop.data.AutoTypeChoice
import io.github.soloincode.savekey.desktop.resources.more
import io.github.soloincode.savekey.desktop.resources.fill_password_next
import io.github.soloincode.savekey.desktop.resources.start_again
import io.github.soloincode.savekey.desktop.resources.two_pages_title
import io.github.soloincode.savekey.desktop.resources.two_pages_text
import io.github.soloincode.savekey.desktop.resources.two_pages_yes
import io.github.soloincode.savekey.desktop.resources.not_now

/** What the right pane is editing: an existing entry, or a new one in a group. */
private sealed interface Editing {
    data class Entry(val uuid: UUID) : Editing
    /** A new entry, or a new secure note ([note]: it goes into the Notes folder, created if needed). */
    data class New(val group: UUID, val note: Boolean = false) : Editing
    /** A payment card: an existing one ([uuid]), or a new one in [group] (the Banking folder when null). */
    data class Card(val uuid: UUID?, val group: UUID?) : Editing
}

/** A question waiting for an answer. */
private sealed interface Ask {
    data class DeleteEntry(val uuid: UUID) : Ask
    data class DeleteGroup(val uuid: UUID) : Ask
    data object EmptyBin : Ask
    data class NewGroup(val parent: UUID) : Ask
    data class EditGroup(val uuid: UUID) : Ask
    class Discard(val then: () -> Unit) : Ask
    /** After Fill username, then Fill password on the same entry: fill it in two steps from now on? */
    data class TwoPages(val uuid: UUID) : Ask
}

/** The open database: groups, the entries of the chosen group (or of a search), and an entry. */
@Composable
fun DatabaseScreen(state: AppState, ref: DatabaseRef, db: Database) {
    @Suppress("UNUSED_VARIABLE") val changes = state.changes // read so every change redraws this screen
    var groupId by remember(db) { mutableStateOf(db.root.uuid) }
    var entryId by remember(db) { mutableStateOf<UUID?>(null) }
    var query by remember(db) { mutableStateOf("") }
    var editing by remember(db) { mutableStateOf<Editing?>(null) }
    var original by remember(db) { mutableStateOf<EntryDraft?>(null) }
    var draft by remember(db) { mutableStateOf<EntryDraft?>(null) }
    // How Fill types the entry being edited (Desktop only, beside the shared editor's draft).
    var autoTypeOriginal by remember(db) { mutableStateOf<AutoTypeChoice?>(null) }
    var autoTypeDraft by remember(db) { mutableStateOf<AutoTypeChoice?>(null) }
    var cardOriginal by remember(db) { mutableStateOf<CardForm?>(null) }
    var cardForm by remember(db) { mutableStateOf<CardForm?>(null) }
    var ask by remember(db) { mutableStateOf<Ask?>(null) }
    val group = db.group(groupId) ?: db.root
    val searching = query.isNotBlank()
    val entries = if (searching) db.search(query) else state.settings.sort(group.entries)
    val entry = entryId?.let { db.entry(it) }
    val writable = state.isWritable

    var generating by remember { mutableStateOf(false) }
    var showingDbSettings by remember(db) { mutableStateOf(false) }
    // The Notes folder, as on iPhone: its entries are secure notes.
    val notesName = stringResource(Res.string.notes)
    val inNotes = SpecialFolder.NOTES.contains(group, db, notesName)
    fun isNote(e: KPEntry) = PaymentCard.from(e) == null && SpecialFolder.NOTES.contains(e, db, notesName)

    // Auto-type: where the desktop offers it (Wayland's portal, X11, Windows, macOS).
    val autoTypeHere by produceState(false) { value = withContext(Dispatchers.IO) { state.autoTyper.isAvailable() } }
    // A message after auto-type, with the app it names (macOS: the app SaveKey may not control).
    var autoTypeMessage by remember { mutableStateOf<Pair<StringResource, String?>?>(null) }
    val autoTypeScope = rememberCoroutineScope()
    val autoTypeShortcut = if (System.getProperty("os.name").orEmpty().startsWith("Mac")) "⌘⇧V" else "Ctrl+Shift+V"
    fun autoTypeProblem(result: AutoTyper.Result): Pair<StringResource, String?> {
        val mac = state.autoTyper as? MacAutoTyper
        return when {
            result == AutoTyper.Result.NOT_ALLOWED && mac?.refusedApp != null -> Res.string.auto_type_not_allowed_mac_app to mac.refusedApp
            result == AutoTyper.Result.NOT_ALLOWED && mac != null -> Res.string.auto_type_not_allowed_mac to null
            result == AutoTyper.Result.NOT_ALLOWED -> Res.string.auto_type_not_allowed to null
            result == AutoTyper.Result.STOPPED -> Res.string.auto_type_stopped_mac to null
            else -> Res.string.auto_type_unavailable to null
        }
    }
    /** Types the entry's sequence, or [only] (its username or password alone) into the app used before SaveKey. */
    fun autoType(e: KPEntry, only: String? = null, onTyped: () -> Unit = {}) {
        val sequence = AutoTypeSequence.sequenceFor(e)?.let { only ?: it } ?: return
        // The values as they are now; typed after SaveKey's window is out of the way.
        val actions = AutoTypeSequence.actions(sequence, e)
        autoTypeScope.launch {
            val ready = withContext(Dispatchers.IO) { state.autoTyper.prepare() }
            if (ready != AutoTyper.Result.OK) {
                autoTypeMessage = autoTypeProblem(ready)
                return@launch
            }
            // On macOS SaveKey's helper hides SaveKey itself (a minimized window would leave SaveKey
            // the app in front, with the keyboard); elsewhere the window is minimized here.
            if (!state.autoTyper.hidesSaveKey) {
                state.minimizeWindow()
                delay(700)
            }
            val typed = withContext(Dispatchers.IO) {
                // Closed after each use: GNOME shows a "remote control" mark while it is open; the
                // desktop's remembered permission makes the next one silent.
                state.autoTyper.type(actions).also { state.autoTyper.close() }
            }
            if (typed != AutoTyper.Result.OK) {
                // SaveKey's window is out of the way: bring it back, or the message would go unseen.
                state.bringToFront()
                autoTypeMessage = autoTypeProblem(typed)
            } else {
                onTyped()
            }
        }
    }

    // A two-page entry whose username was typed: its next Fill types the password (for 5 minutes,
    // until another entry is chosen, or Start again).
    var passwordNext by remember(db) { mutableStateOf<UUID?>(null) }
    LaunchedEffect(entryId) { if (passwordNext != entryId) passwordNext = null }
    LaunchedEffect(passwordNext) { if (passwordNext != null) { delay(5 * 60_000L); passwordNext = null } }
    // Fill username, then Fill password, on the same entry: SaveKey offers to remember two pages
    // for it (once per entry while the database is open).
    var usernameAlone by remember(db) { mutableStateOf<Pair<UUID, Long>?>(null) }
    val notAskedAgain = remember(db) { mutableSetOf<UUID>() }

    /** Fill: the whole sequence, or for a two-page entry the username first and the password at the next press. */
    fun fill(e: KPEntry) {
        if (AutoTypeChoice.of(e).mode != AutoTypeChoice.Mode.TWO_PAGES) return autoType(e)
        if (passwordNext == e.uuid || e.userName.isEmpty()) {
            autoType(e, AutoTypeSequence.passwordOnly(true)) { passwordNext = null }
        } else {
            autoType(e, AutoTypeSequence.usernameOnly(true)) { if (e.password.isNotEmpty()) passwordNext = e.uuid }
        }
    }

    /** "More": the username or the password alone, then Enter if Settings says so. */
    fun fillOne(e: KPEntry, username: Boolean) {
        val enter = state.settings.enterAfterFillOne
        if (username) {
            autoType(e, AutoTypeSequence.usernameOnly(enter)) { usernameAlone = e.uuid to System.currentTimeMillis() }
        } else {
            autoType(e, AutoTypeSequence.passwordOnly(enter)) {
                val u = usernameAlone
                usernameAlone = null
                val recent = u != null && u.first == e.uuid && System.currentTimeMillis() - u.second < 5 * 60_000L
                if (recent && state.isWritable && e.uuid !in notAskedAgain &&
                    AutoTypeChoice.of(e).mode == AutoTypeChoice.Mode.ONE_PAGE && ask == null && editing == null) {
                    state.bringToFront()
                    ask = Ask.TwoPages(e.uuid)
                }
            }
        }
    }
    // The Banking folder: new cards go there, as on iPhone.
    val bankingName = stringResource(Res.string.group_banking)
    val cardWord = stringResource(Res.string.card_word)
    val inBanking = SpecialFolder.BANKING.contains(group, db, bankingName)
    // A previous version of the selected entry, shown read-only (with Restore) instead of the entry.
    var shownVersion by remember(db) { mutableStateOf<KPEntry?>(null) }
    var movingEntry by remember(db) { mutableStateOf<UUID?>(null) }
    var movingGroup by remember(db) { mutableStateOf<UUID?>(null) }
    var restoring by remember(db) { mutableStateOf(false) }
    val copyOf = stringResource(Res.string.copy_of, "%s")
    val search = remember { FocusRequester() }
    val passwordLabel = stringResource(Res.string.password)
    val usernameLabel = stringResource(Res.string.username)
    val otpLabel = stringResource(Res.string.one_time_code)

    SideEffect { state.editing = editing != null }
    // Changes saved elsewhere (another device, a sync app) are looked for every few seconds.
    LaunchedEffect(db) {
        while (true) {
            delay(3000)
            state.saver.check(paused = state.editing)
        }
    }

    /** Leaves the editor first, asking if there are unsaved changes. */
    fun leaving(then: () -> Unit) {
        shownVersion = null
        val d = draft
        val o = original
        val f = cardForm
        val fo = cardOriginal
        val unsaved = (d != null && o != null && (!d.sameAs(o) || autoTypeDraft != autoTypeOriginal)) ||
            (f != null && fo != null && !f.sameAs(fo))
        if (editing != null && unsaved) {
            ask = Ask.Discard { editing = null; draft = null; cardForm = null; then() }
        } else {
            editing = null
            draft = null
            cardForm = null
            then()
        }
    }

    fun startEditing(target: Editing, start: EntryDraft) {
        editing = target
        original = start
        draft = start
        val choice = (target as? Editing.Entry)?.let { db.entry(it.uuid) }?.let(AutoTypeChoice::of)
            ?: AutoTypeChoice(AutoTypeChoice.Mode.ONE_PAGE)
        autoTypeOriginal = choice
        autoTypeDraft = choice
    }

    fun startCard(target: Editing.Card) {
        val form = CardForm.of(target.uuid?.let { db.entry(it) })
        editing = target
        cardOriginal = form
        cardForm = form
    }

    fun saveCard() {
        val target = editing as? Editing.Card ?: return
        val form = cardForm ?: return
        val existing = target.uuid?.let { db.entry(it) }
        if (existing != null && cardOriginal?.let(form::sameAs) == true) {
            editing = null
            cardForm = null
            return
        }
        val saved = form.save(existing, target.group?.let { db.group(it) }, db, bankingName, cardWord)
        entryId = saved.uuid
        // A card made elsewhere: show it where it went, in the Banking folder.
        saved.parent?.let { if (it !== group) groupId = it.uuid }
        editing = null
        cardForm = null
        state.commit()
    }

    /** The editor's auto-type choice, written only if it changed (other apps' settings stay as they are). */
    fun applyAutoType(e: KPEntry) {
        val choice = autoTypeDraft ?: return
        if (choice != AutoTypeChoice.of(e)) choice.applyTo(e)
    }

    fun saveDraft() {
        val d = draft ?: return
        when (val target = editing) {
            is Editing.Entry -> db.entry(target.uuid)?.let { d.saveEdit(it, db); applyAutoType(it) }
            is Editing.New -> {
                val group = db.group(target.group) ?: db.root
                val into = if (target.note && !SpecialFolder.NOTES.contains(group, db, notesName)) {
                    SpecialFolder.NOTES.findOrCreate(db, notesName)
                } else {
                    group
                }
                entryId = d.saveNew(into, db).also(::applyAutoType).uuid
                // A note made elsewhere: show it where it went, in the Notes folder.
                if (into !== group) groupId = into.uuid
            }
            is Editing.Card, null -> return
        }
        editing = null
        draft = null
        state.commit()
    }

    /** HOTP: the next code; the counter is saved, keeping the previous version in the history, as on iPhone. */
    fun advanceOtp(e: KPEntry) {
        val otp = OTPConfig.from(e) ?: return
        e.backupToHistory(db.meta.historyMaxItems, db.meta.historyMaxSize)
        otp.advanced().applyTo(e)
        e.times.touch(modified = true)
        state.commit()
    }

    fun shortcut(s: Shortcut): Boolean {
        val e = entry
        if (ask != null || generating) return false
        if (showingDbSettings) {
            if (s != Shortcut.Lock) return false
            state.lock()
            return true
        }
        if (editing != null) {
            when (s) {
                Shortcut.Escape -> leaving {}
                Shortcut.Lock -> state.lock()
                else -> return false
            }
            return true
        }
        when (s) {
            Shortcut.Search -> search.requestFocus()
            Shortcut.Escape -> if (searching) query = "" else return false
            Shortcut.Lock -> state.lock()
            Shortcut.Generator -> generating = true
            Shortcut.NewEntry -> when {
                !writable || searching || db.isInRecycleBin(group) -> return false
                inNotes -> startEditing(Editing.New(group.uuid, note = true), newNoteDraft(db))
                else -> startEditing(Editing.New(group.uuid), EntryDraft.new(db))
            }
            Shortcut.AutoType -> if (e != null && autoTypeHere && AutoTypeSequence.sequenceFor(e) != null) fill(e) else return false
            Shortcut.EditEntry -> when {
                !writable || e == null -> return false
                PaymentCard.from(e) != null -> startCard(Editing.Card(e.uuid, null))
                else -> startEditing(Editing.Entry(e.uuid), EntryDraft.of(e))
            }
            Shortcut.CopyUsername -> if (e != null && e.userName.isNotEmpty()) state.clipboard.copy(e.userName, usernameLabel) else return false
            Shortcut.CopyPassword -> if (e != null && e.password.isNotEmpty()) state.clipboard.copy(e.password, passwordLabel) else return false
            Shortcut.CopyOtp -> OTPConfig.from(e ?: return false)?.let { state.clipboard.copy(it.code(), otpLabel) } ?: return false
            Shortcut.OpenUrl -> if (e != null && e.url.isNotEmpty()) openInBrowser(e.url) else return false
        }
        return true
    }
    // Registered once; always calls the latest handler, which sees the screen as it is now.
    val handler = rememberUpdatedState<(Shortcut) -> Boolean> { shortcut(it) }
    DisposableEffect(state) {
        state.shortcuts = { ev -> shortcutOf(ev)?.let { handler.value(it) } ?: false }
        onDispose { state.shortcuts = null }
    }

    if (showingDbSettings) {
        DatabaseSettingsScreen(state, ref, db, onClose = { showingDbSettings = false })
        return
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(db.meta.databaseName.ifBlank { ref.displayName }, style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            OutlinedTextField(
                value = query,
                onValueChange = { q -> leaving { query = q; entryId = null } },
                placeholder = { Text(stringResource(Res.string.search_all_entries)) },
                singleLine = true,
                trailingIcon = if (searching) {
                    { TextButton(onClick = { query = "" }) { Text(stringResource(Res.string.clear_search)) } }
                } else null,
                modifier = Modifier.width(360.dp).focusRequester(search).testTag("search"),
            )
            Spacer(Modifier.width(12.dp))
            TextButton(onClick = { leaving { showingDbSettings = true } }, modifier = Modifier.testTag("database settings")) {
                Text(stringResource(Res.string.database_settings))
            }
            TextButton(onClick = { generating = true }) { Text(stringResource(Res.string.generator)) }
            TextButton(onClick = { leaving { state.showingSettings = true } }) { Text(stringResource(Res.string.settings)) }
            TextButton(onClick = { state.lock() }) { Text(stringResource(Res.string.lock)) }
        }
        SaveBar(state)
        ConflictCopies(state)
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Pane(stringResource(Res.string.groups), Modifier.width(240.dp)) {
                val rows = flatten(db.root, 0, hide = db.recycleBin.takeUnless { state.settings.showRecycleBin })
                LazyColumn(Modifier.weight(1f)) {
                    items(rows, key = { it.first.uuid }) { (g, depth) ->
                        ListRow(selected = !searching && g.uuid == group.uuid,
                            onClick = { leaving { groupId = g.uuid; query = ""; entryId = null } }) {
                            Row(Modifier.padding(start = (depth * 16).dp), verticalAlignment = Alignment.CenterVertically) {
                                KeePassIcon(g.iconID, db.meta.customIcon(g.customIconUUID), size = 22.dp)
                                Spacer(Modifier.width(8.dp))
                                // Light: the regular weight looked bold beside the entries (owner's draft).
                                Text(groupName(g, db), fontWeight = FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if (writable && !searching) {
                    // Wraps onto a second line: the sidebar is narrow, and some languages are long.
                    FlowRow(Modifier.padding(horizontal = 8.dp)) {
                        TextButton(onClick = { ask = Ask.NewGroup(group.uuid) }) { Text(stringResource(Res.string.new_group)) }
                        if (group !== db.root && group !== db.recycleBin) {
                            TextButton(onClick = { ask = Ask.EditGroup(group.uuid) }, modifier = Modifier.testTag("edit group")) {
                                Text(stringResource(Res.string.edit_group))
                            }
                            TextButton(onClick = { movingGroup = group.uuid }, modifier = Modifier.testTag("move group")) {
                                Text(stringResource(Res.string.move) + "…")
                            }
                            TextButton(onClick = { ask = Ask.DeleteGroup(group.uuid) }) {
                                Text(stringResource(Res.string.delete), color = SK.colors.red)
                            }
                        }
                        if (group === db.recycleBin && (group.entries.isNotEmpty() || group.groups.isNotEmpty())) {
                            TextButton(onClick = { ask = Ask.EmptyBin }) {
                                Text(stringResource(Res.string.empty_recycle_bin), color = SK.colors.red)
                            }
                        }
                    }
                }
            }
            VerticalDivider(color = SK.colors.separator)
            val title = if (searching) {
                if (entries.size == 1) stringResource(Res.string.one_result) else stringResource(Res.string.n_results, entries.size)
            } else stringResource(Res.string.entries)
            Pane(title, Modifier.width(320.dp)) {
                if (entries.isEmpty()) {
                    val empty = when {
                        searching -> Res.string.no_matching_entries
                        db.isInRecycleBin(group) -> Res.string.recycle_bin_is_empty
                        inNotes -> Res.string.no_notes_yet
                        else -> Res.string.this_group_is_empty
                    }
                    Text(stringResource(empty), color = SK.colors.secondaryText, modifier = Modifier.padding(16.dp).weight(1f))
                } else {
                    LazyColumn(Modifier.weight(1f).testTag("entries")) {
                        items(entries, key = { it.uuid }) { e ->
                            ListRow(selected = e.uuid == entryId, onClick = { leaving { entryId = e.uuid } }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    // Expired entries are dimmed, as on iPhone.
                                    EntryIcon(e, db.meta.customIcon(e.customIconUUID), size = 30.dp, dimmed = e.times.isExpired)
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(e.title.ifBlank { stringResource(Res.string.no_title) }, fontWeight = FontWeight.Medium,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        // A note without a username shows when it changed (its text stays private), as on iPhone.
                                        // A card shows its brand, last digits and expiry.
                                        val card = PaymentCard.from(e)
                                        val second = when {
                                            card != null -> cardSummary(card)
                                            e.userName.isBlank() && isNote(e) -> formatDay(e.times.lastModification)
                                            else -> e.userName
                                        }
                                        if (second.isNotBlank()) {
                                            Text(second, color = SK.colors.secondaryText, style = MaterialTheme.typography.bodySmall,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (writable && !searching && !db.isInRecycleBin(group)) {
                    // As on iPhone: in the Notes folder, new notes; in Banking, cards first; elsewhere, entries,
                    // and cards and notes that go into their folders.
                    val newNote = { leaving { startEditing(Editing.New(group.uuid, note = true), newNoteDraft(db)) } }
                    val newCard = { leaving { startCard(Editing.Card(null, if (inBanking) group.uuid else null)) } }
                    val newEntry = { leaving { startEditing(Editing.New(group.uuid), EntryDraft.new(db)) } }
                    Column(Modifier.padding(horizontal = 8.dp)) {
                        if (inNotes) {
                            TextButton(onClick = newNote, modifier = Modifier.testTag("new note")) { Text(stringResource(Res.string.new_note)) }
                        } else {
                            if (inBanking) {
                                TextButton(onClick = newCard, modifier = Modifier.testTag("new card")) { Text(stringResource(Res.string.new_card)) }
                            }
                            TextButton(onClick = newEntry, modifier = Modifier.testTag("new entry")) { Text(stringResource(Res.string.new_entry)) }
                            if (!inBanking) {
                                TextButton(onClick = newCard, modifier = Modifier.testTag("new card")) {
                                    Text(stringResource(Res.string.new_card_in_banking))
                                }
                            }
                            TextButton(onClick = newNote, modifier = Modifier.testTag("new note")) {
                                Text(stringResource(Res.string.new_note_in_notes))
                            }
                        }
                    }
                }
            }
            VerticalDivider(color = SK.colors.separator)
            Box(Modifier.weight(1f).fillMaxHeight()) {
                val d = draft
                val target = editing
                val form = cardForm
                if (target is Editing.Card && form != null) {
                    CardEditor(
                        heading = stringResource(if (target.uuid == null) Res.string.new_card else Res.string.edit_card),
                        form = form,
                        // Where a new card goes: the Banking folder (or the group in it).
                        savedIn = if (target.uuid != null) null else target.group?.let { db.group(it)?.name }
                            ?: SpecialFolder.BANKING.find(db, bankingName)?.name ?: bankingName,
                        onChange = { cardForm = it },
                        onSave = ::saveCard,
                        onCancel = { leaving {} },
                    )
                } else if (target != null && d != null) {
                    val editedEntry = (target as? Editing.Entry)?.let { db.entry(it.uuid) }
                    val note = if (target is Editing.New) target.note else editedEntry?.let(::isNote) == true
                    // A note shows the login and the one-time password only if it already has them.
                    val o = original
                    // Where a new note goes: the selected group inside Notes, otherwise the Notes folder.
                    val noteSavedIn = when {
                        target !is Editing.New || !target.note -> null
                        inNotes -> group.name
                        else -> SpecialFolder.NOTES.find(db, notesName)?.name ?: notesName
                    }
                    EntryEditor(
                        state = state,
                        showByDefault = state.settings.showPasswordsByDefault,
                        note = note,
                        showsCredentials = !note || (o != null && (o.userName.isNotEmpty() || o.password.isNotEmpty() || o.url.isNotEmpty())),
                        showsOtp = !note || o?.otp != null,
                        savedIn = noteSavedIn,
                        heading = stringResource(
                            when {
                                note -> if (target is Editing.New) Res.string.new_note else Res.string.edit_note
                                else -> if (target is Editing.New) Res.string.new_entry else Res.string.edit_entry
                            },
                        ),
                        draft = d,
                        onChange = { draft = it },
                        // How Fill types it: for entries (not notes), where this desktop can type.
                        autoType = autoTypeDraft.takeIf { !note && autoTypeHere },
                        onAutoTypeChange = { autoTypeDraft = it },
                        onSave = ::saveDraft,
                        onCancel = { leaving {} },
                    )
                } else if (entry != null) {
                    Column {
                        val previous = shownVersion?.takeIf { v -> entry.history.any { it === v } }
                        if (previous != null) {
                            Row(Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(Res.string.previous_version), style = MaterialTheme.typography.titleMedium,
                                    color = SK.colors.secondaryText, modifier = Modifier.padding(start = 12.dp).weight(1f))
                                if (writable) {
                                    TextButton(onClick = { restoring = true }, modifier = Modifier.testTag("restore")) {
                                        Text(stringResource(Res.string.restore))
                                    }
                                }
                                TextButton(onClick = { shownVersion = null }, modifier = Modifier.testTag("current version")) {
                                    Text(stringResource(Res.string.done))
                                }
                            }
                            EntryDetails(previous, db.meta.customIcon(previous.customIconUUID), state.changes, state.clipboard,
                                state.settings.showPasswordsByDefault)
                        } else {
                            val canAutoType = autoTypeHere && AutoTypeSequence.sequenceFor(entry) != null
                            // "Fill": types into the app used before SaveKey (auto-type, as KeePassXC does; also
                            // when read-only), with its shortcut beside it for those who prefer the keyboard.
                            if (canAutoType) {
                                val secondStep = passwordNext == entry.uuid
                                Row(Modifier.padding(start = 24.dp, top = 12.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    SKButton(onClick = { fill(entry) }, modifier = Modifier.testTag("auto-type")) {
                                        Text(stringResource(if (secondStep) Res.string.fill_password else Res.string.fill))
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Text(autoTypeShortcut, color = SK.colors.secondaryText, style = MaterialTheme.typography.bodySmall)
                                    // The username or the password alone, for the odd page that asks for one of them:
                                    // in a small menu, so Fill stays the one main button.
                                    if (!secondStep && (entry.userName.isNotEmpty() || entry.password.isNotEmpty())) {
                                        Spacer(Modifier.width(8.dp))
                                        var more by remember { mutableStateOf(false) }
                                        Box {
                                            TextButton(onClick = { more = true }, modifier = Modifier.testTag("fill more")) {
                                                Text(stringResource(Res.string.more) + "  ▾")
                                            }
                                            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                                                if (entry.userName.isNotEmpty()) {
                                                    DropdownMenuItem(text = { Text(stringResource(Res.string.fill_username)) },
                                                        onClick = { more = false; fillOne(entry, username = true) },
                                                        modifier = Modifier.testTag("fill username"))
                                                }
                                                if (entry.password.isNotEmpty()) {
                                                    DropdownMenuItem(text = { Text(stringResource(Res.string.fill_password)) },
                                                        onClick = { more = false; fillOne(entry, username = false) },
                                                        modifier = Modifier.testTag("fill password"))
                                                }
                                            }
                                        }
                                    }
                                }
                                // A two-page login, halfway: what to do next, and a way back.
                                if (secondStep) {
                                    Row(Modifier.padding(start = 28.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(stringResource(Res.string.fill_password_next), color = SK.colors.secondaryText,
                                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f, fill = false))
                                        TextButton(onClick = { passwordNext = null }, modifier = Modifier.testTag("fill start again")) {
                                            Text(stringResource(Res.string.start_again))
                                        }
                                    }
                                }
                            }
                            if (writable) {
                                FlowRow(Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp)) {
                                    val isCard = PaymentCard.from(entry) != null
                                    TextButton(onClick = {
                                        if (isCard) startCard(Editing.Card(entry.uuid, null)) else startEditing(Editing.Entry(entry.uuid), EntryDraft.of(entry))
                                    }, modifier = Modifier.testTag("edit entry")) { Text(stringResource(Res.string.edit)) }
                                    // A card can also be edited as an ordinary entry, with all its fields, as on iPhone.
                                    if (isCard) {
                                        TextButton(onClick = { startEditing(Editing.Entry(entry.uuid), EntryDraft.of(entry)) },
                                            modifier = Modifier.testTag("edit all fields")) { Text(stringResource(Res.string.edit_all_fields)) }
                                    }
                                    TextButton(onClick = {
                                        // As on iPhone: "Title (copy)" in the same group, without the history.
                                        val parent = entry.parent ?: db.root
                                        val copy = entry.duplicate(copyOf.replace("%s", entry.title))
                                        parent.add(copy)
                                        entryId = copy.uuid
                                        state.commit()
                                    }, modifier = Modifier.testTag("duplicate entry")) { Text(stringResource(Res.string.duplicate)) }
                                    TextButton(onClick = { movingEntry = entry.uuid }, modifier = Modifier.testTag("move entry")) {
                                        Text(stringResource(Res.string.move) + "…")
                                    }
                                    TextButton(onClick = { ask = Ask.DeleteEntry(entry.uuid) }, modifier = Modifier.testTag("delete entry")) {
                                        Text(stringResource(Res.string.delete), color = SK.colors.red)
                                    }
                                }
                            }
                            EntryDetails(entry, db.meta.customIcon(entry.customIconUUID), state.changes, state.clipboard, state.settings.showPasswordsByDefault,
                                isNote = isNote(entry),
                                onAdvanceOtp = if (writable) ({ advanceOtp(entry) }) else null,
                                onShowVersion = { shownVersion = it },
                                onDeleteVersion = if (writable) ({ v ->
                                    entry.history.remove(v)
                                    state.commit()
                                }) else null)
                        }
                    }
                }
            }
        }
        ClipboardBar(state.clipboard)
    }

    if (generating) GeneratorDialog(state.settings.generator, state.clipboard, onDismiss = { generating = false })

    movingEntry?.let { id -> db.entry(id) }?.let { e ->
        GroupPickerDialog(db, stringResource(Res.string.move_to), current = e.parent, allowed = { true }, onDismiss = { movingEntry = null }) { target ->
            movingEntry = null
            if (target !== e.parent) {
                db.move(e, target)
                state.commit()
            }
        }
    }
    movingGroup?.let { id -> db.group(id) }?.let { g ->
        GroupPickerDialog(db, stringResource(Res.string.move_to), current = g.parent, allowed = { it !== g && !it.isDescendantOf(g) },
            onDismiss = { movingGroup = null }) { target ->
            movingGroup = null
            if (target !== g.parent && db.move(g, target)) state.commit()
        }
    }
    if (restoring) {
        val e = entry
        val previous = shownVersion
        if (e != null && previous != null) {
            ConfirmDialog(
                stringResource(Res.string.restore_version_title), stringResource(Res.string.restore_version_text),
                stringResource(Res.string.restore), destructive = false,
                onConfirm = {
                    // The current version goes into the history first, as on iPhone.
                    e.backupToHistory(db.meta.historyMaxItems, db.meta.historyMaxSize)
                    e.restore(from = previous)
                    shownVersion = null
                    state.commit()
                },
                onDismiss = { restoring = false },
            )
        } else {
            restoring = false
        }
    }

    when (val a = ask) {
        is Ask.DeleteEntry -> db.entry(a.uuid)?.let { e ->
            val permanent = !db.meta.recycleBinEnabled || db.isInRecycleBin(e)
            ConfirmDialog(
                stringResource(Res.string.delete_entry_title, e.title.ifBlank { stringResource(Res.string.no_title) }),
                stringResource(if (permanent) Res.string.delete_entry_permanent else Res.string.delete_entry_to_bin),
                stringResource(Res.string.delete), destructive = true,
                onConfirm = { db.delete(e); entryId = null; state.commit() },
                onDismiss = { ask = null },
            )
        }
        is Ask.DeleteGroup -> db.group(a.uuid)?.let { g ->
            val permanent = !db.meta.recycleBinEnabled || db.isInRecycleBin(g)
            ConfirmDialog(
                stringResource(Res.string.delete_group_title, groupName(g, db)),
                stringResource(if (permanent) Res.string.delete_group_permanent else Res.string.delete_group_to_bin),
                stringResource(Res.string.delete), destructive = true,
                onConfirm = { groupId = g.parent?.uuid ?: db.root.uuid; db.delete(g); entryId = null; state.commit() },
                onDismiss = { ask = null },
            )
        }
        Ask.EmptyBin -> ConfirmDialog(
            stringResource(Res.string.empty_recycle_bin_title), stringResource(Res.string.empty_recycle_bin_text),
            stringResource(Res.string.empty_recycle_bin), destructive = true,
            onConfirm = { db.emptyRecycleBin(); entryId = null; state.commit() },
            onDismiss = { ask = null },
        )
        is Ask.NewGroup -> GroupDialog(
            stringResource(Res.string.new_group), db, GroupForm(),
            onSave = { form ->
                db.group(a.parent)?.let { parent ->
                    val g = db.createGroup(form.name.trim(), parent)
                    form.applyTo(g)
                    groupId = g.uuid
                    state.commit()
                }
            },
            onDismiss = { ask = null },
        )
        is Ask.EditGroup -> db.group(a.uuid)?.let { g ->
            GroupDialog(
                stringResource(Res.string.edit_group), db, GroupForm.of(g),
                onSave = { form -> form.applyTo(g); state.commit() },
                onDismiss = { ask = null },
            )
        }
        is Ask.TwoPages -> ConfirmDialog(
            stringResource(Res.string.two_pages_title), stringResource(Res.string.two_pages_text), stringResource(Res.string.two_pages_yes),
            destructive = false,
            onConfirm = {
                ask = null
                db.entry(a.uuid)?.let { e ->
                    e.backupToHistory(db.meta.historyMaxItems, db.meta.historyMaxSize)
                    AutoTypeChoice(AutoTypeChoice.Mode.TWO_PAGES).applyTo(e)
                    e.times.touch(modified = true)
                    state.commit()
                }
            },
            onDismiss = { notAskedAgain += a.uuid; ask = null },
            dismiss = stringResource(Res.string.not_now),
        )
        is Ask.Discard -> ConfirmDialog(
            stringResource(Res.string.discard_changes_title), null, stringResource(Res.string.discard_changes), destructive = true,
            onConfirm = a.then, onDismiss = { ask = null }, dismiss = stringResource(Res.string.keep_editing),
        )
        null -> {}
    }
    autoTypeMessage?.let { (message, app) ->
        val typer = state.autoTyper
        val text = if (app != null) stringResource(message, app) else stringResource(message)
        if (typer is MacAutoTyper && (message == Res.string.auto_type_not_allowed_mac || message == Res.string.auto_type_not_allowed_mac_app)) {
            // The Mac's settings page for the permission, one click away.
            AlertDialog(
                onDismissRequest = { autoTypeMessage = null },
                title = { Text(stringResource(Res.string.auto_type)) },
                text = { Text(text) },
                confirmButton = {
                    TextButton(onClick = { autoTypeMessage = null; typer.openPrivacySettings() }, modifier = Modifier.testTag("open privacy settings")) {
                        Text(stringResource(Res.string.open_privacy_settings))
                    }
                },
                dismissButton = { TextButton(onClick = { autoTypeMessage = null }, modifier = Modifier.testTag("ok")) { Text(stringResource(Res.string.ok)) } },
            )
        } else MessageDialog(stringResource(Res.string.auto_type), text, onDismiss = { autoTypeMessage = null })
    }
}

/** The groups as a tree: each group with its depth, children under their parent. */
private fun flatten(group: KPGroup, depth: Int, hide: KPGroup?): List<Pair<KPGroup, Int>> =
    if (group === hide) emptyList() else listOf(group to depth) + group.groups.flatMap { flatten(it, depth + 1, hide) }

/**
 * A group's name. Two are shown in the person's language whatever the file calls them: the top
 * group, "Database" (often "Root" in the file; the database's name is already at the top), and
 * the Recycle Bin (KeePass names it in the language of whoever made it).
 */
@Composable
private fun groupName(g: KPGroup, db: Database): String = when {
    g === db.root -> stringResource(Res.string.database_top_group)
    g === db.recycleBin -> stringResource(Res.string.recycle_bin)
    else -> g.name.ifBlank { stringResource(Res.string.unnamed) }
}

@Composable
private fun Pane(title: String, modifier: Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(modifier.fillMaxHeight()) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = SK.colors.secondaryText,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        content()
    }
}

@Composable
private fun ListRow(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxWidth().background(if (selected) SK.colors.selected else SK.colors.background)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
    ) { content() }
}

/** A new secure note, as on iPhone: no username, the notepad icon. */
private fun newNoteDraft(db: Database) = EntryDraft.new(db).copy(userName = "", iconID = SpecialFolder.NOTES.iconID)
