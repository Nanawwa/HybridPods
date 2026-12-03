package com.nanawwa.hybridpods.hook

import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.net.Uri
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.nanawwa.hybridpods.BuildConfig
import com.nanawwa.hybridpods.device.DeviceRegistry
import com.nanawwa.hybridpods.pods.AncStrength
import com.nanawwa.hybridpods.pods.NoiseControlMode
import com.nanawwa.hybridpods.pods.toUiStatus
import com.nanawwa.hybridpods.utils.miuiStrongToast.data.BatteryParams
import com.nanawwa.hybridpods.utils.miuiStrongToast.data.OppoPodsAction
import com.nanawwa.hybridpods.utils.miuiStrongToast.data.PodParams
import java.util.WeakHashMap

@SuppressLint("MissingPermission")
object SettingsHeadsetHook : HookContext() {
    private const val TAG = "HybridPods-Settings"
    const val ACTION_OPEN_BT_DEVICE_DETAILS = "com.nanawwa.hybridpods.action.OPEN_BT_DEVICE_DETAILS"
    const val EXTRA_DEVICE_ADDRESS = "device_address"
    private val MODULE_PACKAGE = BuildConfig.APPLICATION_ID
    private const val PUDDING_IMAGE_NAME = "builtin_img_box.png"
    private const val PREFS_NAME = "hybridpods_milink_state"
    private val knownOppoAddresses = linkedSetOf<String>()
    // WeakHashMap's iterators throw NoSuchElementException when a collection happens during
    // iteration (its iterator skips entries whose referent was cleared). That is not an
    // academic hazard here: it crashed the whole Settings process while a battery broadcast was
    // being handled, which the user saw as the headset page flashing and vanishing. Every read
    // goes through these snapshot helpers, which hold the map's own lock while copying.
    private val batteryViews = WeakHashMap<Any, BluetoothDevice>()
    private val headsetFragments = WeakHashMap<Any, Boolean>()

    private fun batteryViewSnapshot(): List<Pair<Any, BluetoothDevice>> =
        synchronized(batteryViews) { batteryViews.entries.map { it.key to it.value } }

    private fun headsetFragmentSnapshot(): List<Any> =
        synchronized(headsetFragments) { headsetFragments.keys.toList() }
    private var context: Context? = null
    private var receiverRegistered = false
    private var controlYielded = false
    private var deviceDetailsBridgeRegistered = false
    private var currentAddress: String? = null
    private var currentName: String? = null
    private var currentBattery: BatteryParams = BatteryParams()
    private var currentAnc = 1
    /**
     * Last ANC strength used, so re-entering noise cancellation restores it. Read lazily: the
     * object is constructed before HookEntry assigns [prefs].
     */
    private var lastAncStrength = 4
    private var lastAncStrengthLoaded = false
    private var currentTransparencyVocalEnhancement = false
    private var proxyCheckSupportCalls = 0
    private var proxySetCommonCommandCalls = 0
    private var proxyGetDeviceConfigCalls = 0
    private var proxyGetCommonConfigCalls = 0
    private val refreshHandler = Handler(Looper.getMainLooper())

    // Status reaches this page as broadcasts from the Bluetooth process (battery, ANC,
    // connect/disconnect). There is deliberately no poll here: HyperDrop never had one, and
    // a 3s tick would call updateAncUi() on the fragment, repainting the native four-dot
    // widget just after the overlay had hidden it — a visible flash every three seconds.

    override fun onHook() {
        hookDeviceDetailsBridge()
        hookActivityEntry()
        hookSupportChecks()
        hookServiceProxy()
        hookBatteryView()
        hookFragmentState()
        hookFragmentAncRefresh()
        hookDeviceProfilesSettings()
        hookBypassXiaomiHeadsetPage()
        hookRfcommLogBridge()
    }

    /** Lets the module app's RFCOMM debug page pull logs from the Settings process. */
    private fun hookRfcommLogBridge() {
        runCatching {
            hookAfter(findMethod("android.app.Application", "attach", Context::class.java)) {
                val base = args[0] as? Context ?: return@hookAfter
                if (base.packageName != "com.android.settings") return@hookAfter
                RfcommLogBridge.install(base, "settings")
            }
        }.onFailure { Log.w(TAG, "rfcomm log bridge install skipped", it) }
    }


    /**
     * Bridge into the Settings process so HyperDrop can open Xiaomi's ordinary Bluetooth
     * device detail page (DeviceProfilesSettings) for the headset. Launching SubSettings
     * directly from a third-party UID is restricted on some builds, so the actual
     * startActivity call is performed from Settings.
     */
    private fun hookDeviceDetailsBridge() {
        runCatching {
            hookAfter(findMethod("android.app.Application", "attach", Context::class.java)) {
                val base = args[0] as? Context ?: return@hookAfter
                if (base.packageName != "com.android.settings") return@hookAfter
                registerDeviceDetailsBridge(base)
            }
        }.onFailure { Log.w(TAG, "hook Settings Application.attach bridge skipped", it) }
    }

