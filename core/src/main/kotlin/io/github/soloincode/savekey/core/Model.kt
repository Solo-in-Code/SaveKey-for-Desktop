// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/** KeePass stores times with one-second resolution. */
internal fun keepassNow(): Instant = Instant.now().truncatedTo(ChronoUnit.SECONDS)

data class Times(
    var creation: Instant,
    var lastModification: Instant,
    var lastAccess: Instant,
    var expiry: Instant,
    var expires: Boolean,
    var usageCount: Int,
    var locationChanged: Instant,
) {
    val isExpired: Boolean get() = expires && expiry.isBefore(Instant.now())

    fun touch(modified: Boolean) {
        val d = keepassNow()
        lastAccess = d
        if (modified) lastModification = d
    }

    companion object {
        fun now(): Times {
            val d = keepassNow()
            return Times(d, d, d, d, expires = false, usageCount = 0, locationChanged = d)
        }
    }
}

data class EntryField(val key: String, var value: String, var isProtected: Boolean = false)

class Attachment(val name: String, val data: ByteArray, var isProtected: Boolean = false) {
    override fun equals(other: Any?) = other is Attachment && other.name == name &&
        other.data.contentEquals(data) && other.isProtected == isProtected

    override fun hashCode() = 31 * name.hashCode() + data.contentHashCode()
}

data class CustomDataItem(val key: String, val value: String, val lastModified: Instant? = null)

class CustomIcon(
    val uuid: UUID = UUID.randomUUID(),
    val data: ByteArray,
    val name: String? = null,
    val lastModified: Instant? = null,
) {
    override fun equals(other: Any?) = other is CustomIcon && other.uuid == uuid &&
        other.data.contentEquals(data) && other.name == name && other.lastModified == lastModified

    override fun hashCode() = uuid.hashCode()
}

data class DeletedObject(val uuid: UUID, val deletionTime: Instant)

data class MemoryProtection(
    var protectTitle: Boolean = false,
    var protectUserName: Boolean = false,
    var protectPassword: Boolean = true,
    var protectURL: Boolean = false,
    var protectNotes: Boolean = false,
) {
    fun shouldProtect(key: String): Boolean = when (key) {
        KPEntry.TITLE -> protectTitle
        KPEntry.USER_NAME -> protectUserName
        KPEntry.PASSWORD -> protectPassword
        KPEntry.URL -> protectURL
        KPEntry.NOTES -> protectNotes
        else -> false
    }
}

// MARK: - Entry

class KPEntry(var uuid: UUID = UUID.randomUUID()) {
    var iconID: Int = 0
    var customIconUUID: UUID? = null
    var foregroundColor = ""
    var backgroundColor = ""
    var overrideURL = ""
    var tags: List<String> = emptyList()
    var qualityCheck: Boolean? = null
    var previousParentGroup: UUID? = null
    var times: Times = Times.now()
    val fields: MutableList<EntryField> = mutableListOf()
    val attachments: MutableList<Attachment> = mutableListOf()
    var autoType: XNode? = null
    val history: MutableList<KPEntry> = mutableListOf()
    var customData: List<CustomDataItem> = emptyList()
    val unknownChildren: MutableList<XNode> = mutableListOf()
    var parent: KPGroup? = null
        internal set

    fun value(key: String): String = field(key)?.value ?: ""
    fun field(key: String): EntryField? = fields.firstOrNull { it.key == key }

    fun setValue(value: String, key: String, protected: Boolean? = null) {
        val existing = field(key)
        if (existing != null) {
            existing.value = value
            if (protected != null) existing.isProtected = protected
        } else {
            fields.add(EntryField(key, value, protected ?: false))
        }
    }

    fun removeField(key: String) { fields.removeAll { it.key == key } }

