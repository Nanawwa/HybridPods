package com.nanawwa.hybridpods.hook

import android.annotation.SuppressLint
import android.app.BroadcastOptions
import android.app.StatusBarManager
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import com.nanawwa.hybridpods.BuildConfig
import com.nanawwa.hybridpods.bluetooth.EarphoneAddresses
import com.nanawwa.hybridpods.bluetooth.earphoneProfiles
import com.nanawwa.hybridpods.bluetooth.isLeAudioOnly
import com.nanawwa.hybridpods.bluetooth.queryConnectedEarphones
import com.nanawwa.hybridpods.config.ConfigManager
import com.nanawwa.hybridpods.hook.leaudio.LeAudioAddressLookup
import com.nanawwa.hybridpods.pods.SessionRegistry
import com.nanawwa.hybridpods.utils.SystemApisUtils.setIconVisibility
import com.nanawwa.hybridpods.utils.miuiStrongToast.data.OppoPodsAction

/**
 * The Bluetooth-process entry point: it watches A2DP connection state and starts or stops
 * the earbud session.
 *
 * HybridPods keeps HyperDrop's shape — both vendors are recognised, a user disconnect is
 * remembered, and the official-app yield is driven from here — and adds OppoPods' LE Audio
 * support. An OPPO earbud connected over LE Audio shows up under its LE address, which is
 * not the address the control channel answers on, so the LE-to-classic mapping below is
 * what lets such an earbud be controlled at all.
 */
object HeadsetStateDispatcher : HookContext() {
    private const val ADAPTER_SERVICE = "com.android.bluetooth.btservice.AdapterService"

    private var appRequestReceiverRegistered = false

    /** The running A2dpService, asked for its connected devices when the app starts or syncs. */
    @Volatile
    private var a2dpService: Any? = null

    /** The AdapterService as a Context, used to ask the Bluetooth stack for LE addresses. */
    @Volatile
    private var adapterService: Context? = null
    private val addressLookup by lazy {
        runCatching { LeAudioAddressLookup(findClass(ADAPTER_SERVICE)) }.getOrNull()
    }
    private val getAdapterService by lazy {
        runCatching { findMethod(ADAPTER_SERVICE, "getAdapterService") }.getOrNull()
    }
    private val getProfileAdapterService by lazy {
        runCatching { findMethod("com.android.bluetooth.profile.ProfileService", "getAdapterService") }.getOrNull()
    }

    private fun activeAdapterService(): Context? =
        runCatching { getAdapterService?.invoke(null) as? Context }.getOrNull() ?: adapterService

    private var checkedExistingConnection = false
    private var hasAppConnectionRequest = false

    /**
     * Addresses the user disconnected in the app. The earbud is left alone although it is
     * still connected over A2DP, until it connects anew or the user picks it again.
     */
    private val releasedByUser: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

    override fun onHook() {
        runCatching {
            hookAfter(findMethod(ADAPTER_SERVICE, "onCreate")) {
                adapterService = instance as? Context
                registerAppRequestReceiver(adapterService)
            }
        }.onFailure {
            Log.w("HybridPods", "AdapterService.onCreate hook skipped", it)
        }

        hookAfter(findMethodByParamCount("com.android.bluetooth.a2dp.A2dpService", "handleConnectionStateChanged", 3)) {
            val currState = args[2] as Int
            val fromState = args[1] as Int
            val device = args[0] as BluetoothDevice?
            val handler = getObjectField(instance, "mHandler") as Handler
            if (device == null || currState == fromState) {
                return@hookAfter
            }
            a2dpService = instance
            handler.post {
                Log.d("HybridPods", "A2DP Connection State: $currState, isOppoPod ${isOppoPod(device)}")
                val context = instance as ContextWrapper
                if (adapterService == null) {
                    adapterService = runCatching { getProfileAdapterService?.invoke(context) as? Context }.getOrNull()
                }
                registerAppRequestReceiver(context)
                if (currState == BluetoothHeadset.STATE_DISCONNECTED) releasedByUser.remove(device.address)
                // An LE Audio earbud that only carries audio (no control channel) is left to
                // the system; the control device, when there is one, is resolved below.
                if (!isOppoPod(device) || isAudioOnly(device)) return@post

                val statusBarManager = context.getSystemService("statusbar") as StatusBarManager
                if (currState == BluetoothHeadset.STATE_CONNECTED) {
                    // A fresh connection is never held back by an earlier disconnect in the app.
                    releasedByUser.remove(device.address)
                    // With the forced status-bar icon off the module leaves the icon to the system.
                    if (ConfigManager.forceHeadsetIcon()) {
                        statusBarManager.setIconVisibility("wireless_headset", true)
                    }
                    val control = controlDevice(context, device) ?: device
                    if (!SessionRegistry.current().isTracking(control)) {
                        SessionRegistry.current().connectPod(context, control, prefs)
                    }
                } else if (currState == BluetoothHeadset.STATE_DISCONNECTING || currState == BluetoothHeadset.STATE_DISCONNECTED) {
                    // The module hides the icon itself on disconnect, so it must get past the
                    // guard that keeps the icon forced on, or the icon outlives the earbud.
                    ForceStatusBarHeadsetIconGuard.allowModuleHide()
                    statusBarManager.setIconVisibility("wireless_headset", false)
                    val control = controlDevice(context, device) ?: device
                    if (SessionRegistry.current().isTracking(control)) {
                        SessionRegistry.current().disconnectedPod(context, control)
                    }
                }
            }
        }
    }

