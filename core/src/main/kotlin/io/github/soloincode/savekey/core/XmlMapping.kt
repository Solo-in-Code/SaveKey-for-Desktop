// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.UUID

/** Converts between the KeePass XML document and the object model. */
internal object XmlMapping {
    // MARK: - Value helpers

    private const val EPOCH_OFFSET = 62_135_596_800L // seconds between 0001-01-01 and 1970-01-01
    private const val MAX_SECONDS = 253_402_300_799L // 9999-12-31T23:59:59Z

    fun parseDate(s: String): Instant? {
        val t = s.trim()
        if (t.isEmpty()) return null
        if (t.contains('-') && t.contains(':')) {
            return try {
                Instant.parse(t)
            } catch (_: DateTimeParseException) {
                try {
                    Instant.parse(t + "Z")
                } catch (_: DateTimeParseException) {
                    null
                }
            }
        }
        val d = base64Decode(t) ?: return null
        if (d.size != 8) return null
        val seconds = ByteReader(d).u64()
        return Instant.ofEpochSecond(seconds - EPOCH_OFFSET)
    }

    fun formatDate(date: Instant): String {
        val s = date.epochSecond.coerceIn(-EPOCH_OFFSET, MAX_SECONDS) + EPOCH_OFFSET
        return base64Encode(le64(s))
    }

    fun parseBool(s: String): Boolean? = when (s.trim().lowercase()) {
        "true", "1" -> true
        "false", "0" -> false
        else -> null
    }

    private fun boolString(b: Boolean) = if (b) "True" else "False"
    private fun nullableBoolString(b: Boolean?) = b?.let(::boolString) ?: "null"

    private fun parseUUID(node: XNode?): UUID? = node?.let { uuidFromKeePassBase64(it.text) }
    private fun nonZero(u: UUID?): UUID? = if (u == ZERO_UUID) null else u

    fun parseTags(s: String): List<String> =
        s.split(';', ',').map { it.trim() }.filter { it.isNotEmpty() }

    // MARK: - Reading

    fun read(root: XNode, binaries: Map<Int, Attachment>, db: Database) {
        if (root.name != "KeePassFile") throw KdbxException.XmlParseFailure("missing KeePassFile element")
        val pool = binaries.toMutableMap()
        root.child("Meta")?.let { db.meta = parseMeta(it, pool) }
        val rootNode = root.child("Root")
        val groupNode = rootNode?.child("Group") ?: throw KdbxException.XmlParseFailure("missing root group")
        db.root = parseGroup(groupNode, pool)
        rootNode.child("DeletedObjects")?.let { deleted ->
            db.deletedObjects.clear()
            deleted.children("DeletedObject").mapNotNullTo(db.deletedObjects) { d ->
                val u = parseUUID(d.child("UUID")) ?: return@mapNotNullTo null
                DeletedObject(u, parseDate(d.child("DeletionTime")?.text ?: "") ?: keepassNow())
            }
        }
    }

    private fun parseTimes(n: XNode): Times {
        val t = Times.now()
        for (c in n.children) {
            when (c.name) {
                "CreationTime" -> parseDate(c.text)?.let { t.creation = it }
                "LastModificationTime" -> parseDate(c.text)?.let { t.lastModification = it }
                "LastAccessTime" -> parseDate(c.text)?.let { t.lastAccess = it }
                "ExpiryTime" -> parseDate(c.text)?.let { t.expiry = it }
                "Expires" -> t.expires = parseBool(c.text) ?: false
                "UsageCount" -> t.usageCount = c.text.trim().toIntOrNull() ?: 0
                "LocationChanged" -> parseDate(c.text)?.let { t.locationChanged = it }
            }
        }
        return t
    }

    private fun parseCustomData(n: XNode): List<CustomDataItem> =
        n.children("Item").mapNotNull { item ->
            val key = item.child("Key")?.text ?: return@mapNotNull null
            CustomDataItem(key, item.child("Value")?.text ?: "", item.child("LastModificationTime")?.let { parseDate(it.text) })
        }

