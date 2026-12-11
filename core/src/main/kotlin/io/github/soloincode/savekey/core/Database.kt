// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import java.text.Normalizer
import java.util.Locale
import java.util.UUID

class Database(var meta: Meta, var root: KPGroup, var settings: DatabaseSettings) {
    val deletedObjects: MutableList<DeletedObject> = mutableListOf()

    /** Raw KDBX 4 "public custom data" header field, kept as is. */
    var publicCustomData: ByteArray? = null

    /** Cache of the derived key, so saving does not run the slow KDF again. */
    internal class TransformCache(val rawKey: ByteArray, val kdf: KdfParameters, val transformed: ByteArray)

    // Written by a save running in the background (Kdbx.PreparedSave), read on the main thread.
    @Volatile
    internal var transformCache: TransformCache? = null

    // MARK: Lookup

    val allEntries: List<KPEntry> get() = root.allEntries
    val allGroups: List<KPGroup> get() = listOf(root) + root.allGroups

    fun entry(uuid: UUID): KPEntry? = allEntries.firstOrNull { it.uuid == uuid }
    fun group(uuid: UUID): KPGroup? = allGroups.firstOrNull { it.uuid == uuid }

    val recycleBin: KPGroup?
        get() = if (meta.recycleBinUUID == ZERO_UUID) null else group(meta.recycleBinUUID)

    fun isInRecycleBin(entry: KPEntry): Boolean {
        val bin = recycleBin ?: return false
        val parent = entry.parent ?: return false
        return parent === bin || parent.isDescendantOf(bin)
    }

    fun isInRecycleBin(group: KPGroup): Boolean {
        val bin = recycleBin ?: return false
        return group === bin || group.isDescendantOf(bin)
    }

    /** Entries visible to search: not in the recycle bin or in groups with searching turned off. */
    val searchableEntries: List<KPEntry>
        get() = allEntries.filter { !isInRecycleBin(it) && (it.parent?.isSearchable ?: true) }

    /** Case- and accent-insensitive search over the common fields, tags and unprotected custom fields. */
    fun search(query: String): List<KPEntry> {
        val terms = query.split(Regex("\\s+")).filter { it.isNotEmpty() }.map(::fold)
        if (terms.isEmpty()) return emptyList()
        return searchableEntries.filter { entry ->
            val haystack = fold(
                (listOf(entry.title, entry.userName, entry.url, entry.notes, entry.tags.joinToString(" ")) +
                    entry.customFields.filter { !it.isProtected }.map { it.value }).joinToString("\n")
            )
            terms.all { haystack.contains(it) }
        }
    }

    // MARK: Mutations

    fun createEntry(group: KPGroup): KPEntry {
        val mp = meta.memoryProtection
        val e = KPEntry()
        e.setValue("", KPEntry.TITLE, mp.protectTitle)
        e.setValue(meta.defaultUserName, KPEntry.USER_NAME, mp.protectUserName)
        e.setValue("", KPEntry.PASSWORD, mp.protectPassword)
        e.setValue("", KPEntry.URL, mp.protectURL)
        e.setValue("", KPEntry.NOTES, mp.protectNotes)
        group.add(e)
        return e
    }

    fun createGroup(name: String, parent: KPGroup): KPGroup {
        val g = KPGroup(name = name)
        g.iconID = if (parent === root) 48 else parent.iconID
        parent.add(g)
        return g
    }

    fun move(entry: KPEntry, group: KPGroup) {
        if (entry.parent === group) return
        entry.previousParentGroup = entry.parent?.uuid
        group.add(entry)
        entry.times.locationChanged = keepassNow()
    }

    /** Returns false if the move would create a cycle. */
    fun move(group: KPGroup, newParent: KPGroup): Boolean {
        if (group === root || group === newParent || newParent.isDescendantOf(group)) return false
        group.previousParentGroup = group.parent?.uuid
        newParent.add(group)
        group.times.locationChanged = keepassNow()
        return true
    }

    /** Moves to the recycle bin when it is on, otherwise deletes permanently. */
    fun delete(entry: KPEntry) {
        if (meta.recycleBinEnabled && !isInRecycleBin(entry)) move(entry, ensureRecycleBin()) else deletePermanently(entry)
    }

    fun delete(group: KPGroup) {
        if (group === root) return
        if (meta.recycleBinEnabled && !isInRecycleBin(group)) move(group, ensureRecycleBin()) else deletePermanently(group)
    }

    fun deletePermanently(entry: KPEntry) {
        entry.parent?.remove(entry)
        deletedObjects.add(DeletedObject(entry.uuid, keepassNow()))
    }

    fun deletePermanently(group: KPGroup) {
        if (group === root) return
        val now = keepassNow()
        group.allEntries.forEach { deletedObjects.add(DeletedObject(it.uuid, now)) }
        (listOf(group) + group.allGroups).forEach { deletedObjects.add(DeletedObject(it.uuid, now)) }
        if (meta.recycleBinUUID == group.uuid) {
            meta.recycleBinUUID = ZERO_UUID
            meta.recycleBinChanged = now
        }
        group.parent?.remove(group)
    }

    fun emptyRecycleBin() {
        val bin = recycleBin ?: return
        bin.entries.toList().forEach(::deletePermanently)
        bin.groups.toList().forEach(::deletePermanently)
    }

    fun ensureRecycleBin(): KPGroup {
        recycleBin?.let { return it }
        val bin = KPGroup(name = "Recycle Bin")
        bin.iconID = 43
        bin.enableAutoType = false
        bin.enableSearching = false
        bin.isExpanded = false
        root.add(bin)
        meta.recycleBinUUID = bin.uuid
        meta.recycleBinChanged = keepassNow()
        return bin
    }

    /** Removes custom icons nothing refers to any more. */
    fun pruneUnusedCustomIcons() {
        val used = HashSet<UUID>()
        allGroups.forEach { g -> g.customIconUUID?.let(used::add) }
        allEntries.forEach { e ->
            e.customIconUUID?.let(used::add)
            e.history.forEach { h -> h.customIconUUID?.let(used::add) }
        }
        meta.customIcons.removeAll { it.uuid !in used }
    }

    /** Every tag used in the database, sorted. */
    val allTags: List<String>
        get() = allEntries.flatMap { it.tags }.toSet().sortedWith(String.CASE_INSENSITIVE_ORDER)

    companion object {
        /** Starter folders (name, standard icon) for a new database. The app passes translated names. */
        val DEFAULT_GROUPS: List<Pair<String, Int>> = listOf(
            "General" to 48, "Email" to 19, "Internet" to 1, "Banking" to 37, "Notes" to 7,
        )

        /** Creates an empty database with a few starter groups, like KeePass does. */
        fun create(
            name: String,
            settings: DatabaseSettings = DatabaseSettings(),
            groups: List<Pair<String, Int>> = DEFAULT_GROUPS,
        ): Database {
            val meta = Meta()
            meta.databaseName = name
            meta.settingsChanged = keepassNow()
            val root = KPGroup(name = name.ifEmpty { "Database" })
            root.iconID = 49
            val db = Database(meta, root, settings)
            for ((title, icon) in groups) {
                root.add(KPGroup(name = title).also { it.iconID = icon })
            }
            return db
        }

        /** Lower-cases and strips accents, so "Café" matches "cafe". */
        private fun fold(s: String): String =
            Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
    }
}