    /**
     * Starts a session for an earbud that is connected over A2DP but has none: one that was
     * already connected when this process came up, or one whose session was lost. Like the
     * official app, the list of connected A2DP devices is the starting point; a session that
     * is already bound to an earbud is left alone (one earbud at a time).
     *
     * Every connected earbud is resolved to its control device first, so an OPPO earbud that
     * is paired over LE Audio is found through its classic address.
     */
    private fun reconcileConnectedDevices(context: Context) {
        val session = SessionRegistry.current()
        if (session.hasActiveSession()) return
        for (candidate in ConnectedDeviceDiscovery.connectedA2dpDevices(a2dpService)) {
            val device = controlDevice(context, candidate) ?: continue
            val address = device.address
            if (!isOppoPod(device) || address in releasedByUser) continue
            Log.d("HybridPods", "connected earbud without session device=${device.name}/$address; starting one")
            session.connectPod(context, device, prefs)
            return
        }
    }

    private fun registerAppRequestReceiver(context: Context?) {
        if (context == null || appRequestReceiverRegistered) return
        context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (context == null) return
                when (intent?.action) {
                    OppoPodsAction.ACTION_PODS_UI_INIT,
                    OppoPodsAction.ACTION_REFRESH_STATUS -> {
                        // The app needs the LE-to-classic address mapping to show an LE Audio
                        // earbud as one device, so it rides along on the alive ping.
                        publishAddressMappings(context, readAddressMappings(context))
                        reconcileConnectedDevices(context)
                    }
                    OppoPodsAction.ACTION_CONNECT_POD_REQUEST -> {
                        val incoming = intent.getParcelableExtra("device", BluetoothDevice::class.java) ?: return
                        val device = controlDevice(context, incoming)
                        if (device == null) {
                            // No control channel for this earbud (an audio-only LE device):
                            // tell the app rather than leaving it waiting.
                            publishAddressMappings(context, EarphoneAddresses.decode(listOf(incoming.address)))
                            context.sendBroadcast(Intent(OppoPodsAction.ACTION_PODS_CONNECTION_STATE_CHANGED).apply {
                                setPackage(BuildConfig.APPLICATION_ID)
                                putExtra("state", "error")
                                putExtra("address", incoming.address)
                            })
                            return
                        }
                        if (device.address != incoming.address) {
                            val resolved = EarphoneAddresses.decode(listOf("${incoming.address}=${device.address}"))
                            publishAddressMappings(context, resolved)
                        }
                        Log.d("HybridPods", "connect request from app device=${device.name}/${device.address}")
                        releasedByUser.remove(device.address)
                        SessionRegistry.current().connectPod(context, device, prefs, appRequested = true)
                    }
                    OppoPodsAction.ACTION_DISCONNECT_POD_REQUEST -> {
                        val incoming = intent.getParcelableExtra("device", BluetoothDevice::class.java) ?: return
                        val session = SessionRegistry.current()
                        val device = if (session.isTracking(incoming)) {
                            incoming
                        } else {
                            controlDevice(context, incoming) ?: return
                        }
                        Log.d("HybridPods", "disconnect request from app device=${device.name}/${device.address}")
                        releasedByUser.add(device.address)
                        if (session.isTracking(device)) {
                            session.disconnectedPod(context, device)
                        }
                    }
                    OppoPodsAction.ACTION_OFFICIAL_APP_PRESENCE -> {
                        val fromPackage = intent?.getStringExtra(OppoPodsAction.EXTRA_OFFICIAL_APP_PACKAGE)
                        if (fromPackage == null || !ConfigManager.officialAppPackages().contains(fromPackage)) return
                        ConfigManager.refreshFromPrefs(prefs)
                        SessionRegistry.current().noteOfficialAppPresence()
                    }
                    OppoPodsAction.ACTION_CONFIG_CHANGED -> {
                        ConfigManager.refreshFromPrefs(prefs)
                        SessionRegistry.current().evaluateYield()
                    }
                }
            }
        }, IntentFilter().apply {
            addAction(OppoPodsAction.ACTION_PODS_UI_INIT)
            addAction(OppoPodsAction.ACTION_REFRESH_STATUS)
            addAction(OppoPodsAction.ACTION_CONNECT_POD_REQUEST)
            addAction(OppoPodsAction.ACTION_DISCONNECT_POD_REQUEST)
            addAction(OppoPodsAction.ACTION_OFFICIAL_APP_PRESENCE)
            addAction(OppoPodsAction.ACTION_CONFIG_CHANGED)
        }, Context.RECEIVER_EXPORTED)
        appRequestReceiverRegistered = true
    }

    /** Hands the current LE-to-classic address mapping to the app. */
    private fun publishAddressMappings(context: Context, addresses: EarphoneAddresses) {
        val response = Intent(OppoPodsAction.ACTION_MODULE_BLUETOOTH_SERVICE_ALIVE).apply {
            setPackage(BuildConfig.APPLICATION_ID)
            putStringArrayListExtra(OppoPodsAction.EXTRA_LE_AUDIO_ADDRESSES, ArrayList(addresses.encode()))
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        }
        val options = BroadcastOptions.makeBasic().setShareIdentityEnabled(true)
        context.sendBroadcast(response, null, options.toBundle())
    }

    /**
     * Reads the LE-to-classic address mapping from the Bluetooth stack: every bonded
     * earbud is paired with the classic device that carries its control channel.
     */
    @SuppressLint("MissingPermission")
    private fun readAddressMappings(context: Context): EarphoneAddresses {
        val service = activeAdapterService()
        val lookup = addressLookup
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        val bonded = runCatching { adapter?.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        val audioOnly = bonded.filter(::isAudioOnly).mapTo(mutableSetOf()) { it.address }
        val direct = bonded.mapNotNull { device ->
            val classic = lookup?.classicDevice(service, device.address) ?: return@mapNotNull null
            if (classic.address == device.address || isAudioOnly(classic)) null else device.address to classic.address
        }.toMap()
        val classicAddresses = direct.values + bonded.filter {
            it.address !in direct && it.address !in audioOnly &&
                (it.type == BluetoothDevice.DEVICE_TYPE_CLASSIC || it.type == BluetoothDevice.DEVICE_TYPE_DUAL)
        }.map { it.address }
        val entries = buildList {
            addAll(audioOnly)
            direct.forEach { (le, classic) -> add("$le=$classic") }
            for (address in classicAddresses.distinct()) {
                lookup?.leDevices(service, address).orEmpty().forEach { le ->
                    if (le.address !in direct) add("${le.address}=$address")
                }
            }
        }
        return EarphoneAddresses.decode(entries)
    }

    private fun isAudioOnly(device: BluetoothDevice, fromLeAudioProfile: Boolean = false): Boolean =
        addressLookup?.isAudioOnly(device, fromLeAudioProfile) ?: device.isLeAudioOnly(fromLeAudioProfile)

    /**
     * The device an earbud's control channel lives on. For a classic earbud that is the
     * device itself; for an earbud seen over LE Audio it is the paired classic device, or
     * null when the earbud only carries audio.
     */
    private fun controlDevice(
        context: Context,
        device: BluetoothDevice,
        fromLeAudioProfile: Boolean = false,
    ): BluetoothDevice? {
        val direct = addressLookup?.classicDevice(activeAdapterService(), device.address)
        if (direct != null && direct.address != device.address && !isAudioOnly(direct)) return direct

        val address = readAddressMappings(context).controlAddress(device.address) ?: return null
        if (address == device.address) return device.takeUnless { isAudioOnly(it, fromLeAudioProfile) }
        val main = context.getSystemService(BluetoothManager::class.java)?.adapter?.getRemoteDevice(address)
        return main?.takeUnless { isAudioOnly(it) }
    }

    /**
     * True for an earbud either vendor's model table knows. The name still says "OppoPod":
     * both predecessors used OPPO's vocabulary for the shared earbud concept.
     */
    @SuppressLint("MissingPermission")
    fun isOppoPod(device: BluetoothDevice): Boolean {
        val name = device.name ?: return false
        return com.nanawwa.hybridpods.device.DeviceRegistry.isSupported(name)
    }
}