    var title: String
        get() = value(TITLE)
        set(v) = setValue(v, TITLE)
    var userName: String
        get() = value(USER_NAME)
        set(v) = setValue(v, USER_NAME)
    var password: String
        get() = value(PASSWORD)
        set(v) = setValue(v, PASSWORD)
    var url: String
        get() = value(URL)
        set(v) = setValue(v, URL)
    var notes: String
        get() = value(NOTES)
        set(v) = setValue(v, NOTES)

    /** Fields other than the five standard ones, in file order. */
    val customFields: List<EntryField> get() = fields.filter { it.key !in STANDARD_KEYS }

    /** Deep copy keeping the same UUID. History is copied too unless [includeHistory] is false. */
    fun copy(includeHistory: Boolean = true): KPEntry {
        val e = KPEntry(uuid)
        e.iconID = iconID
        e.customIconUUID = customIconUUID
        e.foregroundColor = foregroundColor
        e.backgroundColor = backgroundColor
        e.overrideURL = overrideURL
        e.tags = tags
        e.qualityCheck = qualityCheck
        e.previousParentGroup = previousParentGroup
        e.times = times.copy()
        fields.mapTo(e.fields) { it.copy() }
        e.attachments.addAll(attachments)
        e.autoType = autoType?.deepCopy()
        if (includeHistory) history.mapTo(e.history) { it.copy(includeHistory = false) }
        e.customData = customData
        unknownChildren.mapTo(e.unknownChildren) { it.deepCopy() }
        return e
    }

    /**
     * Takes the content and times of another version of this entry (merging). Identity, location
     * and history stay; access time and usage count keep the larger value. As on iPhone.
     */
    internal fun takeContent(other: KPEntry) {
        iconID = other.iconID
        customIconUUID = other.customIconUUID
        foregroundColor = other.foregroundColor
        backgroundColor = other.backgroundColor
        overrideURL = other.overrideURL
        tags = other.tags
        qualityCheck = other.qualityCheck
        fields.clear()
        other.fields.mapTo(fields) { it.copy() }
        attachments.clear()
        attachments.addAll(other.attachments)
        autoType = other.autoType?.deepCopy()
        customData = other.customData
        unknownChildren.clear()
        other.unknownChildren.mapTo(unknownChildren) { it.deepCopy() }
        times.creation = other.times.creation
        times.lastModification = other.times.lastModification
        times.expiry = other.times.expiry
        times.expires = other.times.expires
        times.lastAccess = maxOf(times.lastAccess, other.times.lastAccess)
        times.usageCount = maxOf(times.usageCount, other.times.usageCount)
    }

    /** Becomes an exact copy of [other] (content, times and history), keeping only its own identity. */
    internal fun takeEverything(other: KPEntry) {
        takeContent(other)
        times = other.times.copy()
        previousParentGroup = other.previousParentGroup
        history.clear()
        other.history.mapTo(history) { it.copy(includeHistory = false) }
    }

    /**
     * Copies the content of another entry (not its identity, location or history) and marks this
     * one modified: restoring a previous version, as on iPhone. Back up to history first.
     */
    fun restore(from: KPEntry) {
        iconID = from.iconID
        customIconUUID = from.customIconUUID
        foregroundColor = from.foregroundColor
        backgroundColor = from.backgroundColor
        overrideURL = from.overrideURL
        tags = from.tags
        fields.clear()
        from.fields.mapTo(fields) { it.copy() }
        attachments.clear()
        attachments.addAll(from.attachments)
        autoType = from.autoType?.deepCopy()
        customData = from.customData
        times.expires = from.times.expires
        times.expiry = from.times.expiry
        times.touch(modified = true)
    }

    /**
     * A new entry (new identity, created now, no history) with this entry's content and [title]:
     * "Duplicate", as on iPhone. It is not in any group yet.
     */
    fun duplicate(title: String): KPEntry {
        val dup = KPEntry()
        dup.restore(from = copy(includeHistory = false))
        dup.title = title
        return dup
    }

