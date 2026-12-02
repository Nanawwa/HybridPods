package com.nanawwa.hybridpods.device.protocol

/**
 * One parametric-EQ band as it travels on the wire.
 *
 * The wire record is 7 bytes, big-endian:
 *
 * ```
 * freq:u16   q*4096:u16   filter:u8   gain*60:s16
 * ```
 *
 * The raw integers are the source of truth, and [q] / [gainDb] are derived views for the
 * UI. That ordering matters: the firmware stores Q and gain as fixed-point, so a model
 * that is read and then written back unchanged must produce identical bytes. Going through
 * a decimal round-trip does not guarantee that — 5324/4096 renders as "1.300", and
 * 1.300 * 4096 truncates to 5324 only by luck; 7372/4096 renders as "1.800" and
 * 1.800 * 4096 truncates to 7372 likewise, but 1.3 * 4096 in float lands a hair above
 * 5324 on some values. Construct from raw integers wherever the values came from a device.
 */
data class PeqBand(
    val frequencyHz: Int,
    /** Q in 1/4096 fixed point — the value actually written to the firmware. */
    val qRaw: Int,
    /** Gain in 1/60 dB fixed point, signed — the value actually written to the firmware. */
    val gainRaw: Int,
    /**
     * Filter-type byte. Defaults to what the firmware itself stores and reports (0); the
     * parametric id (13) is accepted on write but comes back normalised to 0, so using it
     * as the default would make an unchanged read-then-write alter the bytes.
     */
    val filter: Int = FILTER_READBACK,
) {
    /** Convenience constructor for callers that only have human values. */
    constructor(frequencyHz: Int, q: Float, gainDb: Float, filter: Int = FILTER_READBACK) :
        this(
            frequencyHz = frequencyHz,
            qRaw = (q * 4096f).toInt(),
            gainRaw = (gainDb * 60f).toInt(),
            filter = filter,
        )

    /** Q as the UI shows it. */
    val q: Float get() = qRaw / 4096f

    /** Gain in dB as the UI shows it. */
    val gainDb: Float get() = gainRaw / 60f

    fun encode(): ByteArray = byteArrayOf(
        (frequencyHz shr 8).toByte(),
        (frequencyHz and 0xFF).toByte(),
        (qRaw shr 8).toByte(),
        (qRaw and 0xFF).toByte(),
        filter.toByte(),
        (gainRaw shr 8).toByte(),
        (gainRaw and 0xFF).toByte(),
    )

    companion object {
        /** Filter type byte read back from EDGE 2. */
        const val FILTER_READBACK = 0

        /** Parametric filter id used by the community tooling; the firmware accepts both. */
        const val FILTER_PARAMETRIC = 13

        /** Decodes one 7-byte record, or null when it is short. */
        fun decode(record: ByteArray, offset: Int = 0): PeqBand? {
            if (record.size < offset + RECORD_SIZE) return null
            val frequency = ((record[offset].toInt() and 0xFF) shl 8) or
                (record[offset + 1].toInt() and 0xFF)
            val qRaw = ((record[offset + 2].toInt() and 0xFF) shl 8) or
                (record[offset + 3].toInt() and 0xFF)
            val filter = record[offset + 4].toInt() and 0xFF
            val gainRaw = ((record[offset + 5].toInt() and 0xFF) shl 8) or
                (record[offset + 6].toInt() and 0xFF)
            // Sign-extend the 16-bit gain.
            val signedGain = if (gainRaw >= 0x8000) gainRaw - 0x10000 else gainRaw
            return PeqBand(
                frequencyHz = frequency,
                qRaw = qRaw,
                gainRaw = signedGain,
                filter = filter,
            )
        }

        const val RECORD_SIZE = 7
    }
}

/**
 * A whole EQ response: the pre-gain plus the bands it covers.
 *
 * [unsupported] records the case where the earbud answered but the payload did not describe a
 * band list — the caller should treat that as "this model has no PEQ" rather than as a
 * transport failure.
 */
sealed interface PeqReport {
    data class Bands(
        val start: Int,
        val end: Int,
        val preGainDb: Float,
        val bands: List<PeqBand>,
    ) : PeqReport {
        val preGainRaw: Int get() = (preGainDb * 60f).toInt()
    }

    data object Unsupported : PeqReport
}

/**
 * The `bluetrum` PEQ payload codec used by EDGE 2 (and the other Bluetrum-based models).
 *
 * Layout, verified on hardware (EDGE 2, fw 1.2.5):
 *
 * ```
 * [start:u8][end:u8][preGain:s16 BE][band record x N]      N = end - start + 1
 * ```
 *
 * A five-band write is therefore 39 bytes: `2 + 2 + 5*7`. The probe that produced these
 * numbers also confirmed the outer FF04 length field counts *this payload* (not the whole
 * GAIA frame) — see [GaiaTransport], which already implements that reading, so nothing here
 * needs to care.
 *
 * Two firmware behaviours to keep in mind:
 *  - the write command is never acknowledged, so "no reply" is success, not failure;
 *  - the firmware is busy for a moment after a write, so a read-back must be delayed.
 */
