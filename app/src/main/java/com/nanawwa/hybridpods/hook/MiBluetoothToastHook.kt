package com.nanawwa.hybridpods.hook

import android.annotation.SuppressLint
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.os.Bundle
import com.xzakota.hyper.notification.focus.FocusNotification
import com.nanawwa.hybridpods.utils.FocusIslandUtil
import com.nanawwa.hybridpods.utils.PodImageLoader
import com.nanawwa.hybridpods.config.ConfigManager
import com.nanawwa.hybridpods.utils.miuiStrongToast.data.BatteryParams
import com.nanawwa.hybridpods.utils.miuiStrongToast.data.OppoPodsAction
import com.nanawwa.hybridpods.R
import com.nanawwa.hybridpods.BuildConfig
import com.nanawwa.hybridpods.device.DeviceRegistry

@SuppressLint("MissingPermission")
object MiBluetoothToastHook : HookContext() {

    // ANC 模式本地缓存，用于循环切换和状态同步（1=关 2=降噪 3=通透 4=自适应）
    // 通过接收 ACTION_PODS_ANC_CHANGED 广播与 DeviceSession 保持同步
    private var localAncMode = 1

    override fun onHook() {

        // HyperOS can still let the user clear an ongoing notification. Cache the most
        // recent payload per address so a swipe can be undone while the headset stays
        // connected (see the delete-intent branch of bridgeReceiver below).
        val notificationCache = HashMap<String, Pair<BluetoothDevice, BatteryParams>>()
        val activeAddresses = HashSet<String>()
        val restoreHandler = android.os.Handler(android.os.Looper.getMainLooper())
        val restoreRunnables = HashMap<String, Runnable>()
        // Last applied value of the quick-actions switch; a config change that flips it
        // has to republish the visible card, otherwise the buttons stay stale until the
        // next battery packet.
        var lastQuickActions = ConfigManager.current().focusNotificationQuickActions

        fun deleteIntent(context: Context, bluetoothDevice: BluetoothDevice): PendingIntent? {
            val intent = Intent("com.android.bluetooth.headset.notification.cancle")
            intent.putExtra("android.bluetooth.device.extra.DEVICE", bluetoothDevice)
            return PendingIntent.getBroadcast(context, 0, intent, 201326592)
        }

        @SuppressLint("WrongConstant")
        /**
         * Resolves one of this module's strings by name rather than by the compiled R constant.
         *
         * This code runs inside the Bluetooth process, whose own resource table has nothing to
         * do with ours. The R.string constants are inlined to their numeric ids at compile
         * time, so asking the module context for that id can land on whatever string happens
         * to occupy the same slot in the host table — the notification's buttons came out
         * labelled with two unrelated settings strings that way. Looking the id up by name in
         * the module's own package removes the guess.
         */
        fun moduleString(context: Context, moduleContext: Context, name: String): String {
            val id = moduleContext.resources.getIdentifier(name, "string", BuildConfig.APPLICATION_ID)
            return if (id != 0) runCatching { moduleContext.getString(id) }.getOrDefault(name) else name
        }

        fun createPodsNotification(
            bluetoothDevice: BluetoothDevice?,
            context: Context,
            batteryParams: BatteryParams,
            showQuickActions: Boolean,
        ) {
            val miheadset_notification_Box = context.resources.getIdentifier("miheadset_notification_Box", "string", "com.xiaomi.bluetooth")
            val miheadset_notification_LeftEar = context.resources.getIdentifier("miheadset_notification_LeftEar", "string", "com.xiaomi.bluetooth")
            val miheadset_notification_RightEar = context.resources.getIdentifier("miheadset_notification_RightEar", "string", "com.xiaomi.bluetooth")
            val system_notification_accent_color = context.resources.getIdentifier("system_notification_accent_color", "color", "android")
            if (bluetoothDevice == null) {
                Log.e("HybridPods", "createPodsNotification: btDevice null")
                return
            }
            // Record what this card was actually built with so ACTION_CONFIG_CHANGED can
            // tell a real flip of the switch from a config push that left it alone.
            lastQuickActions = showQuickActions
            try {
                val address: String = bluetoothDevice.address
                activeAddresses.add(address)
                notificationCache[address] = bluetoothDevice to batteryParams
                restoreRunnables.remove(address)?.let { restoreHandler.removeCallbacks(it) }
                var alias: String? = bluetoothDevice.alias
                if (alias?.isEmpty() == true) {
                    alias = bluetoothDevice.name
                }

                val caseBattStr = if (batteryParams.case != null && batteryParams.case!!.isConnected)
                    "${context.resources.getString(miheadset_notification_Box)}${batteryParams.case!!.battery}%" +
                            "${if (batteryParams.case!!.isCharging) "⚡ " else " "}\n"
                else ""
                val leftEar = if (batteryParams.left != null && batteryParams.left!!.isConnected)
                    "${context.resources.getString(miheadset_notification_LeftEar)}${batteryParams.left!!.battery}%" +
                        (if (batteryParams.left!!.isCharging) "⚡" else "")
                else ""
                val leftToRight = if (batteryParams.left?.isConnected == true && batteryParams.right?.isConnected == true) " " else ""
                val rightEar = if (batteryParams.right != null && batteryParams.right!!.isConnected)
                    "$leftToRight${context.resources.getString(miheadset_notification_RightEar)}${batteryParams.right!!.battery}%" +
                        (if (batteryParams.right!!.isCharging) "⚡ " else " ")
                else ""

                val contentText: String = caseBattStr + leftEar + rightEar
                val notificationManager = context.getSystemService("notification") as NotificationManager
                notificationManager.createNotificationChannel(
                    NotificationChannel(
                        "BTHeadset$address",
                        alias,
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        setSound(null, null)
                        setAllowBubbles(true)
                    }
                )
                val bundle = Bundle()
                bundle.putParcelable("Device", bluetoothDevice)
                val disconnectIntent = Intent("com.android.bluetooth.headset.notification").apply {
                    putExtra("btData", bundle)
                    putExtra("disconnect", "1")
                    setIdentifier("BTHeadset$address")
                }
                val moduleContext = context.createPackageContext(
                    BuildConfig.APPLICATION_ID, Context.CONTEXT_IGNORE_SECURITY
                )
                val headsetBitmap = PodImageLoader.loadBoxBitmap(context, prefs, address)
                    ?: BitmapFactory.decodeResource(moduleContext.resources, R.drawable.img_box)
                if (headsetBitmap == null) {
                    Log.e("HybridPods", "createPodsNotification: headset bitmap null")
                    return
                }
                val headsetIcon = Icon.createWithBitmap(headsetBitmap)
                // Restore OppoPods' proven island route exactly: the Focus notification itself
                // stays owned by com.xiaomi.bluetooth, while a tap opens our lightweight popup.
                // Do not point the notification directly at Settings; some HyperOS builds reject
                // that PendingIntent while parsing focus extras and the whole island disappears.
                val pendingIntent = PendingIntent.getActivity(
                    context,
                    0,
                    Intent("com.nanawwa.hybridpods.action.show_pods_ui").apply {
                        setClassName(BuildConfig.APPLICATION_ID, "com.nanawwa.hybridpods.PopupActivity")
                        putExtra("android.bluetooth.device.extra.DEVICE", bluetoothDevice)
                        putExtra("bluetoothaddress", bluetoothDevice.address)
                        putExtra("device_name", alias)
                    },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                // AOD text must be part of the template from build time, not injected
                // into the serialized JSON afterwards (that round-trip is fragile).
                val aodParts = mutableListOf<String>()
                if (batteryParams.left?.isConnected == true && (batteryParams.left?.battery ?: 0) > 0)
                    aodParts.add("L ${batteryParams.left!!.battery}%")
                if (batteryParams.right?.isConnected == true && (batteryParams.right?.battery ?: 0) > 0)
                    aodParts.add("R ${batteryParams.right!!.battery}%")
                val aodText = aodParts.joinToString(" | ")
                val focusExtras = FocusNotification.buildV3 {
                    val logo = createPicture("key_headset", headsetIcon)
                    // AOD rides this persistent card: the focus session lives as long as
                    // the card, so AOD survives screen on/off cycles.
                    //
                    // The island block MUST be present (fix6 on-device): with no
                    // param_island at all HyperOS adds a default *permanent* summary
                    // capsule that never goes away. Giving bigIslandArea only (no
                    // smallIslandArea = no summary-state content) plus dismissIsland
                    // makes the island pop and retreat by itself. enableFloat stays
                    // false so battery updates never re-float it (MiuixMoondrop form).
                    enableFloat = false
                    ticker = alias ?: ""
                    updatable = true
                    // AOD text lives on the template base so it survives the focus session.
                    if (aodText.isNotBlank()) aodTitle = aodText
//                    tickerPic = logo

                    iconTextInfo {
                        animIconInfo{
                            type = 0
                            src = logo
                        }
                        title = alias ?: ""
                        content = contentText
                    }

                    island {
                        islandProperty = 1
                        // bigIslandArea only: smallIslandArea is the summary-state slot;
                        // leaving it out gives the summary state no content to dwell on.
                        dismissIsland = true
                        islandTimeout = 5
                        bigIslandArea {
                            imageTextInfoLeft {
                                type = 1
                                picInfo {
                                    type = 1
                                    pic = logo
                                }
                                textInfo {
                                    title = alias ?: ""
                                }
                            }
                            imageTextInfoRight {
                                type = 2
                                textInfo {
                                    // The island right column only renders title, not content.
                                    title = contentText
                                }
                            }
                        }
                    }

                    // Single circular Close button on the right side of the card. The X is
                    // stroke-drawn with round caps (Miuix close-glyph look) instead of the
                    // Close.Regular fill path so the weight is directly controllable:
                    // the Regular bar is ~0.038 * size, 0.055 * size is one notch bolder.
                    // Bake the dark circle into the bitmap as well as setting actionBgColor:
                    // some HyperOS builds ignore the JSON color field for type=0 actions.
                    val closeSize = (20f * moduleContext.resources.displayMetrics.density).toInt()
                        .coerceAtLeast(1)
                    val closeKey = run {
                        val closeBitmap = Bitmap.createBitmap(closeSize, closeSize, Bitmap.Config.ARGB_8888)
                        val closeCanvas = Canvas(closeBitmap)
                        val bgPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = 0x66000000
                        }
                        closeCanvas.drawCircle(closeSize / 2f, closeSize / 2f, closeSize / 2f, bgPaint)
                        val strokePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = android.graphics.Color.WHITE
                            style = android.graphics.Paint.Style.STROKE
                            strokeCap = android.graphics.Paint.Cap.ROUND
                            strokeWidth = closeSize * 0.055f
                        }
                        val pad = closeSize * 0.34f
                        closeCanvas.drawLine(pad, pad, closeSize - pad, closeSize - pad, strokePaint)
                        closeCanvas.drawLine(closeSize - pad, pad, pad, closeSize - pad, strokePaint)
                        createPicture("key_close", Icon.createWithBitmap(closeBitmap))
                    }
                    val disconnectParcel = Notification.Action.Builder(
                        Icon.createWithResource(context, android.R.drawable.ic_delete),
                        moduleString(context, moduleContext, "notification_btn_disconnect"),
                        PendingIntent.getBroadcast(context, 2, disconnectIntent, 201326592)
                    ).build()
                    // A single circular close affordance stays on the card itself — that is
                    // HyperDrop's shape and it must not change. The text-button row below is
                    // OppoPods' quick actions and is additive.
                    actions {
                        addActionInfo {
                            type = 0
                            actionBgColor = "#66000000"
                            actionBgColorDark = "#66000000"
                            actionIcon = closeKey
                            actionIconDark = closeKey
                            action = createAction("key_disconnect", disconnectParcel)
                        }
                    }

                    if (showQuickActions) {
                        val ancCycleIntent = Intent(OppoPodsAction.ACTION_CYCLE_ANC).apply {
                            setPackage("com.android.bluetooth")
                            setIdentifier("BTHeadset$address")
                            putExtra("device_name", alias ?: bluetoothDevice.name ?: "")
                        }
                        textButton {
                            addActionInfo {
                                val ancLabel = moduleString(context, moduleContext, "cycle_anc")
                                val ancAction = Notification.Action.Builder(
                                    Icon.createWithResource(context, android.R.drawable.ic_lock_silent_mode),
                                    ancLabel,
                                    PendingIntent.getBroadcast(context, 1, ancCycleIntent, 201326592)
                                ).build()
                                action = createAction("key_anc_cycle", ancAction)
                                actionTitle = ancLabel
                            }
                            addActionInfo {
                                val disconnectLabel = moduleString(context, moduleContext, "notification_btn_disconnect")
                                val disconnectAction = Notification.Action.Builder(
                                    Icon.createWithResource(context, android.R.drawable.ic_delete),
                                    disconnectLabel,
                                    PendingIntent.getBroadcast(context, 2, disconnectIntent, 201326592)
                                ).build()
                                action = createAction("key_quick_disconnect", disconnectAction)
                                actionTitle = disconnectLabel
                            }
                        }
                    }
                }
                Log.d("HybridPods", "focus param: ${focusExtras?.getString("miui.focus.param")}")
                notificationManager.notify(
                    "BTHeadset$address",
                    10003,
                    Notification.Builder(context, "BTHeadset$address")
                        .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                        .setWhen(0L)
                        .setTicker(alias)
                        .setOnlyAlertOnce(true)
                        .setContentTitle(alias)
                        .setContentText(contentText)
                        // Keep this persistent headset card alive across manual swipes:
                        // the delete broadcast has no listener, so a cleared card would
                        // never be republished until the next GAIA battery packet.
                        .setOngoing(true)
                        .setContentIntent(pendingIntent)
                        .setDeleteIntent(deleteIntent(context, bluetoothDevice))
                        .setColor(context.getColor(system_notification_accent_color))
                        .apply {
                            // Fallback row for ROMs that drop the focus card's textButton
                            // row: the same disconnect action as a plain notification action.
                            if (showQuickActions) {
                                addAction(
                                    Notification.Action.Builder(
                                        Icon.createWithResource(context, android.R.drawable.ic_delete),
                                        moduleString(context, moduleContext, "notification_btn_disconnect"),
                                        PendingIntent.getBroadcast(context, 2, disconnectIntent, 201326592),
                                    ).build()
                                )
                            }
                            focusExtras?.let { addExtras(it) }
                        }
                        .setVisibility(Notification.VISIBILITY_PUBLIC)
                        .build()
                )
                // Plain notify() matches every proven-working island: the old 10086
                // carrier floated via notify(), while notifyAsUser(UserHandle.ALL)
                // never floated on HyperOS phones.
            } catch (e: Exception) {
                Log.e("HybridPods", "Failed to create Pod Notification", e)
            }
        }

