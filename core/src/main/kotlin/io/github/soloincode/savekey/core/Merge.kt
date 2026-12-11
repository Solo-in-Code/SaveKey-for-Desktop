// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import java.time.Instant
import java.util.IdentityHashMap
import java.util.UUID

/** What a merge changed. */
data class MergeSummary(
    var entriesAdded: Int = 0,
    var entriesUpdated: Int = 0,
    var entriesMoved: Int = 0,
    var entriesDeleted: Int = 0,
    var groupsAdded: Int = 0,
    var groupsUpdated: Int = 0,
    var groupsMoved: Int = 0,
    var groupsDeleted: Int = 0,
    /** The database name, description, recycle bin, settings, icons or custom data changed. */
    var metadataChanged: Boolean = false,
    /** Older versions were added to entry histories (nothing visible changed). */
    var historyChanged: Boolean = false,
) {
    /** Entries and groups added, changed, moved or deleted. */
    val itemChanges: Int
        get() = entriesAdded + entriesUpdated + entriesMoved + entriesDeleted +
            groupsAdded + groupsUpdated + groupsMoved + groupsDeleted

    val isEmpty: Boolean get() = itemChanges == 0 && !metadataChanged && !historyChanged
}

/** Whole seconds, the precision KeePass files store. */
internal val Instant.keepassSeconds: Long get() = epochSecond

/**
 * Merges another copy of this database into this one, the way KeePassXC's "Merge from database"
 * (KeePass "Synchronize") does. A port of the iPhone app's `Database.merge(from:)`:
 * - entries and groups are matched by UUID, and the version with the newer modification time wins;
 *   the older version of an entry is kept in its history;
 * - an item's location follows the copy in which it was moved most recently;
 * - items found only in [other] are added, items found only here are kept;
 * - deletions recorded in either copy are applied, unless the item was changed after it was deleted;
 * - custom icons are combined, and metadata follows its own "changed" times.
 *
 * Objects already in this database are updated in place, so references to them stay valid.
 * Encryption settings follow the copy whose settings changed most recently;
 * [preferOtherSettingsOnTie] decides when both changed at the same time.
 */
fun Database.merge(other: Database, preferOtherSettingsOnTie: Boolean = false): MergeSummary {
    val merger = Merger(this, other)
    merger.run(preferOtherSettingsOnTie)
    return merger.summary
}

/**
 * Makes this database identical to [other], reusing the objects of entries and groups found in
 * both (matched by UUID) so that references held elsewhere stay valid.
 */
fun Database.adoptContent(other: Database) {
    val groupIndex = HashMap<UUID, KPGroup>()
    for (g in allGroups) if (g !== root) groupIndex[g.uuid] = g
    val entryIndex = HashMap<UUID, KPEntry>()
    for (e in allEntries) entryIndex[e.uuid] = e

    fun rebuild(source: KPGroup, target: KPGroup) {
        val childGroups = mutableListOf<KPGroup>()
        for (sourceChild in source.groups) {
            val child = groupIndex.remove(sourceChild.uuid) ?: KPGroup(sourceChild.uuid, sourceChild.name)
            child.takeProperties(sourceChild, includingLocation = true)
            childGroups.add(child)
            rebuild(sourceChild, child)
        }
        val childEntries = mutableListOf<KPEntry>()
        for (sourceEntry in source.entries) {
            val entry = entryIndex.remove(sourceEntry.uuid) ?: KPEntry(sourceEntry.uuid)
            entry.takeEverything(sourceEntry)
            childEntries.add(entry)
        }
        target.replaceChildren(childGroups, childEntries)
    }

    root.uuid = other.root.uuid
    root.takeProperties(other.root, includingLocation = true)
    rebuild(other.root, root)
    meta = other.meta
    deletedObjects.clear()
    deletedObjects.addAll(other.deletedObjects)
    settings = other.settings
    publicCustomData = other.publicCustomData
    transformCache = other.transformCache
}

/**
 * A hash of what people see and edit: groups and entries with their placement, the icons they use,
 * and the database name, description, default username and recycle bin. History, access times, the
 * order of items, deletion records and encryption settings are left out, so two copies with the
 * same fingerprint need no saving to bring them in line.
 */
