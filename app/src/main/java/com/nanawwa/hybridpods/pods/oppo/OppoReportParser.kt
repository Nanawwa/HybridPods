package com.nanawwa.hybridpods.pods.oppo

import com.nanawwa.hybridpods.pods.NoiseControlMode

/**
 * Turns complete OPPO packets into [OppoReport]s.
 *
 * Layout reminder (see [OppoPackets]): `AA <len> <cmd:2B LE> <seq> <payloadLen:2B LE>
 * <payload…>`. Everything below reads from the payload, never from fixed absolute offsets,
 * so a two-byte length header is handled for free.
 *
 * Battery: pairs of `(component, value)` where `value & 0x7F` is the percentage and
 * `value & 0x80` is the charging flag. The same layout is used by the query response and by
 * the unsolicited report, which is why one parser serves both.
 *
 * ANC: the firmware reports the same mode byte the client writes, so [fromWire] is a plain
 * lookup. A mode the UI does not model (e.g. an intensity tier an older bud does not have)
 * degrades to the nearest sensible button rather than throwing.
 */
object OppoReportParser {

    fun parse(packet: ByteArray): OppoReport? {
        if (packet.size < 9 || packet[0] != OppoPackets.HEADER) return null
        val command = OppoPackets.commandOf(packet) ?: return null
        val payload = OppoPackets.payloadOf(packet) ?: return null

        return when (command) {
            OppoPackets.Cmd.BATTERY_RESPONSE -> parseBatteryPairs(payload)
                ?.let { OppoReport.Battery(it[0], it[1], it[2]) }
                ?: OppoReport.Ignored(command)

            // 0x0204 is the earbud's active status push. Payload[0] is the report type:
            // 0x01 = battery, anything else is a state push handled below.
            OppoPackets.Cmd.ANC_MODE_NOTIFY -> parseActiveReport(payload)

            OppoPackets.Cmd.ANC_MODE_RESPONSE -> parseAnc(payload)

            OppoPackets.Cmd.PRODUCT_ID_RESPONSE -> parseProductId(payload)

            OppoPackets.Cmd.SPATIAL_AUDIO_NOTIFY -> payload.firstOrNull()
                ?.let { OppoReport.SpatialAudio(it.toInt() and 0xFF) }
                ?: OppoReport.Ignored(command)

            OppoPackets.Cmd.FEATURE_SWITCH_NOTIFY,
            OppoPackets.Cmd.FEATURE_SWITCH_NOTIFY_RESPONSE,
            -> parseFeatureSwitch(payload)

            else -> OppoReport.Ignored(command)
        }
    }

    private fun parseBatteryPairs(payload: ByteArray): Array<OppoReport.Cell?>? {
        if (payload.isEmpty() || payload.size % 2 != 0) return null
        var left: OppoReport.Cell? = null
        var right: OppoReport.Cell? = null
        var case: OppoReport.Cell? = null
        var i = 0
        while (i + 1 < payload.size) {
            val index = payload[i].toInt() and 0xFF
            val raw = payload[i + 1].toInt() and 0xFF
            val cell = OppoReport.Cell(level = raw and 0x7F, charging = raw and 0x80 != 0)
            when (index) {
                OppoPackets.BatteryComponent.LEFT -> left = cell
                OppoPackets.BatteryComponent.RIGHT -> right = cell
                OppoPackets.BatteryComponent.CASE -> case = cell
            }
            i += 2
        }
        return arrayOf(left, right, case)
    }

    /**
     * Active status report: `[reportType, count, (index, value)…]`.
     *
     * reportType 0x01 is a battery report; reportType 0x02 is a state push whose values are
     * interpreted per index. Unrecognised types are reported as ignored so the debug log
     * still shows them.
     */
    private fun parseActiveReport(payload: ByteArray): OppoReport {
        if (payload.size < 2) return OppoReport.Ignored(OppoPackets.Cmd.ANC_MODE_NOTIFY)
        val reportType = payload[0].toInt() and 0xFF
        val count = payload[1].toInt() and 0xFF
        val available = ((payload.size - 2) / 2).coerceAtMost(count)
        return when (reportType) {
            0x01 -> {
                var left: OppoReport.Cell? = null
                var right: OppoReport.Cell? = null
                var case: OppoReport.Cell? = null
                for (n in 0 until available) {
                    val index = payload[2 + n * 2].toInt() and 0xFF
                    val raw = payload[3 + n * 2].toInt() and 0xFF
                    val cell = OppoReport.Cell(raw and 0x7F, raw and 0x80 != 0)
                    when (index) {
                        OppoPackets.BatteryComponent.LEFT -> left = cell
                        OppoPackets.BatteryComponent.RIGHT -> right = cell
                        OppoPackets.BatteryComponent.CASE -> case = cell
                    }
                }
                OppoReport.Battery(left, right, case)
            }
            // A state push carries the ANC byte at index 1 on the firmware seen so far.
            0x02 -> if (available > 0) {
                val value = payload[3].toInt() and 0xFF
                OppoReport.Anc(fromWire(value), value)
            } else {
                OppoReport.Ignored(OppoPackets.Cmd.ANC_MODE_NOTIFY)
            }
            else -> OppoReport.Ignored(OppoPackets.Cmd.ANC_MODE_NOTIFY)
        }
    }

