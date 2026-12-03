package com.nanawwa.hybridpods.pods.transport

import android.content.Context
import android.bluetooth.BluetoothDevice
import com.nanawwa.hybridpods.BuildConfig
import com.nanawwa.hybridpods.device.PodTransport
import com.nanawwa.hybridpods.device.protocol.GaiaTransport
import com.nanawwa.hybridpods.pods.transport.GattTransportLink.Companion.GAIA_SERVICE
import java.io.IOException
import java.util.UUID

/**
 * Builds the [PodTransportLink] a model's profile asks for, with a fallback chain.
 *
 * The profile's declared [PodTransport] is a *first choice*, not a guarantee: a dual-mode
 * earbud can be paired over Classic while its control channel lives on LE (EDGE / EDGE 2),
 * and a model declared as BLE can still answer on SPP after a firmware change. So the
 * chain is:
 *
 * 1. Every transport the profile declares, in declaration order.
 * 2. If all of them fail and the profile did not declare SPP, one SPP attempt — this is
 *    what saves a mis-declared model from being uncontrollable.
 *
 * The caller logs which link won, because "declared BLE, actually SPP" is exactly the
 * signal needed to correct a model archive.
 */
internal object PodTransportFactory {

    data class Candidate(
        val transport: PodTransport,
        val label: String,
        val build: () -> PodTransportLink,
    )

    fun candidates(
        context: Context,
        device: BluetoothDevice,
        declared: List<PodTransport>,
        sppUuid: UUID = UUID.fromString(GaiaTransport.SPP_UUID),
        // MOONDROP buds answer the insecure socket first, OPPO buds the secure one.
        secureFirst: Boolean = false,
    ): List<Candidate> {
        val ordered = declared.ifEmpty { listOf(PodTransport.RFCOMM_GAIA) }
        val list = ordered.map { transport ->
            when (transport) {
                PodTransport.RFCOMM_GAIA -> Candidate(
                    PodTransport.RFCOMM_GAIA,
                    "RFCOMM",
                ) { RfcommTransportLink(device, sppUuid, secureFirst) }

                PodTransport.BLE_GAIA -> Candidate(
                    PodTransport.BLE_GAIA,
                    "GATT",
                ) { GattTransportLink(context, device, GAIA_SERVICE) }

                // BLE_SRC_9ECA is a private Bluetrum service, not a GAIA carrier. It has no
                // control path in this build; declaring it falls back to GAIA transports.
                PodTransport.BLE_SRC_9ECA -> Candidate(
                    PodTransport.BLE_GAIA,
                    "GATT(9ECA→GAIA)",
                ) { GattTransportLink(context, device, GAIA_SERVICE) }
            }
        }
        if (ordered.none { it == PodTransport.RFCOMM_GAIA }) {
            return list + Candidate(PodTransport.RFCOMM_GAIA, "RFCOMM(fallback)") {
                RfcommTransportLink(device, sppUuid, secureFirst)
            }
        }
        return list
    }

    /**
     * Opens the first transport that connects. Returns the live link and the candidate that
     * produced it, so the caller can log a mismatch against the declared profile.
     *
     * @throws IOException when every candidate failed; the message names each attempt.
     */
    fun openFirstWorking(
        candidates: List<Candidate>,
        onAttempt: (label: String, error: Throwable?) -> Unit,
    ): Pair<PodTransportLink, Candidate> {
        val failures = mutableListOf<String>()
        for (candidate in candidates) {
            val link = candidate.build()
            try {
                link.connect()
                onAttempt(candidate.label, null)
                return link to candidate
            } catch (t: Throwable) {
                runCatching { link.close() }
                failures += "${candidate.label}: ${t.message ?: t.javaClass.simpleName}"
                onAttempt(candidate.label, t)
            }
        }
        throw IOException("no transport reachable — ${failures.joinToString("; ")}")
    }

    /** Log tag shared by the transport layer. */
    const val TAG: String = "HybridPods-Transport"

    /** True when debug logging of every TX/RX frame is on. */
    val verboseLogging: Boolean get() = BuildConfig.DEBUG
}
