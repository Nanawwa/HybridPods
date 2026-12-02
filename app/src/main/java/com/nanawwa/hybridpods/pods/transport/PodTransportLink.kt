package com.nanawwa.hybridpods.pods.transport

import java.io.IOException

/**
 * A byte-oriented link to an earbud, independent of whether the bytes travel over a
 * Classic RFCOMM socket or an LE GATT characteristic.
 *
 * The session layer only ever wants three things from the link: write a frame, read a
 * stream of bytes, and close it. Everything protocol-specific stays above this interface;
 * everything platform-specific (SDP channel lookup vs. GATT service discovery) stays
 * below it.
 *
 * A link is single-use. [connect] may be called once; after [close] the instance is dead
 * and the session opens a new one. Implementations must make [close] safe to call at any
 * time, including from a different thread, and must unblock a pending [read] with `-1`
 * or an [IOException] once closed.
 */
interface PodTransportLink {

    /** Short name for logs: "RFCOMM" / "GATT". */
    val label: String

    /** Human-readable descriptor of what this link bound to (UUID or service/char). */
    val endpointDescription: String

    /**
     * Opens the underlying channel. Blocking; call from an IO dispatcher.
     *
     * @throws IOException when the channel cannot be established. The session treats this
     *   as a reconnect trigger, so a failure here must leave no half-open platform object.
     */
    @Throws(IOException::class)
    fun connect()

    /** Writes one complete frame. Implementations serialise concurrent callers. */
    @Throws(IOException::class)
    fun write(frame: ByteArray)

    /**
     * Blocking read of up to [buffer].size bytes.
     *
     * @return number of bytes read, or `-1` when the peer closed the channel.
     */
    @Throws(IOException::class)
    fun read(buffer: ByteArray): Int

    /** Closes the channel; must be idempotent and must not block on a pending read. */
    fun close()
}