fun Database.contentFingerprint(): ByteArray {
    val out = ByteWriter()
    fun put(s: String) {
        val bytes = s.toByteArray(Charsets.UTF_8)
        out.u32(bytes.size.toLong())
        out.append(bytes)
    }
    fun put(date: Instant) = put(date.keepassSeconds.toString())
    fun putUuid(uuid: UUID?) = put(uuid?.toString()?.uppercase() ?: "-")
    fun putFlag(flag: Boolean?) = put(flag?.let { if (it) "1" else "0" } ?: "-")
    fun put(number: Int) = put(number.toString())
    fun putExpiry(times: Times) {
        putFlag(times.expires)
        put(if (times.expires) times.expiry else Instant.EPOCH)
    }

    put("meta")
    put(meta.databaseName)
    put(meta.databaseDescription)
    put(meta.defaultUserName)
    putFlag(meta.recycleBinEnabled)
    putUuid(if (meta.recycleBinUUID == ZERO_UUID) null else meta.recycleBinUUID)

    val byUuid = compareBy<String> { it }
    val groups = allGroups.sortedWith(compareBy(byUuid) { it.uuid.toString().uppercase() })
    val entries = allEntries.sortedWith(compareBy(byUuid) { it.uuid.toString().uppercase() })
    val usedIcons = HashSet<UUID>()
    for (g in groups) {
        put("group")
        putUuid(g.uuid)
        putUuid(g.parent?.uuid)
        put(g.name)
        put(g.notes)
        put(g.iconID)
        putUuid(g.customIconUUID)
        put(g.times.lastModification)
        putExpiry(g.times)
        putFlag(g.enableSearching)
        putFlag(g.enableAutoType)
        put(g.defaultAutoTypeSequence)
        put(g.tags.joinToString(";"))
        g.customIconUUID?.let { usedIcons.add(it) }
    }
    for (e in entries) {
        put("entry")
        putUuid(e.uuid)
        putUuid(e.parent?.uuid)
        // A missing standard field and an empty one mean the same.
        for (f in e.fields.sortedBy { it.key }) {
            if (f.value.isEmpty() && f.key in KPEntry.STANDARD_KEYS) continue
            put(f.key)
            put(f.value)
            putFlag(f.isProtected)
        }
        for (a in e.attachments.sortedBy { it.name }) {
            put(a.name)
            put(Hash.sha256(a.data).toHex())
        }
        put(e.iconID)
        putUuid(e.customIconUUID)
        put(e.foregroundColor)
        put(e.backgroundColor)
        put(e.overrideURL)
        put(e.tags.joinToString(";"))
        put(e.times.lastModification)
        putExpiry(e.times)
        e.customIconUUID?.let { usedIcons.add(it) }
    }
    for (icon in meta.customIcons.sortedWith(compareBy(byUuid) { it.uuid.toString().uppercase() })) {
        if (icon.uuid !in usedIcons) continue
        put("icon")
        putUuid(icon.uuid)
        put(Hash.sha256(icon.data).toHex())
    }
    return Hash.sha256(out.toByteArray())
}

/** Carries out [Database.merge]. */
private class Merger(val target: Database, val source: Database) {
    val summary = MergeSummary()
    private val groups = HashMap<UUID, KPGroup>()
    private val entries = HashMap<UUID, KPEntry>()
    private val maxItems = target.meta.historyMaxItems
    private val maxSize = target.meta.historyMaxSize

    init {
        for (g in target.allGroups) groups[g.uuid] = g
        for (e in target.allEntries) entries[e.uuid] = e
    }

    fun run(preferOtherSettingsOnTie: Boolean) {
        val root = target.root
        if (source.root.uuid == root.uuid) {
            if (source.root.times.lastModification.keepassSeconds > root.times.lastModification.keepassSeconds) {
                root.takeProperties(source.root, includingLocation = false)
                summary.groupsUpdated += 1
            }
        } else {
            // Copies made independently: treat the two root groups as the same group.
            groups[source.root.uuid] = root
        }
        mergeChildren(source.root, root)
        applyDeletions()
        mergeMetadata(preferOtherSettingsOnTie)
    }

    // MARK: Entries and groups

    private fun mergeChildren(sourceGroup: KPGroup, targetGroup: KPGroup) {
        for (sourceEntry in sourceGroup.entries) {
            val entry = entries[sourceEntry.uuid]
            if (entry != null) {
                if (sourceEntry.times.locationChanged.keepassSeconds > entry.times.locationChanged.keepassSeconds) {
                    if (entry.parent !== targetGroup) {
                        targetGroup.add(entry)
                        summary.entriesMoved += 1
                    }
                    entry.times.locationChanged = sourceEntry.times.locationChanged
                    entry.previousParentGroup = sourceEntry.previousParentGroup
                }
                mergeEntry(sourceEntry, entry)
            } else {
                val copy = sourceEntry.copy(includeHistory = true)
                targetGroup.add(copy)
                entries[copy.uuid] = copy
                summary.entriesAdded += 1
            }
        }

        for (sourceChild in sourceGroup.groups) {
            val existing = groups[sourceChild.uuid]
            val child: KPGroup
            if (existing != null) {
                child = existing
                if (existing !== target.root) {
                    if (sourceChild.times.locationChanged.keepassSeconds > existing.times.locationChanged.keepassSeconds &&
                        targetGroup !== existing && !targetGroup.isDescendantOf(existing)
                    ) {
                        if (existing.parent !== targetGroup) {
                            targetGroup.add(existing)
                            summary.groupsMoved += 1
                        }
                        existing.times.locationChanged = sourceChild.times.locationChanged
                        existing.previousParentGroup = sourceChild.previousParentGroup
                    }
                    if (sourceChild.times.lastModification.keepassSeconds > existing.times.lastModification.keepassSeconds) {
                        existing.takeProperties(sourceChild, includingLocation = false)
                        summary.groupsUpdated += 1
                    }
                }
            } else {
                child = sourceChild.copyWithoutChildren()
                targetGroup.add(child)
                groups[child.uuid] = child
                summary.groupsAdded += 1
            }
            mergeChildren(sourceChild, child)
        }
    }

