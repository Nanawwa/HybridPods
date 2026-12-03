package com.nanawwa.hybridpods.artwork

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The image lookup used by the system hooks (status bar, island, Settings).
 *
 * Regression: the lookup used to fall back to the most recently connected record even when it
 * was given a real address that did not match. With a MOONDROP and an OPPO earbud both in the
 * history, the OPPO bud then rendered the MOONDROP bud's photo (and vice versa), which is the
 * "wrong earphone picture" users reported.
 */
class PodImagePrefsTest {

    private fun pref(address: String, name: String, lastConnectedAt: Long) =
        EarphonePref(address = address, name = name, lastConnectedAt = lastConnectedAt)

    private val moondrop = pref("41:42:3A:C9:62:B0", "MOONDROP EDGE 2", 200L)
    private val oppo = pref("11:22:33:44:55:66", "OPPO Enco X", 100L)
    private val history = listOf(moondrop, oppo)

    @Test
    fun exactAddressMatchWins() {
        assertEquals(oppo, PodImagePrefs.selectForAddress(history, "11:22:33:44:55:66"))
        assertEquals(moondrop, PodImagePrefs.selectForAddress(history, "41:42:3A:C9:62:B0"))
    }

    @Test
    fun addressMatchIsCaseInsensitive() {
        assertEquals(moondrop, PodImagePrefs.selectForAddress(history, "41:42:3a:c9:62:b0"))
    }

    @Test
    fun unknownAddressDoesNotFallBackToTheLatestEarphone() {
        // This is the regression: an unknown but non-blank address must yield null, not the
        // most recently connected earphone's record.
        assertNull(PodImagePrefs.selectForAddress(history, "AA:BB:CC:DD:EE:FF"))
    }

    @Test
    fun blankAddressFallsBackToTheMostRecentEarphone() {
        assertEquals(moondrop, PodImagePrefs.selectForAddress(history, ""))
        assertEquals(moondrop, PodImagePrefs.selectForAddress(history, "   "))
    }

    @Test
    fun emptyHistoryYieldsNull() {
        assertNull(PodImagePrefs.selectForAddress(emptyList(), ""))
        assertNull(PodImagePrefs.selectForAddress(emptyList(), "41:42:3A:C9:62:B0"))
    }
}