    /** ANC query reply: the mode is the last payload byte. */
    private fun parseAnc(payload: ByteArray): OppoReport {
        val value = payload.lastOrNull()?.toInt()?.and(0xFF)
            ?: return OppoReport.Ignored(OppoPackets.Cmd.ANC_MODE_RESPONSE)
        return OppoReport.Anc(fromWire(value), value)
    }

    private fun parseProductId(payload: ByteArray): OppoReport {
        // `[status, id:3B LE]`; status must be 0 for the id to be meaningful.
        if (payload.size < 4 || payload[0].toInt() != 0) {
            return OppoReport.Ignored(OppoPackets.Cmd.PRODUCT_ID_RESPONSE)
        }
        val id = (payload[1].toInt() and 0xFF) or
            ((payload[2].toInt() and 0xFF) shl 8) or
            ((payload[3].toInt() and 0xFF) shl 16)
        return OppoReport.ProductId("%06X".format(id))
    }

    private fun parseFeatureSwitch(payload: ByteArray): OppoReport {
        if (payload.size < 2) {
            return OppoReport.Ignored(OppoPackets.Cmd.FEATURE_SWITCH_NOTIFY)
        }
        val featureId = payload[0].toInt() and 0xFF
        return OppoReport.Feature(featureId, enabled = payload[1].toInt() != 0)
    }

    /**
     * Wire mode byte to the shared UI enum.
     *
     * The mode values are bit flags, not an ordinal sequence, so this is a lookup rather
     * than arithmetic. Values the UI has no button for fall back to the closest flavour:
     * an unknown intensity tier is still noise cancellation.
     */
    fun fromWire(value: Int): NoiseControlMode = when (value) {
        OppoPackets.AncMode.OFF -> NoiseControlMode.OFF
        OppoPackets.AncMode.NOISE_CANCELLATION -> NoiseControlMode.NOISE_CANCELLATION
        OppoPackets.AncMode.TRANSPARENCY -> NoiseControlMode.TRANSPARENCY
        OppoPackets.AncMode.ADAPTIVE_HIGH,
        OppoPackets.AncMode.ADAPTIVE_LOW,
        -> NoiseControlMode.ADAPTIVE
        OppoPackets.AncMode.NOISE_CANCELLATION_SMART -> NoiseControlMode.NOISE_CANCELLATION_SMART
        OppoPackets.AncMode.NOISE_CANCELLATION_LIGHT -> NoiseControlMode.NOISE_CANCELLATION_LIGHT
        OppoPackets.AncMode.NOISE_CANCELLATION_MEDIUM -> NoiseControlMode.NOISE_CANCELLATION_MEDIUM
        OppoPackets.AncMode.NOISE_CANCELLATION_DEEP -> NoiseControlMode.NOISE_CANCELLATION_DEEP
        else -> NoiseControlMode.NOISE_CANCELLATION
    }

    /** Shared UI status (1..8) to the OPPO wire byte, for optimistic UI and logging. */
    fun toWire(mode: NoiseControlMode): Int = when (mode) {
        NoiseControlMode.OFF -> OppoPackets.AncMode.OFF
        NoiseControlMode.NOISE_CANCELLATION -> OppoPackets.AncMode.NOISE_CANCELLATION
        NoiseControlMode.TRANSPARENCY -> OppoPackets.AncMode.TRANSPARENCY
        NoiseControlMode.ADAPTIVE -> OppoPackets.AncMode.ADAPTIVE_HIGH
        NoiseControlMode.NOISE_CANCELLATION_SMART -> OppoPackets.AncMode.NOISE_CANCELLATION_SMART
        NoiseControlMode.NOISE_CANCELLATION_LIGHT -> OppoPackets.AncMode.NOISE_CANCELLATION_LIGHT
        NoiseControlMode.NOISE_CANCELLATION_MEDIUM -> OppoPackets.AncMode.NOISE_CANCELLATION_MEDIUM
        NoiseControlMode.NOISE_CANCELLATION_DEEP -> OppoPackets.AncMode.NOISE_CANCELLATION_DEEP
    }
}
