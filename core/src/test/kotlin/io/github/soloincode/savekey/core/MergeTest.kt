// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.UUID

/** The iPhone app's MergeTests, one for one (the conflict-copy name test belongs to file watching). */
class MergeTest {
    private val key = CompositeKey.of("merge", null)
    private var mailID = UUID.randomUUID()
    private var bankID = UUID.randomUUID()

    private fun t(seconds: Long): Instant = Instant.ofEpochSecond(1_700_000_000 + seconds)

    private fun stamp(times: Times, seconds: Long) {
        times.creation = t(seconds)
        times.lastModification = t(seconds)
        times.lastAccess = t(seconds)
        times.locationChanged = t(seconds)
    }

    /** A small database saved to bytes, so each test can open two independent copies of it. */
    private fun baseFile(): ByteArray {
        val settings = DatabaseSettings(kdf = KdfParameters.Aes(10, ByteArray(32) { 7 }))
        val db = Database.create("Base", settings, listOf("General" to 48, "Email" to 19, "Banking" to 37))
        val mail = db.createEntry(db.root.groups[0])
        mail.title = "Mail"
        mail.userName = "alex"
        mail.password = "one"
        mailID = mail.uuid
        val bank = db.createEntry(db.root.groups[2])
        bank.title = "Bank"
        bank.password = "pin"
        bankID = bank.uuid
        for (g in db.allGroups) stamp(g.times, 0)
        for (e in db.allEntries) stamp(e.times, 0)
        db.meta.databaseNameChanged = t(0)
        db.meta.settingsChanged = t(0)
        db.meta.recycleBinChanged = t(0)
        return Kdbx.save(db, key)
    }

    private fun copies(): Pair<Database, Database> {
        val data = baseFile()
        return Kdbx.open(data, key) to Kdbx.open(data, key)
    }

    private fun group(name: String, db: Database): KPGroup = db.allGroups.first { it.name == name }

    private fun edit(entry: KPEntry, seconds: Long, change: (KPEntry) -> Unit) {
        entry.backupToHistory(10)
        change(entry)
        entry.times.lastModification = t(seconds)
    }

    // MARK: Entries

    @Test
    fun newerRemoteVersionWinsAndKeepsObjects() {
        val (local, remote) = copies()
        val localMail = local.entry(mailID)!!
        edit(remote.entry(mailID)!!, 100) { it.password = "two" }

        val summary = local.merge(remote)

        assertSame("the existing object is updated in place", localMail, local.entry(mailID))
        assertEquals("two", localMail.password)
        assertEquals(t(100), localMail.times.lastModification)
        assertEquals("the older version is kept once", listOf("one"), localMail.history.map { it.password })
        assertEquals(1, summary.entriesUpdated)
        assertEquals(1, summary.itemChanges)
    }

    @Test
    fun newerLocalVersionStaysAndOlderRemoteGoesToHistory() {
        val (local, remote) = copies()
        edit(local.entry(mailID)!!, 200) { it.password = "three" }
        edit(remote.entry(mailID)!!, 100) { it.password = "two" }

        val summary = local.merge(remote)

        val mail = local.entry(mailID)!!
        assertEquals("three", mail.password)
        assertEquals(listOf("one", "two"), mail.history.map { it.password })
        assertEquals(0, summary.entriesUpdated)
        assertTrue(summary.historyChanged)
    }

    @Test
    fun historyIsTrimmedToTheDatabaseLimit() {
        val (local, remote) = copies()
        local.meta.historyMaxItems = 2
        val r = remote.entry(mailID)!!
        for (i in 1..4) edit(r, i * 10L) { it.password = "v$i" }

        local.merge(remote)

        val mail = local.entry(mailID)!!
        assertEquals("v4", mail.password)
        assertEquals(listOf("v2", "v3"), mail.history.map { it.password })
    }

    // MARK: Locations and new items

