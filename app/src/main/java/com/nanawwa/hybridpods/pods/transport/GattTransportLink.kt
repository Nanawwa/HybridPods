package com.nanawwa.hybridpods.pods.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * LE GATT link carrying GAIA v3 frames — the transport used by MOONDROP EDGE / EDGE 2 and
 * other dual-mode models.
 *
 * GAIA over GATT is a byte stream on a characteristic pair: the client writes frames to
 * the command characteristic and receives responses as notifications on the (usually
 * distinct) response characteristic. Qualcomm's GAIA service is
 * `00001100-d102-11e1-9b23-00025b00a5a5`, but the characteristic layout is discovered
 * rather than hard-coded, because firmware revisions ship both a two-characteristic
 * write/notify pair and a single bidirectional characteristic.
 *
 * Platform constraints that shape this class:
 *
 * 1. Callbacks arrive on a binder thread that the stack serialises. Every multi-step
 *    setup (connect → discover → bind → enable notifications) waits on an explicit latch
 *    rather than assuming ordering.
 * 2. MTU is negotiated, not assumed. The default 23-byte MTU leaves 20 payload bytes; a
 *    GAIA frame above that is chunked rather than rejected.
 * 3. Reads are exposed as a blocking [InputStream] because the session's packet reader is
 *    a blocking loop; notifications are queued and the stream drains them.
 */
