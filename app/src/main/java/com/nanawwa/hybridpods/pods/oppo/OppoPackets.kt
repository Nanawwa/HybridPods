package com.nanawwa.hybridpods.pods.oppo

/**
 * OPPO "OPOv1" framing constants and codec.
 *
 * Ported from 1812z/OppoPods (`moe.chenxy.oppopods.pods.OppoPackets` / `OppoPacketFramer`,
 * GPL-3.0) so one module can drive both MOONDROP (GAIA) and OPPO earbuds. The wire format:
 *
 * ```
 * AA <len:1-2B, 7-bit varint> <reserved:2B> <cmd:2B LE> <seq:1B> <payloadLen:2B LE> <payload…>
 * ```
 *
 * The two reserved bytes are part of the frame, not padding: the length field counts them
 * (`len = 7 + payloadLen`) and the framer uses them as the fragment control byte and
 * fragment number on a split message. Dropping them shifts every field by two and the
 * firmware silently ignores the frame.
 *
 * The high bit of the first length byte means "a second length byte follows". Long messages
 * are split into numbered fragments with a 2-bit control code carried in the first reserved
 * byte: `0` = unfragmented, `1` = first, `2` = middle, `3` = last.
 *
 * Frame assembly (reassembly of fragmented messages, SOF resync, length validation) lives
 * in [OppoPacketFramer] so it can be unit-tested without a Bluetooth socket.
 */
object OppoPackets {

    /** Start-of-frame marker. */
    const val HEADER: Byte = 0xAA.toByte()

    /** Default sequence byte used by the official app for client-initiated requests. */
    const val DEFAULT_SEQ: Int = 0xF0

    /** Builds one unfragmented OPOv1 packet. */
    fun buildPacket(cmd: Int, seq: Int = DEFAULT_SEQ, payload: ByteArray = byteArrayOf()): ByteArray {
        // 2 reserved + 2 cmd + 1 seq + 2 payload length + payload.
        val totalLen = 7 + payload.size
        val lengthBytes = if (totalLen < 0x80) 1 else 2
        val packet = ByteArray(1 + lengthBytes + totalLen)
        packet[0] = HEADER
        packet[1] = (if (lengthBytes == 1) totalLen else (totalLen and 0x7F) or 0x80).toByte()
        if (lengthBytes == 2) packet[2] = (totalLen shr 7).toByte()
        val reservedOffset = 1 + lengthBytes
        packet[reservedOffset] = 0x00        // fragment control: unfragmented
        packet[reservedOffset + 1] = 0x00    // reserved
        val commandOffset = reservedOffset + 2
        packet[commandOffset] = cmd.toByte()
        packet[commandOffset + 1] = (cmd shr 8).toByte()
        packet[commandOffset + 2] = seq.toByte()
        packet[commandOffset + 3] = payload.size.toByte()
        packet[commandOffset + 4] = (payload.size shr 8).toByte()
        payload.copyInto(packet, commandOffset + 5)
        return packet
    }

    /** Offset of the 16-bit command word inside a packet. */
    internal fun commandOffset(packet: ByteArray): Int {
        val lengthBytes = if (packet[1].toInt() and 0x80 != 0) 2 else 1
        return 1 + lengthBytes + 2
    }

    /** Extracts the 16-bit little-endian command word from a complete packet. */
    fun commandOf(packet: ByteArray): Int? {
        if (packet.size < 9 || packet[0] != HEADER) return null
        val offset = commandOffset(packet)
        if (packet.size < offset + 2) return null
        return (packet[offset].toInt() and 0xFF) or
            ((packet[offset + 1].toInt() and 0xFF) shl 8)
    }

    /** Extracts the payload of a complete packet, or null when the frame is malformed. */
    fun payloadOf(packet: ByteArray): ByteArray? {
        if (packet.size < 9 || packet[0] != HEADER) return null
        val offset = commandOffset(packet)
        if (packet.size < offset + 5) return null
        val payloadLength = (packet[offset + 3].toInt() and 0xFF) or
            ((packet[offset + 4].toInt() and 0xFF) shl 8)
        if (packet.size < offset + 5 + payloadLength) return null
        return packet.copyOfRange(offset + 5, offset + 5 + payloadLength)
    }

    /** Command words the OPPO protocol uses. Values follow 1812z/OppoPods. */
    object Cmd {
        const val QUERY_PRODUCT_ID = 0x0103
        const val PRODUCT_ID_RESPONSE = 0x8103

        /** Set ANC mode; payload `[mode]`. */
        const val SET_ANC = 0x0404

        /** Query ANC mode; response [ANC_MODE_RESPONSE], push [ANC_MODE_NOTIFY]. */
        const val QUERY_ANC_MODE = 0x010C
        const val ANC_MODE_RESPONSE = 0x810C
        const val ANC_MODE_NOTIFY = 0x0204

        /** Query battery; response [BATTERY_RESPONSE] with component/level pairs. */
        const val QUERY_BATTERY = 0x0106
        const val BATTERY_RESPONSE = 0x8106

        /** Batch parameter query and its response. */
        const val QUERY_STATUS = 0x010D
        const val QUERY_STATUS_RESPONSE = 0x810D

        /** Set game (low-latency) mode; `[enabled]`. Bare ACK is [SET_FEATURE_RESPONSE]. */
        const val SET_GAME_MODE = 0x0403

        /** Generic feature-switch ACK shared by game mode and Hi-Res. */
        const val SET_FEATURE_RESPONSE = 0x8403

        /** Earbud-initiated feature-switch push. */
        const val FEATURE_SWITCH_NOTIFY = 0x0503
        const val FEATURE_SWITCH_NOTIFY_RESPONSE = 0x8503

        /** Set spatial audio mode; `[mode]`. */
        const val SET_SPATIAL_AUDIO = 0x0422
        const val SET_SPATIAL_AUDIO_RESPONSE = 0x8422
        const val SPATIAL_AUDIO_NOTIFY = 0x0510

        /** Subscribe handshake: ask which notification ids the bud supports, then register. */
        const val QUERY_NOTIFICATION_SUPPORT = 0x0200
        const val NOTIFICATION_SUPPORT_RESPONSE = 0x8200
        const val REGISTER_MULTI_NOTIFICATION = 0x0205
    }

    /**
     * ANC mode values as they appear on the wire. Some are bit flags, which is why the
     * numeric order does not match the UI order.
     */
    object AncMode {
        const val OFF = 0x01
        const val NOISE_CANCELLATION = 0x02
        const val TRANSPARENCY = 0x04
        const val ADAPTIVE_HIGH = 0x00
        const val ADAPTIVE_LOW = 0x08
        const val NOISE_CANCELLATION_DEEP = 0x10
        const val NOISE_CANCELLATION_MEDIUM = 0x20
        const val NOISE_CANCELLATION_LIGHT = 0x40
        const val NOISE_CANCELLATION_SMART = 0x80
    }

    /** Battery component ids in a [Cmd.BATTERY_RESPONSE] payload. */
    object BatteryComponent {
        const val LEFT = 1
        const val RIGHT = 2
        const val CASE = 3
    }
}
