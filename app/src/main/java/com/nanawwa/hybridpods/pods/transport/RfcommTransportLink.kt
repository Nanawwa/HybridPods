package com.nanawwa.hybridpods.pods.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import java.io.IOException
import java.io.InputStream
import java.util.UUID

/**
 * Classic Bluetooth RFCOMM / SPP link.
 *
 * Which socket variant to try first is a vendor property, not a universal one:
 * - The official MOONDROP client opens an *insecure* socket (`ConnectionThread.createSocket`),
 *   so for MOONDROP buds that is tried first; some firmware only answers on the secure
 *   channel, so a secure socket is the fallback.
 * - OPPO buds are reached by the official HeyMelody client over the *secure* record; trying
 *   insecure first only costs a failed connection on every attempt.
 *
 * [secureFirst] selects the order; the other variant always stays as a fallback.
 */
internal class RfcommTransportLink(
    private val device: BluetoothDevice,
    private val uuid: UUID,
    private val secureFirst: Boolean = false,
) : PodTransportLink {

    private var socket: BluetoothSocket? = null
    private var input: InputStream? = null
    private val writeLock = Any()

    override val label: String = "RFCOMM"

    override val endpointDescription: String = uuid.toString()

    @SuppressLint("MissingPermission")
    override fun connect() {
        @SuppressLint("MissingPermission")
        fun insecure() = device.createInsecureRfcommSocketToServiceRecord(uuid)
        @SuppressLint("MissingPermission")
        fun secure() = device.createRfcommSocketToServiceRecord(uuid)

        val (first, second) = if (secureFirst) secure() to insecure() else insecure() to secure()
        val opened = try {
            first.connect()
            first
        } catch (firstFailure: IOException) {
            runCatching { first.close() }
            // Fall through to the other variant; the caller logs the reason via the
            // exception of this attempt if both fail.
            second.also { it.connect() }
        }
        socket = opened
        input = opened.inputStream
    }

    override fun write(frame: ByteArray) {
        val out = socket?.outputStream ?: throw IOException("RFCOMM socket is closed")
        // Several coroutines write to the one socket; a frame must never interleave.
        synchronized(writeLock) {
            out.write(frame)
            out.flush()
        }
    }

    override fun read(buffer: ByteArray): Int {
        val stream = input ?: throw IOException("RFCOMM stream is closed")
        return stream.read(buffer)
    }

    override fun close() {
        // Closing the socket unblocks a pending read() with an IOException on every
        // Android version we target.
        runCatching { socket?.close() }
        socket = null
        input = null
    }
}