internal class GattTransportLink(
    private val context: Context,
    private val device: BluetoothDevice,
    private val serviceUuid: UUID = GAIA_SERVICE,
) : PodTransportLink {

    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var notifyChar: BluetoothGattCharacteristic? = null

    @Volatile
    private var mtuPayload = DEFAULT_PAYLOAD

    private val writeLock = Any()
    private val inbox = LinkedBlockingQueue<ByteArray>()
    private val inboxStream = QueueInputStream(inbox)

    /** Signalled by [onDescriptorWrite] when the CCCD enable completes. */
    @Volatile
    private var cccdLatch: CountDownLatch? = null

    @Volatile
    private var cccdError: Throwable? = null

    @Volatile
    private var closed = false

    override val label: String = "GATT"

    override val endpointDescription: String get() = serviceUuid.toString()

    @SuppressLint("MissingPermission")
    override fun connect() {
        val setupLatch = CountDownLatch(1)
        var setupError: Throwable? = null

        val callback = object : BluetoothGattCallback() {

            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                when {
                    newState == BluetoothProfile.STATE_CONNECTED &&
                        status == BluetoothGatt.GATT_SUCCESS -> {
                        // Setup continues in onServicesDiscovered; nothing to release yet.
                        if (!g.discoverServices()) {
                            setupError = IOException("could not start service discovery")
                            setupLatch.countDown()
                        }
                    }
                    newState == BluetoothProfile.STATE_DISCONNECTED -> {
                        if (setupLatch.count > 0) {
                            setupError = IOException(
                                "GATT disconnected during setup (status=$status)",
                            )
                            setupLatch.countDown()
                        } else {
                            inbox.offer(EOF)
                        }
                    }
                }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                try {
                    if (status != BluetoothGatt.GATT_SUCCESS) {
                        throw IOException("service discovery failed (status=$status)")
                    }
                    val service = g.getService(serviceUuid)
                        ?: throw IOException("GAIA service $serviceUuid not found")
                    bindCharacteristics(g, service)
                    gatt = g
                } catch (t: Throwable) {
                    setupError = t
                } finally {
                    setupLatch.countDown()
                }
            }

            override fun onDescriptorWrite(
                g: BluetoothGatt,
                descriptor: BluetoothGattDescriptor,
                status: Int,
            ) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    cccdError = IOException("CCCD write failed (status=$status)")
                }
                cccdLatch?.countDown()
            }

            override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    mtuPayload = (mtu - ATT_HEADER).coerceAtLeast(DEFAULT_PAYLOAD)
                }
            }

            override fun onCharacteristicChanged(
                g: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
            ) {
                if (characteristic.uuid == notifyChar?.uuid) inbox.offer(value)
            }

            @Deprecated("Required on API < 33")
            override fun onCharacteristicChanged(
                g: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
            ) {
                @Suppress("DEPRECATION")
                val value = characteristic.value ?: return
                if (characteristic.uuid == notifyChar?.uuid) inbox.offer(value)
            }
        }

        val opened = device.connectGatt(
            context,
            false,
            callback,
            BluetoothDevice.TRANSPORT_LE,
        )
        gatt = opened

        if (!setupLatch.await(SETUP_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            tearDown(opened)
            throw IOException("GATT setup timed out after ${SETUP_TIMEOUT_SECONDS}s")
        }
        setupError?.let {
            tearDown(opened)
            throw IOException("GATT setup failed", it)
        }

        // Ask for a larger MTU only after the link is usable; a failure is not fatal,
        // the link simply keeps the default payload size.
        runCatching { opened.requestMtu(DESIRED_MTU) }
    }

    /**
     * Resolves the write/notify pair and enables notifications.
     *
     * Firmware that exposes a single bidirectional characteristic (write + notify on the
     * same UUID) is handled by picking it for both roles.
     */
    @SuppressLint("MissingPermission")
    private fun bindCharacteristics(g: BluetoothGatt, service: BluetoothGattService) {
        val chars = service.characteristics.orEmpty()
        val writable = chars.filter {
            it.properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
        }
        val notifiable = chars.filter {
            it.properties and (BluetoothGattCharacteristic.PROPERTY_NOTIFY or
                BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
        }
        val write = writable.firstOrNull()
            ?: throw IOException("GAIA service has no writable characteristic")
        val notify = notifiable.firstOrNull()
            ?: throw IOException("GAIA service has no notifiable characteristic")

        writeChar = write
        notifyChar = notify

        if (!g.setCharacteristicNotification(notify, true)) {
            throw IOException("could not enable local notifications")
        }
        val cccd = notify.getDescriptor(CCCD_UUID)
            ?: throw IOException("notify characteristic has no CCCD descriptor")

        val enable = if (notify.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) {
            BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
        } else {
            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        }

        val latch = CountDownLatch(1)
        cccdLatch = latch
        cccdError = null
        val queued = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeDescriptor(cccd, enable) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run {
                cccd.value = enable
                g.writeDescriptor(cccd)
            }
        }
        if (!queued) throw IOException("CCCD write was not queued")
        if (!latch.await(DESCRIPTOR_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            throw IOException("CCCD enable timed out")
        }
        cccdError?.let { throw IOException("CCCD enable failed", it) }
    }

    override fun write(frame: ByteArray) {
        val g = gatt ?: throw IOException("GATT link is closed")
        val characteristic = writeChar ?: throw IOException("GAIA write characteristic missing")
        synchronized(writeLock) {
            var offset = 0
            while (offset < frame.size) {
                val end = (offset + mtuPayload).coerceAtMost(frame.size)
                val chunk = frame.copyOfRange(offset, end)
                val writeType = if (characteristic.properties and
                    BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0
                ) {
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                } else {
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                }
                val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    g.writeCharacteristic(characteristic, chunk, writeType) ==
                        BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    run {
                        characteristic.writeType = writeType
                        characteristic.value = chunk
                        g.writeCharacteristic(characteristic)
                    }
                }
                if (!ok) throw IOException("GATT write rejected at offset $offset")
                offset = end
            }
        }
    }

    override fun read(buffer: ByteArray): Int = inboxStream.read(buffer)

    @SuppressLint("MissingPermission")
    override fun close() {
        if (closed) return
        closed = true
        inbox.offer(EOF)
        val g = gatt
        gatt = null
        if (g != null) runCatching { tearDown(g) }
    }

    @SuppressLint("MissingPermission")
    private fun tearDown(g: BluetoothGatt) {
        runCatching { g.disconnect() }
        runCatching { g.close() }
    }

    private class QueueInputStream(
        private val queue: LinkedBlockingQueue<ByteArray>,
    ) : InputStream() {
        private var current: ByteArray? = null
        private var position = 0

        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) == -1) -1 else one[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            while (true) {
                val chunk = current
                if (chunk != null && position < chunk.size) {
                    val count = minOf(len, chunk.size - position)
                    chunk.copyInto(b, off, position, position + count)
                    position += count
                    return count
                }
                val next = queue.take()
                if (next === EOF) return -1
                if (next.isEmpty()) continue
                current = next
                position = 0
            }
        }
    }

    companion object {
        /** Qualcomm GAIA service — the GATT counterpart of the SPP UUID. */
        val GAIA_SERVICE: UUID = UUID.fromString("00001100-d102-11e1-9b23-00025b00a5a5")

        private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        /** ATT notification/write header on top of the negotiated MTU. */
        private const val ATT_HEADER = 3
        private const val DEFAULT_PAYLOAD = 20
        private const val DESIRED_MTU = 517
        private const val SETUP_TIMEOUT_SECONDS = 20L
        private const val DESCRIPTOR_TIMEOUT_SECONDS = 10L

        private val EOF = ByteArray(0)
    }
}
