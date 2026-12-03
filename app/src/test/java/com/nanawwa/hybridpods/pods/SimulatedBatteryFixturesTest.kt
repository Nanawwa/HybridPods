package com.nanawwa.hybridpods.pods

import com.nanawwa.hybridpods.device.BatteryForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SimulatedBatteryFixturesTest {
    @Test
    fun `single cell over-ear profile has no right bud or charging case`() {
        val battery = SimulatedBatteryFixtures.forForm(BatteryForm.SINGLE_DEVICE)

        assertEquals(88, battery.left?.battery)
        assertNull(battery.right)
        assertNull(battery.case)
    }

    @Test
    fun `two-way TWS profile has left and right but no case`() {
        val battery = SimulatedBatteryFixtures.forForm(BatteryForm.TWS_TWO_WAY)

        assertEquals(88, battery.left?.battery)
        assertEquals(76, battery.right?.battery)
        assertNull(battery.case)
    }

    @Test
    fun `three-way TWS profile has left right and charging case`() {
        val battery = SimulatedBatteryFixtures.forForm(BatteryForm.TWS_THREE_WAY)

        assertEquals(88, battery.left?.battery)
        assertEquals(76, battery.right?.battery)
        assertEquals(91, battery.case?.battery)
    }

    @Test
    fun `profile with no battery support has empty snapshot`() {
        val battery = SimulatedBatteryFixtures.forForm(BatteryForm.NONE)

        assertNull(battery.left)
        assertNull(battery.right)
        assertNull(battery.case)
    }
}