    private fun parseMeta(n: XNode, pool: MutableMap<Int, Attachment>): Meta {
        val m = Meta()
        for (c in n.children) {
            val text = c.text
            when (c.name) {
                "Generator" -> m.generator = text
                "HeaderHash" -> {} // KDBX 3 only; not needed when writing KDBX 4
                "SettingsChanged" -> m.settingsChanged = parseDate(text)
                "DatabaseName" -> m.databaseName = text
                "DatabaseNameChanged" -> parseDate(text)?.let { m.databaseNameChanged = it }
                "DatabaseDescription" -> m.databaseDescription = text
                "DatabaseDescriptionChanged" -> parseDate(text)?.let { m.databaseDescriptionChanged = it }
                "DefaultUserName" -> m.defaultUserName = text
                "DefaultUserNameChanged" -> parseDate(text)?.let { m.defaultUserNameChanged = it }
                "MaintenanceHistoryDays" -> m.maintenanceHistoryDays = text.trim().toIntOrNull() ?: 365
                "Color" -> m.color = text
                "MasterKeyChanged" -> parseDate(text)?.let { m.masterKeyChanged = it }
                "MasterKeyChangeRec" -> m.masterKeyChangeRec = text.trim().toLongOrNull() ?: -1
                "MasterKeyChangeForce" -> m.masterKeyChangeForce = text.trim().toLongOrNull() ?: -1
                "MasterKeyChangeForceOnce" -> m.masterKeyChangeForceOnce = parseBool(text) ?: false
                "MemoryProtection" -> for (p in c.children) {
                    val v = parseBool(p.text) ?: false
                    when (p.name) {
                        "ProtectTitle" -> m.memoryProtection.protectTitle = v
                        "ProtectUserName" -> m.memoryProtection.protectUserName = v
                        "ProtectPassword" -> m.memoryProtection.protectPassword = v
                        "ProtectURL" -> m.memoryProtection.protectURL = v
                        "ProtectNotes" -> m.memoryProtection.protectNotes = v
                    }
                }
                "CustomIcons" -> c.children("Icon").mapNotNullTo(m.customIcons) { icon ->
                    val u = parseUUID(icon.child("UUID")) ?: return@mapNotNullTo null
                    val d = base64Decode(icon.child("Data")?.text ?: "") ?: return@mapNotNullTo null
                    CustomIcon(u, d, icon.child("Name")?.text, icon.child("LastModificationTime")?.let { parseDate(it.text) })
                }
                "RecycleBinEnabled" -> m.recycleBinEnabled = parseBool(text) ?: true
                "RecycleBinUUID" -> m.recycleBinUUID = parseUUID(c) ?: ZERO_UUID
                "RecycleBinChanged" -> parseDate(text)?.let { m.recycleBinChanged = it }
                "EntryTemplatesGroup" -> m.entryTemplatesGroup = parseUUID(c) ?: ZERO_UUID
                "EntryTemplatesGroupChanged" -> parseDate(text)?.let { m.entryTemplatesGroupChanged = it }
                "HistoryMaxItems" -> m.historyMaxItems = text.trim().toIntOrNull() ?: 10
                "HistoryMaxSize" -> m.historyMaxSize = text.trim().toIntOrNull() ?: (6 * 1024 * 1024)
                "LastSelectedGroup" -> m.lastSelectedGroup = parseUUID(c) ?: ZERO_UUID
                "LastTopVisibleGroup" -> m.lastTopVisibleGroup = parseUUID(c) ?: ZERO_UUID
                "Binaries" -> for (b in c.children("Binary")) { // KDBX 3.1 binary pool
                    val id = b.attribute("ID")?.toIntOrNull() ?: continue
                    var data = base64Decode(b.text) ?: continue
                    if (parseBool(b.attribute("Compressed") ?: "") == true) {
                        data = try { Gzip.decompress(data) } catch (_: KdbxException) { data }
                    }
                    pool[id] = Attachment("", data, parseBool(b.attribute("Protected") ?: "") == true)
                }
                "CustomData" -> m.customData = parseCustomData(c)
                else -> m.unknownChildren.add(c)
            }
        }
        return m
    }

