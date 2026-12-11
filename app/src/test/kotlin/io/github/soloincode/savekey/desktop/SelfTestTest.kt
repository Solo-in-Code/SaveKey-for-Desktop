// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import org.junit.Assert.assertTrue
import org.junit.Test

class SelfTestTest {
    @Test
    fun databaseRoundTrip() = assertTrue(SelfTest.databaseRoundTrip())

    @Test
    fun tlsGroupsAreListed() = assertTrue(SelfTest.tlsGroups().isNotEmpty())
}