    @Test
    fun locationFollowsTheLatestMove() {
        val (local, remote) = copies()
        remote.move(remote.entry(mailID)!!, group("Email", remote))
        remote.entry(mailID)!!.times.locationChanged = t(50)
        local.move(local.entry(bankID)!!, group("General", local))
        local.entry(bankID)!!.times.locationChanged = t(60)
        remote.move(remote.entry(bankID)!!, group("Email", remote))
        remote.entry(bankID)!!.times.locationChanged = t(40)

        val summary = local.merge(remote)

        assertEquals("the remote move is newer", "Email", local.entry(mailID)!!.parent?.name)
        assertEquals("the local move is newer", "General", local.entry(bankID)!!.parent?.name)
        assertEquals(1, summary.entriesMoved)
    }

    @Test
    fun missingGroupsAndEntriesAreAdded() {
        val (local, remote) = copies()
        val work = remote.createGroup("Work", remote.root)
        val vpn = remote.createEntry(work)
        vpn.title = "VPN"
        val newsletter = remote.createEntry(group("Email", remote))
        newsletter.title = "Newsletter"
        val localOnly = local.createEntry(local.root)
        localOnly.title = "Local only"

        val summary = local.merge(remote)

        val localWork = local.group(work.uuid)
        assertNotNull(localWork)
        assertSame(local.root, localWork!!.parent)
        assertEquals(listOf("VPN"), localWork.entries.map { it.title })
        assertEquals("Email", local.entry(newsletter.uuid)?.parent?.name)
        assertNotNull("items only in this copy are kept", local.entry(localOnly.uuid))
        assertEquals(1, summary.groupsAdded)
        assertEquals(2, summary.entriesAdded)
    }

    @Test
    fun renamedGroupKeepsItsContents() {
        val (local, remote) = copies()
        val banking = group("Banking", remote)
        banking.name = "Money"
        banking.times.lastModification = t(30)

        local.merge(remote)

        val localBanking = local.group(banking.uuid)!!
        assertEquals("Money", localBanking.name)
        assertEquals(listOf(bankID), localBanking.entries.map { it.uuid })
    }

    // MARK: Deletions

    @Test
    fun deletionsAreApplied() {
        val (local, remote) = copies()
        remote.deletePermanently(remote.entry(mailID)!!)

        val summary = local.merge(remote)

        assertNull(local.entry(mailID))
        assertTrue(local.deletedObjects.any { it.uuid == mailID })
        assertEquals(1, summary.entriesDeleted)
    }

    @Test
    fun itemChangedAfterDeletionIsKept() {
        val (local, remote) = copies()
        val r = remote.entry(mailID)!!
        r.parent?.remove(r)
        remote.deletedObjects.clear()
        remote.deletedObjects.add(DeletedObject(mailID, t(100)))
        edit(local.entry(mailID)!!, 200) { it.password = "kept" }

        local.merge(remote)

        assertEquals("kept", local.entry(mailID)?.password)
        assertFalse(local.deletedObjects.any { it.uuid == mailID })
    }

    @Test
    fun deletedGroupWithNewContentIsKept() {
        val (local, remote) = copies()
        val email = group("Email", remote)
        remote.deletePermanently(email)
        val added = local.createEntry(group("Email", local))
        added.title = "Added later"

        local.merge(remote)

        assertNotNull("it still holds an entry that was not deleted", local.group(email.uuid))
        assertNotNull(local.entry(added.uuid))

        val (local2, remote2) = copies()
        remote2.deletePermanently(group("Email", remote2))
        local2.merge(remote2)
        assertNull(local2.group(email.uuid))
    }

    @Test
    fun remoteMoveToRecycleBinIsFollowed() {
        val (local, remote) = copies()
        remote.delete(remote.entry(mailID)!!)
        remote.entry(mailID)!!.times.locationChanged = t(70)
        remote.meta.recycleBinChanged = t(70)

        local.merge(remote)

        val mail = local.entry(mailID)!!
        assertTrue(local.isInRecycleBin(mail))
        assertEquals(remote.recycleBin?.uuid, local.recycleBin?.uuid)
    }

    // MARK: Metadata

