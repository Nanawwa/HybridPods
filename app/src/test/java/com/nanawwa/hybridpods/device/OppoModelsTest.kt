package com.nanawwa.hybridpods.device

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OppoModelsTest {

    @Test
    fun `oppo product lines are recognised`() {
        listOf(
            "OPPO Enco Air4s",
            "OPPO Enco X2",
            "Enco X",
            "Enco Air3 Pro",
            "OnePlus Buds Pro 3",
            "OnePlus Nord Buds 4",
            "realme Buds Air8",
            "realme TechLife Buds",
        ).forEach { name ->
            assertTrue("$name should match", OppoModels.matches(name))
        }
    }

    @Test
    fun `unrelated devices are not swallowed by the oppo matcher`() {
        listOf(
            "Sony XM5",
            "Unknown TWS",
            "AirPods Pro",
            "WH-1000XM4",
            "Galaxy Buds3",
        ).forEach { name ->
            assertFalse("$name must not match", OppoModels.matches(name))
        }
    }
}