    private fun parseGroup(n: XNode, pool: Map<Int, Attachment>): KPGroup {
        val g = KPGroup(parseUUID(n.child("UUID")) ?: UUID.randomUUID(), "")
        for (c in n.children) {
            when (c.name) {
                "UUID" -> {}
                "Name" -> g.name = c.text
                "Notes" -> g.notes = c.text
                "IconID" -> g.iconID = c.text.trim().toIntOrNull() ?: 48
                "CustomIconUUID" -> g.customIconUUID = nonZero(parseUUID(c))
                "Times" -> g.times = parseTimes(c)
                "IsExpanded" -> g.isExpanded = parseBool(c.text) ?: true
                "DefaultAutoTypeSequence" -> g.defaultAutoTypeSequence = c.text
                "EnableAutoType" -> g.enableAutoType = parseBool(c.text)
                "EnableSearching" -> g.enableSearching = parseBool(c.text)
                "LastTopVisibleEntry" -> g.lastTopVisibleEntry = parseUUID(c) ?: ZERO_UUID
                "Tags" -> g.tags = parseTags(c.text)
                "PreviousParentGroup" -> g.previousParentGroup = nonZero(parseUUID(c))
                "CustomData" -> g.customData = parseCustomData(c)
                "Entry" -> g.add(parseEntry(c, pool, isHistory = false))
                "Group" -> g.add(parseGroup(c, pool))
                else -> g.unknownChildren.add(c)
            }
        }
        return g
    }

    private fun parseEntry(n: XNode, pool: Map<Int, Attachment>, isHistory: Boolean): KPEntry {
        val e = KPEntry(parseUUID(n.child("UUID")) ?: UUID.randomUUID())
        for (c in n.children) {
            when (c.name) {
                "UUID" -> {}
                "IconID" -> e.iconID = c.text.trim().toIntOrNull() ?: 0
                "CustomIconUUID" -> e.customIconUUID = nonZero(parseUUID(c))
                "ForegroundColor" -> e.foregroundColor = c.text
                "BackgroundColor" -> e.backgroundColor = c.text
                "OverrideURL" -> e.overrideURL = c.text
                "Tags" -> e.tags = parseTags(c.text)
                "QualityCheck" -> e.qualityCheck = parseBool(c.text)
                "PreviousParentGroup" -> e.previousParentGroup = nonZero(parseUUID(c))
                "Times" -> e.times = parseTimes(c)
                "String" -> {
                    val key = c.child("Key")?.text ?: continue
                    val valueNode = c.child("Value")
                    val protected = parseBool(valueNode?.attribute("Protected") ?: "") == true ||
                        parseBool(valueNode?.attribute("ProtectInMemory") ?: "") == true
                    e.fields.add(EntryField(key, valueNode?.text ?: "", protected))
                }
                "Binary" -> {
                    val key = c.child("Key")?.text ?: continue
                    val valueNode = c.child("Value") ?: continue
                    val bin = valueNode.attribute("Ref")?.toIntOrNull()?.let { pool[it] }
                    if (bin != null) {
                        e.attachments.add(Attachment(key, bin.data, bin.isProtected))
                    } else {
                        // Inline data (or a dangling reference, kept as an empty file, as on iOS).
                        base64Decode(valueNode.text)?.let { e.attachments.add(Attachment(key, it)) }
                    }
                }
                "AutoType" -> e.autoType = c
                "History" -> if (!isHistory) {
                    c.children("Entry").mapTo(e.history) { parseEntry(it, pool, isHistory = true) }
                }
                "CustomData" -> e.customData = parseCustomData(c)
                else -> e.unknownChildren.add(c)
            }
        }
        return e
    }

    // MARK: - Writing

    /** Attachments shared by content, so identical files are stored once. */
    class BinaryPool {
        val items = mutableListOf<Attachment>()
        private val index = HashMap<String, Int>()

        fun ref(a: Attachment): Int {
            val key = Hash.sha256(a.data).toHex() + ":" + a.data.size
            index[key]?.let { i ->
                if (a.isProtected) items[i].isProtected = true
                return i
            }
            items.add(Attachment("", a.data, a.isProtected))
            index[key] = items.size - 1
            return items.size - 1
        }
    }

