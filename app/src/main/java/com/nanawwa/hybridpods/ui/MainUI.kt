package com.nanawwa.hybridpods.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothLeAudio
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.provider.Settings
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import top.yukonga.miuix.kmp.nav.core.NavBackStack
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavEntryBuilder
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import com.nanawwa.hybridpods.OppoPodsApp
import com.nanawwa.hybridpods.R
import com.nanawwa.hybridpods.bluetooth.EarphoneAddresses
import com.nanawwa.hybridpods.bluetooth.earphoneProfiles
import com.nanawwa.hybridpods.bluetooth.isLeAudioOnly
import com.nanawwa.hybridpods.bluetooth.isOppoEarphoneName
import com.nanawwa.hybridpods.bluetooth.queryConnectedEarphones
import com.nanawwa.hybridpods.config.ConfigManager
import com.nanawwa.hybridpods.device.SimulatedDevice
import com.nanawwa.hybridpods.config.NotificationPopupBottom
import com.nanawwa.hybridpods.config.A2dpPreferences
import com.nanawwa.hybridpods.artwork.PodImagePrefs
import com.nanawwa.hybridpods.artwork.ui.rememberArtworkPicker
import com.nanawwa.hybridpods.pods.CalibrationCommand
import com.nanawwa.hybridpods.pods.CalibrationState
import com.nanawwa.hybridpods.artwork.PodArtworkDownload
import com.nanawwa.hybridpods.pods.NoiseControlMode
import com.nanawwa.hybridpods.pods.EqDevicePreset
import com.nanawwa.hybridpods.pods.WearState
import com.nanawwa.hybridpods.pods.WearStatus
import com.nanawwa.hybridpods.pods.VirtualDeviceSession
import com.nanawwa.hybridpods.pods.detectDeviceCapabilities
import com.nanawwa.hybridpods.peq.PeqCommunityCatalog
import com.nanawwa.hybridpods.peq.PeqEditorPage
import com.nanawwa.hybridpods.peq.PeqFavoriteStore
import com.nanawwa.hybridpods.peq.wireValueForRaw
import com.nanawwa.hybridpods.device.protocol.PeqBand
import com.nanawwa.hybridpods.device.protocol.PeqReport
import kotlin.math.roundToInt
import com.nanawwa.hybridpods.device.DeviceRegistry
import com.nanawwa.hybridpods.ui.pages.AboutPage
import com.nanawwa.hybridpods.ui.pages.ConnectionPopupSettingsPage
import com.nanawwa.hybridpods.ui.popup.rememberConnectionPopupSettings
import com.nanawwa.hybridpods.ui.pages.A2dpParametersPage
import com.nanawwa.hybridpods.ui.pages.EqualizerPage
import com.nanawwa.hybridpods.ui.pages.MoreEarphoneFeaturesPage
import com.nanawwa.hybridpods.ui.pages.RfcommDebugPage
import com.nanawwa.hybridpods.ui.pages.DebugPage
import com.nanawwa.hybridpods.ui.pages.ThemeSettingsPage
import com.nanawwa.hybridpods.ui.pages.BehaviorSettingsPage
import com.nanawwa.hybridpods.ui.pages.DeviceInterconnectionSettingsPage
import com.nanawwa.hybridpods.ui.pages.MiscellaneousSettingsPage
import com.nanawwa.hybridpods.ui.pages.SuperIslandSettingsPage
import com.nanawwa.hybridpods.ui.pages.FocusNotificationSettingsPage
import com.nanawwa.hybridpods.ui.pages.BlurEffectSettingsPage
import com.nanawwa.hybridpods.ui.pages.WallpaperSettingsPage
import com.nanawwa.hybridpods.ui.pages.LeAudioSettingsPage
import com.nanawwa.hybridpods.utils.RootManager
import com.nanawwa.hybridpods.utils.miuiStrongToast.data.BatteryParams
import com.nanawwa.hybridpods.utils.miuiStrongToast.data.OppoPodsAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import com.nanawwa.hybridpods.ui.components.AppearanceDetailScaffold
import com.nanawwa.hybridpods.ui.components.NavigationBackground
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Serializable
sealed interface Screen : NavKey {
    @Serializable
    data object Main : Screen
    @Serializable
    data object About : Screen
    @Serializable
    data object Theme : Screen
    @Serializable
    data object PeqEditor : Screen
    @Serializable
    data object BehaviorSettings : Screen
    @Serializable
    data object DeviceInterconnectionSettings : Screen
    @Serializable
    data object MiscellaneousSettings : Screen
    @Serializable
    data object SuperIslandSettings : Screen
    @Serializable
    data object FocusNotificationSettings : Screen
    @Serializable
    data class ConnectionPopupSettings(val startAtAppearance: Boolean = false) : Screen
    @Serializable
    data object BlurEffects : Screen
    @Serializable
    data object Wallpaper : Screen
    @Serializable
    data object LeAudio : Screen
    @Serializable
    data object Equalizer : Screen
    @Serializable
    data class MoreEarphoneFeatures(val address: String = "") : Screen
    @Serializable
    data class A2dpParameters(val address: String, val name: String) : Screen
    @Serializable
    data class FitTest(val address: String) : Screen
    @Serializable
    data class Hearing(val address: String) : Screen
    @Serializable
    data object RfcommDebug : Screen
    @Serializable
    data object DeviceSimulator : Screen
}

private const val LE_AUDIO_ADDRESSES_PREF = "le_audio_classic_addresses"
private const val ADDRESS_LOOKUP_WAIT_MS = 1_200L
private const val STARTUP_CONNECTION_WAIT_MS = 8_000L