        fun cancelNotification(bluetoothDevice: BluetoothDevice, context: Context) {
            try {
                val address = bluetoothDevice.address
                activeAddresses.remove(address)
                notificationCache.remove(address)
                restoreRunnables.remove(address)?.let { restoreHandler.removeCallbacks(it) }
                if (address.isNotEmpty()) {
                    val notificationManager = context.getSystemService("notification") as NotificationManager
                    notificationManager.cancel("BTHeadset$address", 10003)
                }
            } catch (e: Exception) {
                Log.e("HybridPods", "Failed to cancel Pod Notification!", e)
            }
        }


        // HyperOriG/OppoPods rely on a receiver living in com.xiaomi.bluetooth.  Older
        // HyperDrop builds registered it only after one exact MiuiBluetoothNotification
        // constructor ran; if the constructor signature changed, the Focus-Island broadcast
        // was simply lost.  Register once at Xiaomi Bluetooth application start and keep
        // constructor hooks only as a fallback.
        val focusAction = "com.nanawwa.hybridpods.action.SEND_FOCUS_ISLAND"
        var bridgeReceiverRegistered = false
        var bridgeContext: Context? = null

        val bridgeReceiver = object : BroadcastReceiver() {
            override fun onReceive(p0: Context?, p1: Intent?) {
                val receiverCtx = p0 ?: bridgeContext ?: return
                Log.d("HybridPods-Island", "bridge action=${p1?.action}")
                when (p1?.action) {
                    focusAction,
                    "com.nanawwa.hybridpods.action.sendstrongtoast" -> {
                        val batteryParams = p1.getParcelableExtra("batteryParams", BatteryParams::class.java)
                            ?: return
                        // AOD + the persistent card stay on 10003, but the island is a
                        // short-lived 10086 carrier again. On this ROM the card's
                        // dismissIsland=true suppresses its own island float entirely,
                        // while the card's param_island still prevents HyperOS from
                        // adding a default permanent summary capsule. FocusIslandUtil
                        // auto-cancels 10086 after 4s so the island is temporary and
                        // AOD keeps riding the card.
                        FocusIslandUtil.showBatteryIsland(
                            receiverCtx,
                            prefs,
                            batteryParams,
                            p1.getStringExtra("address").orEmpty(),
                        )
                    }
                    "com.android.bluetooth.headset.notification.cancle" -> {
                        val device = p1.getParcelableExtra(
                            "android.bluetooth.device.extra.DEVICE", BluetoothDevice::class.java
                        ) ?: return
                        val address = device.address
                        if (!activeAddresses.contains(address)) return
                        restoreRunnables.remove(address)?.let { restoreHandler.removeCallbacks(it) }
                        val restore = Runnable {
                            restoreRunnables.remove(address)
                            if (!activeAddresses.contains(address)) return@Runnable
                            val cached = notificationCache[address] ?: return@Runnable
                            val ctx = bridgeContext ?: return@Runnable
                            Log.d("HybridPods", "restore notification after swipe address=$address")
                            createPodsNotification(
                                cached.first,
                                ctx,
                                cached.second,
                                ConfigManager.current().focusNotificationQuickActions,
                            )
                        }
                        restoreRunnables[address] = restore
                        restoreHandler.postDelayed(restore, 10_000L)
                    }
                    "com.nanawwa.hybridpods.action.updatepodsnotification" -> {
                        val batteryParams = p1.getParcelableExtra("batteryParams", BatteryParams::class.java)
                            ?: return
                        val device = p1.getParcelableExtra("device", BluetoothDevice::class.java)
                        createPodsNotification(
                            device,
                            receiverCtx,
                            batteryParams,
                            ConfigManager.current().focusNotificationQuickActions,
                        )
                    }
                    "com.nanawwa.hybridpods.action.cancelpodsnotification" -> {
                        val device = p1.getParcelableExtra("device", BluetoothDevice::class.java) ?: return
                        cancelNotification(device, receiverCtx)
                    }
                    OppoPodsAction.ACTION_CONFIG_CHANGED -> {
                        val config = ConfigManager.refreshFromPrefs(prefs)
                        // Only the quick-actions switch needs a republish here: it changes
                        // the card's own button row. Every other setting is picked up by
                        // the next battery update, exactly as before.
                        if (config.focusNotification && config.focusNotificationQuickActions != lastQuickActions) {
                            lastQuickActions = config.focusNotificationQuickActions
                            notificationCache.values.toList().forEach { (device, params) ->
                                createPodsNotification(device, receiverCtx, params, lastQuickActions)
                            }
                        }
                    }
                    OppoPodsAction.ACTION_PODS_ANC_CHANGED -> {
                        localAncMode = p1.getIntExtra("status", 1)
                    }
                    OppoPodsAction.ACTION_CYCLE_ANC -> {
                        val capabilities = DeviceRegistry.detectDeviceCapabilities(
                            deviceName = p1.getStringExtra("device_name").orEmpty(),
                            adaptiveOverride = prefs.getInt(
                                ConfigManager.PREF_KEY_ADAPTIVE_CAPABILITY_OVERRIDE,
                                ConfigManager.CAPABILITY_OVERRIDE_AUTO
                            ),
                            spatialAudioOverride = ConfigManager.CAPABILITY_OVERRIDE_AUTO,
                            spatialSoundSwitchOverride = ConfigManager.CAPABILITY_OVERRIDE_AUTO,
                        )
                        val cycle = if (capabilities.adaptiveSupported) {
                            listOf(2, 4, 3, 1)
                        } else {
                            listOf(2, 3, 1)
                        }
                        val currentIndex = cycle.indexOf(if (localAncMode in 5..8) 2 else localAncMode)
                        localAncMode = cycle[(currentIndex + 1).floorMod(cycle.size)]
                        receiverCtx.sendBroadcast(Intent(OppoPodsAction.ACTION_ANC_SELECT).apply {
                            putExtra("status", localAncMode)
                            setPackage("com.android.bluetooth")
                            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                        })
                    }
                }
            }
        }