    fun needsVersion41(db: Database): Boolean {
        if (db.meta.customIcons.any { it.name != null || it.lastModified != null }) return true
        if (db.meta.customData.any { it.lastModified != null }) return true
        if (db.allGroups.any { it.tags.isNotEmpty() || it.previousParentGroup != null }) return true
        if (db.allEntries.any { it.qualityCheck != null || it.previousParentGroup != null }) return true
        return false
    }

    fun buildDocument(db: Database, pool: BinaryPool, v41: Boolean): XNode {
        // Collect attachments first so references are stable.
        for (e in db.allEntries) {
            e.attachments.forEach { pool.ref(it) }
            e.history.forEach { h -> h.attachments.forEach { pool.ref(it) } }
        }
        val root = XNode("KeePassFile")
        root.add(writeMeta(db.meta, v41))
        val rootNode = XNode("Root")
        rootNode.add(writeGroup(db.root, pool, v41))
        val deleted = XNode("DeletedObjects")
        for (d in db.deletedObjects) {
            val n = XNode("DeletedObject")
            n.add("UUID", d.uuid.keepassBase64)
            n.add("DeletionTime", formatDate(d.deletionTime))
            deleted.add(n)
        }
        rootNode.add(deleted)
        root.add(rootNode)
        return root
    }

    private fun writeTimes(t: Times): XNode = XNode("Times").apply {
        add("CreationTime", formatDate(t.creation))
        add("LastModificationTime", formatDate(t.lastModification))
        add("LastAccessTime", formatDate(t.lastAccess))
        add("ExpiryTime", formatDate(t.expiry))
        add("Expires", boolString(t.expires))
        add("UsageCount", t.usageCount.toString())
        add("LocationChanged", formatDate(t.locationChanged))
    }

    private fun writeCustomData(items: List<CustomDataItem>, v41: Boolean): XNode? {
        if (items.isEmpty()) return null
        val n = XNode("CustomData")
        for (item in items) {
            val i = XNode("Item")
            i.add("Key", item.key)
            i.add("Value", item.value)
            if (v41) item.lastModified?.let { i.add("LastModificationTime", formatDate(it)) }
            n.add(i)
        }
        return n
    }

    private fun writeMeta(m: Meta, v41: Boolean): XNode {
        val n = XNode("Meta")
        n.add("Generator", "SaveKey")
        m.settingsChanged?.let { n.add("SettingsChanged", formatDate(it)) }
        n.add("DatabaseName", m.databaseName)
        n.add("DatabaseNameChanged", formatDate(m.databaseNameChanged))
        n.add("DatabaseDescription", m.databaseDescription)
        n.add("DatabaseDescriptionChanged", formatDate(m.databaseDescriptionChanged))
        n.add("DefaultUserName", m.defaultUserName)
        n.add("DefaultUserNameChanged", formatDate(m.defaultUserNameChanged))
        n.add("MaintenanceHistoryDays", m.maintenanceHistoryDays.toString())
        n.add("Color", m.color)
        n.add("MasterKeyChanged", formatDate(m.masterKeyChanged))
        n.add("MasterKeyChangeRec", m.masterKeyChangeRec.toString())
        n.add("MasterKeyChangeForce", m.masterKeyChangeForce.toString())
        if (m.masterKeyChangeForceOnce) n.add("MasterKeyChangeForceOnce", "True")
        val mp = XNode("MemoryProtection")
        mp.add("ProtectTitle", boolString(m.memoryProtection.protectTitle))
        mp.add("ProtectUserName", boolString(m.memoryProtection.protectUserName))
        mp.add("ProtectPassword", boolString(m.memoryProtection.protectPassword))
        mp.add("ProtectURL", boolString(m.memoryProtection.protectURL))
        mp.add("ProtectNotes", boolString(m.memoryProtection.protectNotes))
        n.add(mp)
        if (m.customIcons.isNotEmpty()) {
            val icons = XNode("CustomIcons")
            for (icon in m.customIcons) {
                val i = XNode("Icon")
                i.add("UUID", icon.uuid.keepassBase64)
                i.add("Data", base64Encode(icon.data))
                if (v41) icon.name?.let { i.add("Name", it) }
                if (v41) icon.lastModified?.let { i.add("LastModificationTime", formatDate(it)) }
                icons.add(i)
            }
            n.add(icons)
        }
        n.add("RecycleBinEnabled", boolString(m.recycleBinEnabled))
        n.add("RecycleBinUUID", m.recycleBinUUID.keepassBase64)
        n.add("RecycleBinChanged", formatDate(m.recycleBinChanged))
        n.add("EntryTemplatesGroup", m.entryTemplatesGroup.keepassBase64)
        n.add("EntryTemplatesGroupChanged", formatDate(m.entryTemplatesGroupChanged))
        n.add("HistoryMaxItems", m.historyMaxItems.toString())
        n.add("HistoryMaxSize", m.historyMaxSize.toString())
        n.add("LastSelectedGroup", m.lastSelectedGroup.keepassBase64)
        n.add("LastTopVisibleGroup", m.lastTopVisibleGroup.keepassBase64)
        writeCustomData(m.customData, v41)?.let(n::add)
        m.unknownChildren.forEach(n::add)
        return n
    }

