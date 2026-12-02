package com.nanawwa.hybridpods.device.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Regression for the EDGE 2 `bluetrum` PEQ layout.
 *
 * The fixture is a real capture (EDGE 2, fw 1.2.5) reproduced in the probe report:
 *
 * ```
 * FF 04 00 27 | 00 1D | 0B 05 | 00 04 | FF 40 | (7-byte band)*5
 * ```
 *
 * The outer length byte is `0x27 = 39`, which counts the payload *after* the 4-byte GAIA
 * header; the frame is 47 bytes on the wire. That distinction is the single thing most
 * likely to be "fixed" incorrectly later, so the test asserts it explicitly.
 */
class BluetrumPeqCodecTest {

    private val capturedResponse = bytes(
        "ff040027" + "001d0b05" + "0004ff40" +
            "004610000000b4" +
            "0258200000003c" +
            "089814cc00ff64" +
            "0f3c20000000b4" +
            "1c841ccc00fe38",
    )

    private val expectedBands = listOf(
        Triple(70, 1.0f, 3.0f),
        Triple(600, 2.0f, 1.0f),
        Triple(2200, 1.3f, -2.6f),
        Triple(3900, 2.0f, 3.0f),
        Triple(7300, 1.8f, -7.6f),
    )

    @Test
    fun `outer length field counts the payload not the frame`() {
        val declared = capturedResponse[3].toInt() and 0xFF
        assertEquals(39, declared)
        assertEquals(47, capturedResponse.size)
        assertEquals(capturedResponse.size, 4 + GaiaPacket.HEADER_SIZE + declared)
    }

    @Test
    fun `captured response decodes to the documented five bands`() {
        val payload = capturedResponse.copyOfRange(4 + GaiaPacket.HEADER_SIZE, capturedResponse.size)
        val report = BluetrumPeqCodec.decode(payload)
        val bands = (report as? PeqReport.Bands)?.bands
        assertNotNull(bands)
        assertEquals(5, bands!!.size)
        bands.forEachIndexed { index, band ->
            val (freq, q, gain) = expectedBands[index]
            assertEquals("band ${index + 1} freq", freq, band.frequencyHz)
            assertEquals("band ${index + 1} q", q, band.q, 0.001f)
            assertEquals("band ${index + 1} gain", gain, band.gainDb, 0.01f)
        }
    }

    @Test
    fun `pre-gain is a signed 1 60 dB value`() {
        val payload = capturedResponse.copyOfRange(8, capturedResponse.size)
        val report = BluetrumPeqCodec.decode(payload) as PeqReport.Bands
        assertEquals(-192, report.preGainRaw)
        assertEquals(-3.2f, report.preGainDb, 0.001f)
    }

    @Test
    fun `writing the decoded values reproduces the payload byte for byte`() {
        val payload = capturedResponse.copyOfRange(8, capturedResponse.size)
        val report = BluetrumPeqCodec.decode(payload) as PeqReport.Bands
        val reEncoded = BluetrumPeqCodec.encodeWrite(
            start = report.start,
            bands = report.bands,
            preGainDb = report.preGainDb,
        )
        assertEquals(
            payload.joinToString("") { "%02X".format(it) },
            reEncoded.joinToString("") { "%02X".format(it) },
        )
    }

    @Test
    fun `command words match the captured ones`() {
        // The fixture answers 0x0B05 and the write command is 0x0A06.
        assertEquals(0x0B05, PeqCommandWords.GET_RESPONSE)
        assertEquals(0x0A05, PeqCommandWords.GET)
        assertEquals(0x0A06, PeqCommandWords.SET)
        assertEquals(0x0A07, PeqCommandWords.STORE)
    }

    @Test
    fun `read payload is the inclusive range`() {
        assertEquals("0004", BluetrumPeqCodec.encodeRead(0, 4).hex())
    }

    @Test
    fun `a payload that is not a band list reports unsupported`() {
        assertEquals(PeqReport.Unsupported, BluetrumPeqCodec.decode(ByteArray(0)))
        assertEquals(PeqReport.Unsupported, BluetrumPeqCodec.decode(bytes("0004ff40")))
        // end < start
        assertEquals(PeqReport.Unsupported, BluetrumPeqCodec.decode(bytes("04000000")))
    }

    @Test
    fun `truncated band list reports unsupported instead of a partial read`() {
        // Claims five bands but only carries two records.
        val truncated = bytes("0004ff40" + "004610000000b4" + "0258200000003c")
        assertEquals(PeqReport.Unsupported, BluetrumPeqCodec.decode(truncated))
    }

    private fun bytes(hex: String): ByteArray =
        hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun ByteArray.hex(): String = joinToString("") { "%02X".format(it) }
}