        fun ensureBridgeReceiver(candidate: Context?) {
            if (candidate == null || bridgeReceiverRegistered) return
            val ctx = candidate.applicationContext ?: candidate
            RfcommLogBridge.install(ctx, "xiaomi_bluetooth")
            val filter = IntentFilter(focusAction).apply {
                // Keep the old action accepted so an in-flight process from an older module
                // version cannot break the first reconnect after updating.
                addAction("com.nanawwa.hybridpods.action.sendstrongtoast")
                addAction("com.nanawwa.hybridpods.action.updatepodsnotification")
                addAction("com.nanawwa.hybridpods.action.cancelpodsnotification")
                addAction("com.android.bluetooth.headset.notification.cancle")
                addAction(OppoPodsAction.ACTION_CYCLE_ANC)
                addAction(OppoPodsAction.ACTION_PODS_ANC_CHANGED)
                addAction(OppoPodsAction.ACTION_CONFIG_CHANGED)
            }
            runCatching {
                ctx.registerReceiver(bridgeReceiver, filter, Context.RECEIVER_EXPORTED)
            }.onSuccess {
                bridgeReceiverRegistered = true
                bridgeContext = ctx
                Log.d("HybridPods-Island", "bridge receiver registered package=${ctx.packageName}")
                Log.d("HybridPods", "Xiaomi Bluetooth island receiver registered")
            }.onFailure {
                Log.e("HybridPods-Island", "bridge receiver register failed", it)
                Log.e("HybridPods", "Xiaomi Bluetooth island receiver register failed", it)
            }
        }

        // Guaranteed application lifecycle entry in com.xiaomi.bluetooth on normal launches.
        runCatching {
            hookAfter(findMethod("android.app.Instrumentation", "callApplicationOnCreate", Application::class.java)) {
                ensureBridgeReceiver(args[0] as? Context)
            }
        }.onFailure { Log.w("HybridPods", "Instrumentation application hook unavailable", it) }

        // Fallback for already-running Xiaomi Bluetooth processes and for vendor variants.
        runCatching {
            findClass("com.android.bluetooth.ble.app.MiuiBluetoothNotification")
                .declaredConstructors
                .forEach { constructor ->
                    constructor.isAccessible = true
                    hookConstructorAfter(constructor) {
                        ensureBridgeReceiver(runCatching { getObjectField(instance, "mContext") as? Context }.getOrNull())
                    }
                }
        }.onFailure { Log.w("HybridPods", "MiuiBluetoothNotification constructor hooks unavailable", it) }
    }

    private fun Int.floorMod(divisor: Int): Int = ((this % divisor) + divisor) % divisor
}
