package com.nanawwa.hybridpods.peq

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Regression for the only two places where the editor converts between the user's decimal
 * values and the firmware's fixed-point bands.
 *
 * Both are easy to get subtly wrong, and both failures are silent: a band that drifts by one
 * LSB still sounds identical, so nothing on the device would reveal it.
 */
class PeqBandConversionTest {

    /**
     * A band read from the device and written back untouched must land on the same raw
     * integers. The broadcast carries floats, and the session rebuilds a band with
     * `(value * scale).toInt()`, which truncates toward zero — so the value sent must be
     * the raw integer plus half a step, not `raw / scale`.
     */
    @Test
    fun `wire value round-trips every representable gain raw`() {
        for (raw in -720..720) {
            assertEquals(
                "gain raw $raw drifted",
                raw,
                (wireValueForRaw(raw, 60f) * 60f).toInt(),
            )
        }
    }

    @Test
    fun `wire value round-trips every representable q raw`() {
        for (raw in 0..40960) {
            assertEquals("q raw $raw drifted", raw, (wireValueForRaw(raw, 4096f) * 4096f).toInt())
        }
    }

    /**
     * A community preset names its own frequencies, but the earbud's are fixed by firmware
     * (EDGE 2: 70/600/2200/3900/7300 Hz). Adopting a preset may only take its gain/Q rows
     * onto the bands that exist; it must never put a foreign frequency on the wire.
     */
    @Test
    fun `adopting a preset keeps the devices own frequencies`() {
        val device = listOf(
            PeqBandValue(70, 1.0, 0.0),
            PeqBandValue(600, 1.0, 0.0),
            PeqBandValue(2200, 1.0, 0.0),
            PeqBandValue(3900, 1.0, 0.0),
            PeqBandValue(7300, 1.0, 0.0),
        )
        val preset = listOf(
            PeqBandValue(60, 0.5, 4.0),
            PeqBandValue(230, 1.5, -3.0),
            PeqBandValue(910, 2.0, 2.5),
            PeqBandValue(3600, 3.0, -1.5),
            PeqBandValue(10000, 0.7, 6.0),
        )

        val adopted = snapToDeviceFrequencies(preset, device)

        assertEquals(listOf(70, 600, 2200, 3900, 7300), adopted.map { it.frequencyHz })
        assertEquals(listOf(4.0, -3.0, 2.5, -1.5, 6.0), adopted.map { it.gainDb })
        assertEquals(listOf(0.5, 1.5, 2.0, 3.0, 0.7), adopted.map { it.q })
    }

    /** A preset shorter than the band list leaves the remaining device bands untouched. */
    @Test
    fun `a shorter preset leaves the remaining bands flat`() {
        val device = listOf(
            PeqBandValue(70, 1.0, 0.0),
            PeqBandValue(600, 1.0, 0.0),
            PeqBandValue(2200, 1.0, 0.0),
        )
        val preset = listOf(PeqBandValue(60, 2.0, 5.0))

        val adopted = snapToDeviceFrequencies(preset, device)

        assertEquals(3, adopted.size)
        assertEquals(5.0, adopted[0].gainDb, 0.0)
        assertEquals(0.0, adopted[1].gainDb, 0.0)
        assertEquals(1.0, adopted[1].q, 0.0)
    }
}