    private fun writeGroup(g: KPGroup, pool: BinaryPool, v41: Boolean): XNode {
        val n = XNode("Group")
        n.add("UUID", g.uuid.keepassBase64)
        n.add("Name", g.name)
        n.add("Notes", g.notes)
        n.add("IconID", g.iconID.toString())
        g.customIconUUID?.let { n.add("CustomIconUUID", it.keepassBase64) }
        n.add(writeTimes(g.times))
        n.add("IsExpanded", boolString(g.isExpanded))
        n.add("DefaultAutoTypeSequence", g.defaultAutoTypeSequence)
        n.add("EnableAutoType", nullableBoolString(g.enableAutoType))
        n.add("EnableSearching", nullableBoolString(g.enableSearching))
        n.add("LastTopVisibleEntry", g.lastTopVisibleEntry.keepassBase64)
        if (v41) {
            g.previousParentGroup?.let { n.add("PreviousParentGroup", it.keepassBase64) }
            if (g.tags.isNotEmpty()) n.add("Tags", g.tags.joinToString(";"))
        }
        writeCustomData(g.customData, v41)?.let(n::add)
        g.unknownChildren.forEach(n::add)
        g.entries.forEach { n.add(writeEntry(it, pool, v41, isHistory = false)) }
        g.groups.forEach { n.add(writeGroup(it, pool, v41)) }
        return n
    }

    private fun writeEntry(e: KPEntry, pool: BinaryPool, v41: Boolean, isHistory: Boolean): XNode {
        val n = XNode("Entry")
        n.add("UUID", e.uuid.keepassBase64)
        n.add("IconID", e.iconID.toString())
        e.customIconUUID?.let { n.add("CustomIconUUID", it.keepassBase64) }
        n.add("ForegroundColor", e.foregroundColor)
        n.add("BackgroundColor", e.backgroundColor)
        n.add("OverrideURL", e.overrideURL)
        if (v41) e.qualityCheck?.let { n.add("QualityCheck", boolString(it)) }
        n.add("Tags", e.tags.joinToString(";"))
        if (v41) e.previousParentGroup?.let { n.add("PreviousParentGroup", it.keepassBase64) }
        n.add(writeTimes(e.times))
        for (f in e.fields) {
            val s = XNode("String")
            s.add("Key", f.key)
            val v = XNode("Value", f.value)
            if (f.isProtected) v.setAttribute("Protected", "True")
            s.add(v)
            n.add(s)
        }
        for (a in e.attachments) {
            val b = XNode("Binary")
            b.add("Key", a.name)
            b.add(XNode("Value", attributes = listOf("Ref" to pool.ref(a).toString())))
            n.add(b)
        }
        val at = e.autoType
        if (at != null) {
            n.add(at.deepCopy())
        } else {
            val node = XNode("AutoType")
            node.add("Enabled", "True")
            node.add("DataTransferObfuscation", "0")
            n.add(node)
        }
        writeCustomData(e.customData, v41)?.let(n::add)
        e.unknownChildren.forEach(n::add)
        if (!isHistory) {
            val h = XNode("History")
            e.history.forEach { h.add(writeEntry(it, pool, v41, isHistory = true)) }
            n.add(h)
        }
        return n
    }
}