    /**
     * Keeps the newer version of the entry and puts the older one in its history. Histories are
     * combined; versions with the same modification time count as the same version.
     */
    private fun mergeEntry(sourceEntry: KPEntry, entry: KPEntry) {
        val sourceTime = sourceEntry.times.lastModification.keepassSeconds
        val targetTime = entry.times.lastModification.keepassSeconds
        val sourceIsNewer = sourceTime > targetTime
        val newer = if (sourceIsNewer) sourceEntry else entry
        val older = if (sourceIsNewer) entry else sourceEntry

        val byTime = HashMap<Long, KPEntry>()
        for (item in newer.history) byTime[item.times.lastModification.keepassSeconds] = item
        for (item in older.history) byTime.putIfAbsent(item.times.lastModification.keepassSeconds, item)
        if (sourceTime != targetTime) {
            val olderTime = minOf(sourceTime, targetTime)
            if (byTime[olderTime] == null) byTime[olderTime] = older.copy(includeHistory = false)
        }

        val oldHistory = entry.history.toList()
        val ours = IdentityHashMap<KPEntry, Boolean>().apply { oldHistory.forEach { put(it, true) } }
        // Versions from the other database are copied; this entry's own are reused.
        val history = byTime.keys.sorted().map { byTime.getValue(it) }.map { if (ours.containsKey(it)) it else it.copy(includeHistory = false) }

        if (sourceIsNewer) {
            entry.takeContent(sourceEntry)
            summary.entriesUpdated += 1
        }
        entry.history.clear()
        entry.history.addAll(history)
        entry.truncateHistory(maxItems, maxSize)
        if (!sourceIsNewer) {
            val before = oldHistory.map { it.times.lastModification.keepassSeconds }
            val after = entry.history.map { it.times.lastModification.keepassSeconds }
            if (before != after) summary.historyChanged = true
        }
    }

    // MARK: Deletions

    /**
     * Applies the deletions recorded in both copies. An item changed after it was deleted is kept,
     * and so is a group that still holds items that were not deleted.
     */
    private fun applyDeletions() {
        val earliest = HashMap<UUID, DeletedObject>()
        val order = mutableListOf<UUID>()
        for (record in target.deletedObjects + source.deletedObjects) {
            val known = earliest[record.uuid]
            if (known != null) {
                if (record.deletionTime < known.deletionTime) earliest[record.uuid] = record
            } else {
                earliest[record.uuid] = record
                order.add(record.uuid)
            }
        }

        val kept = mutableListOf<DeletedObject>()
        val groupCandidates = mutableListOf<KPGroup>()
        for (uuid in order) {
            val record = earliest[uuid] ?: continue
            val entry = entries[uuid]
            val group = groups[uuid]
            if (entry != null && entry.parent != null) {
                if (entry.times.lastModification.keepassSeconds > record.deletionTime.keepassSeconds) continue
                entry.parent?.remove(entry)
                entries.remove(uuid)
                summary.entriesDeleted += 1
                kept.add(record)
            } else if (group != null && group !== target.root && group.parent != null) {
                groupCandidates.add(group)
            } else {
                kept.add(record)
            }
        }

        // Subgroups before the groups that contain them.
        fun depth(g: KPGroup): Int {
            var n = 0
            var p = g.parent
            while (p != null) {
                n++
                p = p.parent
            }
            return n
        }
        groupCandidates.sortByDescending { depth(it) }
        for (group in groupCandidates) {
            val record = earliest[group.uuid] ?: continue
            if (group.times.lastModification.keepassSeconds > record.deletionTime.keepassSeconds) continue
            if (group.entries.isNotEmpty() || group.groups.isNotEmpty()) continue
            group.parent?.remove(group)
            groups.remove(group.uuid)
            summary.groupsDeleted += 1
            kept.add(record)
        }
        target.deletedObjects.clear()
        target.deletedObjects.addAll(kept)
    }