object BluetrumPeqCodec {

    /** GAIA feature this payload belongs to (music processing). */
    const val FEATURE = 0x05

    /** GET command for the band list. */
    const val CMD_GET = 0x05

    /** SET command that applies the band list immediately. */
    const val CMD_SET = 0x06

    /** Store-persistent variant; EDGE 2 does not need it, other models may. */
    const val CMD_STORE = 0x07

    /** Largest band index the u8 range can address. */
    const val MAX_BAND_INDEX = 0xFF

    /**
     * Encodes a write payload.
     *
     * @param start first band index, normally 0.
     * @param bands the bands to write; they are written contiguously from [start].
     * @param preGainDb the overall pre-gain the firmware stores next to the bands.
     */
    fun encodeWrite(
        start: Int,
        bands: List<PeqBand>,
        preGainDb: Float,
    ): ByteArray {
        require(bands.isNotEmpty()) { "PEQ write needs at least one band" }
        require(start >= 0 && start <= MAX_BAND_INDEX) { "start out of range" }
        val end = start + bands.size - 1
        require(end <= MAX_BAND_INDEX) { "band range exceeds the u8 index space" }
        val preGainRaw = (preGainDb * 60f).toInt()
        val out = ByteArray(4 + bands.size * PeqBand.RECORD_SIZE)
        out[0] = start.toByte()
        out[1] = end.toByte()
        out[2] = (preGainRaw shr 8).toByte()
        out[3] = (preGainRaw and 0xFF).toByte()
        var offset = 4
        bands.forEach { band ->
            band.encode().copyInto(out, offset)
            offset += PeqBand.RECORD_SIZE
        }
        return out
    }

    /** Builds the GET payload for the inclusive band range. */
    fun encodeRead(start: Int, end: Int): ByteArray {
        require(start in 0..MAX_BAND_INDEX && end in start..MAX_BAND_INDEX) {
            "invalid PEQ band range $start..$end"
        }
        return byteArrayOf(start.toByte(), end.toByte())
    }

    /**
     * Decodes a response payload.
     *
     * Returns [PeqReport.Unsupported] rather than throwing when the payload does not match
     * the layout, because a model without PEQ answers the GET with an error or an empty
     * body and that must not be confused with a broken link.
     */
    fun decode(payload: ByteArray): PeqReport {
        if (payload.size < MIN_PAYLOAD) return PeqReport.Unsupported
        val start = payload[0].toInt() and 0xFF
        val end = payload[1].toInt() and 0xFF
        if (end < start) return PeqReport.Unsupported
        val count = end - start + 1
        val expected = 4 + count * PeqBand.RECORD_SIZE
        if (payload.size < expected) return PeqReport.Unsupported
        val preGainRaw = ((payload[2].toInt() and 0xFF) shl 8) or (payload[3].toInt() and 0xFF)
        val signedPreGain = if (preGainRaw >= 0x8000) preGainRaw - 0x10000 else preGainRaw
        val bands = (0 until count).mapNotNull { index ->
            PeqBand.decode(payload, 4 + index * PeqBand.RECORD_SIZE)
        }
        if (bands.size != count) return PeqReport.Unsupported
        return PeqReport.Bands(
            start = start,
            end = end,
            preGainDb = signedPreGain / 60f,
            bands = bands,
        )
    }

    /** Smallest payload that can hold the header plus one record. */
    private const val MIN_PAYLOAD = 4 + PeqBand.RECORD_SIZE
}

/**
 * Command words for the PEQ feature, built with the shared [GaiaPacket.commandValue] rule so
 * they cannot drift from the rest of the v3 tables.
 */
object PeqCommandWords {
    val GET: Int = GaiaPacket.commandValue(
        BluetrumPeqCodec.FEATURE,
        GaiaPacketType.COMMAND,
        BluetrumPeqCodec.CMD_GET,
    )

    val SET: Int = GaiaPacket.commandValue(
        BluetrumPeqCodec.FEATURE,
        GaiaPacketType.COMMAND,
        BluetrumPeqCodec.CMD_SET,
    )

    val STORE: Int = GaiaPacket.commandValue(
        BluetrumPeqCodec.FEATURE,
        GaiaPacketType.COMMAND,
        BluetrumPeqCodec.CMD_STORE,
    )

    /** Response word the earbud answers a GET with (`0x0B05` for EDGE 2). */
    val GET_RESPONSE: Int = GaiaPacket.commandValue(
        BluetrumPeqCodec.FEATURE,
        GaiaPacketType.RESPONSE,
        BluetrumPeqCodec.CMD_GET,
    )
}