    @Test
    fun metadataIconsAndSettings() {
        val (local, remote) = copies()
        remote.meta.databaseName = "Renamed"
        remote.meta.databaseNameChanged = t(100)
        val icon = CustomIcon(data = byteArrayOf(1, 2, 3), name = "Star")
        remote.meta.customIcons.add(icon)
        remote.entry(mailID)!!.customIconUUID = icon.uuid
        remote.entry(mailID)!!.times.lastModification = t(100)
        remote.settings.kdf = KdfParameters.Aes(20, ByteArray(32) { 9 })
        remote.meta.settingsChanged = t(100)

        val summary = local.merge(remote)

        assertEquals("Renamed", local.meta.databaseName)
        assertArrayEquals(byteArrayOf(1, 2, 3), local.meta.customIcon(icon.uuid)?.data)
        assertEquals(remote.settings, local.settings)
        assertTrue(summary.metadataChanged)
    }

    @Test
    fun settingsTieUsesThePreferredCopy() {
        val (local, remote) = copies()
        remote.settings.kdf = KdfParameters.Aes(20, ByteArray(32) { 9 })
        val original = local.settings.copy()

        local.merge(remote)
        assertEquals(original, local.settings)

        local.merge(remote, preferOtherSettingsOnTie = true)
        assertEquals(remote.settings, local.settings)
    }

    // MARK: Convergence

    @Test
    fun twoWayMergeConverges() {
        val (local, remote) = copies()
        edit(local.entry(mailID)!!, 100) { it.userName = "alex@home" }
        edit(remote.entry(bankID)!!, 110) { it.password = "new pin" }

        local.merge(remote)
        assertFalse("the file lacks the local change", local.contentFingerprint().contentEquals(remote.contentFingerprint()))
        remote.merge(local)
        assertArrayEquals(local.contentFingerprint(), remote.contentFingerprint())
        assertEquals("alex@home", local.entry(mailID)?.userName)
        assertEquals("new pin", local.entry(bankID)?.password)

        val again = local.merge(remote)
        assertEquals(0, again.itemChanges)
        assertFalse(again.metadataChanged)
    }

    @Test
    fun mergedDatabaseSavesAndReopens() {
        val (local, remote) = copies()
        edit(remote.entry(mailID)!!, 100) { it.password = "two" }
        val extra = remote.createEntry(remote.root)
        extra.title = "Extra"
        local.merge(remote)

        val reopened = Kdbx.open(Kdbx.save(local, key), key)
        assertArrayEquals(local.contentFingerprint(), reopened.contentFingerprint())
        assertEquals(1, reopened.entry(mailID)?.history?.size)
    }

    @Test
    fun fingerprintIgnoresHistoryOrderAndAccessTimes() {
        val (a, b) = copies()
        assertArrayEquals(a.contentFingerprint(), b.contentFingerprint())
        val mail = b.entry(mailID)!!
        mail.history.add(mail.copy(includeHistory = false))
        mail.times.lastAccess = t(999)
        mail.times.usageCount = 5
        b.root.groups[0].sortEntries(compareByDescending { it.title })
        b.deletedObjects.add(DeletedObject(UUID.randomUUID(), t(5)))
        assertArrayEquals(a.contentFingerprint(), b.contentFingerprint())

        mail.notes = "changed"
        assertFalse(a.contentFingerprint().contentEquals(b.contentFingerprint()))
    }

    // MARK: Mirroring

    @Test
    fun adoptContentMirrorsTheOtherCopy() {
        val (local, remote) = copies()
        val localMail = local.entry(mailID)!!
        val localGeneral = group("General", local)
        val localOnly = local.createEntry(local.root)
        localOnly.title = "Not in the file"
        edit(remote.entry(mailID)!!, 100) { it.password = "two" }
        remote.move(remote.entry(bankID)!!, group("General", remote))
        val added = remote.createEntry(group("Email", remote))
        added.title = "New"

        local.adoptContent(remote)

        assertArrayEquals(remote.contentFingerprint(), local.contentFingerprint())
        assertSame(localMail, local.entry(mailID))
        assertSame(localGeneral, local.group(localGeneral.uuid))
        assertEquals("two", localMail.password)
        assertNull(local.entry(localOnly.uuid))
        assertNull(localOnly.parent)
        assertEquals(setOf(mailID, bankID), localGeneral.entries.map { it.uuid }.toSet())
    }
}
