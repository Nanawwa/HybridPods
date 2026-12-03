package com.nanawwa.hybridpods.pods

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionRegistryTest {
    @Test
    fun neitherVendorActiveAllowsReconciliation() {
        assertFalse(hasAnyActivePodSession(moondropActive = false, oppoActive = false))
    }

    @Test
    fun moondropEngineMarksRegistryActive() {
        assertTrue(hasAnyActivePodSession(moondropActive = true, oppoActive = false))
    }

    @Test
    fun oppoEngineMarksRegistryActive() {
        assertTrue(hasAnyActivePodSession(moondropActive = false, oppoActive = true))
    }
}