    /** Records the current state in the history, trimming to [maxItems] (negative = unlimited). */
    fun backupToHistory(maxItems: Int, maxSize: Int = -1) {
        history.add(copy(includeHistory = false))
        truncateHistory(maxItems, maxSize)
    }

    fun truncateHistory(maxItems: Int, maxSize: Int = -1) {
        if (maxItems >= 0) while (history.size > maxItems) history.removeAt(0)
        if (maxSize >= 0) while (history.isNotEmpty() && history.sumOf { it.approximateSize } > maxSize) history.removeAt(0)
    }

    internal val approximateSize: Int
        get() = fields.sumOf { it.key.toByteArray().size + it.value.toByteArray().size } +
            attachments.sumOf { it.data.size } + 128

    /** Group path below the root, joined with " / ". */
    val path: String
        get() {
            val parts = ArrayDeque<String>()
            var g = parent
            while (g != null && g.parent != null) {
                parts.addFirst(g.name)
                g = g.parent
            }
            return parts.joinToString(" / ")
        }

    companion object {
        const val TITLE = "Title"
        const val USER_NAME = "UserName"
        const val PASSWORD = "Password"
        const val URL = "URL"
        const val NOTES = "Notes"
        val STANDARD_KEYS = setOf(TITLE, USER_NAME, PASSWORD, URL, NOTES)
    }
}

// MARK: - Group

class KPGroup(var uuid: UUID = UUID.randomUUID(), var name: String) {
    var notes = ""
    var iconID: Int = 48
    var customIconUUID: UUID? = null
    var times: Times = Times.now()
    var isExpanded = true
    var defaultAutoTypeSequence = ""
    var enableAutoType: Boolean? = null
    var enableSearching: Boolean? = null
    var lastTopVisibleEntry: UUID = ZERO_UUID
    var tags: List<String> = emptyList()
    var previousParentGroup: UUID? = null
    var customData: List<CustomDataItem> = emptyList()
    val unknownChildren: MutableList<XNode> = mutableListOf()
    private val _groups = mutableListOf<KPGroup>()
    private val _entries = mutableListOf<KPEntry>()
    val groups: List<KPGroup> get() = _groups
    val entries: List<KPEntry> get() = _entries
    var parent: KPGroup? = null
        internal set

    fun add(entry: KPEntry) {
        entry.parent?.remove(entry)
        entry.parent = this
        _entries.add(entry)
    }

    fun add(group: KPGroup) {
        group.parent?.remove(group)
        group.parent = this
        _groups.add(group)
    }

    fun remove(entry: KPEntry) {
        _entries.removeAll { it === entry }
        if (entry.parent === this) entry.parent = null
    }

    fun remove(group: KPGroup) {
        _groups.removeAll { it === group }
        if (group.parent === this) group.parent = null
    }

    /** Makes these the group's children, in this order (mirroring another copy). */
    internal fun replaceChildren(groups: List<KPGroup>, entries: List<KPEntry>) {
        for (g in _groups) if (g.parent === this && groups.none { it === g }) g.parent = null
        for (e in _entries) if (e.parent === this && entries.none { it === e }) e.parent = null
        _groups.clear()
        _entries.clear()
        for (g in groups) {
            g.parent?.takeIf { it !== this }?.remove(g)
            g.parent = this
            _groups.add(g)
        }
        for (e in entries) {
            e.parent?.takeIf { it !== this }?.remove(e)
            e.parent = this
            _entries.add(e)
        }
    }

    /** Orders the entries (used by tests and sorting). */
    internal fun sortEntries(comparator: Comparator<KPEntry>) {
        _entries.sortWith(comparator)
    }

