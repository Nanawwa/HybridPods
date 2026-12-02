package com.nanawwa.hybridpods.pods.oppo

/**
 * Extracts OPOv1 frames from a byte stream and reassembles numbered fragments.
 *
 * Ported from 1812z/OppoPods (`OppoPacketFramer`, GPL-3.0). A stream read can split a
 * packet anywhere, merge several packets, and interleave fragments of one long message,
 * so the framer keeps three pieces of state: the unparsed tail, the fragment accumulator,
 * and the next expected fragment number.
 *
 * Frame layout (see [OppoPackets]): `AA <len> <control> <reserved> <cmd:2B> <seq>
 * <payloadLen:2B> <payload>`. [control] carries the fragment state in its low two bits and
 * the fragment number lives in [reserved]; an unfragmented frame has control 0.
 *
 * Resynchronisation rule: a byte that does not start a plausible frame is skipped one at a
 * time rather than discarding the whole buffer. A 0xAA inside a payload therefore costs at
 * most a re-scan, never a dropped message.
 */
class OppoPacketFramer {

    private var pending = ByteArray(0)
    private var message = ByteArray(0)
    private var nextFragment: Int? = null

    /** Feeds a chunk and returns every complete packet it finished. */
    fun append(bytes: ByteArray, length: Int = bytes.size): List<ByteArray> {
        if (length <= 0) return emptyList()
        pending += bytes.copyOf(length)
        val packets = mutableListOf<ByteArray>()
        var offset = 0
        while (offset < pending.size) {
            if (pending[offset] != OppoPackets.HEADER) {
                offset++
                continue
            }
            if (pending.size - offset < 2) break
            val first = pending[offset + 1].toInt() and 0xFF
            val lengthBytes = if (first < 0x80) 1 else 2
            if (pending.size - offset < 1 + lengthBytes) break
            val second = if (lengthBytes == 2) pending[offset + 2].toInt() and 0xFF else 0
            val bodyLength = (first and 0x7F) or (second shl 7)
            val body = offset + 1 + lengthBytes
            val end = body + bodyLength
            // A second length byte with its own high bit set is not a length; a body too
            // short to hold control+reserved+cmd+seq+payLen is a desync.
            if (second >= 0x80 || bodyLength < 7 || end - offset > MAX_FRAME_SIZE) {
                offset++
                continue
            }
            if (end > pending.size) break
            decode(body, end)?.let(packets::add)
            offset = end
        }
        pending = pending.copyOfRange(offset, pending.size)
        return packets
    }

    /** Drops all buffered state; call when the transport reconnects. */
    fun reset() {
        pending = ByteArray(0)
        clearFragments()
    }

    private fun decode(body: Int, end: Int): ByteArray? {
        val control = pending[body].toInt() and 0x03
        if (control == 0) {
            clearFragments()
            // Skip control + reserved, keep cmd onward.
            return completePacket(pending.copyOfRange(body + 2, end))
        }
        val fragment = pending[body + 1].toInt() and 0xFF
        if (control == 1) clearFragments()
        val expected = if (control == 1) 0 else nextFragment
        val chunkStart = body + 2
        if (chunkStart > end) {
            clearFragments()
            return null
        }
        if (fragment != expected || message.size + end - chunkStart > MAX_MESSAGE_SIZE) {
            clearFragments()
            return null
        }
        message += pending.copyOfRange(chunkStart, end)
        nextFragment = (fragment + 1) and 0xFF
        if (control != 3) return null
        val packet = completePacket(message)
        clearFragments()
        return packet
    }

    private fun clearFragments() {
        nextFragment = null
        message = ByteArray(0)
    }

    /**
     * Validates the inner frame: `cmd:2B LE`, `seq:1B`, `payloadLen:2B LE`, payload.
     * A message whose declared payload length disagrees with its actual size is corrupt.
     */
    private fun completePacket(inner: ByteArray): ByteArray? {
        if (inner.size < 5) return null
        val payloadLength = (inner[3].toInt() and 0xFF) or ((inner[4].toInt() and 0xFF) shl 8)
        if (inner.size != 5 + payloadLength) return null
        val command = (inner[0].toInt() and 0xFF) or ((inner[1].toInt() and 0xFF) shl 8)
        return OppoPackets.buildPacket(command, inner[2].toInt() and 0xFF, inner.copyOfRange(5, inner.size))
    }

    private companion object {
        const val MAX_FRAME_SIZE = 12_388
        const val MAX_MESSAGE_SIZE = 16_383 - 2
    }
}