@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
fun MainUI(
    backStack: NavBackStack,
    themeMode: MutableState<Int> = mutableStateOf(0),
    onThemeModeChange: (Int) -> Unit = {},
    accentMode: MutableState<Int> = mutableStateOf(0),
    onAccentModeChange: (Int) -> Unit = {},
    appLanguage: MutableState<Int> = mutableStateOf(AppLocale.SYSTEM),
    onAppLanguageChange: (Int) -> Unit = {},
    openEarphones: Boolean = false,
    onEarphonesOpened: () -> Unit = {},
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var batterySnapshot by remember { mutableStateOf("" to BatteryParams()) }
    val wearStatus = remember { mutableStateOf(WearStatus()) }
    val ancMode = remember { mutableStateOf(NoiseControlMode.OFF) }
    /** Smart-mode current auto-applied NC level (LIGHT/MEDIUM/DEEP), or null. */
    val smartAncLevel = remember { mutableStateOf<NoiseControlMode?>(null) }
    val hookConnected = remember { mutableStateOf(false) }
    val gameMode = remember { mutableStateOf(false) }
    val transparencyVocalEnhancement = remember { mutableStateOf(false) }
    val dualDeviceConnection = remember { mutableStateOf(false) }
    val hiRes = remember { mutableStateOf(false) }
    val tabs = remember { MainTab.entries.toList() }
    var selectedTab by rememberSaveable {
        mutableStateOf(if (openEarphones) MainTab.Earphones else MainTab.Module)
    }
    var awaitingStartupDetails by rememberSaveable { mutableStateOf(!openEarphones) }
    var bluetoothState by remember { mutableStateOf(readBluetoothState(context)) }
    var xposedService by remember { mutableStateOf(OppoPodsApp.xposedService) }
    var earphonesPage by rememberSaveable { mutableStateOf(EarphonesPage.MyDevices) }
    var detailDeviceAddress by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPopupDetails by remember { mutableStateOf(false) }
    var showRestartScopeDialog by remember { mutableStateOf(false) }
    var restartingScopes by remember { mutableStateOf(false) }
    var connectingDeviceAddress by remember { mutableStateOf<String?>(null) }
    var connectedDeviceAddress by remember { mutableStateOf("") }
    var calibrationSnapshot by remember { mutableStateOf<Pair<String, CalibrationState?>>("" to null) }
    var showConnectErrorDialog by remember { mutableStateOf(false) }
    var lastBluetoothServiceAliveMs by remember { mutableStateOf(0L) }
    var bluetoothServiceResponsive by remember { mutableStateOf(false) }
    val pageBottomContentPadding = 28.dp
    // Auto game mode preference (persisted)
    val prefs = remember { context.getSharedPreferences(ConfigManager.PREFS_NAME, Context.MODE_PRIVATE) }
    val popupSettings = rememberConnectionPopupSettings(prefs)
    var notificationPopupBottom by remember(prefs) { mutableStateOf(NotificationPopupBottom.load(prefs)) }
    val appConfig = remember { ConfigManager.refreshFromPrefs(prefs) }
    var simulatedDevices by remember(prefs) { mutableStateOf(ConfigManager.simulatedDevices()) }
    var simulatorConnectingAddress by remember { mutableStateOf<String?>(null) }
    val autoGameMode = remember { mutableStateOf(appConfig.autoGameMode) }
    val autoSwitchAudioOutput = remember { mutableStateOf(appConfig.autoSwitchAudioOutput) }
    val milinkCardFeatures = remember { mutableStateOf(appConfig.milinkCardFeatures) }
    val notificationClickAction = remember { mutableStateOf(appConfig.notificationClickAction) }
    val moreClickAction = remember { mutableStateOf(appConfig.moreClickAction) }
    val desktopIconHidden = remember { mutableStateOf(isLauncherIconHidden(context)) }
    val logLevel = remember { mutableStateOf(appConfig.logLevel) }
    val fakeDeviceId = remember { mutableStateOf(appConfig.fakeDeviceId) }
    val islandMode = remember { mutableStateOf(appConfig.islandMode) }
    val focusNotification = remember { mutableStateOf(appConfig.focusNotification) }
    val focusNotificationQuickActions = remember { mutableStateOf(appConfig.focusNotificationQuickActions) }
    val forceHeadsetIcon = remember { mutableStateOf(appConfig.forceHeadsetIcon) }
    val leAudioConfig = remember { mutableStateOf(appConfig.leAudio) }
    val islandShowTimings = remember { mutableStateOf(appConfig.islandShowTimings) }
    val spatialAudioMode = remember { mutableStateOf(prefs.getInt("spatial_audio_mode", ConfigManager.SPATIAL_AUDIO_OFF)) }
    val eqPreset = remember { mutableStateOf(-1) }

    /**
     * The last PEQ answer from the connected MOONDROP earbud: null until one arrives,
     * [PeqReport.Unsupported] when the model answered without a band list.
     */
    val peqReport = remember { mutableStateOf<PeqReport?>(null) }
    val peqFavoriteStore = remember { PeqFavoriteStore(context) }
    // MOONDROP control state, mirrored from the Bluetooth process. An OPPO earbud never
    // reports these actions, so the values stay at their defaults and the detail page
    // does not render any MOONDROP-only control.
    val pending = remember { ControlPendingState() }
    val gainLevel = remember { mutableStateOf(1) }
    val ledEnabled = remember { mutableStateOf(true) }
    val promptToneEnabled = remember { mutableStateOf(false) }
    val promptVolume = remember { mutableStateOf(50) }
    val headTrackingEnabled = remember { mutableStateOf(false) }
    val lhdcEnabled = remember { mutableStateOf(false) }
    val lc3Enabled = remember { mutableStateOf(false) }
    val ldacEnabled = remember { mutableStateOf(false) }

    /** Mark a control busy for up to 5s, or until an echo broadcast clears it. */
    fun markPending(flag: MutableState<Boolean>) {
        flag.value = true
        coroutineScope.launch {
            delay(5_000L)
            flag.value = false
        }
    }

    val eqDevicePresets = remember { mutableStateOf<List<EqDevicePreset>>(emptyList()) }
    val earphonePrefs = remember { mutableStateOf(PodImagePrefs.load(prefs)) }
    var earphoneAddresses by remember(prefs) {
        mutableStateOf(EarphoneAddresses.decode(prefs.getStringSet(LE_AUDIO_ADDRESSES_PREF, emptySet()).orEmpty()))
    }
    var waitingForAddresses by remember { mutableStateOf(true) }
    val visibleEarphones = remember(earphonePrefs.value, earphoneAddresses) {
        PodImagePrefs.visibleEarphones(earphonePrefs.value, earphoneAddresses)
    }
    val artworkPicker = rememberArtworkPicker()
    val productId = remember { mutableStateOf<String?>(null) }
    var artworkColor by remember { mutableStateOf<Int?>(null) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == PodImagePrefs.PREF_KEY_EARPHONES) earphonePrefs.value = PodImagePrefs.load(prefs)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val detailConnected = hookConnected.value && earphoneAddresses.same(connectedDeviceAddress, detailDeviceAddress)
    val detailDevice = visibleEarphones.firstOrNull { earphoneAddresses.same(it.address, detailDeviceAddress) }
    val displayBattery = batterySnapshot.second.takeIf {
        batterySnapshot.first.equals(connectedDeviceAddress, ignoreCase = true)
    } ?: BatteryParams()
    val displayWearStatus = wearStatus.value
    val displayAnc = ancMode.value
    val displayGameMode = gameMode.value
    val displayTransparencyVocalEnhancement = transparencyVocalEnhancement.value
    val displayDualDeviceConnection = dualDeviceConnection.value
    val displayHiRes = hiRes.value
    val displayTitle = detailDevice?.name.orEmpty()
    val displayCapabilities = detectDeviceCapabilities(
        context = context,
        deviceName = displayTitle,
        productId = productId.value.takeIf { earphoneAddresses.same(connectedDeviceAddress, detailDeviceAddress) },
    )

    // The same earbud seen through the MOONDROP model: the two vendors' capability types are
    // different, and the detail page needs both — OPPO's for game mode / Hi-Res / EQ, and
    // MOONDROP's for gain / LED / prompt tone / head tracking / codecs / ANC tiers.
    val moondropProfile = remember(displayTitle) { DeviceRegistry.profileFor(displayTitle) }
    val moondropCapabilities = remember(displayTitle) {
        runCatching {
            DeviceRegistry.detectDeviceCapabilities(
                deviceName = displayTitle,
                adaptiveOverride = ConfigManager.adaptiveCapabilityOverride(),
                spatialAudioOverride = ConfigManager.spatialAudioCapabilityOverride(),
                spatialSoundSwitchOverride = ConfigManager.spatialSoundSwitchCapabilityOverride(),
                ancImplementationOverride = ConfigManager.ancImplementationCapabilityOverride(),
            )
        }.getOrDefault(com.nanawwa.hybridpods.device.DeviceCapabilities.NONE)
    }
    // The tier row under the three ANC buttons comes from the profile (EDGE 2 declares basic,
    // adaptive and wind reduction), not from the runtime capability snapshot.
    val ancModes = remember(moondropProfile) { moondropProfile.capabilities.ancModes }

    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        bluetoothState = readBluetoothState(context)
    }

    LifecycleResumeEffect(context) {
        bluetoothState = readBluetoothState(context)
        sendBluetoothModuleBroadcast(context, OppoPodsAction.ACTION_PODS_UI_INIT)
        onPauseOrDispose { }
    }

    LaunchedEffect(Unit) {
        delay(ADDRESS_LOOKUP_WAIT_MS)
        waitingForAddresses = false
    }

    fun saveAddressRoles(updated: EarphoneAddresses) {
        if (updated != earphoneAddresses) {
            earphoneAddresses = updated
            prefs.edit().putStringSet(LE_AUDIO_ADDRESSES_PREF, updated.encode()).apply()
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshKnownAddressRoles() {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        val bonded = runCatching { adapter.bondedDevices }.getOrDefault(emptySet())
        val historical = earphonePrefs.value.filter { isOppoEarphoneName(it.name) }.mapNotNull {
            runCatching { adapter.getRemoteDevice(it.address) }.getOrNull()
        }
        val known = (bonded + historical).distinctBy { it.address }
        val historicalAddresses = historical.mapTo(mutableSetOf()) { it.address }
        val audioOnly = known.filter {
            it.isLeAudioOnly(knownEarphone = it.address in historicalAddresses)
        }.map { it.address }
        saveAddressRoles(earphoneAddresses.update(EarphoneAddresses.decode(audioOnly)))
    }

    @SuppressLint("MissingPermission")
    fun rememberDiscoveredEarphone(device: BluetoothDevice, leAudio: Boolean) {
        if (device.isLeAudioOnly(knownEarphone = leAudio)) {
            saveAddressRoles(earphoneAddresses.update(EarphoneAddresses.decode(listOf(device.address))))
        } else if (!leAudio) {
            saveAddressRoles(earphoneAddresses.confirmControlAddress(device.address))
        }
        val address = earphoneAddresses.controlAddress(device.address) ?: return
        val name = runCatching { device.name }.getOrNull() ?: return
        if (isOppoEarphoneName(name) && earphonePrefs.value.none { earphoneAddresses.same(it.address, address) }) {
            earphonePrefs.value = PodImagePrefs.upsertConnected(prefs, xposedService, address, name)
        }
    }

    fun discoverEarphone(device: BluetoothDevice, leAudio: Boolean) {
        if (leAudio && !device.isLeAudioOnly(knownEarphone = true) &&
            !earphoneAddresses.isAudioOnly(device.address)
        ) {
            coroutineScope.launch {
                // Give a pending platform mapping a chance to arrive before saving ambiguous LE discovery.
                delay(ADDRESS_LOOKUP_WAIT_MS)
                if (bluetoothState.enabled) rememberDiscoveredEarphone(device, leAudio = true)
            }
        } else {
            rememberDiscoveredEarphone(device, leAudio)
        }
    }

    DisposableEffect(bluetoothState.enabled, bluetoothState.hasPermission) {
        var disposed = false
        if (bluetoothState.enabled && bluetoothState.hasPermission) {
            refreshKnownAddressRoles()
            earphoneProfiles.forEach { profile ->
                queryConnectedEarphones(context, profile) { devices ->
                    if (!disposed) devices.forEach { discoverEarphone(it, profile == BluetoothProfile.LE_AUDIO) }
                }
            }
        }
        onDispose { disposed = true }
    }

    LaunchedEffect(displayTitle, displayCapabilities) {
        Log.i(
            "HybridPods",
            "capability check: deviceName='$displayTitle', adaptive=${displayCapabilities.adaptiveSupported}, spatial=${displayCapabilities.spatialAudioSupported}, spatialSoundSwitch=${displayCapabilities.spatialSoundSwitchSupported}"
        )
    }

    LaunchedEffect(openEarphones) {
        if (openEarphones) {
            while (backStack.size > 1) backStack.removeLast()
            awaitingStartupDetails = false
            selectedTab = MainTab.Earphones
            if (hookConnected.value && connectedDeviceAddress.isNotBlank()) {
                detailDeviceAddress = connectedDeviceAddress
                earphonesPage = EarphonesPage.Controls
                pendingPopupDetails = false
            } else {
                earphonesPage = EarphonesPage.MyDevices
                pendingPopupDetails = true
            }
            sendBluetoothModuleBroadcast(context, OppoPodsAction.ACTION_PODS_UI_INIT)
            sendBluetoothModuleBroadcast(context, OppoPodsAction.ACTION_REFRESH_STATUS)
            onEarphonesOpened()
        }
    }

    LaunchedEffect(awaitingStartupDetails) {
        if (awaitingStartupDetails) {
            delay(STARTUP_CONNECTION_WAIT_MS)
            awaitingStartupDetails = false
        }
    }

    LaunchedEffect(pendingPopupDetails) {
        if (pendingPopupDetails) {
            delay(5_000L)
            pendingPopupDetails = false
        }
    }

    LaunchedEffect(connectingDeviceAddress) {
        if (connectingDeviceAddress != null) {
            delay(20_000L)
            connectingDeviceAddress = null
            showConnectErrorDialog = true
        }
    }

    fun markDisconnected(address: String?) {
        if (address == null || earphoneAddresses.same(connectedDeviceAddress, address)) {
            hookConnected.value = false
        }
    }

    val broadcastReceiver = remember {
        object : BroadcastReceiver() {
            override fun onReceive(p0: Context?, p1: Intent?) {
                when (p1?.action) {
                    OppoPodsAction.ACTION_PODS_ANC_CHANGED -> {
                        val status = p1.getIntExtra("status", 1)
                        ancMode.value = when (status) {
                            1 -> NoiseControlMode.OFF
                            2 -> NoiseControlMode.NOISE_CANCELLATION
                            3 -> NoiseControlMode.TRANSPARENCY
                            4 -> NoiseControlMode.ADAPTIVE
                            5 -> NoiseControlMode.NOISE_CANCELLATION_SMART
                            6 -> NoiseControlMode.NOISE_CANCELLATION_LIGHT
                            7 -> NoiseControlMode.NOISE_CANCELLATION_MEDIUM
                            8 -> NoiseControlMode.NOISE_CANCELLATION_DEEP
                            else -> NoiseControlMode.OFF
                        }
                    }

                    OppoPodsAction.ACTION_PODS_SMART_ANC_LEVEL_CHANGED -> {
                        val ord = p1.getIntExtra("ordinal", -1)
                        smartAncLevel.value = NoiseControlMode.entries.getOrNull(ord)
                    }

                    OppoPodsAction.ACTION_PODS_BATTERY_CHANGED -> {
                        val address = p1.getStringExtra("address") ?: return
                        val battery = p1.getParcelableExtra("status", BatteryParams::class.java) ?: return
                        batterySnapshot = address to battery
                    }

                    OppoPodsAction.ACTION_PODS_WEAR_STATUS_CHANGED -> {
                        wearStatus.value = WearStatus(
                            left = wearStateFromExtra(p1.getIntExtra("left_wear_status", -1)),
                            right = wearStateFromExtra(p1.getIntExtra("right_wear_status", -1)),
                            case = wearStateFromExtra(p1.getIntExtra("case_wear_status", -1))
                        )
                    }

                    OppoPodsAction.ACTION_PODS_GAME_MODE_CHANGED -> {
                        gameMode.value = p1.getBooleanExtra("enabled", false)
                    }

                    OppoPodsAction.ACTION_PODS_TRANSPARENCY_VOCAL_ENHANCEMENT_CHANGED -> {
                        transparencyVocalEnhancement.value = p1.getBooleanExtra("enabled", false)
                    }

                    OppoPodsAction.ACTION_PODS_SPATIAL_AUDIO_CHANGED -> {
                        spatialAudioMode.value = p1.getIntExtra("mode", ConfigManager.SPATIAL_AUDIO_OFF)
                    }

                    OppoPodsAction.ACTION_PODS_PEQ_CHANGED -> {
                        val available = p1.getBooleanExtra("available", false)
                        val frequencies = p1.getIntArrayExtra("frequencies")
                        val qs = p1.getFloatArrayExtra("qs")
                        val gains = p1.getFloatArrayExtra("gains")
                        peqReport.value = if (available && frequencies != null && qs != null && gains != null &&
                            frequencies.isNotEmpty() &&
                            frequencies.size == qs.size && qs.size == gains.size
                        ) {
                            PeqReport.Bands(
                                start = p1.getIntExtra("start", 0),
                                end = p1.getIntExtra("end", frequencies.lastIndex.coerceAtLeast(0)),
                                preGainDb = p1.getFloatExtra("pre_gain_db", 0f),
                                bands = frequencies.indices.map { index ->
                                    PeqBand(
                                        frequencyHz = frequencies[index],
                                        qRaw = (qs[index] * 4096f).roundToInt(),
                                        gainRaw = (gains[index] * 60f).roundToInt(),
                                    )
                                },
                            )
                        } else {
                            // The earbud answered but named no band list: this model has no
                            // PEQ, which the editor must show as such and not as "loading".
                            PeqReport.Unsupported
                        }
                    }
                    OppoPodsAction.ACTION_PODS_EQ_PRESET_CHANGED -> {
                        eqPreset.value = p1.getIntExtra("preset", -1)
                        eqDevicePresets.value = runCatching {
                            Json.decodeFromString(
                                ListSerializer(EqDevicePreset.serializer()),
                                p1.getStringExtra(OppoPodsAction.EXTRA_EQ_ENTRIES_JSON).orEmpty(),
                            )
                        }.getOrDefault(emptyList())
                    }

                    OppoPodsAction.ACTION_PODS_DUAL_DEVICE_CONNECTION_CHANGED -> {
                        dualDeviceConnection.value = p1.getBooleanExtra("enabled", false)
                    }

                    OppoPodsAction.ACTION_PODS_GAIN_LEVEL_CHANGED -> {
                        gainLevel.value = p1.getIntExtra("level", gainLevel.value).coerceIn(0, 2)
                        pending.gain.value = false
                    }

                    OppoPodsAction.ACTION_PODS_LED_STATE_CHANGED -> {
                        ledEnabled.value = p1.getBooleanExtra("enabled", ledEnabled.value)
                        pending.led.value = false
                    }

                    OppoPodsAction.ACTION_PROMPT_TONE_CHANGED -> {
                        promptToneEnabled.value = p1.getBooleanExtra("enabled", promptToneEnabled.value)
                        promptVolume.value = p1.getIntExtra("volume", promptVolume.value).coerceIn(0, 100)
                        pending.promptTone.value = false
                    }

                    OppoPodsAction.ACTION_HEAD_TRACKING_CHANGED -> {
                        headTrackingEnabled.value = p1.getBooleanExtra("enabled", headTrackingEnabled.value)
                        pending.headTracking.value = false
                    }

                    OppoPodsAction.ACTION_LHDC_CHANGED -> {
                        val codecEnabled = p1.getBooleanExtra("enabled", lhdcEnabled.value)
                        lhdcEnabled.value = codecEnabled
                        pending.lhdc.value = false
                        p1.getStringExtra("device_name")?.let { name ->
                            DeviceRegistry.recordObservedCodec(name, DeviceRegistry.ObservedCodec.LHDC, codecEnabled)
                        }
                    }

                    OppoPodsAction.ACTION_LC3_CHANGED -> {
                        val codecEnabled = p1.getBooleanExtra("enabled", lc3Enabled.value)
                        lc3Enabled.value = codecEnabled
                        pending.lc3.value = false
                        p1.getStringExtra("device_name")?.let { name ->
                            DeviceRegistry.recordObservedCodec(name, DeviceRegistry.ObservedCodec.LC3, codecEnabled)
                        }
                    }

                    OppoPodsAction.ACTION_LDAC_CHANGED -> {
                        val codecEnabled = p1.getBooleanExtra("enabled", ldacEnabled.value)
                        ldacEnabled.value = codecEnabled
                        pending.ldac.value = false
                        p1.getStringExtra("device_name")?.let { name ->
                            DeviceRegistry.recordObservedCodec(name, DeviceRegistry.ObservedCodec.LDAC, codecEnabled)
                        }
                    }

                    OppoPodsAction.ACTION_PODS_HI_RES_CHANGED -> {
                        hiRes.value = p1.getBooleanExtra("enabled", false)
                    }

                    OppoPodsAction.ACTION_PODS_CALIBRATION_STATE -> {
                        val address = p1.getStringExtra("address") ?: return
                        val json = p1.getStringExtra(OppoPodsAction.EXTRA_CALIBRATION_JSON)
                        val state = json?.let {
                            runCatching { Json.decodeFromString(CalibrationState.serializer(), it) }.getOrNull()
                        }
                        calibrationSnapshot = address to state
                    }
                    OppoPodsAction.ACTION_PODS_ARTWORK_COLOR -> {
                        if (p1.getStringExtra("address") == connectedDeviceAddress) {
                            artworkColor = p1.getIntExtra("artwork_color", -1).takeIf { it >= 0 }
                        }
                    }
                    OppoPodsAction.ACTION_PODS_CONNECTED -> {
                        val address = p1.getStringExtra("address")?.takeIf { it.isNotBlank() } ?: return
                        if (earphoneAddresses.isAudioOnly(address)) return
                        val deviceName = p1.getStringExtra("device_name").orEmpty()
                        val requested = earphoneAddresses.same(address, connectingDeviceAddress)
                        if (!address.equals(connectedDeviceAddress, ignoreCase = true)) {
                            productId.value = null
                            artworkColor = null
                        }
                        connectedDeviceAddress = address
                        productId.value = p1.getStringExtra("product_id") ?: productId.value
                        p1.getIntExtra("artwork_color", -1).takeIf { it >= 0 }?.let { artworkColor = it }
                        val known = earphonePrefs.value.firstOrNull { it.address.equals(address, ignoreCase = true) }
                        if (!hookConnected.value || known == null || (deviceName.isNotBlank() && known.name != deviceName)) {
                            earphonePrefs.value = PodImagePrefs.upsertConnected(prefs, xposedService, address, deviceName)
                        }
                        hookConnected.value = true
                        if (VirtualDeviceSession.activeAddress().equals(address, ignoreCase = true)) {
                            simulatorConnectingAddress = null
                        }
                        val openAtStartup = awaitingStartupDetails && backStack.lastOrNull() == Screen.Main
                        awaitingStartupDetails = false
                        if (pendingPopupDetails || openAtStartup) {
                            pendingPopupDetails = false
                            detailDeviceAddress = address
                            earphonesPage = EarphonesPage.Controls
                            selectedTab = MainTab.Earphones
                        }
                        if (requested) {
                            connectingDeviceAddress = null
                            if (selectedTab == MainTab.Earphones && earphonesPage == EarphonesPage.AddDevice) {
                                earphonesPage = EarphonesPage.MyDevices
                            }
                        }
                    }

                    OppoPodsAction.ACTION_PODS_CONNECTION_STATE_CHANGED -> {
                        val address = p1.getStringExtra("address")
                        when (p1.getStringExtra("state")) {
                            "connecting" -> markDisconnected(null)
                            "disconnected" -> markDisconnected(address)
                            "error" -> {
                                markDisconnected(address)
                                if (earphoneAddresses.same(connectingDeviceAddress, address)) {
                                    connectingDeviceAddress = null
                                    showConnectErrorDialog = true
                                }
                            }
                        }
                    }

                    OppoPodsAction.ACTION_PODS_DISCONNECTED -> {
                        markDisconnected(p1.getStringExtra("address"))
                    }

                    OppoPodsAction.ACTION_MODULE_BLUETOOTH_SERVICE_ALIVE -> {
                        lastBluetoothServiceAliveMs = SystemClock.elapsedRealtime()
                        bluetoothServiceResponsive = true
                        if (sentFromPackage == "com.android.bluetooth") {
                            p1.getStringArrayListExtra(OppoPodsAction.EXTRA_LE_AUDIO_ADDRESSES)?.let { entries ->
                                saveAddressRoles(earphoneAddresses.update(EarphoneAddresses.decode(entries)))
                                waitingForAddresses = false
                            }
                        }
                    }

                    BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                    BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED,
                    BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED -> {
                        val device = p1.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                            ?: return
                        when (p1.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_DISCONNECTED)) {
                            BluetoothProfile.STATE_CONNECTED -> {
                                val leAudio = p1.action == BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED
                                if (leAudio) sendBluetoothModuleBroadcast(context, OppoPodsAction.ACTION_PODS_UI_INIT)
                                discoverEarphone(device, leAudio)
                            }
                            BluetoothProfile.STATE_DISCONNECTING,
                            BluetoothProfile.STATE_DISCONNECTED -> {
                                if (p1.action == BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED) {
                                    markDisconnected(device.address)
                                }
                            }
                        }
                    }

                    BluetoothDevice.ACTION_UUID,
                    BluetoothAdapter.ACTION_STATE_CHANGED,
                    BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                        bluetoothState = readBluetoothState(context)
                        if (bluetoothState.enabled) {
                            if (bluetoothState.hasPermission) refreshKnownAddressRoles()
                            sendBluetoothModuleBroadcast(context, OppoPodsAction.ACTION_PODS_UI_INIT)
                        } else {
                            markDisconnected(null)
                        }
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        val serviceListener: (io.github.libxposed.service.XposedService?) -> Unit = { service ->
            xposedService = service
        }
        OppoPodsApp.addServiceListener(serviceListener)

        context.registerReceiver(broadcastReceiver, IntentFilter().apply {
            addAction(OppoPodsAction.ACTION_PODS_ANC_CHANGED)
            addAction(OppoPodsAction.ACTION_PODS_SMART_ANC_LEVEL_CHANGED)
            addAction(OppoPodsAction.ACTION_PODS_BATTERY_CHANGED)
            addAction(OppoPodsAction.ACTION_PODS_WEAR_STATUS_CHANGED)
            addAction(OppoPodsAction.ACTION_PODS_GAME_MODE_CHANGED)
            addAction(OppoPodsAction.ACTION_PODS_TRANSPARENCY_VOCAL_ENHANCEMENT_CHANGED)
            addAction(OppoPodsAction.ACTION_PODS_SPATIAL_AUDIO_CHANGED)
            addAction(OppoPodsAction.ACTION_PODS_EQ_PRESET_CHANGED)
                addAction(OppoPodsAction.ACTION_PODS_PEQ_CHANGED)
            addAction(OppoPodsAction.ACTION_PODS_GAIN_LEVEL_CHANGED)
            addAction(OppoPodsAction.ACTION_PODS_LED_STATE_CHANGED)
            addAction(OppoPodsAction.ACTION_PROMPT_TONE_CHANGED)
            addAction(OppoPodsAction.ACTION_HEAD_TRACKING_CHANGED)
            addAction(OppoPodsAction.ACTION_LHDC_CHANGED)
            addAction(OppoPodsAction.ACTION_LC3_CHANGED)
            addAction(OppoPodsAction.ACTION_LDAC_CHANGED)
            addAction(OppoPodsAction.ACTION_PODS_DUAL_DEVICE_CONNECTION_CHANGED)
            addAction(OppoPodsAction.ACTION_PODS_HI_RES_CHANGED)
            addAction(OppoPodsAction.ACTION_PODS_CONNECTED)
            addAction(OppoPodsAction.ACTION_PODS_ARTWORK_COLOR)
            addAction(OppoPodsAction.ACTION_PODS_CALIBRATION_STATE)
            addAction(OppoPodsAction.ACTION_PODS_CONNECTION_STATE_CHANGED)
            addAction(OppoPodsAction.ACTION_PODS_DISCONNECTED)
            addAction(OppoPodsAction.ACTION_MODULE_BLUETOOTH_SERVICE_ALIVE)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_UUID)
        }, Context.RECEIVER_EXPORTED)

        sendBluetoothModuleBroadcast(context, OppoPodsAction.ACTION_PODS_UI_INIT)

        onDispose {
            sendBluetoothModuleBroadcast(context, OppoPodsAction.ACTION_PODS_UI_CLOSED)
            try {
                context.unregisterReceiver(broadcastReceiver)
            } catch (_: Exception) {}
            OppoPodsApp.removeServiceListener(serviceListener)
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            sendBluetoothModuleBroadcast(context, OppoPodsAction.ACTION_PODS_UI_INIT)
            sendBluetoothModuleBroadcast(context, OppoPodsAction.ACTION_REFRESH_STATUS)
            delay(30_000L)
        }
    }

    LaunchedEffect(selectedTab, hookConnected.value) {
        sendBluetoothModuleBroadcast(context, OppoPodsAction.ACTION_PODS_UI_INIT)
        if (selectedTab == MainTab.Module || hookConnected.value) {
            sendBluetoothModuleBroadcast(context, OppoPodsAction.ACTION_REFRESH_STATUS)
        }
    }

    LaunchedEffect(lastBluetoothServiceAliveMs) {
        while (true) {
            bluetoothServiceResponsive = lastBluetoothServiceAliveMs > 0L &&
                    SystemClock.elapsedRealtime() - lastBluetoothServiceAliveMs <= 75_000L
            delay(5_000L)
        }
    }

    fun setAncMode(mode: NoiseControlMode) {
        ancMode.value = mode
        val status = when (mode) {
            NoiseControlMode.OFF -> 1
            NoiseControlMode.NOISE_CANCELLATION -> 2
            NoiseControlMode.TRANSPARENCY -> 3
            NoiseControlMode.ADAPTIVE -> 4
            NoiseControlMode.NOISE_CANCELLATION_SMART -> 5
            NoiseControlMode.NOISE_CANCELLATION_LIGHT -> 6
            NoiseControlMode.NOISE_CANCELLATION_MEDIUM -> 7
            NoiseControlMode.NOISE_CANCELLATION_DEEP -> 8
        }
        Intent(OppoPodsAction.ACTION_ANC_SELECT).apply {
            this.putExtra("status", status)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun setGameMode(enabled: Boolean) {
        gameMode.value = enabled
        Intent(OppoPodsAction.ACTION_GAME_MODE_SET).apply {
            this.putExtra("enabled", enabled)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun setTransparencyVocalEnhancement(enabled: Boolean) {
        transparencyVocalEnhancement.value = enabled
        Intent(OppoPodsAction.ACTION_TRANSPARENCY_VOCAL_ENHANCEMENT_SET).apply {
            this.putExtra("enabled", enabled)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun clearPodConnectionState() {
        connectingDeviceAddress = null
        hookConnected.value = false
        showConnectErrorDialog = false
    }

    fun onDeviceSelected(device: BluetoothDevice) {
        if (connectingDeviceAddress != null) return
        if (device.isLeAudioOnly()) {
            saveAddressRoles(earphoneAddresses.update(EarphoneAddresses.decode(listOf(device.address))))
        }
        val address = earphoneAddresses.controlAddress(device.address)
        if (address == null) {
            showConnectErrorDialog = true
            return
        }
        val controlDevice = if (address == device.address) device else {
            context.getSystemService(BluetoothManager::class.java)?.adapter?.getRemoteDevice(address) ?: return
        }
        connectingDeviceAddress = address
        showConnectErrorDialog = false
        selectedTab = MainTab.Earphones
        hookConnected.value = false
        Intent(OppoPodsAction.ACTION_CONNECT_POD_REQUEST).apply {
            putExtra("device", controlDevice)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun setSpatialAudioMode(mode: Int) {
        val normalizedMode = mode.coerceIn(ConfigManager.SPATIAL_AUDIO_OFF, ConfigManager.SPATIAL_AUDIO_HEAD_TRACKING)
        spatialAudioMode.value = normalizedMode
        prefs.edit().putInt("spatial_audio_mode", normalizedMode).apply()
        Intent(OppoPodsAction.ACTION_SPATIAL_AUDIO_SET).apply {
            this.putExtra("mode", normalizedMode)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun setEqPreset(preset: Int) {
        eqPreset.value = preset
        Intent(OppoPodsAction.ACTION_EQ_PRESET_SET).apply {
            this.putExtra("preset", preset)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun saveEqPreset(
        id: Int,
        name: String,
        frequencies: List<Int>,
        gains: List<Int>,
        minValue: Int,
        maxValue: Int,
    ) {
        Intent(OppoPodsAction.ACTION_EQ_PRESET_SAVE).apply {
            putExtra("id", id)
            putExtra("name", name)
            putIntegerArrayListExtra("frequencies", ArrayList(frequencies))
            putIntegerArrayListExtra("gains", ArrayList(gains))
            putExtra("min_value", minValue)
            putExtra("max_value", maxValue)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun deleteEqPreset(entry: EqDevicePreset) {
        Intent(OppoPodsAction.ACTION_EQ_PRESET_DELETE).apply {
            putExtra(
                OppoPodsAction.EXTRA_EQ_ENTRIES_JSON,
                Json.encodeToString(ListSerializer(EqDevicePreset.serializer()), listOf(entry)),
            )
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun setDualDeviceConnection(enabled: Boolean) {
        dualDeviceConnection.value = enabled
        Intent(OppoPodsAction.ACTION_DUAL_DEVICE_CONNECTION_SET).apply {
            this.putExtra("enabled", enabled)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun setGainLevel(level: Int) {
        val normalized = level.coerceIn(0, 2)
        gainLevel.value = normalized
        markPending(pending.gain)
        Intent(OppoPodsAction.ACTION_GAIN_LEVEL_SET).apply {
            this.putExtra("level", normalized)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun setLedEnabled(enabled: Boolean) {
        ledEnabled.value = enabled
        markPending(pending.led)
        Intent(OppoPodsAction.ACTION_LED_STATE_SET).apply {
            this.putExtra("enabled", enabled)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun setPromptTone(enabled: Boolean) {
        promptToneEnabled.value = enabled
        markPending(pending.promptTone)
        Intent(OppoPodsAction.ACTION_PROMPT_TONE_SET).apply {
            this.putExtra("enabled", enabled)
            this.putExtra("volume", promptVolume.value)
            this.putExtra("index", 0)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun setPromptVolume(volume: Int) {
        val normalized = volume.coerceIn(0, 100)
        promptVolume.value = normalized
        markPending(pending.promptTone)
        Intent(OppoPodsAction.ACTION_PROMPT_VOLUME_SET).apply {
            this.putExtra("enabled", promptToneEnabled.value)
            this.putExtra("volume", normalized)
            this.putExtra("index", 0)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun setHeadTracking(enabled: Boolean) {
        headTrackingEnabled.value = enabled
        markPending(pending.headTracking)
        Intent(OppoPodsAction.ACTION_HEAD_TRACKING_SET).apply {
            this.putExtra("enabled", enabled)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun setLhdc(enabled: Boolean) {
        lhdcEnabled.value = enabled
        markPending(pending.lhdc)
        Intent(OppoPodsAction.ACTION_LHDC_SET).apply {
            this.putExtra("enabled", enabled)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun setLc3(enabled: Boolean) {
        lc3Enabled.value = enabled
        markPending(pending.lc3)
        Intent(OppoPodsAction.ACTION_LC3_SET).apply {
            this.putExtra("enabled", enabled)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun setLdac(enabled: Boolean) {
        ldacEnabled.value = enabled
        markPending(pending.ldac)
        Intent(OppoPodsAction.ACTION_LDAC_SET).apply {
            this.putExtra("enabled", enabled)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun setHiRes(enabled: Boolean) {
        hiRes.value = enabled
        Intent(OppoPodsAction.ACTION_HI_RES_SET).apply {
            this.putExtra("enabled", enabled)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            sendPodIntent(context, this)
        }
    }

    fun requestDeviceConnection(address: String, connect: Boolean) {
        val target = if (connect) {
            earphoneAddresses.controlAddress(address) ?: return
        } else {
            connectedDeviceAddress.takeIf { earphoneAddresses.same(it, address) } ?: return
        }
        val device = runCatching {
            context.getSystemService(BluetoothManager::class.java)?.adapter?.getRemoteDevice(target)
        }.getOrNull() ?: return
        if (connect) {
            onDeviceSelected(device)
        } else {
            markDisconnected(target)
            Intent(OppoPodsAction.ACTION_DISCONNECT_POD_REQUEST).apply {
                putExtra("device", device)
                setPackage("com.android.bluetooth")
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                sendPodIntent(context, this)
            }
        }
    }

    fun onConnectedDeviceClick() {
        if (hookConnected.value && connectedDeviceAddress.isNotBlank()) {
            detailDeviceAddress = connectedDeviceAddress
            earphonesPage = EarphonesPage.Controls
        }
    }

    fun backToMyDevices() {
        awaitingStartupDetails = false
        pendingPopupDetails = false
        earphonesPage = EarphonesPage.MyDevices
    }

    fun openBluetoothSettings() {
        val action = if (bluetoothState.enabled) Settings.ACTION_BLUETOOTH_SETTINGS else BluetoothAdapter.ACTION_REQUEST_ENABLE
        Intent(action).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(this) }
                .onFailure { Toast.makeText(context, R.string.connect_failed, Toast.LENGTH_SHORT).show() }
        }
    }

    fun openDevicePicker() {
        awaitingStartupDetails = false
        pendingPopupDetails = false
        earphonesPage = EarphonesPage.AddDevice
        selectedTab = MainTab.Earphones
        if (bluetoothState.enabled) {
            sendBluetoothModuleBroadcast(context, OppoPodsAction.ACTION_PODS_UI_INIT)
        }
    }

    @SuppressLint("MissingPermission")
    fun openSystemHeadsetSettings() {
        val address = connectedDeviceAddress
        if (earphonesPage != EarphonesPage.Controls || !detailConnected || address.isBlank()) {
            Toast.makeText(context, R.string.connect_failed, Toast.LENGTH_SHORT).show()
            return
        }
        val device = runCatching {
            context.getSystemService(BluetoothManager::class.java)?.adapter?.getRemoteDevice(address)
        }.getOrNull()
        if (device == null) {
            Toast.makeText(context, R.string.connect_failed, Toast.LENGTH_SHORT).show()
            return
        }
        Intent().apply {
            setClassName("com.android.settings", "com.android.settings.bluetooth.MiuiHeadsetActivity")
            putExtra("android.bluetooth.device.extra.DEVICE", device)
            putExtra("bluetoothaddress", device.address)
            putExtra("MIUI_HEADSET_SUPPORT", ConfigManager.fakeSupport())
            putExtra("COME_FROM", "MIUI_BLUETOOTH_SETTINGS")
            putExtra("DEVICE_ID", ConfigManager.fakeDeviceId())
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(this) }
                .onFailure { Toast.makeText(context, R.string.connect_failed, Toast.LENGTH_SHORT).show() }
        }
    }

    fun refreshStatus() {
        if (hookConnected.value) {
            context.sendBroadcast(Intent(OppoPodsAction.ACTION_REFRESH_STATUS).apply {
                setPackage("com.android.bluetooth")
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            })
        }
    }

    fun restartScopes(packages: List<String>) {
        if (packages.isEmpty() || restartingScopes) return
        restartingScopes = true
        coroutineScope.launch {
            val success = withContext(Dispatchers.IO) {
                RootManager.restartPackages(packages)
            }
            restartingScopes = false
            showRestartScopeDialog = false
            if (success && "com.android.bluetooth" in packages) {
                clearPodConnectionState()
            }
            Toast.makeText(
                context,
                if (success) R.string.restart_scope_success else R.string.restart_scope_failed,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val navContent: NavEntryBuilder.() -> Unit = {
        entry<Screen.Main> {
            BackHandler(
                enabled = backStack.lastOrNull() == Screen.Main &&
                    selectedTab == MainTab.Earphones && earphonesPage != EarphonesPage.MyDevices,
                onBack = ::backToMyDevices,
            )
            MainTabsScaffold(
                tabs = tabs,
                selectedTab = selectedTab,
                onTabSelected = {
                    selectedTab = it
                    awaitingStartupDetails = false
                    if (it != MainTab.Earphones && earphonesPage != EarphonesPage.Controls) {
                        backToMyDevices()
                    }
                },
                xposedService = xposedService,
                bluetoothServiceResponsive = bluetoothServiceResponsive,
                bluetoothEnabled = bluetoothState.enabled,
                hasBluetoothPermission = bluetoothState.hasPermission,
                onRequestBluetoothPermission = { bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                bondedDeviceCount = bluetoothState.bondedCount,
                onBluetoothStatusClick = { openBluetoothSettings() },
                onPairedBluetoothClick = {
                    backToMyDevices()
                    selectedTab = MainTab.Earphones
                },
                earphonesPage = earphonesPage,
                detailConnected = detailConnected,
                detailDevice = detailDevice,
                displayTitle = displayTitle,
                displayBattery = displayBattery,
                displayWearStatus = displayWearStatus,
                displayAnc = displayAnc,
                onAncModeChange = { setAncMode(it) },
                smartAncLevel = smartAncLevel.value,
                displayTransparencyVocalEnhancement = displayTransparencyVocalEnhancement,
                onTransparencyVocalEnhancementChange = { setTransparencyVocalEnhancement(it) },
                displayGameMode = displayGameMode,
                gameModeSupported = displayCapabilities.gameModeSupported,
                onGameModeChange = { setGameMode(it) },
                spatialAudioMode = spatialAudioMode.value,
                onSpatialAudioModeChange = { setSpatialAudioMode(it) },
                equalizerVisible = displayCapabilities.eqPresets.isNotEmpty() ||
                    displayCapabilities.customEqSupported,
                dualDeviceSupported = displayCapabilities.dualDeviceSupported,
                onOpenEqualizer = { backStack.openScreen(Screen.Main, Screen.Equalizer) },
                onOpenMoreFeatures = {
                    if (connectedDeviceAddress.isNotBlank()) {
                        backStack.openScreen(Screen.Main, Screen.MoreEarphoneFeatures(connectedDeviceAddress))
                    }
                },
                displayDualDeviceConnection = displayDualDeviceConnection,
                onDualDeviceConnectionChange = { setDualDeviceConnection(it) },
                displayHiRes = displayHiRes,
                hiResSupported = displayCapabilities.hiResSupported,
                hiResMutexWithSpatialAudio = displayCapabilities.spatialHiResMutex,
                onHiResChange = { setHiRes(it) },
                spatialAudioSupported = displayCapabilities.spatialAudioSupported,
                spatialSoundSupported = displayCapabilities.spatialSoundSwitchSupported,
                adaptiveModeEnabled = displayCapabilities.adaptiveSupported,
                moondropCapabilities = moondropCapabilities,
                pending = pending,
                peqSupported = moondropCapabilities.peqSupported,
                onOpenPeq = { backStack.add(Screen.PeqEditor) },
                batteryForm = moondropProfile.capabilities.batteryForm,
                ancModes = ancModes,
                gainLevel = gainLevel.value,
                onGainLevelChange = { setGainLevel(it) },
                ledEnabled = ledEnabled.value,
                onLedEnabledChange = { setLedEnabled(it) },
                promptToneEnabled = promptToneEnabled.value,
                onPromptToneChange = { setPromptTone(it) },
                promptVolume = promptVolume.value,
                onPromptVolumeChange = { setPromptVolume(it) },
                headTrackingEnabled = headTrackingEnabled.value,
                onHeadTrackingChange = { setHeadTracking(it) },
                lhdcEnabled = lhdcEnabled.value,
                onLhdcChange = { setLhdc(it) },
                lc3Enabled = lc3Enabled.value,
                onLc3Change = { setLc3(it) },
                ldacEnabled = ldacEnabled.value,
                onLdacChange = { setLdac(it) },
                eqPreset = eqPreset.value,
                onEqPresetChange = { setEqPreset(it) },
                // The reference gates MOONDROP controls on "connected and not yielded". This
                // process never receives ACTION_CONTROL_YIELDED (the Bluetooth process only
                // sends it to the hooked system packages), so the usable equivalent here is
                // the page's own notion of "this device is connected".
                controlsEnabled = detailConnected,
                earphonePrefs = visibleEarphones,
                earphoneAddresses = earphoneAddresses,
                waitingForAddresses = waitingForAddresses && bluetoothState.enabled,
                artworkProductId = productId.value?.takeUnless { it == "000000" },
                artworkColor = artworkColor,
                artworkActive = selectedTab == MainTab.Earphones && backStack.lastOrNull() == Screen.Main,
                connectedDeviceAddress = if (hookConnected.value) {
                    earphoneAddresses.controlAddress(connectedDeviceAddress).orEmpty()
                } else "",
                connectingDeviceAddress = connectingDeviceAddress?.let(earphoneAddresses::canonical),
                showConnectErrorDialog = showConnectErrorDialog,
                onDeviceSelected = { onDeviceSelected(it) },
                onConnectedDeviceClick = { onConnectedDeviceClick() },
                onDeviceDisconnect = { requestDeviceConnection(it, connect = false) },
                onDeviceConnect = { requestDeviceConnection(it, connect = true) },
                onDismissConnectError = { showConnectErrorDialog = false },
                appLanguage = appLanguage,
                onAppLanguageChange = {
                    appLanguage.value = it
                    onAppLanguageChange(it)
                },
                onOpenRfcommDebug = { backStack.openScreen(Screen.Main, Screen.RfcommDebug) },
                onOpenConnectionPopup = { backStack.openScreen(Screen.Main, Screen.ConnectionPopupSettings()) },
                onOpenFocusNotification = { backStack.openScreen(Screen.Main, Screen.FocusNotificationSettings) },
                onOpenSuperIsland = { backStack.openScreen(Screen.Main, Screen.SuperIslandSettings) },
                onOpenDeviceInterconnection = { backStack.openScreen(Screen.Main, Screen.DeviceInterconnectionSettings) },
                onOpenBehavior = { backStack.openScreen(Screen.Main, Screen.BehaviorSettings) },
                onOpenMiscellaneous = { backStack.openScreen(Screen.Main, Screen.MiscellaneousSettings) },
                onOpenTheme = { backStack.openScreen(Screen.Main, Screen.Theme) },
                onOpenLeAudio = { backStack.openScreen(Screen.Main, Screen.LeAudio) },
                onOpenDeviceSimulator = { backStack.openScreen(Screen.Main, Screen.DeviceSimulator) },
                onOpenAbout = { backStack.openScreen(Screen.Main, Screen.About) },
                showRestartScopeDialog = showRestartScopeDialog,
                restartingScopes = restartingScopes,
                onShowRestartScopeDialog = { showRestartScopeDialog = true },
                onDismissRestartScopeDialog = { showRestartScopeDialog = false },
                onRestartScopes = { restartScopes(it) },
                onBackToMyDevices = { backToMyDevices() },
                onOpenDevicePicker = { openDevicePicker() },
                onOpenSystemHeadsetSettings = { openSystemHeadsetSettings() },
            )
        }
        entry<Screen.About> {
            AppearanceDetailScaffold(
                title = stringResource(R.string.about),
                onBack = { backStack.closeScreen(Screen.About) },
                scrollBehavior = MiuixScrollBehavior(),
            ) { padding ->
                AboutPage(
                    modifier = Modifier.overScrollVertical(),
                    contentPadding = PaddingValues(
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding() + pageBottomContentPadding,
                    ),
                )
            }
        }
        entry<Screen.DeviceSimulator> { screen ->
            AppearanceDetailScaffold(
                title = stringResource(R.string.debug_device_simulator_entry),
                onBack = { backStack.closeScreen(screen) },
                scrollBehavior = MiuixScrollBehavior(),
            ) { padding ->
                DebugPage(
                    modifier = Modifier.overScrollVertical(),
                    contentPadding = PaddingValues(
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding() + pageBottomContentPadding,
                    ),
                    simulatedDevices = simulatedDevices,
                    connectedAddress = VirtualDeviceSession.activeAddress().takeIf { VirtualDeviceSession.isConnected() }.orEmpty(),
                    connectingAddress = simulatorConnectingAddress,
                    onAddProfile = { profile ->
                        val suffix = (1..255).firstOrNull { value ->
                            val address = "02:00:00:00:00:${value.toString(16).uppercase().padStart(2, '0')}"
                            simulatedDevices.none { it.address.equals(address, ignoreCase = true) }
                        } ?: return@DebugPage
                        val address = "02:00:00:00:00:${suffix.toString(16).uppercase().padStart(2, '0')}"
                        val device = SimulatedDevice(
                            profileId = profile.id,
                            address = address,
                            displayName = profile.displayName,
                            createdAt = System.currentTimeMillis(),
                        )
                        simulatedDevices = simulatedDevices + device
                        ConfigManager.updateSimulatedDevices(prefs, xposedService, simulatedDevices)
                    },
                    onConnectDevice = { device ->
                        if (hookConnected.value && !VirtualDeviceSession.isActive()) {
                            Toast.makeText(context, R.string.debug_disconnect_real_device_first, Toast.LENGTH_SHORT).show()
                        } else {
                            simulatorConnectingAddress = device.address
                            VirtualDeviceSession.connect(context, device)
                        }
                    },
                    onDisconnectDevice = { device ->
                        if (VirtualDeviceSession.activeAddress().equals(device.address, ignoreCase = true)) {
                            VirtualDeviceSession.disconnect(context)
                        }
                        simulatorConnectingAddress = null
                    },
                    onRemoveDevice = { device ->
                        if (VirtualDeviceSession.activeAddress().equals(device.address, ignoreCase = true)) {
                            VirtualDeviceSession.disconnect(context)
                            simulatorConnectingAddress = null
                        }
                        simulatedDevices = simulatedDevices.filterNot { it.address.equals(device.address, ignoreCase = true) }
                        ConfigManager.updateSimulatedDevices(prefs, xposedService, simulatedDevices)
                    },
                )
            }
        }
        entry<Screen.ConnectionPopupSettings> { screen ->
            ConnectionPopupSettingsPage(
                settings = popupSettings,
                onBack = { backStack.closeScreen(screen) },
                startAtAppearance = screen.startAtAppearance,
            )
        }
        entry<Screen.FocusNotificationSettings> {
            FocusNotificationSettingsPage(
                focusNotification = focusNotification,
                onFocusNotificationChange = {
                    focusNotification.value = it
                    ConfigManager.updateFocusNotification(prefs, xposedService, it)
                    broadcastConfigChanged(context, "com.xiaomi.bluetooth")
                },
                focusNotificationQuickActions = focusNotificationQuickActions,
                onFocusNotificationQuickActionsChange = {
                    focusNotificationQuickActions.value = it
                    ConfigManager.updateFocusNotificationQuickActions(prefs, xposedService, it)
                    broadcastConfigChanged(context, "com.xiaomi.bluetooth")
                },
                notificationClickAction = notificationClickAction,
                onNotificationClickActionChange = {
                    notificationClickAction.value = it
                    ConfigManager.updateNotificationClickAction(prefs, xposedService, it)
                    broadcastConfigChanged(context, "com.xiaomi.bluetooth")
                },
                moreClickAction = moreClickAction,
                onMoreClickActionChange = {
                    moreClickAction.value = it
                    ConfigManager.updateMoreClickAction(prefs, xposedService, it)
                },
                popupBottom = notificationPopupBottom,
                onPopupBottomChange = {
                    notificationPopupBottom = it
                    it.save(prefs)
                },
                useSpatialSoundLabel = displayCapabilities.spatialSoundSwitchSupported,
                onOpenPopupAppearance = { backStack.openScreen(Screen.FocusNotificationSettings, Screen.ConnectionPopupSettings(startAtAppearance = true)) },
                onBack = { backStack.closeScreen(Screen.FocusNotificationSettings) },
            )
        }
        entry<Screen.SuperIslandSettings> {
            SuperIslandSettingsPage(
                islandMode = islandMode,
                onIslandModeChange = {
                    islandMode.value = it
                    ConfigManager.updateIslandMode(prefs, xposedService, it)
                    broadcastConfigChanged(context, "com.android.bluetooth")
                    broadcastConfigChanged(context, "com.xiaomi.bluetooth")
                },
                islandShowTimings = islandShowTimings,
                onIslandShowTimingsChange = {
                    islandShowTimings.value = it
                    ConfigManager.updateIslandShowTimings(prefs, xposedService, it)
                    broadcastConfigChanged(context, "com.android.bluetooth")
                },
                onBack = { backStack.closeScreen(Screen.SuperIslandSettings) },
            )
        }
        entry<Screen.DeviceInterconnectionSettings> {
            DeviceInterconnectionSettingsPage(
                milinkCardFeatures = milinkCardFeatures,
                onMilinkCardFeaturesChange = {
                    milinkCardFeatures.value = it
                    ConfigManager.updateMilinkCardFeatures(prefs, xposedService, it)
                    broadcastConfigChanged(context, "com.milink.service")
                },
                fakeDeviceId = fakeDeviceId,
                onFakeDeviceIdChange = {
                    fakeDeviceId.value = it
                    ConfigManager.updateFakeDeviceId(prefs, xposedService, it)
                    broadcastConfigChanged(context, "com.android.bluetooth")
                    broadcastConfigChanged(context, "com.android.settings")
                    broadcastConfigChanged(context, "com.milink.service")
                    broadcastConfigChanged(context, "com.xiaomi.bluetooth")
                },
                onBack = { backStack.closeScreen(Screen.DeviceInterconnectionSettings) },
            )
        }
        entry<Screen.BehaviorSettings> {
            BehaviorSettingsPage(
                autoSwitchAudioOutput = autoSwitchAudioOutput.value,
                onAutoSwitchAudioOutputChange = {
                    autoSwitchAudioOutput.value = it
                    ConfigManager.updateAutoSwitchAudioOutput(prefs, xposedService, it)
                    broadcastConfigChanged(context, "com.android.bluetooth")
                },
                autoGameMode = autoGameMode,
                onAutoGameModeChange = {
                    autoGameMode.value = it
                    ConfigManager.updateAutoGameMode(prefs, xposedService, it)
                    Intent(OppoPodsAction.ACTION_AUTO_GAME_MODE_CHANGED).apply {
                        setPackage("com.android.bluetooth")
                        putExtra("enabled", it)
                        addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                        sendPodIntent(context, this)
                    }
                },
                forceHeadsetIcon = forceHeadsetIcon,
                onForceHeadsetIconChange = {
                    forceHeadsetIcon.value = it
                    ConfigManager.updateForceHeadsetIcon(prefs, xposedService, it)
                    // 两个进程里的守卫都要立刻跟随开关：关掉时放行系统隐藏，打开时补一次点亮。
                    broadcastConfigChanged(context, "com.android.bluetooth")
                    broadcastConfigChanged(context, "com.xiaomi.bluetooth")
                },
                onBack = { backStack.closeScreen(Screen.BehaviorSettings) },
            )
        }
        entry<Screen.MiscellaneousSettings> {
            MiscellaneousSettingsPage(
                desktopIconHidden = desktopIconHidden,
                onDesktopIconHiddenChange = {
                    desktopIconHidden.value = it
                    setLauncherIconHidden(context, it)
                },
                logLevel = logLevel,
                onLogLevelChange = {
                    logLevel.value = it
                    ConfigManager.updateLogLevel(prefs, xposedService, it)
                    broadcastConfigChanged(context, "com.android.bluetooth")
                    broadcastConfigChanged(context, "com.milink.service")
                    broadcastConfigChanged(context, "com.xiaomi.bluetooth")
                },
                onBack = { backStack.closeScreen(Screen.MiscellaneousSettings) },
            )
        }
        entry<Screen.PeqEditor> {
            PeqEditorPage(
                onBack = { backStack.removeLastOrNull() },
                communityModel = PeqCommunityCatalog.forDevice(displayTitle),
                deviceReport = peqReport.value,
                onRequestRead = {
                    // A fresh read must not show the previous answer while it is in flight.
                    peqReport.value = null
                    context.sendBroadcast(
                        Intent(OppoPodsAction.ACTION_PEQ_QUERY).apply {
                            setPackage("com.android.bluetooth")
                            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                        }
                    )
                },
                onWrite = { bands, preGainDb ->
                    context.sendBroadcast(
                        Intent(OppoPodsAction.ACTION_PEQ_WRITE).apply {
                            setPackage("com.android.bluetooth")
                            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                            putExtra("frequencies", bands.map { it.frequencyHz }.toIntArray())
                            // The session rebuilds each band from these floats with a
                            // truncating toInt(); the half-step bias keeps a band that was
                            // not edited byte-identical to what the firmware reported.
                            putExtra(
                                "qs",
                                bands.map { wireValueForRaw(it.qRaw, 4096f) }.toFloatArray(),
                            )
                            putExtra(
                                "gains",
                                bands.map { wireValueForRaw(it.gainRaw, 60f) }.toFloatArray(),
                            )
                            // Same truncation applies to the pre-gain: quantise it to the
                            // firmware's 1/60 dB grid first, then send the biased value.
                            putExtra(
                                "pre_gain_db",
                                wireValueForRaw((preGainDb * 60f).roundToInt(), 60f),
                            )
                        }
                    )
                },
                favoriteStore = peqFavoriteStore,
            )
        }

        entry<Screen.Theme> {
            ThemeSettingsPage(
                themeMode = themeMode.value,
                onThemeModeChange = onThemeModeChange,
                monetEnabled = accentMode.value == 1,
                onMonetChange = { onAccentModeChange(if (it) 1 else 0) },
                onBack = { backStack.closeScreen(Screen.Theme) },
                onOpenBlur = { backStack.openScreen(Screen.Theme, Screen.BlurEffects) },
                onOpenWallpaper = { backStack.openScreen(Screen.Theme, Screen.Wallpaper) },
            )
        }
        entry<Screen.BlurEffects> {
            BlurEffectSettingsPage(onBack = { backStack.closeScreen(Screen.BlurEffects) })
        }
        entry<Screen.Wallpaper> {
            WallpaperSettingsPage(onBack = { backStack.closeScreen(Screen.Wallpaper) })
        }
        entry<Screen.LeAudio> {
            AppearanceDetailScaffold(
                title = stringResource(R.string.le_audio_title),
                onBack = { backStack.closeScreen(Screen.LeAudio) },
                scrollBehavior = MiuixScrollBehavior(),
            ) { padding ->
                LeAudioSettingsPage(
                    modifier = Modifier
                        .overScrollVertical(),
                    contentPadding = PaddingValues(
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding() + pageBottomContentPadding,
                    ),
                    config = leAudioConfig.value,
                    onConfigChange = {
                        leAudioConfig.value = it.normalized()
                        ConfigManager.updateLeAudio(prefs, xposedService, leAudioConfig.value)
                        broadcastConfigChanged(context, "com.android.bluetooth")
                    },
                )
            }
        }
        entry<Screen.MoreEarphoneFeatures> { route ->
            EarphoneSubpageScaffold(R.string.earphone_more_features, onBack = { backStack.closeScreen(route) }) { padding ->
                val address = route.address.ifBlank { connectedDeviceAddress }
                if (!hookConnected.value || address.isBlank() || !connectedDeviceAddress.equals(address, ignoreCase = true)) {
                    CalibrationUnavailable(padding)
                } else {
                    MoreEarphoneFeaturesPage(
                        contentPadding = padding,
                        capability = displayCapabilities.calibration,
                        address = address,
                        name = displayTitle,
                        productId = remember(address, productId.value, displayTitle) {
                            PodArtworkDownload.identifyModel(context, productId.value, displayTitle)
                        },
                        color = artworkColor,
                        artworkPicker = artworkPicker,
                        earphone = earphonePrefs.value.firstOrNull { it.address.equals(address, ignoreCase = true) },
                        onOpenFitTest = { backStack.openScreen(route, Screen.FitTest(address)) },
                        onOpenHearing = { backStack.openScreen(route, Screen.Hearing(address)) },
                        onOpenAudio = A2dpPreferences.addressKey(address)?.let { key ->
                            { backStack.openScreen(route, Screen.A2dpParameters(key, displayTitle)) }
                        },
                    )
                }
            }
        }
        entry<Screen.A2dpParameters> { route ->
            EarphoneSubpageScaffold(R.string.earphone_audio_parameters, onBack = { backStack.closeScreen(route) }) { padding ->
                A2dpParametersPage(padding, route.address, route.name, xposedService)
            }
        }
        entry<Screen.FitTest> { route ->
            val state = calibrationSnapshot.second.takeIf {
                hookConnected.value && connectedDeviceAddress == route.address &&
                    calibrationSnapshot.first == route.address
            }
            DisposableEffect(route.address) {
                onDispose { sendCalibrationCommand(context, route.address, CalibrationCommand.CANCEL) }
            }
            EarphoneSubpageScaffold(R.string.fit_detection_title, onBack = { backStack.closeScreen(route) }) { padding ->
                if (state == null) {
                    CalibrationUnavailable(padding)
                } else {
                    FitTestPage(
                        contentPadding = padding,
                        state = state,
                        supported = displayCapabilities.calibration.fitDetection,
                        onStart = { sendCalibrationCommand(context, route.address, CalibrationCommand.START_FIT) },
                        onCancel = { sendCalibrationCommand(context, route.address, CalibrationCommand.CANCEL) },
                    )
                }
            }
        }
        entry<Screen.Hearing> { route ->
            val state = calibrationSnapshot.second.takeIf {
                hookConnected.value && connectedDeviceAddress == route.address &&
                    calibrationSnapshot.first == route.address
            }
            EarphoneSubpageScaffold(R.string.hearing_title, onBack = { backStack.closeScreen(route) }) { padding ->
                if (state == null) {
                    CalibrationUnavailable(padding)
                } else {
                    HearingDevicePage(
                        address = route.address,
                        state = state,
                        capability = displayCapabilities.calibration,
                        contentPadding = padding,
                    )
                }
            }
        }
        entry<Screen.Equalizer>(transition = NavTransitions.None) {
            AppearanceDetailScaffold(
                title = stringResource(R.string.eq_preset_title),
                onBack = { backStack.closeScreen(Screen.Equalizer) },
                scrollBehavior = MiuixScrollBehavior(),
            ) { padding ->
                if (!detailConnected) {
                    CalibrationUnavailable(padding)
                    return@AppearanceDetailScaffold
                }
                EqualizerPage(
                    modifier = Modifier
                        .fillMaxSize()
                        .overScrollVertical(),
                    contentPadding = PaddingValues(
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding() + pageBottomContentPadding,
                    ),
                    builtInPresets = displayCapabilities.eqPresets,
                    devicePresets = eqDevicePresets.value,
                    selectedId = eqPreset.value,
                    customEqSupported = displayCapabilities.customEqSupported,
                    customEqFrequencies = displayCapabilities.customEqFrequencies,
                    customEqMaxPresets = displayCapabilities.customEqMaxPresets,
                    onSelectPreset = ::setEqPreset,
                    onSavePreset = ::saveEqPreset,
                    onDeletePreset = ::deleteEqPreset,
                )
            }
        }
        entry<Screen.RfcommDebug> {
            var clearRfcommLogsRequest by remember { mutableIntStateOf(0) }

            AppearanceDetailScaffold(
                title = "RFCOMM 调试",
                onBack = { backStack.closeScreen(Screen.RfcommDebug) },
                scrollBehavior = MiuixScrollBehavior(),
                actions = {
                    GlassIconButton(onClick = { clearRfcommLogsRequest++ }) {
                        Icon(imageVector = MiuixIcons.Delete, contentDescription = "Clear logs")
                    }
                },
            ) { padding ->
                RfcommDebugPage(contentPadding = padding, clearRequest = clearRfcommLogsRequest)
            }
        }
    }

    val appearance = LocalAppearance.current
    val transition = remember(appearance) { appNavigationTransition { appearance.backDistance } }

    NavigationBackground {
        NavDisplay(
            backStack = backStack,
            modifier = Modifier.fillMaxSize(),
            transition = transition,
            effects = NavDisplayEffects(blockInputDuringTransition = true),
            onBack = {
                val current = backStack.lastOrNull() as? Screen
                if (current != null && current != Screen.Main) {
                    backStack.closeScreen(current)
                } else {
                    (context as? Activity)?.finish()
                }
            },
            content = navContent,
        )
    }
}

private data class BluetoothSummary(
    val enabled: Boolean,
    val bondedCount: Int,
    val hasPermission: Boolean,
)

@SuppressLint("MissingPermission")
private fun readBluetoothState(context: Context): BluetoothSummary {
    val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    val hasPermission = context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) ==
        PackageManager.PERMISSION_GRANTED
    return BluetoothSummary(
        enabled = runCatching { adapter?.isEnabled == true }.getOrDefault(false),
        bondedCount = if (hasPermission) runCatching { adapter?.bondedDevices?.size ?: 0 }.getOrDefault(0) else 0,
        hasPermission = hasPermission,
    )
}

private fun wearStateFromExtra(value: Int): WearState? {
    return WearState.fromValue(value)
}

private fun sendBluetoothModuleBroadcast(context: Context, action: String) {
    if (VirtualDeviceSession.isActive()) {
        VirtualDeviceSession.handle(context, Intent(action))
        return
    }
    listOf("com.android.bluetooth", "com.xiaomi.bluetooth").forEach { packageName ->
        Intent(action).apply {
            setPackage(packageName)
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            context.sendBroadcast(this)
        }
    }
}

private val SIMULATED_DEVICE_COMMANDS = setOf(
    OppoPodsAction.ACTION_ANC_SELECT,
    OppoPodsAction.ACTION_CYCLE_ANC,
    OppoPodsAction.ACTION_GAME_MODE_SET,
    OppoPodsAction.ACTION_HI_RES_SET,
    OppoPodsAction.ACTION_TRANSPARENCY_VOCAL_ENHANCEMENT_SET,
    OppoPodsAction.ACTION_SPATIAL_AUDIO_SET,
    OppoPodsAction.ACTION_EQ_PRESET_SET,
    OppoPodsAction.ACTION_EQ_PRESET_SAVE,
    OppoPodsAction.ACTION_EQ_PRESET_DELETE,
    OppoPodsAction.ACTION_PEQ_QUERY,
    OppoPodsAction.ACTION_PEQ_WRITE,
    OppoPodsAction.ACTION_DUAL_DEVICE_CONNECTION_SET,
    OppoPodsAction.ACTION_DUAL_CONNECTION_SET,
    OppoPodsAction.ACTION_GAIN_LEVEL_SET,
    OppoPodsAction.ACTION_LED_STATE_SET,
    OppoPodsAction.ACTION_PROMPT_TONE_SET,
    OppoPodsAction.ACTION_PROMPT_VOLUME_SET,
    OppoPodsAction.ACTION_HEAD_TRACKING_SET,
    OppoPodsAction.ACTION_LHDC_SET,
    OppoPodsAction.ACTION_LC3_SET,
    OppoPodsAction.ACTION_LDAC_SET,
    OppoPodsAction.ACTION_RFCOMM_LOG_CONNECT,
    OppoPodsAction.ACTION_RFCOMM_LOG_DISCONNECT,
    OppoPodsAction.ACTION_RFCOMM_LOG_CLEAR,
    OppoPodsAction.ACTION_RFCOMM_DEBUG_SEND,
    OppoPodsAction.ACTION_CONNECT_POD_REQUEST,
    OppoPodsAction.ACTION_DISCONNECT_POD_REQUEST,
)

private fun sendPodIntent(context: Context, intent: Intent) {
    if (VirtualDeviceSession.isActive() && intent.action in SIMULATED_DEVICE_COMMANDS) {
        VirtualDeviceSession.handle(context, intent)
        return
    }
    context.sendBroadcast(intent)
}

private fun isLauncherIconHidden(context: Context): Boolean {
    val component = ComponentName(context, "com.nanawwa.hybridpods.LauncherActivity")
    val state = context.packageManager.getComponentEnabledSetting(component)
    return state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
}

private fun setLauncherIconHidden(context: Context, hidden: Boolean) {
    val component = ComponentName(context, "com.nanawwa.hybridpods.LauncherActivity")
    val state = if (hidden) {
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    } else {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }
    context.packageManager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
}

private fun broadcastConfigChanged(context: Context, packageName: String) {
    Intent(OppoPodsAction.ACTION_CONFIG_CHANGED).apply {
        setPackage(packageName)
        addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        context.sendBroadcast(this)
    }
}