    /**
     * Takes the name, notes, icon, times and settings of another version of this group (merging).
     * With [includingLocation] the location fields and the expanded state are copied too.
     */
    internal fun takeProperties(other: KPGroup, includingLocation: Boolean) {
        name = other.name
        notes = other.notes
        iconID = other.iconID
        customIconUUID = other.customIconUUID
        defaultAutoTypeSequence = other.defaultAutoTypeSequence
        enableAutoType = other.enableAutoType
        enableSearching = other.enableSearching
        tags = other.tags
        customData = other.customData
        unknownChildren.clear()
        other.unknownChildren.mapTo(unknownChildren) { it.deepCopy() }
        if (includingLocation) {
            times = other.times.copy()
            previousParentGroup = other.previousParentGroup
            isExpanded = other.isExpanded
            lastTopVisibleEntry = other.lastTopVisibleEntry
        } else {
            val location = times.locationChanged
            val lastAccess = maxOf(times.lastAccess, other.times.lastAccess)
            val usage = maxOf(times.usageCount, other.times.usageCount)
            times = other.times.copy()
            times.locationChanged = location
            times.lastAccess = lastAccess
            times.usageCount = usage
        }
    }

    /** A copy of this group's own properties (same UUID) without entries or subgroups. */
    internal fun copyWithoutChildren(): KPGroup = KPGroup(uuid, name).also { it.takeProperties(this, includingLocation = true) }

    /** All entries in this group and its descendants. */
    val allEntries: List<KPEntry>
        get() = buildList { addAll(_entries); _groups.forEach { addAll(it.allEntries) } }

    /** All descendant groups, depth first. */
    val allGroups: List<KPGroup>
        get() = buildList { _groups.forEach { add(it); addAll(it.allGroups) } }

    fun isDescendantOf(other: KPGroup): Boolean {
        var g = parent
        while (g != null) {
            if (g === other) return true
            g = g.parent
        }
        return false
    }

    val isSearchable: Boolean get() = enableSearching ?: parent?.isSearchable ?: true

    val path: String
        get() {
            val parts = ArrayDeque(listOf(name))
            var g = parent
            while (g != null && g.parent != null) {
                parts.addFirst(g.name)
                g = g.parent
            }
            return parts.joinToString(" / ")
        }
}

// MARK: - Meta

class Meta {
    var generator = "SaveKey"
    var settingsChanged: Instant? = null
    var databaseName = ""
    var databaseNameChanged: Instant = keepassNow()
    var databaseDescription = ""
    var databaseDescriptionChanged: Instant = keepassNow()
    var defaultUserName = ""
    var defaultUserNameChanged: Instant = keepassNow()
    var maintenanceHistoryDays = 365
    var color = ""
    var masterKeyChanged: Instant = keepassNow()
    var masterKeyChangeRec: Long = -1
    var masterKeyChangeForce: Long = -1
    var masterKeyChangeForceOnce = false
    var memoryProtection = MemoryProtection()
    val customIcons: MutableList<CustomIcon> = mutableListOf()
    var recycleBinEnabled = true
    var recycleBinUUID: UUID = ZERO_UUID
    var recycleBinChanged: Instant = keepassNow()
    var entryTemplatesGroup: UUID = ZERO_UUID
    var entryTemplatesGroupChanged: Instant = keepassNow()
    var historyMaxItems = 10
    var historyMaxSize = 6 * 1024 * 1024
    var lastSelectedGroup: UUID = ZERO_UUID
    var lastTopVisibleGroup: UUID = ZERO_UUID
    var customData: List<CustomDataItem> = emptyList()
    val unknownChildren: MutableList<XNode> = mutableListOf()

    fun customIcon(uuid: UUID?): CustomIcon? = uuid?.let { u -> customIcons.firstOrNull { it.uuid == u } }
}

data class DatabaseSettings(
    var formatVersion: Long = Kdbx.VERSION_40,
    var cipher: Cipher = Cipher.AES256,
    var compression: Boolean = true,
    var kdf: KdfParameters = KdfParameters.defaultArgon2id(),
) {
    val versionString: String get() = "KDBX ${formatVersion shr 16}.${formatVersion and 0xFFFF}"
}
