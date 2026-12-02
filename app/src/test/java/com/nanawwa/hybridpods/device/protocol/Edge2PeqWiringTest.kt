package com.nanawwa.hybridpods.device.protocol

import com.nanawwa.hybridpods.device.DeviceRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end check that the EDGE 2 PEQ wiring produces the exact frames the probe captured.
 *
 * The unit under test is the path a real command takes, not just the codec:
 * `DeviceRegistry.profileFor` → `ControlProfile.table` → `queryPeq`/`setPeq` → framed bytes.
 * A regression anywhere along it (a wrong feature id, a dropped band, an off-by-one range)
 * changes these byte strings.
 */
class Edge2PeqWiringTest {

    private val edge2 = DeviceRegistry.profileFor("MOONDROP EDGE 2")

    @Test
    fun `edge 2 declares peq support`() {
        val capabilities = edge2.capabilities
        assertTrue("EDGE 2 must declare PEQ", capabilities.peqSupported)
        // The control table is the one that actually carries the commands.
        assertNotNull(edge2.commandTable.queryPeq(0, 4))
    }

    @Test
    fun `read request frames to the captured bytes`() {
        val payload = edge2.commandTable.queryPeq(0, 4)
        assertNotNull(payload)
        val frame = GaiaTransport.frame(GaiaTransport.PROTOCOL_V4, payload!!)
        // FF 04 00 02 | 00 1D 0A 05 | 00 04  — exactly what the probe sent.
        assertEquals("FF040002001D0A050004", frame.hex())
    }

    @Test
    fun `write of the captured bands reproduces the captured frame`() {
        // Constructed from the raw fixed-point values captured on the device, not from the
        // rounded decimals in the report (1.3 dB of Q is really 5324/4096).
        val bands = listOf(
            PeqBand(70, qRaw = 4096, gainRaw = 180),
            PeqBand(600, qRaw = 8192, gainRaw = 60),
            PeqBand(2200, qRaw = 5324, gainRaw = -156),
            PeqBand(3900, qRaw = 8192, gainRaw = 180),
            PeqBand(7300, qRaw = 7372, gainRaw = -456),
        )
        val payload = edge2.commandTable.setPeq(0, bands, -3.2f)
        assertNotNull(payload)
        val frame = GaiaTransport.frame(GaiaTransport.PROTOCOL_V4, payload!!)

        val expected = ("FF040027" + "001D0A06" + "0004FF40" +
            "004610000000B4" +
            "0258200000003C" +
            "089814CC00FF64" +
            "0F3C20000000B4" +
            "1C841CCC00FE38").uppercase()
        assertEquals(expected, frame.hex())
    }

    @Test
    fun `the outer length field counts the payload not the frame`() {
        val bands = List(5) { PeqBand(1000, 1.0f, 0f) }
        val payload = edge2.commandTable.setPeq(0, bands, 0f)!!
        val frame = GaiaTransport.frame(GaiaTransport.PROTOCOL_V4, payload)
        val declared = frame[3].toInt() and 0xFF
        // payload = 4 header + 4 range/preGain + 35 bands = 43; the frame is 4 bytes longer.
        assertEquals(payload.size - GaiaPacket.HEADER_SIZE, declared)
        assertEquals(frame.size, 4 + GaiaPacket.HEADER_SIZE + declared)
    }

    @Test
    fun `a model without peq refuses to build a command`() {
        // PUDDING is verified for ANC/battery but has no PEQ evidence.
        val pudding = DeviceRegistry.profileFor("MOONDROP PUDDING")
        assertNull(pudding.commandTable.queryPeq(0, 4))
        assertNull(pudding.commandTable.setPeq(0, listOf(PeqBand(1000, 1f, 0f)), 0f))
    }

    @Test
    fun `peq support is not shared between models with identical anc maps`() {
        // EDGE 2 and EDGE 1 share no control archive, but the cache key must still include
        // peq support so a future model with the same maps cannot inherit it by accident.
        val edge1 = DeviceRegistry.profileFor("MOONDROP EDGE")
        assertNull(edge1.commandTable.queryPeq(0, 4))
    }

    private fun ByteArray.hex(): String = joinToString("") { "%02X".format(it) }
}
