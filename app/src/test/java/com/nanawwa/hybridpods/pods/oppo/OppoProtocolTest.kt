package com.nanawwa.hybridpods.pods.oppo

import com.nanawwa.hybridpods.pods.NoiseControlMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM regression for the ported OPOv1 codec.
 *
 * The frame shapes asserted here are the ones the official app puts on the wire, so a
 * refactor that changes a length field or a byte order fails loudly instead of producing a
 * packet the firmware silently ignores.
 */
class OppoProtocolTest {

    // ---- Framing -------------------------------------------------------------------

    @Test
    fun `anc off frame matches the capture byte for byte`() {
        val frame = OppoCommandTable.setAnc(1)!!
        assertEquals(
            "AA0A00000404F00300010101",
            frame.toHex(),
        )
    }

    @Test
    fun `anc adaptive frame carries the two byte mode`() {
        val frame = OppoCommandTable.setAnc(4)!!
        assertEquals("AA0B00000404F0040001010008", frame.toHex())
    }

    @Test
    fun `battery query round trips through the framer`() {
        val framer = OppoPacketFramer()
        val frame = OppoCommandTable.queryBattery
        val packets = framer.append(frame)
        assertEquals(1, packets.size)
        assertEquals(OppoPackets.Cmd.QUERY_BATTERY, OppoPackets.commandOf(packets[0]))
    }

    @Test
    fun `framer tolerates a chunk split mid frame`() {
        val framer = OppoPacketFramer()
        val frame = OppoCommandTable.queryBattery
        val split = frame.size / 2
        assertTrue(framer.append(frame.copyOfRange(0, split)).isEmpty())
        val packets = framer.append(frame.copyOfRange(split, frame.size))
        assertEquals(1, packets.size)
    }

    @Test
    fun `framer resynchronises after line noise`() {
        val framer = OppoPacketFramer()
        val noisy = byteArrayOf(0x00, 0x11, 0x22) + OppoCommandTable.queryBattery
        val packets = framer.append(noisy)
        assertEquals(1, packets.size)
        assertEquals(OppoPackets.Cmd.QUERY_BATTERY, OppoPackets.commandOf(packets[0]))
    }

    // ---- Reports -------------------------------------------------------------------

    @Test
    fun `battery response decodes three cells with the charging bit`() {
        // status 0, then (component, value) pairs: L 80, R 75 charging, case 100.
        val payload = byteArrayOf(
            0x01, 0x50,   // left 80%
            0x02, (0x4B or 0x80).toByte(), // right 75% charging
            0x03, 0x64,   // case 100%
        )
        val packet = OppoPackets.buildPacket(OppoPackets.Cmd.BATTERY_RESPONSE, payload = payload)
        val report = OppoReportParser.parse(packet)
        val battery = report as OppoReport.Battery
        assertEquals(80, battery.left?.level)
        assertEquals(false, battery.left?.charging)
        assertEquals(75, battery.right?.level)
        assertEquals(true, battery.right?.charging)
        assertEquals(100, battery.case?.level)
    }

    @Test
    fun `battery response that omits the case leaves it null`() {
        val payload = byteArrayOf(0x01, 0x50, 0x02, 0x50)
        val packet = OppoPackets.buildPacket(OppoPackets.Cmd.BATTERY_RESPONSE, payload = payload)
        val battery = OppoReportParser.parse(packet) as OppoReport.Battery
        assertNotNull(battery.left)
        assertNotNull(battery.right)
        assertNull(battery.case)
    }

    @Test
    fun `anc query reply maps every real mode`() {
        val cases = mapOf(
            OppoPackets.AncMode.OFF to NoiseControlMode.OFF,
            OppoPackets.AncMode.NOISE_CANCELLATION to NoiseControlMode.NOISE_CANCELLATION,
            OppoPackets.AncMode.TRANSPARENCY to NoiseControlMode.TRANSPARENCY,
            OppoPackets.AncMode.ADAPTIVE_HIGH to NoiseControlMode.ADAPTIVE,
            OppoPackets.AncMode.NOISE_CANCELLATION_SMART to NoiseControlMode.NOISE_CANCELLATION_SMART,
            OppoPackets.AncMode.NOISE_CANCELLATION_LIGHT to NoiseControlMode.NOISE_CANCELLATION_LIGHT,
            OppoPackets.AncMode.NOISE_CANCELLATION_MEDIUM to NoiseControlMode.NOISE_CANCELLATION_MEDIUM,
            OppoPackets.AncMode.NOISE_CANCELLATION_DEEP to NoiseControlMode.NOISE_CANCELLATION_DEEP,
        )
        cases.forEach { (wire, expected) ->
            val packet = OppoPackets.buildPacket(
                OppoPackets.Cmd.ANC_MODE_RESPONSE,
                payload = byteArrayOf(0x01, wire.toByte()),
            )
            val report = OppoReportParser.parse(packet) as OppoReport.Anc
            assertEquals("wire=$wire", expected, report.mode)
            assertEquals(wire, report.raw)
        }
    }

    @Test
    fun `active battery push uses the same pair layout`() {
        // reportType 0x01, count 2, then pairs.
        val payload = byteArrayOf(0x01, 0x02, 0x01, 0x5A, 0x02, 0x5A)
        val packet = OppoPackets.buildPacket(OppoPackets.Cmd.ANC_MODE_NOTIFY, payload = payload)
        val battery = OppoReportParser.parse(packet) as OppoReport.Battery
        assertEquals(90, battery.left?.level)
        assertEquals(90, battery.right?.level)
        assertNull(battery.case)
    }

    @Test
    fun `product id is formatted as six uppercase hex digits`() {
        val payload = byteArrayOf(0x00, 0x10.toByte(), 0xF0.toByte(), 0x06)
        val packet = OppoPackets.buildPacket(OppoPackets.Cmd.PRODUCT_ID_RESPONSE, payload = payload)
        val report = OppoReportParser.parse(packet) as OppoReport.ProductId
        assertEquals("06F010", report.value)
    }

    @Test
    fun `malformed packet is rejected instead of throwing`() {
        assertNull(OppoReportParser.parse(byteArrayOf()))
        assertNull(OppoReportParser.parse(byteArrayOf(0x00, 0x01, 0x02)))
        // Declared payload longer than the bytes present.
        val truncated = byteArrayOf(
            0xAA.toByte(), 0x0A, 0x00, 0x00, 0x06, 0x81.toByte(), 0x00, 0x0A, 0x00, 0x01,
        )
        assertNull(OppoReportParser.parse(truncated))
    }

    private fun ByteArray.toHex(): String =
        joinToString("") { "%02X".format(it) }
}
