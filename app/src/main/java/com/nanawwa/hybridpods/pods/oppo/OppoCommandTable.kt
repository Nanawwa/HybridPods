package com.nanawwa.hybridpods.pods.oppo

/**
 * OPPO command vocabulary, ported from 1812z/OppoPods `Enums` (GPL-3.0).
 *
 * Payload shapes are not free-form: the firmware expects the ANC payload to start with
 * `01 01` and the feature bytes to follow. Adaptive is the one two-byte mode (`00 08`),
 * everything else is a single mode byte. These exact frames are in the official app's
 * captures, so they are reproduced verbatim rather than derived.
 */
object OppoCommandTable {

    /** `01 01 <mode>` — off / basic / transparency / intensity flavours. */
    private fun ancPacket(mode: Int): ByteArray = OppoPackets.buildPacket(
        cmd = OppoPackets.Cmd.SET_ANC,
        payload = byteArrayOf(0x01, 0x01, mode.toByte()),
    )

    /**
     * UI status (1..8, shared with the MOONDROP side) to an OPPO set-frame.
     *
     * 1 OFF / 2 NC / 3 TRANSPARENCY / 4 ADAPTIVE / 5 WIND(→smart) / 6 LIGHT / 7 MEDIUM /
     * 8 DEEP. Adaptive is the only mode that carries a second byte.
     */
    fun setAnc(uiStatus: Int): ByteArray? = when (uiStatus) {
        1 -> ancPacket(OppoPackets.AncMode.OFF)
        2 -> ancPacket(OppoPackets.AncMode.NOISE_CANCELLATION)
        3 -> ancPacket(OppoPackets.AncMode.TRANSPARENCY)
        4 -> OppoPackets.buildPacket(
            cmd = OppoPackets.Cmd.SET_ANC,
            payload = byteArrayOf(
                0x01, 0x01,
                OppoPackets.AncMode.ADAPTIVE_HIGH.toByte(),
                OppoPackets.AncMode.ADAPTIVE_LOW.toByte(),
            ),
        )
        5 -> ancPacket(OppoPackets.AncMode.NOISE_CANCELLATION_SMART)
        6 -> ancPacket(OppoPackets.AncMode.NOISE_CANCELLATION_LIGHT)
        7 -> ancPacket(OppoPackets.AncMode.NOISE_CANCELLATION_MEDIUM)
        8 -> ancPacket(OppoPackets.AncMode.NOISE_CANCELLATION_DEEP)
        else -> null
    }

    /** Older firmware swaps off/NC in the same frame; the profile decides which to send. */
    fun setAncCompatible(uiStatus: Int): ByteArray? = when (uiStatus) {
        1 -> ancPacket(OppoPackets.AncMode.NOISE_CANCELLATION)
        2 -> ancPacket(OppoPackets.AncMode.OFF)
        else -> setAnc(uiStatus)
    }

    val queryBattery: ByteArray = OppoPackets.buildPacket(
        cmd = OppoPackets.Cmd.QUERY_BATTERY,
        payload = byteArrayOf(0x00),
    )

    val queryAnc: ByteArray = OppoPackets.buildPacket(
        cmd = OppoPackets.Cmd.QUERY_ANC_MODE,
        payload = byteArrayOf(0x01, 0x01),
    )

    val queryStatus: ByteArray = OppoPackets.buildPacket(OppoPackets.Cmd.QUERY_STATUS)

    val queryProductId: ByteArray = OppoPackets.buildPacket(OppoPackets.Cmd.QUERY_PRODUCT_ID)

    val queryNotificationSupport: ByteArray =
        OppoPackets.buildPacket(OppoPackets.Cmd.QUERY_NOTIFICATION_SUPPORT)

    /** `[count, id…]` subscribe frame. */
    fun registerNotifications(ids: ByteArray): ByteArray {
        val payload = ByteArray(ids.size + 1)
        payload[0] = ids.size.toByte()
        ids.copyInto(payload, destinationOffset = 1)
        return OppoPackets.buildPacket(
            cmd = OppoPackets.Cmd.REGISTER_MULTI_NOTIFICATION,
            payload = payload,
        )
    }

    /** Game (low-latency) mode: payload carries the feature id then the desired state. */
    fun setGameMode(enabled: Boolean, featureId: Int = FEATURE_GAME_MODE_MAIN): ByteArray =
        OppoPackets.buildPacket(
            cmd = OppoPackets.Cmd.SET_GAME_MODE,
            payload = byteArrayOf(featureId.toByte(), if (enabled) 0x01 else 0x00),
        )

    /** Spatial audio mode: 0 off / 1 fixed / 2 head tracking. */
    fun setSpatialAudio(mode: Int): ByteArray = OppoPackets.buildPacket(
        cmd = OppoPackets.Cmd.SET_SPATIAL_AUDIO,
        payload = byteArrayOf(mode.toByte()),
    )

    /** Transparency vocal enhancement; `00 02` on / `00 01` off, with a distinct seq byte. */
    fun setTransparencyVocal(enabled: Boolean): ByteArray = OppoPackets.buildPacket(
        cmd = OppoPackets.Cmd.SET_ANC,
        seq = 0x57,
        payload = byteArrayOf(0x01, 0x01, 0x00, if (enabled) 0x02 else 0x01),
    )

    /** Hi-Res / LHDC style switch shares the generic feature frame. */
    fun setHiRes(enabled: Boolean): ByteArray = OppoPackets.buildPacket(
        cmd = OppoPackets.Cmd.SET_GAME_MODE,
        payload = byteArrayOf(FEATURE_HI_RES.toByte(), if (enabled) 0x01 else 0x00),
    )

    fun setDualConnection(enabled: Boolean): ByteArray = OppoPackets.buildPacket(
        cmd = OppoPackets.Cmd.SET_GAME_MODE,
        payload = byteArrayOf(FEATURE_DUAL_CONNECTION.toByte(), if (enabled) 0x01 else 0x00),
    )

    // Feature ids inside the generic SET_GAME_MODE frame.
    const val FEATURE_GAME_MODE_MAIN = 0x28
    const val FEATURE_HI_RES = 0x18
    const val FEATURE_DUAL_CONNECTION = 0x11
    const val FEATURE_SPATIAL_SOUND = 0x1B
}