    private fun registerDeviceDetailsBridge(base: Context) {
        if (deviceDetailsBridgeRegistered) return
        val filter = IntentFilter(ACTION_OPEN_BT_DEVICE_DETAILS)
        base.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val ctx = context ?: base
                val address = intent?.getStringExtra(EXTRA_DEVICE_ADDRESS).orEmpty()
                if (address.isBlank()) return
                openGenericBluetoothDetailsInsideSettings(ctx, address)
            }
        }, filter, Context.RECEIVER_EXPORTED)
        deviceDetailsBridgeRegistered = true
        Log.d(TAG, "generic Bluetooth details bridge registered")
    }

    private fun openGenericBluetoothDetailsInsideSettings(context: Context, address: String) {
        val device = runCatching { BluetoothAdapter.getDefaultAdapter()?.getRemoteDevice(address) }.getOrNull()
        if (device == null) {
            runCatching {
                context.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }.onFailure { Log.e(TAG, "Bluetooth settings fallback failed", it) }
            return
        }
        val args = Bundle().apply { putParcelable("device", device) }
        val subSettings = Intent().apply {
            setClassName("com.android.settings", "com.android.settings.SubSettings")
            putExtra(":settings:show_fragment", "com.android.settings.bluetooth.DeviceProfilesSettings")
            putExtra(":settings:show_fragment_args", args)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { context.startActivity(subSettings) }
            .onSuccess { Log.d(TAG, "opened DeviceProfilesSettings address=$address") }
            .onFailure { first ->
                Log.w(TAG, "SubSettings DeviceProfilesSettings failed, falling back to Bluetooth settings", first)
                runCatching {
                    context.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }.onFailure { Log.e(TAG, "Bluetooth settings fallback failed", it) }
            }
    }

    private fun hookActivityEntry() {
        runCatching {
            hookBefore(findMethod("com.android.settings.bluetooth.MiuiHeadsetActivity", "onCreate", Bundle::class.java)) {
                val activity = instance as? Context ?: return@hookBefore
                registerStatusReceiver(activity)
                val intent = callMethod(instance, "getIntent") as? Intent ?: return@hookBefore
                val device = intent.parcelableDevice("android.bluetooth.device.extra.DEVICE")
                Log.d(TAG, "Activity.onCreate before device=${device.describe()} support=${intent.getStringExtra("MIUI_HEADSET_SUPPORT")} comeFrom=${intent.getStringExtra("COME_FROM")} btAddress=${intent.getStringExtra("bluetoothaddress")} known=$knownOppoAddresses current=$currentAddress")
                if (!isOppoPod(device)) return@hookBefore
                intent.putExtra("MIUI_HEADSET_SUPPORT", fakeSupport())
                intent.putExtra("COME_FROM", intent.getStringExtra("COME_FROM") ?: "MIUI_BLUETOOTH_SETTINGS")
                intent.putExtra("DEVICE_ID", fakeDeviceId())
                Log.d(TAG, "MiuiHeadsetActivity intent patched address=${device?.address} fakeDeviceId=${fakeDeviceId()}")

            }
            hookActivityStringGetter("getDeviceID") { fakeDeviceId() }
            hookActivityStringGetter("getSupport") { fakeSupport() }
        }.onFailure { Log.w(TAG, "hook MiuiHeadsetActivity skipped", it) }

        // HyperOS owns the native headset page, but the product artwork is replaced with
        // our built-in transparent MOONDROP PUDDING image. This is the safe fix5 route:
        // patch only the final large ImageView and never globally hook ImageView setters.
        runCatching {
            hookAfter(findMethod("com.android.settings.bluetooth.MiuiHeadsetActivity", "onCreate", Bundle::class.java)) {
                val activity = instance as? Activity ?: return@hookAfter
                if (activity.isFinishing) return@hookAfter
                val device = activity.intent.parcelableDevice("android.bluetooth.device.extra.DEVICE")
                if (!isOppoPod(device)) return@hookAfter
                scheduleActivityProductImagePatch(activity)
            }
        }.onFailure { Log.w(TAG, "hook MiuiHeadsetActivity product image skipped", it) }

        runCatching {
            hookBefore(findMethod("com.android.settings.bluetooth.MiuiHeadsetActivityPlugin", "onCreate", Bundle::class.java)) {
                val activity = instance as? Context ?: return@hookBefore
                registerStatusReceiver(activity)
                val intent = callMethod(instance, "getIntent") as? Intent ?: return@hookBefore
                val device = intent.parcelableDevice("android.bluetooth.device.extra.DEVICE")
                Log.d(TAG, "Plugin.onCreate before device=${device.describe()} support=${intent.getStringExtra("MIUI_HEADSET_SUPPORT")} comeFrom=${intent.getStringExtra("COME_FROM")} btAddress=${intent.getStringExtra("bluetoothaddress")} known=$knownOppoAddresses current=$currentAddress")
                if (!isOppoPod(device)) return@hookBefore
                intent.putExtra("MIUI_HEADSET_SUPPORT", fakeSupport())
                intent.putExtra("DEVICE_ID", fakeDeviceId())
                Log.d(TAG, "MiuiHeadsetActivityPlugin intent patched address=${device?.address}")
            }
        }.onFailure { Log.w(TAG, "hook MiuiHeadsetActivityPlugin skipped", it) }
    }

    private fun hookActivityStringGetter(methodName: String, value: () -> String) {
        runCatching {
            hookAfter(findMethodByParamCount("com.android.settings.bluetooth.MiuiHeadsetActivity", methodName, 0)) {
                val device = runCatching { getObjectField(instance, "mDevice") as? BluetoothDevice }.getOrNull()
                Log.d(TAG, "Activity.$methodName old=$result device=${device.describe()} isOppo=${isOppoPod(device)}")
                if (!isOppoPod(device)) return@hookAfter
                result = value()
                Log.d(TAG, "Activity.$methodName forced=$result")
            }
        }.onFailure { Log.w(TAG, "hook MiuiHeadsetActivity.$methodName skipped", it) }
    }

    private fun hookSupportChecks() {
        hookStringStaticResult("com.android.settings.bluetooth.HeadsetIDConstants", "checkSupport") { support ->
            support.startsWith(fakeDeviceId()) || support.contains(fakeDeviceId())
        }
        hookStringStaticResult("com.android.settings.bluetooth.HeadsetIDConstants", "isTWS01Headset") { it == fakeDeviceId() }
        hookStringStaticResult("com.android.settings.bluetooth.HeadsetIDConstants", "isK77sHeadset") { false }
        hookBleMmaConnectByContext()
        hookBleMmaConnectByService()
    }

    private fun hookStringStaticResult(className: String, methodName: String, resultForValue: (String) -> Any) {
        runCatching {
            hookAfter(findMethod(className, methodName, String::class.java)) {
                val value = args[0] as? String ?: return@hookAfter
                Log.d(TAG, "$className.$methodName value=$value old=$result")
                val deviceId = fakeDeviceId()
                if (value != deviceId && !value.startsWith(deviceId)) return@hookAfter
                result = resultForValue(value)
                Log.d(TAG, "$className.$methodName forced value=$value result=$result")
            }
        }.onFailure { Log.w(TAG, "hook $className.$methodName(String) skipped", it) }
    }

    private fun hookBleMmaConnectByContext() {
        runCatching {
            hookAfter(findMethod("com.android.settings.bluetooth.HeadsetIDConstants", "isBleMmaConnect", Context::class.java, BluetoothDevice::class.java, String::class.java)) {
                val device = args[1] as? BluetoothDevice
                val deviceId = args[2] as? String
                Log.d(TAG, "isBleMmaConnect(Context) old=$result device=${device.describe()} deviceId=$deviceId service=${runCatching { callMethod(args[0], "getService") }.getOrNull()}")
                if (deviceId == fakeDeviceId() || isOppoPod(device)) {
                    result = true
                    Log.d(TAG, "isBleMmaConnect(Context) forced true")
                }
            }
        }.onFailure { Log.w(TAG, "hook HeadsetIDConstants.isBleMmaConnect(Context) skipped", it) }
    }

    private fun hookBleMmaConnectByService() {
        runCatching {
            val serviceClass = findClass("com.android.bluetooth.ble.app.IMiuiHeadsetService")
            hookAfter(findMethod("com.android.settings.bluetooth.HeadsetIDConstants", "isBleMmaConnect", serviceClass, BluetoothDevice::class.java, String::class.java)) {
                val device = args[1] as? BluetoothDevice
                val deviceId = args[2] as? String
                Log.d(TAG, "isBleMmaConnect(Service) old=$result service=${args[0]} device=${device.describe()} deviceId=$deviceId")
                if (deviceId == fakeDeviceId() || isOppoPod(device)) {
                    result = true
                    Log.d(TAG, "isBleMmaConnect(Service) forced true")
                }
            }
        }.onFailure { Log.w(TAG, "hook HeadsetIDConstants.isBleMmaConnect(Service) skipped", it) }
    }

    private fun hookServiceProxy() {
        val proxyClass = "com.android.bluetooth.ble.app.IMiuiHeadsetService\$Stub\$Proxy"
        hookProxyStringResult(proxyClass, "checkSupport", BluetoothDevice::class.java) { fakeSupport() }
        hookProxyStringArgResult(proxyClass, "getDeviceInfo") { fakeSupport() }
        hookProxyStringArgResult(proxyClass, "isSupportAudioSwitch") { "1" }
        hookProxyStringArgResult(proxyClass, "setCommonCommand", Int::class.java, String::class.java, BluetoothDevice::class.java) { commandArgs ->
            val command = commandArgs[0] as? Int
            if (command == 102) "0" else "1"
        }
        hookProxyVoidDeviceNoop(proxyClass, "connect", BluetoothDevice::class.java)
        hookProxyVoidDeviceNoop(proxyClass, "getDeviceConfig", BluetoothDevice::class.java)
        hookProxyVoidDeviceStringNoop(proxyClass, "getCommonConfig", BluetoothDevice::class.java, String::class.java)
        hookProxyBooleanStringResult(proxyClass, "isMiTWS") { true }
        hookProxyBooleanStringResult(proxyClass, "checkIsMiTWS") { true }
        hookProxyBooleanStringResult(proxyClass, "getRingFindState") { false }
        hookProxyVoidDeviceCommand(proxyClass, "changeAncMode", Int::class.java, BluetoothDevice::class.java) { commandArgs ->
            val miMode = commandArgs[0] as? Int ?: return@hookProxyVoidDeviceCommand null
            oppoAncFromSettings(miMode)
        }
        hookProxyVoidDeviceCommand(proxyClass, "changeAncLevel", String::class.java, BluetoothDevice::class.java) { commandArgs ->
            val level = commandArgs[0] as? String ?: return@hookProxyVoidDeviceCommand null
            oppoAncFromLevelCommand(level)
        }
    }

    private fun hookProxyStringResult(className: String, methodName: String, vararg parameterTypes: Class<*>, result: () -> String) {
        runCatching {
            hookBefore(findMethod(className, methodName, *parameterTypes)) {
                val device = args.firstOrNull { it is BluetoothDevice } as? BluetoothDevice
                val isOppo = isOppoPod(device)
                if (methodName == "checkSupport") proxyCheckSupportCalls++
                Log.d(TAG, "$methodName proxy call#${if (methodName == "checkSupport") proxyCheckSupportCalls else -1} device=${device.describe()} isOppo=$isOppo")
                if (!isOppo) return@hookBefore
                this.result = result()
                Log.d(TAG, "$methodName proxy forced result=${this.result} address=${device?.address}")
            }
        }.onFailure { Log.w(TAG, "hook proxy $methodName skipped", it) }
    }

    private fun hookProxyStringArgResult(className: String, methodName: String, vararg parameterTypes: Class<*>, result: (List<Any?>) -> String) {
        runCatching {
            hookBefore(findMethod(className, methodName, *parameterTypes)) {
                val device = args.firstOrNull { it is BluetoothDevice } as? BluetoothDevice
                val address = args.firstOrNull { it is String } as? String
                val isOppo = isOppoPod(device) || (address != null && isOppoAddress(address))
                if (methodName == "setCommonCommand") proxySetCommonCommandCalls++
                Log.d(TAG, "$methodName proxy call#${if (methodName == "setCommonCommand") proxySetCommonCommandCalls else -1} args=${args.describeArgs()} device=${device.describe()} addressArg=$address isOppo=$isOppo")
                if (!isOppo) return@hookBefore
                this.result = result(args)
                Log.d(TAG, "$methodName proxy forced result=${this.result} address=${device?.address ?: address}")
            }
        }.onFailure { Log.w(TAG, "hook proxy $methodName skipped", it) }
    }

    private fun hookProxyBooleanStringResult(className: String, methodName: String, result: () -> Boolean) {
        runCatching {
            hookBefore(findMethod(className, methodName, String::class.java)) {
                val address = args[0] as? String ?: return@hookBefore
                val isOppo = isOppoAddress(address)
                Log.d(TAG, "$methodName proxy string call address=$address isOppo=$isOppo oldKnown=$knownOppoAddresses current=$currentAddress")
                if (!isOppo) return@hookBefore
                this.result = result()
                Log.d(TAG, "$methodName proxy forced result=${this.result} address=$address")
            }
        }.onFailure { Log.w(TAG, "hook proxy $methodName skipped", it) }
    }

    private fun hookProxyVoidDeviceCommand(className: String, methodName: String, vararg parameterTypes: Class<*>, mode: (List<Any?>) -> Int?) {
        runCatching {
            hookBefore(findMethod(className, methodName, *parameterTypes)) {
                val device = args.firstOrNull { it is BluetoothDevice } as? BluetoothDevice
                Log.d(TAG, "$methodName proxy command args=${args.describeArgs()} device=${device.describe()} isOppo=${isOppoPod(device)}")
                if (!isOppoPod(device)) return@hookBefore
                val oppoMode = mode(args) ?: return@hookBefore
                currentAnc = oppoMode
                sendOppoAnc(oppoMode)
                sendAncChanged(oppoMode)
                this.result = null
                Log.d(TAG, "$methodName proxy command handled address=${device?.address} oppoMode=$oppoMode")
            }
        }.onFailure { Log.w(TAG, "hook proxy $methodName skipped", it) }
    }

    private fun hookProxyVoidDeviceNoop(className: String, methodName: String, vararg parameterTypes: Class<*>) {
        runCatching {
            hookBefore(findMethod(className, methodName, *parameterTypes)) {
                val device = args.firstOrNull { it is BluetoothDevice } as? BluetoothDevice
                if (methodName == "getDeviceConfig") proxyGetDeviceConfigCalls++
                val isOppo = isOppoPod(device)
                Log.d(TAG, "$methodName proxy before#${if (methodName == "getDeviceConfig") proxyGetDeviceConfigCalls else -1} device=${device.describe()} isOppo=$isOppo")
                if (!isOppo) return@hookBefore
                this.result = null
                Log.d(TAG, "$methodName proxy swallowed for virtual Oppo device")
            }
        }.onFailure { Log.w(TAG, "hook proxy noop $methodName skipped", it) }
    }

    private fun hookProxyVoidDeviceStringNoop(className: String, methodName: String, vararg parameterTypes: Class<*>) {
        runCatching {
            hookBefore(findMethod(className, methodName, *parameterTypes)) {
                val device = args.firstOrNull { it is BluetoothDevice } as? BluetoothDevice
                proxyGetCommonConfigCalls++
                val isOppo = isOppoPod(device)
                Log.d(TAG, "$methodName proxy before#$proxyGetCommonConfigCalls args=${args.describeArgs()} device=${device.describe()} isOppo=$isOppo")
                if (!isOppo) return@hookBefore
                this.result = null
                Log.d(TAG, "$methodName proxy swallowed for virtual Oppo device")
            }
        }.onFailure { Log.w(TAG, "hook proxy noop $methodName skipped", it) }
    }

    private fun hookBatteryView() {
        runCatching {
            hookConstructorAfter(findConstructorByParamCount("com.android.settings.bluetooth.tws.MiuiHeadsetBattery", 4)) {
                val device = args[0] as? BluetoothDevice ?: return@hookConstructorAfter
                val ctx = args[1] as? Context
                registerStatusReceiver(ctx)
                Log.d(TAG, "Battery.<init> device=${device.describe()} isOppo=${isOppoPod(device)} ctx=$ctx currentBattery=${settingsBatteryString()}")
                if (!isOppoPod(device)) return@hookConstructorAfter
                synchronized(batteryViews) { batteryViews[instance ?: return@hookConstructorAfter] = device }
                requestBluetoothStatus("battery-init")
                updateBatteryView(instance)
                Log.d(TAG, "MiuiHeadsetBattery registered address=${device.address}")
            }
        }.onFailure { Log.w(TAG, "hook MiuiHeadsetBattery constructor skipped", it) }

        runCatching {
            hookBefore(findMethod("com.android.settings.bluetooth.tws.MiuiHeadsetBattery", "onBatteryChanged", String::class.java)) {
                val device = synchronized(batteryViews) { batteryViews[instance] }
                Log.d(TAG, "Battery.onBatteryChanged(String) original=${args[0]} mappedDevice=${device.describe()} isOppo=${isOppoPod(device)} forced=${settingsBatteryString()}")
                if (!isOppoPod(device)) return@hookBefore
                result = null
                updateBatteryView(instance)
            }
        }.onFailure { Log.w(TAG, "hook MiuiHeadsetBattery.onBatteryChanged(String) skipped", it) }
    }

    /**
     * The fragment repaints its own ANC widget from updateAncUi() every time a status
     * broadcast arrives: it rewrites the four native captions, re-shows their row and resets
     * the rail to four points. Re-assert our three-tier layout immediately afterwards so the
     * page never flickers back to the framework's four-step control.
     */
    private fun hookFragmentAncRefresh() {
        runCatching {
            hookAfter(
                findMethod(
                    "com.android.settings.bluetooth.MiuiHeadsetFragment",
                    "updateAncUi",
                    String::class.java,
                    Boolean::class.javaPrimitiveType!!,
                ),
            ) {
                val fragment = instance ?: return@hookAfter
                puddingAncUi[fragment]?.let { applyNativeAncRow(it) }
            }
        }.onFailure { Log.w(TAG, "hook MiuiHeadsetFragment.updateAncUi skipped", it) }
    }

    private fun hookFragmentState() {
        runCatching {
            hookAfter(findMethodByParamCount("com.android.settings.bluetooth.MiuiHeadsetFragment", "onCreateView", 3)) {
                registerStatusReceiver(runCatching { getObjectField(instance, "mActivity") as? Context }.getOrNull())
                Log.d(TAG, "Fragment.onCreateView after ${fragmentDebug(instance)} isOppo=${isOppoFragment(instance)}")
                if (!isOppoFragment(instance)) return@hookAfter
                instance?.let { synchronized(headsetFragments) { headsetFragments[it] = true } }
                requestBluetoothStatus("fragment-create")
                injectFragmentStatus(instance)
                scheduleFragmentProductImagePatch(instance)
            }
        }.onFailure { Log.w(TAG, "hook MiuiHeadsetFragment.onCreateView skipped", it) }

        runCatching {
            hookAfter(findMethodByParamCount("com.android.settings.bluetooth.MiuiHeadsetFragment", "onServiceConnected", 0)) {
                Log.d(TAG, "Fragment.onServiceConnected after ${fragmentDebug(instance)} isOppo=${isOppoFragment(instance)}")
                if (!isOppoFragment(instance)) return@hookAfter
                instance?.let { synchronized(headsetFragments) { headsetFragments[it] = true } }
                requestBluetoothStatus("service-connected")
                injectFragmentStatus(instance)
                scheduleFragmentProductImagePatch(instance)
            }
        }.onFailure { Log.w(TAG, "hook MiuiHeadsetFragment.onServiceConnected skipped", it) }

        runCatching {
            hookBefore(findMethod("com.android.settings.bluetooth.MiuiHeadsetFragment", "refreshStatus", String::class.java, String::class.java)) {
                val key = args[0] as? String
                val data = args[1] as? String
                Log.d(TAG, "Fragment.refreshStatus before key=$key data=$data ${fragmentDebug(instance)} isOppo=${isOppoFragment(instance)}")
                if (isOppoFragment(instance) && key?.startsWith("MMA_CONNECTION_FAILED") == true) {
                    Log.w(TAG, "Fragment.refreshStatus swallowed MMA failure for virtual Oppo device key=$key")
                    injectFragmentStatus(instance)
                    result = null
                }
            }
        }.onFailure { Log.w(TAG, "hook MiuiHeadsetFragment.refreshStatus skipped", it) }

        runCatching {
            hookBefore(findMethod("com.android.settings.bluetooth.MiuiHeadsetFragment", "handleConnectMmaFailed", String::class.java)) {
                Log.w(TAG, "Fragment.handleConnectMmaFailed arg=${args[0]} ${fragmentDebug(instance)} isOppo=${isOppoFragment(instance)}")
                if (isOppoFragment(instance)) {
                    injectFragmentStatus(instance)
                    result = null
                    Log.w(TAG, "Fragment.handleConnectMmaFailed swallowed for virtual Oppo device")
                }
            }
        }.onFailure { Log.w(TAG, "hook MiuiHeadsetFragment.handleConnectMmaFailed skipped", it) }

        // The page sets the rail's dot count itself in onCreateView — `setPointCount(4)` on both
        // rails — after our install has already run, so the count is overwritten before the
        // first draw and the rail stays at four dots. The Xposed args list is read-only, so the
        // count is re-applied straight after the call instead of being rewritten inside it.
        runCatching {
            hookAfter(findMethod(
                "com.android.settings.bluetooth.MiuiHeadsetAncAdjustView",
                "setPointCount", Int::class.javaPrimitiveType!!,
            )) {
                val fragment = headsetFragmentSnapshot().lastOrNull { isOppoFragment(it) } ?: return@hookAfter
                val tiers = ancTierModes()
                if (tiers.isEmpty()) return@hookAfter
                val view = instance as? View ?: return@hookAfter
                val field = view.javaClass.getDeclaredField("mPointCount").apply { isAccessible = true }
                if (field.getInt(view) != tiers.size) {
                    field.setInt(view, tiers.size)
                    view.requestLayout()
                    view.invalidate()
                    Log.w(TAG, "mPointCount forced ${tiers.size} on ${view.javaClass.simpleName}")
                }
            }
        }.onFailure { Log.w(TAG, "hook MiuiHeadsetAncAdjustView.setPointCount skipped", it) }

        // updateAncUi() is the fragment's own "redraw the rail" entry point: it runs from
        // onCreateView, from every ANC broadcast and from refreshStatus. It un-hides the
        // native rail and its four captions, so the overlay has to re-assert itself after
        // each call or the card ends up showing both controls at once.
        runCatching {
            hookAfter(findMethod("com.android.settings.bluetooth.MiuiHeadsetFragment", "updateAncUi", String::class.java, Boolean::class.javaPrimitiveType!!)) {
                if (!isOppoFragment(instance)) return@hookAfter
                puddingAncUi[instance]?.let { ui ->
                    // Re-assert everything the fragment just overwrote: dot count, captions and
                    // selection. Skipping this left the rail at four dots with stock labels.
                    applyNativeAncRow(ui)
                }
            }
        }.onFailure { Log.w(TAG, "hook MiuiHeadsetFragment.updateAncUi skipped", it) }

        hookFragmentAncCommand("updateAncMode", Int::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!) { commandArgs ->
            oppoAncFromSettings(commandArgs[0] as? Int ?: 0)
        }
        hookFragmentAncCommand("updateAncLevel", String::class.java, Boolean::class.javaPrimitiveType!!) { commandArgs ->
            val level = commandArgs[0] as? String ?: ""
            oppoAncFromLevelCommand(level)
        }
    }

    private fun hookFragmentAncCommand(methodName: String, vararg parameterTypes: Class<*>, mode: (List<Any?>) -> Int?) {
        runCatching {
            hookBefore(findMethod("com.android.settings.bluetooth.MiuiHeadsetFragment", methodName, *parameterTypes)) {
                Log.d(TAG, "MiuiHeadsetFragment.$methodName before args=${args.describeArgs()} ${fragmentDebug(instance)} isOppo=${isOppoFragment(instance)}")
                if (!isOppoFragment(instance)) return@hookBefore
                val updateDevice = args.getOrNull(1) as? Boolean ?: true
                if (!updateDevice) return@hookBefore
                val oppoMode = mode(args) ?: return@hookBefore
                currentAnc = oppoMode
                sendOppoAnc(oppoMode)
                sendAncChanged(oppoMode)
                runCatching { callMethod(instance, "updateAncUi", settingsAncLevel(), false) }
                injectFragmentStatus(instance)
                result = null
                Log.d(TAG, "MiuiHeadsetFragment.$methodName handled oppoMode=$oppoMode")
            }
        }.onFailure { Log.w(TAG, "hook MiuiHeadsetFragment.$methodName skipped", it) }
    }

    private fun registerStatusReceiver(ctx: Context?) {
        if (ctx == null || receiverRegistered) return
        context = ctx.applicationContext ?: ctx
        loadState()
        val filter = IntentFilter().apply {
            addAction(OppoPodsAction.ACTION_PODS_CONNECTED)
            addAction(OppoPodsAction.ACTION_PODS_DISCONNECTED)
            addAction(OppoPodsAction.ACTION_PODS_BATTERY_CHANGED)
            addAction(OppoPodsAction.ACTION_PODS_ANC_CHANGED)
            addAction(OppoPodsAction.ACTION_PODS_TRANSPARENCY_VOCAL_ENHANCEMENT_CHANGED)
            addAction(OppoPodsAction.ACTION_CONFIG_CHANGED)
            addAction(OppoPodsAction.ACTION_CONTROL_YIELDED)
            addAction(OppoPodsAction.ACTION_CONTROL_RESUMED)
        }
        context?.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val action = intent?.action
                if (action == OppoPodsAction.ACTION_CONTROL_YIELDED) {
                    controlYielded = true
                    currentBattery = BatteryParams()
                    currentAnc = 1
                    currentTransparencyVocalEnhancement = false
                    saveState(context)
                    updateBatteryViews()
                    updateFragments()
                    Log.d(TAG, "control yielded, cleared settings status")
                    return
                }
                if (action == OppoPodsAction.ACTION_CONTROL_RESUMED) {
                    controlYielded = false
                    Log.d(TAG, "control resumed")
                    return
                }
                if (controlYielded) return
                when (intent?.action) {
                    OppoPodsAction.ACTION_CONFIG_CHANGED -> {
                        refreshConfig()
                        updateFragments()
                    }
                    OppoPodsAction.ACTION_PODS_CONNECTED -> {
                        currentAddress = intent.getStringExtra("address") ?: currentAddress
                        currentName = intent.getStringExtra("device_name") ?: currentName
                        currentAddress?.let { knownOppoAddresses.add(it.uppercase()) }
                    }
                    OppoPodsAction.ACTION_PODS_BATTERY_CHANGED -> {
                        currentAddress = intent.getStringExtra("address") ?: currentAddress
                        currentBattery = intent.batteryStatusFromExtras() ?: intent.parcelableStatus() ?: currentBattery
                        currentAddress?.let { knownOppoAddresses.add(it.uppercase()) }
                        saveState(context)
                        updateBatteryViews()
                        updateFragments()
                    }
                    OppoPodsAction.ACTION_PODS_ANC_CHANGED -> {
                        currentAddress = intent.getStringExtra("address") ?: currentAddress
                        currentAnc = intent.getIntExtra("status", currentAnc)
                        currentAddress?.let { knownOppoAddresses.add(it.uppercase()) }
                        saveState(context)
                        updateFragments()
                    }
                    OppoPodsAction.ACTION_PODS_TRANSPARENCY_VOCAL_ENHANCEMENT_CHANGED -> {
                        currentAddress = intent.getStringExtra("address") ?: currentAddress
                        currentTransparencyVocalEnhancement = intent.getBooleanExtra("enabled", currentTransparencyVocalEnhancement)
                        currentAddress?.let { knownOppoAddresses.add(it.uppercase()) }
                        saveState(context)
                        updateFragments()
                    }
                }
                Log.d(TAG, "state action=${intent?.action} address=$currentAddress anc=$currentAnc battery=${settingsBatteryString()}")
            }
        }, filter, Context.RECEIVER_EXPORTED)
        receiverRegistered = true
        requestBluetoothStatus("receiver-register")
        Log.d(TAG, "registered status receiver context=$context")
    }

    private fun requestBluetoothStatus(reason: String) {
        val ctx = context ?: return
        // UI_INIT publishes cached state and performs one fresh GAIA status query. Do not pair
        // it with ACTION_REFRESH_STATUS here or run a timer: that would duplicate RFCOMM traffic.
        ctx.sendBroadcast(Intent(OppoPodsAction.ACTION_PODS_UI_INIT).apply {
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        })
        Log.d(TAG, "requested one-shot bluetooth status reason=$reason")
    }

    private fun updateBatteryViews() {
        batteryViewSnapshot().forEach { (view, _) ->
            runCatching { updateBatteryView(view) }
                .onFailure { Log.w(TAG, "update battery view failed", it) }
        }
    }

    private fun updateBatteryView(view: Any?) {
        val values = settingsBatteryValues()
        callMethod(view, "onBatteryChanged", values[0], values[1], values[2])
        Log.d(TAG, "Battery.onBatteryChanged(int,int,int) forced=${values.joinToString(",")}")
    }

    private fun updateFragments() {
        headsetFragmentSnapshot().forEach { fragment ->
            if (isOppoFragment(fragment)) {
                injectFragmentStatus(fragment)
            }
        }
    }

    private fun injectFragmentStatus(fragment: Any?) {
        runCatching {
            val payload = "${settingsAncMode()}|0100;0101;0102;0200|${settingsBatteryString()}|00"
            Log.d(TAG, "injectFragmentStatus payload=$payload ${fragmentDebug(fragment)}")
            callMethod(fragment, "updateAtUiInfo", payload)
            callMethod(fragment, "updateAncUi", settingsAncLevel(), false)
            val device = runCatching { getObjectField(fragment, "mDevice") as? BluetoothDevice }.getOrNull()
            val address = device?.address
            if (address != null) {
                val refreshPayload = settingsRefreshPayload()
                Log.d(TAG, "injectFragmentStatus refreshPayload=$refreshPayload address=$address")
                callMethod(fragment, "refreshStatus", address, refreshPayload)
            }
            ensurePuddingThreeModeUi(fragment)
            ensureAppSettingsPreference(fragment)
            Log.d(TAG, "fragment status injected anc=$currentAnc battery=${settingsBatteryString()}")
        }.onFailure { Log.w(TAG, "inject fragment status failed", it) }
    }


    /**
     * The overlaid ANC strength row, plus the modes it was built for.
     *
     * [modes] is what the connected earbud actually declares, in display order. Keeping it on
     * the UI object means the click handler and the selection highlight both read the same
     * list the labels were built from, instead of assuming one model's three tiers.
     */
    private data class PuddingAncUi(
        /** The native MiuiHeadsetAncAdjustView (the dot rail), plus the wind-noise twin. */
        val rails: List<View>,
        /** The captions still shown under the rail, one per tier, in display order. */
        val labels: List<TextView>,
        val modes: List<NoiseControlMode>,
        /** Native captions beyond the tier count, hidden so the kept ones spread evenly. */
        val hiddenFrameworkViews: List<View>,
        /** The row holding [labels]; shown and hidden together with the rails. */
        val captionRow: ViewGroup? = null,
        /**
         * The page's own four-caption row. The fragment re-shows it from updateAncUi() after
         * our install, which left the native 自适应/轻度/均衡/深度 captions floating above our
         * three labels; it must be hidden again on every refresh, not only once.
         */
        val nativeCaptionRow: ViewGroup? = null,
    )

    private val puddingAncUi = WeakHashMap<Any, PuddingAncUi>()

    /** The page's own accent, sampled once from the native selected caption. */
    private var nativeAccentColor: Int? = null
    private const val ANC_LABEL_ROW_TAG = "hyperdrop_anc_three_labels_v2"
    private val NATIVE_ANC_CAPTION_LABELS = setOf(
        "自适应", "轻度", "均衡", "深度",
        "Adaptive", "Light", "Balanced", "Deep",
    )
    private const val SETTINGS_PACKAGE = "com.android.settings"
    private const val APP_SETTINGS_KEY = "hyperdrop_app_settings"
    private const val DEVICE_CONTROL_KEY = "hyperdrop_device_control"

    /**
     * Device id 01010607 selects a native HyperOS template whose framework control is
     * physically four-step.  Feeding only three ANC codes therefore cannot turn the four dots
     * into three.  Keep the framework objects alive for Settings' internal references, but hide
     * their visual row and slider, then overlay one simple three-segment control in the same
     * card.  This avoids both the old removeView crash and the 4-dot regression.
     */
    private fun ensurePuddingThreeModeUi(fragment: Any?) {
        val root = runCatching { callMethod(fragment, "getView") as? View }.getOrNull() ?: return
        // HyperOS always inflates a three-cell battery row (left / right / case), even for a
        // one-piece headphone. Trim it to the model's declared battery form on every refresh,
        // because the fragment re-inflates its own state each time.
        runCatching { applySystemBatteryForm(root, fragment) }
            .onFailure { Log.w(TAG, "battery form not applied", it) }
        // One install is enough: the row is cached per fragment and later calls only refresh
        // its colours. Running the full install on a delay schedule re-added the view on every
        // tick, which is what made the row flash on builds where the labels never matched.
        root.post { installPuddingThreeModeUi(fragment, root) }
    }

    private fun installPuddingThreeModeUi(fragment: Any?, root: View) {
        if (fragment == null || !isOppoFragment(fragment)) return

        puddingAncUi[fragment]?.let { existing ->
            applyNativeAncRow(existing)
            return
        }

        // Drive HyperOS' own rail instead of painting a replacement over it. The headset page
        // ships MiuiHeadsetAncAdjustView (a custom-drawn n-dot rail) plus four captions, and the
        // rail already does everything right: drag, tap, haptics, accent colour, RTL, animation.
        //
        // Its shape is fixed by one bytecode constant in MiuiHeadsetFragment.onCreateView:
        // `const/4 v6, #int 4` then `setPointCount(4)` for both rails. The rail indexes from 0
        // and reports through AncLevelChangeListener.onAncLevelChange(index), which the fragment
        // turns into updateAncLevel("0100"/"0101"/"0102"/"0103"/"0104"). Those are exactly the
        // level codes this hook already intercepts, so a three-point rail needs no touch code of
        // our own — set the count and the existing updateAncLevel bridge does the rest.
        val settingsRes = root.resources
        val idAncLayout = settingsRes.getIdentifier("anclayout", "id", SETTINGS_PACKAGE)
        // ancAdjust is the LinearLayout *holding* the rail; the rail itself is ancAdjustView.
        // ancAdjustView2 is the wind-noise twin — both get the count.
        val idAncAdjustView = settingsRes.getIdentifier("ancAdjustView", "id", SETTINGS_PACKAGE)
        val idAncAdjustView2 = settingsRes.getIdentifier("ancAdjustView2", "id", SETTINGS_PACKAGE)
        val idAncAdjustText = settingsRes.getIdentifier("ancAdjustText", "id", SETTINGS_PACKAGE)
        if (idAncLayout == 0 || idAncAdjustView == 0 || idAncAdjustText == 0) {
            Log.w(TAG, "native anc skipped: missing ids layout=$idAncLayout rail=$idAncAdjustView text=$idAncAdjustText")
            return
        }
        val ancLayout = root.findViewById<ViewGroup>(idAncLayout) ?: return
        val rail = root.findViewById<View>(idAncAdjustView) ?: return
        val secondRail = if (idAncAdjustView2 != 0) root.findViewById<View>(idAncAdjustView2) else null
        val captionRow = root.findViewById<ViewGroup>(idAncAdjustText) as? ViewGroup ?: return

        val tiers = ancTierModes()
        if (tiers.isEmpty()) {
            Log.w(TAG, "native anc skipped: the earbud declares no anc tiers")
            return
        }

        // The native caption row is four fixed-width siblings written by the fragment's own
        // updateAncUi() on every status change. Reusing those TextViews meant fighting it: our
        // text was overwritten within a frame (the label visibly flashed back), and hiding only
        // the fourth left the remaining three stuck at 4-column positions, so they sat left of
        // centre. Hide that row wholesale and put a weighted three-way row in its slot instead —
        // the fragment never touches views it did not create.
        val nativeCaptionRows = findNativeAncCaptionRows(ancLayout)
        (listOf(captionRow) + nativeCaptionRows).distinct().forEach { it.visibility = View.GONE }

        val host = captionRow.parent as? ViewGroup ?: ancLayout
        val existing = (0 until host.childCount)
            .map { host.getChildAt(it) }
            .filterIsInstance<LinearLayout>()
            .firstOrNull { it.tag == ANC_LABEL_ROW_TAG }

        val row = existing ?: LinearLayout(host.context).apply {
            tag = ANC_LABEL_ROW_TAG
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            // The rail places dot i at width/count*(i+0.5) — equal cells, each centred. A
            // weighted row with no extra inset reproduces exactly that, so every caption sits
            // under its own dot. An earlier version added side padding to "match" the native
            // caption row and pushed all three right, which made the third dot untappable.
            layoutParams = if (host is LinearLayout) {
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40))
            } else {
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40))
            }
            ancTierLabels().forEachIndexed { index, title ->
                addView(TextView(context).apply {
                    text = title
                    gravity = Gravity.CENTER
                    textSize = 13f
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    setOnClickListener { railAncSelect(fragment, index) }
                })
            }
            val insertAt = (host.indexOfChild(captionRow) + 1).coerceIn(0, host.childCount)
            host.addView(this, insertAt)
        }

        listOfNotNull(rail, secondRail).forEach { target ->
            runCatching {
                target.javaClass.getMethod("setPointCount", Int::class.javaPrimitiveType)
                    .invoke(target, tiers.size)
                val field = target.javaClass.getDeclaredField("mPointCount").apply { isAccessible = true }
                if (field.getInt(target) != tiers.size) field.setInt(target, tiers.size)
                target.requestLayout()
                target.invalidate()
            }.onFailure { Log.w(TAG, "setPointCount(${tiers.size}) failed", it) }
        }

        val labels = (0 until row.childCount).mapNotNull { row.getChildAt(it) as? TextView }
        val ui = PuddingAncUi(
            rails = listOfNotNull(rail, secondRail),
            labels = labels,
            modes = tiers,
            hiddenFrameworkViews = (listOf(captionRow) + nativeCaptionRows).distinct(),
            captionRow = row,
            nativeCaptionRow = captionRow,
        )
        puddingAncUi[fragment] = ui
        applyNativeAncRow(ui)
        Log.w(
            TAG,
            "native anc rail: ${tiers.size} points, hiddenNativeCaptionRows=${nativeCaptionRows.size + 1}, " +
                "own caption row labels=${labels.map { it.text }}",
        )
    }

    /**
     * Some HyperOS builds place the four stock ANC captions in a sibling row rather than in
     * the `ancAdjustText` view. Hide those rows too; otherwise the custom three-tier captions
     * appear below the still-visible Adaptive/Light/Balanced/Deep labels.
     */
    private fun findNativeAncCaptionRows(root: View): List<View> {
        val rows = mutableListOf<View>()
        fun visit(view: View) {
            if (view !is ViewGroup) return
            val nativeLabels = (0 until view.childCount)
                .mapNotNull { view.getChildAt(it) as? TextView }
                .mapNotNull { it.text?.toString()?.trim() }
                .filter { it in NATIVE_ANC_CAPTION_LABELS }
                .distinct()
            if (view.tag != ANC_LABEL_ROW_TAG && nativeLabels.size >= 3) rows += view
            for (index in 0 until view.childCount) visit(view.getChildAt(index))
        }
        visit(root)
        return rows
    }

    /**
     * The noise-cancellation tiers the connected earbud declares, in display order.
     *
     * The profile lists modes in protocol order (basic, anti-wind, adaptive), which is the
     * order the firmware enumerates them — not the order HyperOS draws them. [orderedTiers]
     * puts them in the selector's own order so the rail reads 基础 / 自适应 / 抗风噪.
     */
    private fun ancTierModes(): List<NoiseControlMode> {
        val name = runCatching { currentName }.getOrNull().orEmpty()
        val declared = DeviceRegistry.profileFor(name).capabilities.ancModes.map { it.mode }
        return orderedTiers(declared.ifEmpty {
            listOf(
                NoiseControlMode.NOISE_CANCELLATION,
                NoiseControlMode.ADAPTIVE,
                NoiseControlMode.NOISE_CANCELLATION_SMART,
            )
        })
    }

    private fun orderedTiers(modes: List<NoiseControlMode>): List<NoiseControlMode> {
        fun rank(mode: NoiseControlMode): Int = when (mode) {
            NoiseControlMode.NOISE_CANCELLATION -> 0
            NoiseControlMode.ADAPTIVE -> 1
            NoiseControlMode.NOISE_CANCELLATION_SMART -> 2
            NoiseControlMode.NOISE_CANCELLATION_LIGHT -> 3
            NoiseControlMode.NOISE_CANCELLATION_MEDIUM -> 4
            NoiseControlMode.NOISE_CANCELLATION_DEEP -> 5
            else -> 6
        }
        return modes.distinct().sortedBy(::rank)
    }

    /**
     * Labels for the rail captions, keyed on the mode rather than on a string resource.
     *
     * This hook runs inside the Settings process, whose resource table has nothing to do with
     * the module's: the compiled R.string ids are just numbers there, and asking Settings for
     * one returns whatever string or boolean occupies that slot — the row came out reading
     * "false false false" that way.
     */
    private fun ancTierLabels(): List<String> = ancTierModes().map { mode ->
        when (mode) {
            NoiseControlMode.NOISE_CANCELLATION -> "基础"
            NoiseControlMode.ADAPTIVE -> "自适应"
            NoiseControlMode.NOISE_CANCELLATION_SMART -> "抗风噪"
            NoiseControlMode.NOISE_CANCELLATION_LIGHT -> "轻度"
            NoiseControlMode.NOISE_CANCELLATION_MEDIUM -> "均衡"
            NoiseControlMode.NOISE_CANCELLATION_DEEP -> "深度"
            else -> "降噪"
        }
    }

    /**
     * Match the native (three-cell) battery row to the model's declared battery form.
     * A SINGLE_DEVICE earbud reports one cell, so the right and case columns are hidden and
     * the remaining cell keeps its weight and fills the row.
     */
    private fun applySystemBatteryForm(root: View, fragment: Any?) {
        val deviceName = runCatching {
            currentName?.takeIf { it.isNotBlank() }
                ?: (getObjectField(fragment, "mDevice") as? BluetoothDevice)?.name
        }.getOrNull().orEmpty()
        val form = runCatching { DeviceRegistry.profileFor(deviceName).capabilities.batteryForm }
            .getOrDefault(com.nanawwa.hybridpods.device.BatteryForm.TWS_THREE_WAY)
        val single = form == com.nanawwa.hybridpods.device.BatteryForm.SINGLE_DEVICE
        var changed = false
        listOf("batteryright", "batterybox").forEach { name ->
            val id = root.resources.getIdentifier(name, "id", SETTINGS_PACKAGE)
            if (id == 0) return@forEach
            val target = root.findViewById<View>(id) ?: return@forEach
            val visibility = if (single) View.GONE else View.VISIBLE
            if (target.visibility != visibility) {
                target.visibility = visibility
                changed = true
            }
        }
        if (single) {
            // The single remaining cell still carries the framework's "左" caption; a one-piece
            // device has no left/right, so name the cell for what it is.
            val leftId = root.resources.getIdentifier("batteryleft", "id", SETTINGS_PACKAGE)
            if (leftId != 0) {
                root.findViewById<View>(leftId)?.let { left ->
                    walkViews(left) { view ->
                        if (view is TextView && view.text?.toString()?.trim() == "左") view.text = "电量"
                    }
                }
            }
        }
        if (changed) Log.d(TAG, "battery form=$form name='$deviceName' single=$single")
    }

    private fun applyNativeAncRow(ui: PuddingAncUi) {
        ui.hiddenFrameworkViews.forEach { it.visibility = View.GONE }
        // The fragment writes its four captions and re-shows their row from updateAncUi() on
        // every status change; hide it here too, otherwise it reappears above our own row and
        // the page shows two conflicting tiers ("自适应/轻度/均衡/深度" over 基础/自适应/抗风噪).
        ui.nativeCaptionRow?.visibility = View.GONE

        // The page's own onCreateView calls setPointCount(4) on both rails, and it runs after
        // our install, so the shape has to be re-forced here on every refresh. mPointCount is
        // the field setPointCount writes and onDraw reads; there is no other source of truth.
        ui.rails.forEach { rail ->
            runCatching {
                val field = rail.javaClass.getDeclaredField("mPointCount").apply { isAccessible = true }
                if (field.getInt(rail) != ui.modes.size) {
                    field.setInt(rail, ui.modes.size)
                    rail.requestLayout()
                    rail.invalidate()
                    Log.w(TAG, "mPointCount forced ${ui.modes.size} on ${rail.javaClass.simpleName}")
                }
            }.onFailure { Log.w(TAG, "mPointCount force failed", it) }
        }

        // The fragment writes its own four captions from updateAncUi() on every status change,
        // so the labels have to be re-asserted here and not only at install time.
        val labels = ancTierLabels()
        ui.labels.forEachIndexed { index, view ->
            val label = labels.getOrNull(index) ?: return@forEachIndexed
            if (view.text?.toString()?.trim() != label) view.text = label
            view.visibility = View.VISIBLE
        }

        val active = currentAnc in ui.modes.map { it.toUiStatus() }
        ui.rails.forEach { it.visibility = if (active) View.VISIBLE else View.GONE }
        // Captions and rail are one control: showing the words while the rail is hidden left
        // three labels floating under the mode buttons with nothing to drag.
        ui.captionRow?.visibility = if (active) View.VISIBLE else View.GONE

        // Paint the caption of whichever tier is active. This is what makes the three words
        // follow the earbud instead of sitting there as static text.
        val selected = ui.modes.indexOfFirst { it.toUiStatus() == currentAnc }
        val accent = nativeAccentColor ?: Color.rgb(48, 112, 214)
        val normal = ui.labels.firstOrNull()?.context?.obtainStyledAttributes(
            intArrayOf(android.R.attr.textColorPrimary)
        )?.let { attrs ->
            val color = attrs.getColor(0, Color.LTGRAY)
            attrs.recycle()
            color
        } ?: Color.LTGRAY
        ui.labels.forEachIndexed { index, label ->
            val on = active && index == selected
            label.setTextColor(if (on) accent else normal)
            label.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
        }

        if (!active) return

        // The rail hides itself when ANC is off; only touch it while a flavour is selected.
        val index = selected.coerceAtLeast(0)
        ui.rails.forEach { rail ->
            runCatching {
                rail.javaClass.getMethod("setCurrentPointIndex", Int::class.javaPrimitiveType)
                    .invoke(rail, index)
                rail.invalidate()
            }.onFailure { Log.w(TAG, "setCurrentPointIndex($index) failed", it) }
        }
    }

    /** A caption was tapped: resolve the tier it stands for and send it down the normal path. */
    private fun railAncSelect(fragment: Any?, index: Int) {
        val tier = (puddingAncUi[fragment]?.modes ?: ancTierModes()).getOrNull(index) ?: return
        val mode = tier.toUiStatus()
        currentAnc = mode
        sendOppoAnc(mode)
        sendAncChanged(mode)
        puddingAncUi[fragment]?.let { applyNativeAncRow(it) }
        runCatching { callMethod(fragment, "updateAncUi", settingsAncLevel(), false) }
        Log.d(TAG, "native anc rail selected index=$index mode=$mode")
    }

    private fun updatePuddingThreeModeUi(fragment: Any?, ui: PuddingAncUi) {
        ui.hiddenFrameworkViews.forEach { it.visibility = View.GONE }
        // Highlight the tier the earbud is actually in; fall back to the first one so the row
        // never shows "nothing selected" while a noise-cancellation flavour is active.
        val selected = ui.modes.indexOfFirst { it.toUiStatus() == currentAnc }.takeIf { it >= 0 } ?: 0
        val active = currentAnc in ui.modes.map { it.toUiStatus() }
        ui.rails.forEach { it.visibility = if (active) View.VISIBLE else View.GONE }

        // Take the accent from the page itself: the selected "降噪" caption is painted in it.
        // android.R.attr.colorAccent resolves to a different (reddish) colour under Settings'
        // theme, which made the selected tier look unrelated to the rest of the card.
        val accent = nativeAccentColor ?: Color.rgb(48, 112, 214)
        val normal = ui.rails.first().context.obtainStyledAttributes(
            intArrayOf(android.R.attr.textColorPrimary)
        ).let { attrs ->
            val color = attrs.getColor(0, Color.LTGRAY)
            attrs.recycle()
            color
        }

        ui.labels.forEachIndexed { index, label ->
            val isSelected = active && index == selected
            label.setTextColor(if (isSelected) accent else normal)
            label.setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
            label.background = GradientDrawable().apply {
                cornerRadius = label.dp(13).toFloat()
                setColor(if (isSelected) Color.argb(32, Color.red(accent), Color.green(accent), Color.blue(accent)) else Color.TRANSPARENT)
            }
        }
    }

    private fun screenY(view: View): Float {
        val location = IntArray(2)
        runCatching { view.getLocationOnScreen(location) }
        return location[1].toFloat()
    }

    private fun View.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /**
     * Leave HyperOS' own "更多设置" preference completely untouched. Add a separate
     * "应用设置" row directly after it which opens HyperDrop' Settings tab.
     */
    private fun ensureAppSettingsPreference(fragment: Any?) {
        if (fragment == null || !isOppoFragment(fragment)) return
        val screen = runCatching { callMethod(fragment, "getPreferenceScreen") }.getOrNull() ?: return
        val ctx = runCatching { callMethod(fragment, "getContext") as? Context }.getOrNull() ?: context ?: return

        data class PrefLocation(val pref: Any, val parent: Any)
        var existing: Any? = null
        var more: PrefLocation? = null

        fun walk(group: Any) {
            val count = runCatching { callMethod(group, "getPreferenceCount") as? Int }.getOrNull() ?: return
            for (i in 0 until count) {
                val pref = runCatching { callMethod(group, "getPreference", i) }.getOrNull() ?: continue
                val key = runCatching { callMethod(pref, "getKey")?.toString().orEmpty() }.getOrDefault("")
                val title = runCatching { callMethod(pref, "getTitle")?.toString().orEmpty().trim() }.getOrDefault("")
                if (key == APP_SETTINGS_KEY) existing = pref
                if (title == "更多设置" || title == "更多設定" || title.equals("More settings", true)) {
                    more = PrefLocation(pref, group)
                }
                runCatching { callMethod(pref, "getPreferenceCount") as? Int }.getOrNull()?.let { nested ->
                    if (nested >= 0) walk(pref)
                }
            }
        }
        walk(screen)
        if (existing != null) return

        runCatching {
            val prefClass = Class.forName("androidx.preference.Preference", false, appClassLoader)
            val pref = prefClass.getConstructor(Context::class.java).newInstance(ctx)
            callMethod(pref, "setKey", APP_SETTINGS_KEY)
            // Preference exposes both setTitle(int) and setTitle(CharSequence); the generic
            // callMethod helper matches by parameter count only and picks the int overload,
            // so resolve the CharSequence overload explicitly here (same for setSummary).
            prefClass.getMethod("setTitle", CharSequence::class.java).invoke(pref, "应用设置")
            prefClass.getMethod("setSummary", CharSequence::class.java).invoke(pref, "打开 HybridPods 设置")
            val target = Intent().apply {
                setClassName(BuildConfig.APPLICATION_ID, "com.nanawwa.hybridpods.MainActivity")
                putExtra("open_settings", true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            callMethod(pref, "setIntent", target)
            val parent = more?.parent ?: screen
            val order = more?.pref?.let { runCatching { callMethod(it, "getOrder") as? Int }.getOrNull() }
            if (order != null && order < Int.MAX_VALUE - 1) callMethod(pref, "setOrder", order + 1)
            callMethod(parent, "addPreference", pref)
            Log.d(TAG, "added native-page 应用设置 preference below system 更多设置")
        }.onFailure { Log.w(TAG, "failed to add 应用设置 preference", it) }
    }

    /**
     * The Binder-side checkSupport spoof in com.android.bluetooth makes Xiaomi Settings treat
     * MOONDROP headsets as supported, so checkStartMiuiHeadset returns true and Settings opens
     * the Xiaomi headset page instead of the ordinary Bluetooth detail page. Short-circuit it
     * for our devices so clicks land on DeviceProfilesSettings (which now carries the
     * headset-control preference). The Bluetooth-side spoof stays intact for battery/ANC.
     */
    private fun hookBypassXiaomiHeadsetPage() {
        runCatching {
            hookBefore(findMethodByParamCount(
                "com.android.settings.bluetooth.MiuiBluetoothSettings",
                "checkStartMiuiHeadset",
                1
            )) {
                val cached = args.firstOrNull()
                val device = runCatching { callMethod(cached, "getDevice") as? BluetoothDevice }.getOrNull()
                if (device != null && isOppoPod(device)) {
                    Log.d(TAG, "bypassing Xiaomi headset page for ${device.address}")
                    result = false
                }
            }
        }.onFailure { Log.w(TAG, "hook checkStartMiuiHeadset skipped", it) }
    }
    /**
     * Xiaomi's ordinary Bluetooth detail page (DeviceProfilesSettings) is the page MOONDROP
     * headsets land on when the Xiaomi headset page is bypassed. Add one preference that
     * opens HyperDrop's own earphones page for the connected device.
     */
    private fun hookDeviceProfilesSettings() {
        runCatching {
            hookAfter(findMethod("com.android.settings.bluetooth.DeviceProfilesSettings", "onCreate", Bundle::class.java)) {
                ensureDeviceControlPreference(instance)
            }
        }.onFailure { Log.w(TAG, "hook DeviceProfilesSettings.onCreate skipped", it) }

        runCatching {
            hookAfter(findMethodByParamCount("com.android.settings.bluetooth.DeviceProfilesSettings", "onResume", 0)) {
                ensureDeviceControlPreference(instance)
            }
        }.onFailure { Log.w(TAG, "hook DeviceProfilesSettings.onResume skipped", it) }
    }

    /**
     * Add a headset-control preference to DeviceProfilesSettings for recognized MOONDROP
     * devices. The device is resolved from mCachedDevice, falling back to the
     * mDeviceMacAddress field.
     */
    private fun ensureDeviceControlPreference(fragment: Any?) {
        if (fragment == null) return
        val device = runCatching {
            val cached = getObjectField(fragment, "mCachedDevice")
            callMethod(cached, "getDevice") as? BluetoothDevice
        }.getOrNull() ?: runCatching {
            val address = getObjectField(fragment, "mDeviceMacAddress") as? String
            if (address.isNullOrBlank()) null else BluetoothAdapter.getDefaultAdapter()?.getRemoteDevice(address)
        }.getOrNull()
        if (device == null || !isOppoPod(device)) return

        val screen = runCatching { callMethod(fragment, "getPreferenceScreen") }.getOrNull() ?: return
        val ctx = runCatching { callMethod(fragment, "getContext") as? Context }.getOrNull() ?: context ?: return

        data class PrefLocation(val pref: Any, val parent: Any)
        var existing: Any? = null
        var anchor: PrefLocation? = null

        fun walk(group: Any) {
            val count = runCatching { callMethod(group, "getPreferenceCount") as? Int }.getOrNull() ?: return
            for (i in 0 until count) {
                val pref = runCatching { callMethod(group, "getPreference", i) }.getOrNull() ?: continue
                val key = runCatching { callMethod(pref, "getKey")?.toString().orEmpty() }.getOrDefault("")
                if (key == DEVICE_CONTROL_KEY) existing = pref
                if (key == "unpair") anchor = PrefLocation(pref, group)
                runCatching { callMethod(pref, "getPreferenceCount") as? Int }.getOrNull()?.let { nested ->
                    if (nested >= 0) walk(pref)
                }
            }
        }
        walk(screen)
        if (existing != null) return

        runCatching {
            val prefClass = Class.forName("androidx.preference.Preference", false, appClassLoader)
            val pref = prefClass.getConstructor(Context::class.java).newInstance(ctx)
            callMethod(pref, "setKey", DEVICE_CONTROL_KEY)
            // Resolve the CharSequence overload explicitly; the generic helper matches by
            // parameter count only and would pick setTitle(int)/setSummary(int).
            prefClass.getMethod("setTitle", CharSequence::class.java).invoke(pref, "\u8033\u673a\u63a7\u5236")
            prefClass.getMethod("setSummary", CharSequence::class.java).invoke(pref, "\u6253\u5f00 HybridPods \u8033\u673a\u63a7\u5236\u9875")
            val target = Intent().apply {
                setClassName(MODULE_PACKAGE, "com.nanawwa.hybridpods.MainActivity")
                putExtra("open_detail", true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            callMethod(pref, "setIntent", target)
            val parent = anchor?.parent ?: screen
            val order = anchor?.pref?.let { runCatching { callMethod(it, "getOrder") as? Int }.getOrNull() }
            if (order != null && order < Int.MAX_VALUE - 1) callMethod(pref, "setOrder", order + 1)
            callMethod(parent, "addPreference", pref)
            Log.d(TAG, "added headset-control preference for ${device.address}")
        }.onFailure { Log.w(TAG, "failed to add headset-control preference", it) }
    }
    /**
     * Re-apply the PUDDING artwork a few times because HyperOS can asynchronously replace
     * the product drawable after the Activity/Fragment is initially created.
     */
    private fun scheduleActivityProductImagePatch(activity: Activity) {
        listOf(80L, 250L, 600L, 1_200L, 2_500L, 5_000L).forEach { delay ->
            refreshHandler.postDelayed({
                val root = runCatching { activity.window.decorView }.getOrNull() ?: return@postDelayed
                patchProductImage(root)
            }, delay)
        }
    }

    private fun scheduleFragmentProductImagePatch(fragment: Any?) {
        listOf(120L, 500L, 1_500L, 3_000L).forEach { delay ->
            refreshHandler.postDelayed({
                val root = runCatching { callMethod(fragment, "getView") as? View }.getOrNull()
                if (root != null) patchProductImage(root)
                val activity = runCatching { getObjectField(fragment, "mActivity") as? Activity }.getOrNull()
                activity?.window?.decorView?.let { patchProductImage(it) }
            }, delay)
        }
    }

    /**
     * Replace only the large product image in HyperOS' native headset page.
     * The bitmap is served from our exported read-only ContentProvider so Settings does not
     * need direct resource access to the module APK.
     */
    private fun patchProductImage(root: View) {
        val ctx = root.context ?: return
        val density = ctx.resources.displayMetrics.density
        val screenHeight = ctx.resources.displayMetrics.heightPixels
        val images = mutableListOf<ImageView>()
        walkViews(root) { if (it is ImageView && it.visibility == View.VISIBLE) images += it }

        val candidate = images.mapNotNull { image ->
            val pos = IntArray(2)
            if (runCatching { image.getLocationOnScreen(pos) }.isFailure) return@mapNotNull null
            val y = pos[1]
            if (image.width < 150 * density || image.height < 110 * density) return@mapNotNull null
            if (y < 48 * density || y > screenHeight * 0.64f) return@mapNotNull null
            val idName = runCatching {
                if (image.id != View.NO_ID) image.resources.getResourceEntryName(image.id) else ""
            }.getOrDefault("")
            val nameBonus = if (listOf("headset", "ear", "device", "product", "image", "picture", "pic")
                    .any { idName.contains(it, ignoreCase = true) }) 5_000_000_000L else 0L
            val score = image.width.toLong() * image.height.toLong() + nameBonus +
                (screenHeight - y).coerceAtLeast(0).toLong() * 1_000L
            image to score
        }.maxByOrNull { it.second }?.first ?: return

        // Draw THIS model's bundled artwork. The module ships one picture per MOONDROP model,
        // but the hook used to force every model to the PUDDING box image, so an EDGE 2
        // headphone showed a pair of earbuds and a charging case on the system page.
        val modelName = currentName.orEmpty()
        val modelRes = runCatching {
            com.nanawwa.hybridpods.config.DeviceImageCatalog
                .resolve(DeviceRegistry.profileFor(modelName).imageKey).box
        }.getOrNull()
        val modelBitmap = modelRes?.let { moduleResourceBitmap(ctx, it) }
        runCatching {
            candidate.adjustViewBounds = false
            candidate.scaleType = ImageView.ScaleType.CENTER_INSIDE
            if (modelBitmap != null) {
                candidate.setImageURI(null)
                candidate.setImageBitmap(modelBitmap)
                candidate.tag = "HyperDropProductImage"
                Log.d(TAG, "native headset product image replaced model='$modelName' res=0x${modelRes.toString(16)}")
            } else {
                val uri = Uri.parse("content://$MODULE_PACKAGE.podimages/$PUDDING_IMAGE_NAME")
                candidate.setImageURI(null)
                candidate.setImageURI(uri)
                candidate.tag = "HyperDropProductImage"
                Log.d(TAG, "native headset product image replaced uri=$uri model='$modelName'")
            }
        }.onFailure { Log.w(TAG, "replace native headset product image failed model='$modelName'", it) }
    }

    /**
     * Decode one of the module's own drawables from another process. Settings cannot read the
     * module's resources directly, and the bundled per-model art only exists in the module apk.
     */
    private fun moduleResourceBitmap(context: Context, resId: Int): android.graphics.Bitmap? = runCatching {
        val moduleContext = context.createPackageContext(MODULE_PACKAGE, Context.CONTEXT_IGNORE_SECURITY)
        android.graphics.BitmapFactory.decodeResource(moduleContext.resources, resId)
    }.getOrNull()

    private fun walkViews(root: View, action: (View) -> Unit) {
        action(root)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) walkViews(root.getChildAt(i), action)
        }
    }

    private fun isOppoFragment(fragment: Any?): Boolean {
        val device = runCatching { getObjectField(fragment, "mDevice") as? BluetoothDevice }.getOrNull()
        val deviceId = runCatching { getObjectField(fragment, "mDeviceId") as? String }.getOrNull()
        val support = runCatching { getObjectField(fragment, "mSupport") as? String }.getOrNull()
        val fakeDeviceId = fakeDeviceId()
        return isOppoPod(device) || deviceId == fakeDeviceId || support?.startsWith(fakeDeviceId) == true
    }

    private fun isOppoPod(device: BluetoothDevice?): Boolean {
        if (device == null) return false
        val address = runCatching { device.address }.getOrNull()
        if (address != null && isOppoAddress(address)) return true
        val name = runCatching { device.name ?: device.alias }.getOrNull().orEmpty()
        val result = DeviceRegistry.isSupported(name)
        if (result && address != null) {
            knownOppoAddresses.add(address.uppercase())
            currentAddress = address
            currentName = name
        }
        return result
    }

    private fun BluetoothDevice?.describe(): String {
        if (this == null) return "null"
        val address = runCatching { this.address }.getOrNull()
        val name = runCatching { this.name }.getOrNull()
        val alias = runCatching { this.alias }.getOrNull()
        return "BluetoothDevice(address=$address,name=$name,alias=$alias)"
    }

    private fun List<Any?>.describeArgs(): String {
        return joinToString(prefix = "[", postfix = "]") { arg ->
            when (arg) {
                is BluetoothDevice -> arg.describe()
                else -> arg?.toString() ?: "null"
            }
        }
    }

    private fun fragmentDebug(fragment: Any?): String {
        val device = runCatching { getObjectField(fragment, "mDevice") as? BluetoothDevice }.getOrNull()
        val deviceId = runCatching { getObjectField(fragment, "mDeviceId") as? String }.getOrNull()
        val support = runCatching { getObjectField(fragment, "mSupport") as? String }.getOrNull()
        val service = runCatching { getObjectField(fragment, "mService") }.getOrNull()
        val hfp = runCatching { getObjectField(fragment, "mBluetoothHfp") }.getOrNull()
        val cached = runCatching { getObjectField(fragment, "mCachedDevice") }.getOrNull()
        val supportAnc = runCatching { getObjectField(fragment, "mSupportAnc") }.getOrNull()
        val ancCached = runCatching { getObjectField(fragment, "mAncCached") }.getOrNull()
        val pendingAnc = runCatching { getObjectField(fragment, "mPendingAnc") }.getOrNull()
        val ancPendingStatus = runCatching { getObjectField(fragment, "mAncPendingStatus") }.getOrNull()
        return "fragment(device=${device.describe()},deviceId=$deviceId,support=$support,service=$service,hfp=$hfp,cached=$cached,supportAnc=$supportAnc,ancCached=$ancCached,pendingAnc=$pendingAnc,ancPending=$ancPendingStatus)"
    }

    private fun isOppoAddress(address: String): Boolean {
        val normalized = address.uppercase()
        return normalized == currentAddress?.uppercase() || normalized in knownOppoAddresses
    }

    private fun settingsBatteryString(): String {
        return settingsBatteryValues().joinToString(",")
    }

    private fun settingsBatteryValues(): List<Int> {
        loadState()
        return listOf(
            batteryValue(currentBattery.left),
            batteryValue(currentBattery.right),
            batteryValue(currentBattery.case)
        )
    }

    private fun batteryValue(params: PodParams?): Int {
        if (params?.isConnected != true) return 255
        val value = params.battery.coerceIn(0, 100)
        return if (params.isCharging) value or 128 else value
    }

    private fun settingsAncMode(): String {
        loadState()
        return when (currentAnc) {
            2, 4, 5 -> "1" // BASIC / ADAPTIVE / WIND_REDUCTION => ANC
            3 -> "2"       // transparency
            else -> "0"    // off
        }
    }

    private fun settingsAncLevel(): String {
        loadState()
        // Reuse three stable HyperOS ANC level codes, but map them to PUDDING modes.
        return when (currentAnc) {
            2 -> "0100" // PUDDING basic ANC
            4 -> "0101" // PUDDING adaptive ANC
            5 -> "0102" // PUDDING wind-noise reduction
            3 -> "0200" // transparency
            else -> "0000"
        }
    }

    private fun settingsRefreshPayload(): String {
        val battery = settingsBatteryString().split(",")
        val left = battery.getOrNull(0).orEmpty()
        val right = battery.getOrNull(1).orEmpty()
        val box = battery.getOrNull(2).orEmpty()
        val values = MutableList(16) { "" }
        values[0] = left
        values[1] = right
        values[2] = box
        values[7] = settingsAncLevel()
        values[8] = "false"
        values[11] = "00"
        values[13] = "00"
        values[14] = "00"
        return values.joinToString(",")
    }

    private fun rememberedAncStrength(): Int {
        if (!lastAncStrengthLoaded) {
            lastAncStrengthLoaded = true
            lastAncStrength = runCatching {
                AncStrength.fromStatus(
                    prefs.getInt(AncStrength.PREF_KEY_LAST_ANC_STRENGTH, AncStrength.defaultStatus()),
                ).toUiStatus()
            }.getOrDefault(4)
        }
        return lastAncStrength
    }

    private fun oppoAncFromSettings(mode: Int): Int {
        return when (mode) {
            1 -> when (currentAnc) {
                2, 4, 5 -> currentAnc
                // Re-entering noise cancellation restores the strength the user last picked in
                // the module app instead of always jumping to adaptive.
                else -> rememberedAncStrength()
            }
            2 -> 3 // transparency
            else -> 1 // off
        }
    }

    private fun oppoAncFromLevel(level: String): Int {
        return when {
            level.startsWith("0100") -> 2 // basic
            level.startsWith("0101") -> 4 // adaptive
            level.startsWith("0102") -> 5 // wind-noise reduction
            level.startsWith("01") -> 4
            level.startsWith("02") -> 3
            else -> 1
        }
    }

    private fun sendOppoTransparencyVocalEnhancementFromLevel(level: String) {
        when {
            level.startsWith("0201") -> sendOppoTransparencyVocalEnhancement(true)
            level.startsWith("0200") -> sendOppoTransparencyVocalEnhancement(false)
        }
    }

    private fun oppoAncFromLevelCommand(level: String): Int? {
        return oppoAncFromLevel(level)
    }

    private fun sendOppoAnc(mode: Int) {
        val ctx = context ?: run {
            Log.w(TAG, "sendOppoAnc skipped: context is null mode=$mode")
            return
        }
        ctx.sendBroadcast(Intent(OppoPodsAction.ACTION_ANC_SELECT).apply {
            putExtra("status", mode)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        })
    }

    private fun sendOppoTransparencyVocalEnhancement(enabled: Boolean) {
        val ctx = context ?: run {
            Log.w(TAG, "sendOppoTransparencyVocalEnhancement skipped: context is null enabled=$enabled")
            return
        }
        currentTransparencyVocalEnhancement = enabled
        ctx.sendBroadcast(Intent(OppoPodsAction.ACTION_TRANSPARENCY_VOCAL_ENHANCEMENT_SET).apply {
            putExtra("enabled", enabled)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        })
        ctx.sendBroadcast(Intent(OppoPodsAction.ACTION_PODS_TRANSPARENCY_VOCAL_ENHANCEMENT_CHANGED).apply {
            putExtra("enabled", enabled)
            setPackage(BuildConfig.APPLICATION_ID)
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        })
        ctx.sendBroadcast(Intent(OppoPodsAction.ACTION_REFRESH_STATUS).apply {
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        })
        Log.d(TAG, "sendOppoTransparencyVocalEnhancement broadcast sent enabled=$enabled")
    }

    private fun sendAncChanged(mode: Int) {
        // Remember the last noise-cancellation strength chosen here so the group button can
        // restore it after transparency/off. RemotePreferences is a read-only mirror in the
        // hooked process, so the value is kept in memory rather than written back.
        if (mode == NoiseControlMode.NOISE_CANCELLATION.toUiStatus() ||
            mode == NoiseControlMode.ADAPTIVE.toUiStatus() ||
            mode == NoiseControlMode.NOISE_CANCELLATION_SMART.toUiStatus()
        ) {
            lastAncStrength = mode
            lastAncStrengthLoaded = true
        }
        val ctx = context ?: return
        listOf(BuildConfig.APPLICATION_ID, "com.android.settings", "com.milink.service").forEach { targetPackage ->
            ctx.sendBroadcast(Intent(OppoPodsAction.ACTION_PODS_ANC_CHANGED).apply {
                putExtra("status", mode)
                setPackage(targetPackage)
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            })
        }
    }

    @Suppress("DEPRECATION")
    private fun Intent.parcelableDevice(key: String): BluetoothDevice? {
        return runCatching { getParcelableExtra(key, BluetoothDevice::class.java) }.getOrNull()
            ?: runCatching { getParcelableExtra<BluetoothDevice>(key) }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun Intent.parcelableStatus(): BatteryParams? {
        return runCatching { getParcelableExtra("status", BatteryParams::class.java) }.getOrNull()
            ?: runCatching { getParcelableExtra<BatteryParams>("status") }.getOrNull()
    }

    private fun Intent.batteryStatusFromExtras(): BatteryParams? {
        if (!hasExtra("left_connected") && !hasExtra("right_connected") && !hasExtra("case_connected")) return null
        return BatteryParams(
            left = PodParams(
                getIntExtra("left_battery", 0),
                getBooleanExtra("left_charging", false),
                getBooleanExtra("left_connected", false),
                0
            ),
            right = PodParams(
                getIntExtra("right_battery", 0),
                getBooleanExtra("right_charging", false),
                getBooleanExtra("right_connected", false),
                0
            ),
            case = PodParams(
                getIntExtra("case_battery", 0),
                getBooleanExtra("case_charging", false),
                getBooleanExtra("case_connected", false),
                0
            )
        )
    }

    private fun saveState(ctx: Context?) {
        val prefs = (ctx ?: context)?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) ?: return
        prefs.edit()
            .putString("address", currentAddress)
            .putString("name", currentName)
            .putInt("anc", currentAnc)
            .putBoolean("transparency_vocal_enhancement", currentTransparencyVocalEnhancement)
            .putInt("left_battery", currentBattery.left?.battery ?: 0)
            .putBoolean("left_charging", currentBattery.left?.isCharging == true)
            .putBoolean("left_connected", currentBattery.left?.isConnected == true)
            .putInt("right_battery", currentBattery.right?.battery ?: 0)
            .putBoolean("right_charging", currentBattery.right?.isCharging == true)
            .putBoolean("right_connected", currentBattery.right?.isConnected == true)
            .putInt("case_battery", currentBattery.case?.battery ?: 0)
            .putBoolean("case_charging", currentBattery.case?.isCharging == true)
            .putBoolean("case_connected", currentBattery.case?.isConnected == true)
            .apply()
    }

    private fun loadState() {
        val prefs = context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) ?: return
        val hasSavedBattery = prefs.getBoolean("left_connected", false) ||
            prefs.getBoolean("right_connected", false) ||
            prefs.getBoolean("case_connected", false)
        currentAddress = prefs.getString("address", currentAddress)
        currentName = prefs.getString("name", currentName)
        currentAnc = prefs.getInt("anc", currentAnc)
        currentTransparencyVocalEnhancement = prefs.getBoolean("transparency_vocal_enhancement", currentTransparencyVocalEnhancement)
        currentAddress?.let { knownOppoAddresses.add(it.uppercase()) }
        if (!hasSavedBattery && hasCurrentBattery()) return
        currentBattery = BatteryParams(
            left = PodParams(
                prefs.getInt("left_battery", currentBattery.left?.battery ?: 0),
                prefs.getBoolean("left_charging", currentBattery.left?.isCharging == true),
                prefs.getBoolean("left_connected", currentBattery.left?.isConnected == true),
                0
            ),
            right = PodParams(
                prefs.getInt("right_battery", currentBattery.right?.battery ?: 0),
                prefs.getBoolean("right_charging", currentBattery.right?.isCharging == true),
                prefs.getBoolean("right_connected", currentBattery.right?.isConnected == true),
                0
            ),
            case = PodParams(
                prefs.getInt("case_battery", currentBattery.case?.battery ?: 0),
                prefs.getBoolean("case_charging", currentBattery.case?.isCharging == true),
                prefs.getBoolean("case_connected", currentBattery.case?.isConnected == true),
                0
            )
        )
    }

    private fun hasCurrentBattery(): Boolean {
        return currentBattery.left?.isConnected == true ||
            currentBattery.right?.isConnected == true ||
            currentBattery.case?.isConnected == true
    }
}