    // MARK: Metadata

    private fun mergeMetadata(preferOtherSettingsOnTie: Boolean) {
        val mine = target.meta
        val theirs = source.meta
        var changed = false

        fun newer(a: Instant, b: Instant) = a.keepassSeconds > b.keepassSeconds

        if (newer(theirs.databaseNameChanged, mine.databaseNameChanged)) {
            changed = changed || mine.databaseName != theirs.databaseName
            mine.databaseName = theirs.databaseName
            mine.databaseNameChanged = theirs.databaseNameChanged
        }
        if (newer(theirs.databaseDescriptionChanged, mine.databaseDescriptionChanged)) {
            changed = changed || mine.databaseDescription != theirs.databaseDescription
            mine.databaseDescription = theirs.databaseDescription
            mine.databaseDescriptionChanged = theirs.databaseDescriptionChanged
        }
        if (newer(theirs.defaultUserNameChanged, mine.defaultUserNameChanged)) {
            changed = changed || mine.defaultUserName != theirs.defaultUserName
            mine.defaultUserName = theirs.defaultUserName
            mine.defaultUserNameChanged = theirs.defaultUserNameChanged
        }
        if (newer(theirs.recycleBinChanged, mine.recycleBinChanged)) {
            changed = changed || mine.recycleBinEnabled != theirs.recycleBinEnabled || mine.recycleBinUUID != theirs.recycleBinUUID
            mine.recycleBinEnabled = theirs.recycleBinEnabled
            mine.recycleBinUUID = theirs.recycleBinUUID
            mine.recycleBinChanged = theirs.recycleBinChanged
        }
        if (newer(theirs.entryTemplatesGroupChanged, mine.entryTemplatesGroupChanged)) {
            mine.entryTemplatesGroup = theirs.entryTemplatesGroup
            mine.entryTemplatesGroupChanged = theirs.entryTemplatesGroupChanged
        }
        if (newer(theirs.masterKeyChanged, mine.masterKeyChanged)) {
            mine.masterKeyChanged = theirs.masterKeyChanged
        }

        val mySettingsTime = mine.settingsChanged?.keepassSeconds ?: Long.MIN_VALUE
        val theirSettingsTime = theirs.settingsChanged?.keepassSeconds ?: Long.MIN_VALUE
        if (theirSettingsTime > mySettingsTime || (theirSettingsTime == mySettingsTime && preferOtherSettingsOnTie)) {
            changed = changed || mine.historyMaxItems != theirs.historyMaxItems || mine.historyMaxSize != theirs.historyMaxSize ||
                mine.memoryProtection != theirs.memoryProtection || mine.color != theirs.color ||
                target.settings != source.settings
            mine.maintenanceHistoryDays = theirs.maintenanceHistoryDays
            mine.color = theirs.color
            mine.masterKeyChangeRec = theirs.masterKeyChangeRec
            mine.masterKeyChangeForce = theirs.masterKeyChangeForce
            mine.masterKeyChangeForceOnce = theirs.masterKeyChangeForceOnce
            mine.memoryProtection = theirs.memoryProtection
            mine.historyMaxItems = theirs.historyMaxItems
            mine.historyMaxSize = theirs.historyMaxSize
            theirs.settingsChanged?.let { mine.settingsChanged = it }
            target.settings = source.settings.copy()
            target.publicCustomData = source.publicCustomData
            source.transformCache?.let { target.transformCache = it }
        }

        for (icon in theirs.customIcons) {
            val i = mine.customIcons.indexOfFirst { it.uuid == icon.uuid }
            if (i >= 0) {
                val a = mine.customIcons[i].lastModified?.keepassSeconds ?: Long.MIN_VALUE
                val b = icon.lastModified?.keepassSeconds ?: Long.MIN_VALUE
                if (b > a && mine.customIcons[i] != icon) {
                    mine.customIcons[i] = icon
                    changed = true
                }
            } else {
                mine.customIcons.add(icon)
                changed = true
            }
        }

        val data = mine.customData.toMutableList()
        for (item in theirs.customData) {
            val i = data.indexOfFirst { it.key == item.key }
            if (i >= 0) {
                val a = data[i].lastModified?.keepassSeconds ?: Long.MIN_VALUE
                val b = item.lastModified?.keepassSeconds ?: Long.MIN_VALUE
                if (b > a && data[i] != item) {
                    data[i] = item
                    changed = true
                }
            } else {
                data.add(item)
                changed = true
            }
        }
        mine.customData = data
        summary.metadataChanged = changed
    }
}
