package com.nanawwa.hybridpods.ui.pages

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.nanawwa.hybridpods.R
import com.nanawwa.hybridpods.artwork.ui.EarphoneHeroArtwork
import com.nanawwa.hybridpods.ui.components.EarphoneFeatureLink
import com.nanawwa.hybridpods.config.ConfigManager
import com.nanawwa.hybridpods.pods.NoiseControlMode
import com.nanawwa.hybridpods.pods.WearStatus
import com.nanawwa.hybridpods.ui.components.AncSwitch
import com.nanawwa.hybridpods.ui.components.PodStatus
import com.nanawwa.hybridpods.device.AncModeOption
import com.nanawwa.hybridpods.device.BatteryForm
import com.nanawwa.hybridpods.device.DeviceCapabilities
import com.nanawwa.hybridpods.ui.ControlPendingState
import com.nanawwa.hybridpods.ui.components.ExclusionStates
import com.nanawwa.hybridpods.ui.components.GainTabRow
import com.nanawwa.hybridpods.ui.components.MutualExclusionDialog
import com.nanawwa.hybridpods.ui.components.MutualExclusionTarget
import com.nanawwa.hybridpods.ui.components.rememberMutualExclusionState
import com.nanawwa.hybridpods.utils.miuiStrongToast.data.BatteryParams
import com.nanawwa.hybridpods.ui.components.AppearanceCard
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.SwitchDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import com.nanawwa.hybridpods.ui.components.AppearanceDropdown
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File

@Composable
fun PodDetailPage(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    bottomContentPadding: Dp = 16.dp,
    podName: String,
    connected: Boolean = true,
    batteryParams: BatteryParams,
    wearStatus: WearStatus = WearStatus(),
    ancMode: NoiseControlMode,
    onAncModeChange: (NoiseControlMode) -> Unit,
    smartAncLevel: NoiseControlMode? = null,
    /**
     * The noise-cancellation strengths this earbud declares, shown as a tier row under the
     * three mode buttons. MOONDROP profiles list their real tiers here (EDGE 2: basic,
     * transparency, wind reduction, adaptive); an OPPO earbud uses its own button row and
     * leaves this empty.
     */
    ancModes: List<AncModeOption> = emptyList(),
    transparencyVocalEnhancement: Boolean = false,
    onTransparencyVocalEnhancementChange: (Boolean) -> Unit = {},
    gameMode: Boolean = false,
    gameModeSupported: Boolean = false,
    onGameModeChange: (Boolean) -> Unit = {},
    spatialAudioMode: Int = ConfigManager.SPATIAL_AUDIO_OFF,
    onSpatialAudioModeChange: (Int) -> Unit = {},
    dualDeviceConnection: Boolean = false,
    onDualDeviceConnectionChange: (Boolean) -> Unit = {},
    hiResAudio: Boolean = false,
    hiResSupported: Boolean = false,
    hiResMutexWithSpatialAudio: Boolean = false,
    onHiResChange: (Boolean) -> Unit = {},
    spatialAudioSupported: Boolean = false,
    spatialSoundSupported: Boolean = false,
    adaptiveModeEnabled: Boolean = true,
    equalizerVisible: Boolean = false,
    dualDeviceSupported: Boolean = false,
    onOpenEqualizer: () -> Unit = {},
    onOpenMoreFeatures: () -> Unit,
    boxImagePath: String? = null,
    modelFile: File? = null,
    artworkActive: Boolean = true,
    // MOONDROP-only controls; an OPPO earbud leaves these at their defaults and none render.
    capabilities: DeviceCapabilities = DeviceCapabilities.NONE,
    gainLevel: Int = 1,
    onGainLevelChange: (Int) -> Unit = {},
    ledEnabled: Boolean = false,
    onLedEnabledChange: (Boolean) -> Unit = {},
    promptToneEnabled: Boolean = false,
    onPromptToneChange: (Boolean) -> Unit = {},
    promptVolume: Int = 50,
    onPromptVolumeChange: (Int) -> Unit = {},
    headTrackingEnabled: Boolean = false,
    onHeadTrackingChange: (Boolean) -> Unit = {},
    lhdcEnabled: Boolean = false,
    onLhdcChange: (Boolean) -> Unit = {},
    lc3Enabled: Boolean = false,
    onLc3Change: (Boolean) -> Unit = {},
    ldacEnabled: Boolean = false,
    onLdacChange: (Boolean) -> Unit = {},
    eqPreset: Int = -1,
    onEqPresetChange: (Int) -> Unit = {},
    pending: ControlPendingState? = null,
    showAppSettingsEntry: Boolean = false,
    onOpenAppSettings: () -> Unit = {},
    showSystemSettingsEntry: Boolean = false,
    onOpenSystemSettings: () -> Unit = {},
    controlsEnabled: Boolean = true,
    peqSupported: Boolean = false,
    onOpenPeq: () -> Unit = {},
    /** How many battery cells this earbud reports; a headband has one, not three. */
    batteryForm: BatteryForm = BatteryForm.TWS_THREE_WAY,
) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    // The bundled picture for this model. The hero falls back to a generic placeholder when
    // the user has not picked a picture and no 3D model is downloaded, which made every
    // MOONDROP earbud look like the same white charging case.
    val bundledBoxImage = remember(podName) {
        val profile = com.nanawwa.hybridpods.device.DeviceModels.match(podName)
        val resolved = com.nanawwa.hybridpods.config.DeviceImageCatalog.resolve(profile?.imageKey).box
        android.util.Log.i(
            "HybridPods-Img",
            "bundled image: podName='$podName' profile=${profile?.id} imageKey=${profile?.imageKey} res=0x${resolved.toString(16)}",
        )
        resolved
    }

    // Codecs (LC3 / LDAC / LHDC) are mutually exclusive in firmware. Route their switches
    // through a guard that asks before switching a conflicting codec off.
    val exclusion = rememberMutualExclusionState()
    val exclusionScope = rememberCoroutineScope()
    val exclusionStates: ExclusionStates = mapOf(
        MutualExclusionTarget.LHDC to (capabilities.lhdcSupported to lhdcEnabled),
        MutualExclusionTarget.LC3 to (capabilities.lc3Supported to lc3Enabled),
        MutualExclusionTarget.LDAC to (capabilities.ldacSupported to ldacEnabled),
    )
    val handleLhdcChange: (Boolean) -> Unit = { wanted ->
        if (exclusion.request(exclusionStates, MutualExclusionTarget.LHDC, wanted)) {
            onLhdcChange(wanted)
        }
    }
    val handleLc3Change: (Boolean) -> Unit = { wanted ->
        if (exclusion.request(exclusionStates, MutualExclusionTarget.LC3, wanted)) {
            onLc3Change(wanted)
        }
    }
    val handleLdacChange: (Boolean) -> Unit = { wanted ->
        if (exclusion.request(exclusionStates, MutualExclusionTarget.LDAC, wanted)) {
            onLdacChange(wanted)
        }
    }
    val applyExclusion: (MutualExclusionTarget) -> Unit = { target ->
        exclusionScope.launch {
            // Turn off every conflicting codec that is currently on, then enable target.
            val onCodecs = listOf(
                MutualExclusionTarget.LHDC, MutualExclusionTarget.LC3, MutualExclusionTarget.LDAC,
            ).filter { exclusionStates[it]?.second == true }
            when (target) {
                MutualExclusionTarget.LHDC, MutualExclusionTarget.LC3, MutualExclusionTarget.LDAC -> {
                    onCodecs.filter { it != target }.forEach { other ->
                        when (other) {
                            MutualExclusionTarget.LHDC -> onLhdcChange(false)
                            MutualExclusionTarget.LC3 -> onLc3Change(false)
                            MutualExclusionTarget.LDAC -> onLdacChange(false)
                            else -> Unit
                        }
                    }
                    delay(300)
                    when (target) {
                        MutualExclusionTarget.LHDC -> onLhdcChange(true)
                        MutualExclusionTarget.LC3 -> onLc3Change(true)
                        MutualExclusionTarget.LDAC -> onLdacChange(true)
                        MutualExclusionTarget.DUAL_CONNECTION -> Unit
                    }
                }
                MutualExclusionTarget.DUAL_CONNECTION -> Unit
            }
        }
    }
    MutualExclusionDialog(state = exclusion, onApply = applyExclusion)

    if (isLandscape) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .padding(contentPadding)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                EarphoneHeroArtwork(
                    boxImagePath = boxImagePath,
                    modelFile = modelFile,
                    fallbackResId = bundledBoxImage,
                    description = podName,
                    isActive = artworkActive,
                    showStaticWhileLoading = false,
                    modifier = Modifier
                        .fillMaxWidth(0.82f)
                        .widthIn(max = 360.dp),
                )
                Text(
                    text = podName,
                    modifier = Modifier.padding(top = 12.dp),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize(),
                contentPadding = PaddingValues(top = 12.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                podControlItems(
                    connected = connected,
                    batteryParams = batteryParams,
                    wearStatus = wearStatus,
                    ancMode = ancMode,
                    onAncModeChange = onAncModeChange,
                    smartAncLevel = smartAncLevel,
                    ancModes = ancModes,
                    transparencyVocalEnhancement = transparencyVocalEnhancement,
                    onTransparencyVocalEnhancementChange = onTransparencyVocalEnhancementChange,
                    gameMode = gameMode,
                    gameModeSupported = gameModeSupported,
                    onGameModeChange = onGameModeChange,
                    spatialAudioMode = spatialAudioMode,
                    onSpatialAudioModeChange = onSpatialAudioModeChange,
                    dualDeviceConnection = dualDeviceConnection,
                    onDualDeviceConnectionChange = onDualDeviceConnectionChange,
                    hiResAudio = hiResAudio,
                    hiResSupported = hiResSupported,
                    hiResMutexWithSpatialAudio = hiResMutexWithSpatialAudio,
                    onHiResChange = onHiResChange,
                    spatialAudioSupported = spatialAudioSupported,
                    spatialSoundSupported = spatialSoundSupported,
                    adaptiveModeEnabled = adaptiveModeEnabled,
                    equalizerVisible = equalizerVisible,
                    dualDeviceSupported = dualDeviceSupported,
                    onOpenEqualizer = onOpenEqualizer,
                    onOpenMoreFeatures = onOpenMoreFeatures,
                    capabilities = capabilities,
batteryForm = batteryForm,
                )
                moondropControlItems(
                    gainLevel = gainLevel,
                    onGainLevelChange = onGainLevelChange,
                    ledEnabled = ledEnabled,
                    onLedEnabledChange = onLedEnabledChange,
                    promptToneEnabled = promptToneEnabled,
                    onPromptToneChange = onPromptToneChange,
                    promptVolume = promptVolume,
                    onPromptVolumeChange = onPromptVolumeChange,
                    headTrackingEnabled = headTrackingEnabled,
                    onHeadTrackingChange = onHeadTrackingChange,
                    lhdcEnabled = lhdcEnabled,
                    onLhdcChange = handleLhdcChange,
                    lc3Enabled = lc3Enabled,
                    onLc3Change = handleLc3Change,
                    ldacEnabled = ldacEnabled,
                    onLdacChange = handleLdacChange,
                    capabilities = capabilities,
                    peqSupported = peqSupported,
                    onOpenPeq = onOpenPeq,
                    batteryForm = batteryForm,
                    pending = pending,
                    showAppSettingsEntry = showAppSettingsEntry,
                    onOpenAppSettings = onOpenAppSettings,
                    showSystemSettingsEntry = showSystemSettingsEntry,
                    onOpenSystemSettings = onOpenSystemSettings,
                    controlsEnabled = controlsEnabled,
                    bottomContentPadding = bottomContentPadding
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            EarphoneHeroArtwork(
                boxImagePath = boxImagePath,
                modelFile = modelFile,
                fallbackResId = bundledBoxImage,
                description = podName,
                isActive = artworkActive,
                showStaticWhileLoading = false,
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .padding(vertical = 16.dp),
            )
        }

        podControlItems(
            connected = connected,
            batteryParams = batteryParams,
            wearStatus = wearStatus,
            ancMode = ancMode,
            onAncModeChange = onAncModeChange,
            smartAncLevel = smartAncLevel,
            ancModes = ancModes,
            transparencyVocalEnhancement = transparencyVocalEnhancement,
            onTransparencyVocalEnhancementChange = onTransparencyVocalEnhancementChange,
            gameMode = gameMode,
            gameModeSupported = gameModeSupported,
            onGameModeChange = onGameModeChange,
            spatialAudioMode = spatialAudioMode,
            onSpatialAudioModeChange = onSpatialAudioModeChange,
            dualDeviceConnection = dualDeviceConnection,
            onDualDeviceConnectionChange = onDualDeviceConnectionChange,
            hiResAudio = hiResAudio,
            hiResSupported = hiResSupported,
            hiResMutexWithSpatialAudio = hiResMutexWithSpatialAudio,
            onHiResChange = onHiResChange,
            spatialAudioSupported = spatialAudioSupported,
            spatialSoundSupported = spatialSoundSupported,
            adaptiveModeEnabled = adaptiveModeEnabled,
            equalizerVisible = equalizerVisible,
            dualDeviceSupported = dualDeviceSupported,
            onOpenEqualizer = onOpenEqualizer,
            onOpenMoreFeatures = onOpenMoreFeatures,
            capabilities = capabilities,
batteryForm = batteryForm,
        )
        moondropControlItems(
            gainLevel = gainLevel,
            onGainLevelChange = onGainLevelChange,
            ledEnabled = ledEnabled,
            onLedEnabledChange = onLedEnabledChange,
            promptToneEnabled = promptToneEnabled,
            onPromptToneChange = onPromptToneChange,
            promptVolume = promptVolume,
            onPromptVolumeChange = onPromptVolumeChange,
            headTrackingEnabled = headTrackingEnabled,
            onHeadTrackingChange = onHeadTrackingChange,
            lhdcEnabled = lhdcEnabled,
            onLhdcChange = handleLhdcChange,
            lc3Enabled = lc3Enabled,
            onLc3Change = handleLc3Change,
            ldacEnabled = ldacEnabled,
            onLdacChange = handleLdacChange,
            capabilities = capabilities,
            peqSupported = peqSupported,
            onOpenPeq = onOpenPeq,
            batteryForm = batteryForm,
            pending = pending,
            showAppSettingsEntry = showAppSettingsEntry,
            onOpenAppSettings = onOpenAppSettings,
            showSystemSettingsEntry = showSystemSettingsEntry,
            onOpenSystemSettings = onOpenSystemSettings,
            controlsEnabled = controlsEnabled,
            bottomContentPadding = bottomContentPadding
        )
    }
}

private fun LazyListScope.podControlItems(
    connected: Boolean,
    batteryParams: BatteryParams,
    wearStatus: WearStatus,
    ancMode: NoiseControlMode,
    onAncModeChange: (NoiseControlMode) -> Unit,
    smartAncLevel: NoiseControlMode?,
    ancModes: List<AncModeOption>,
    transparencyVocalEnhancement: Boolean,
    onTransparencyVocalEnhancementChange: (Boolean) -> Unit,
    gameMode: Boolean,
    gameModeSupported: Boolean,
    onGameModeChange: (Boolean) -> Unit,
    spatialAudioMode: Int,
    onSpatialAudioModeChange: (Int) -> Unit,
    dualDeviceConnection: Boolean,
    onDualDeviceConnectionChange: (Boolean) -> Unit,
    hiResAudio: Boolean,
    hiResSupported: Boolean,
    hiResMutexWithSpatialAudio: Boolean,
    onHiResChange: (Boolean) -> Unit,
    spatialAudioSupported: Boolean,
    spatialSoundSupported: Boolean,
    adaptiveModeEnabled: Boolean,
    equalizerVisible: Boolean,
    dualDeviceSupported: Boolean,
    onOpenEqualizer: () -> Unit,
    onOpenMoreFeatures: () -> Unit,
    capabilities: DeviceCapabilities = DeviceCapabilities.NONE,
    peqSupported: Boolean = false,
    onOpenPeq: () -> Unit = {},
    batteryForm: BatteryForm = BatteryForm.TWS_THREE_WAY,
) {
    val spatialAudioValues = listOf(
        ConfigManager.SPATIAL_AUDIO_OFF,
        ConfigManager.SPATIAL_AUDIO_FIXED,
        ConfigManager.SPATIAL_AUDIO_HEAD_TRACKING,
    )

    item {
        AppearanceCard(
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            if (connected) {
                PodStatus(
                    batteryParams = batteryParams,
                    wearStatus = wearStatus,
                    batteryForm = batteryForm,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 16.dp),
                )
            } else {
                Text(
                    text = stringResource(R.string.earphone_disconnected),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
            }
        }
    }

    item {
        AppearanceCard(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp).alpha(if (connected) 1f else 0.55f)
        ) {
            AncSwitch(
                enabled = connected,
                ancStatus = ancMode,
                onAncModeChange = onAncModeChange,
                smartAncLevel = smartAncLevel,
                ancModes = ancModes,
                adaptiveModeEnabled = adaptiveModeEnabled,
                transparencyVocalEnhancement = transparencyVocalEnhancement,
                onTransparencyVocalEnhancementChange = onTransparencyVocalEnhancementChange
            )
        }
    }

    item {
        AppearanceCard(
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            if (gameModeSupported) {
                SwitchPreference(
                    title = stringResource(R.string.game_mode),
                    summary = stringResource(R.string.game_mode_summary),
                    enabled = connected,
                    checked = gameMode,
                    onCheckedChange = onGameModeChange
                )
            }
            if (hiResSupported) {
                val spatialOn = spatialAudioMode != ConfigManager.SPATIAL_AUDIO_OFF
                val blockedBySpatial = hiResMutexWithSpatialAudio && spatialOn && !hiResAudio
                HiResSwitchPreference(
                    title = stringResource(R.string.hi_res_audio),
                    summary = stringResource(
                        if (blockedBySpatial) R.string.hi_res_audio_mutex_summary else R.string.hi_res_audio_summary
                    ),
                    checked = hiResAudio,
                    enabled = connected && !blockedBySpatial,
                    onCheckedChange = onHiResChange
                )
            }
            if (spatialAudioSupported) {
                val spatialAudioOptions = listOf(
                    stringResource(R.string.off),
                    stringResource(R.string.spatial_audio_fixed),
                    stringResource(R.string.spatial_audio_head_tracking),
                )
                AppearanceDropdown(
                    title = stringResource(R.string.spatial_audio),
                    summary = stringResource(R.string.spatial_audio_summary),
                    enabled = connected,
                    items = spatialAudioOptions,
                    selectedIndex = spatialAudioValues.indexOf(spatialAudioMode).coerceAtLeast(0),
                    onSelectedIndexChange = { onSpatialAudioModeChange(spatialAudioValues[it]) }
                )
            }
            if (spatialSoundSupported) {
                SwitchPreference(
                    enabled = connected,
                    title = stringResource(R.string.spatial_sound),
                    summary = stringResource(if (spatialAudioMode != ConfigManager.SPATIAL_AUDIO_OFF) R.string.enabled else R.string.off),
                    checked = spatialAudioMode != ConfigManager.SPATIAL_AUDIO_OFF,
                    onCheckedChange = {
                        onSpatialAudioModeChange(if (it) ConfigManager.SPATIAL_AUDIO_FIXED else ConfigManager.SPATIAL_AUDIO_OFF)
                    }
                )
            }
            if (equalizerVisible) {
                BasicComponent(
                    enabled = connected,
                    title = stringResource(R.string.eq_preset_title),
                    summary = stringResource(R.string.eq_preset_summary),
                    onClick = onOpenEqualizer,
                    endActions = {
                        Icon(
                            imageVector = MiuixIcons.Basic.ArrowRight,
                            contentDescription = null,
                        )
                    },
                )
            }
            if (dualDeviceSupported || capabilities.dualConnectionSupported) {
                SwitchPreference(
                    enabled = connected,
                    title = stringResource(R.string.dual_device_connection),
                    summary = stringResource(if (dualDeviceConnection) R.string.enabled else R.string.off),
                    checked = dualDeviceConnection,
                    onCheckedChange = onDualDeviceConnectionChange
                )
            }
        }
    }
    item {
        AppearanceCard(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            EarphoneFeatureLink(R.string.earphone_more_features, enabled = connected, onOpen = onOpenMoreFeatures)
        }
    }
}

/**
 * MOONDROP-only controls, appended after the OPPO ones. Every block is gated on a
 * [DeviceCapabilities] flag, so an OPPO earbud (which leaves `capabilities` at its
 * default) renders nothing from here except the bottom spacer.
 */
private fun LazyListScope.moondropControlItems(
    gainLevel: Int,
    onGainLevelChange: (Int) -> Unit,
    ledEnabled: Boolean,
    onLedEnabledChange: (Boolean) -> Unit,
    promptToneEnabled: Boolean,
    onPromptToneChange: (Boolean) -> Unit,
    promptVolume: Int,
    onPromptVolumeChange: (Int) -> Unit,
    headTrackingEnabled: Boolean,
    onHeadTrackingChange: (Boolean) -> Unit,
    lhdcEnabled: Boolean,
    onLhdcChange: (Boolean) -> Unit,
    lc3Enabled: Boolean,
    onLc3Change: (Boolean) -> Unit,
    ldacEnabled: Boolean,
    onLdacChange: (Boolean) -> Unit,
    capabilities: DeviceCapabilities,
    pending: ControlPendingState?,
    showAppSettingsEntry: Boolean,
    onOpenAppSettings: () -> Unit,
    showSystemSettingsEntry: Boolean,
    onOpenSystemSettings: () -> Unit,
    controlsEnabled: Boolean,
    peqSupported: Boolean = false,
    onOpenPeq: () -> Unit = {},
    batteryForm: BatteryForm = BatteryForm.TWS_THREE_WAY,
    bottomContentPadding: Dp
) {
    // A control is enabled when the session allows control AND it is not mid-operation.
    fun controlEnabled(flag: androidx.compose.runtime.MutableState<Boolean>?): Boolean =
        controlsEnabled && (flag?.value != true)

    // 1. Gain — shown only when the device profile declares gain control.
    //    Rendered as a horizontal contour tab row (same style as the ANC strength
    //    picker) with localised 高/中/低 labels instead of a dropdown.
    if (capabilities.gainSupported) {
        item {
            val gainOptions = capabilities.gainLabels.ifEmpty {
                listOf(
                    stringResource(R.string.pudding_gain_low),
                    stringResource(R.string.pudding_gain_medium),
                    stringResource(R.string.pudding_gain_high),
                )
            }
            Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.padding(vertical = 12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.pudding_gain_title),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                    Text(
                        text = stringResource(R.string.pudding_gain_summary),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                    )
                    GainTabRow(
                        labels = gainOptions,
                        selectedIndex = gainLevel.coerceIn(0, gainOptions.size - 1),
                        onSelected = { onGainLevelChange(it.coerceIn(0, gainOptions.size - 1)) },
                        enabled = controlEnabled(pending?.gain),
                    )
                }
            }
        }
    }

    // 2. LED indicator.
    if (capabilities.ledSupported) {
        item {
            Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                SwitchPreference(
                    title = stringResource(R.string.pudding_led_title),
                    summary = stringResource(R.string.pudding_led_summary),
                    checked = ledEnabled,
                    onCheckedChange = onLedEnabledChange,
                    enabled = controlEnabled(pending?.led)
                )
            }
        }
    }

    // 3. Prompt tone on/off, with volume slider embedded in the same row (miuix style).
    //    The slider keeps a local value while dragging and only reports on release,
    //    so the control never greys out mid-drag.
    if (capabilities.promptToneSupported || capabilities.promptVolumeSupported) {
        item {
            Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                SwitchPreference(
                    title = stringResource(R.string.control_prompt_tone_title),
                    summary = stringResource(R.string.control_prompt_tone_summary),
                    checked = promptToneEnabled,
                    onCheckedChange = onPromptToneChange,
                    enabled = controlEnabled(pending?.promptTone),
                    bottomAction = if (capabilities.promptVolumeSupported) {
                        @Composable {
                            var localVolume by remember {
                                mutableIntStateOf(promptVolume.coerceIn(0, 100))
                            }
                            LaunchedEffect(promptVolume) {
                                localVolume = promptVolume.coerceIn(0, 100)
                            }
                            SliderPreference(
                                value = localVolume.toFloat(),
                                onValueChange = { localVolume = it.toInt().coerceIn(0, 100) },
                                onValueChangeFinished = { onPromptVolumeChange(localVolume) },
                                title = stringResource(R.string.control_prompt_volume_title),
                                valueText = "$localVolume%",
                                valueRange = 0f..100f,
                                enabled = controlEnabled(pending?.promptTone),
                                insideMargin = PaddingValues(horizontal = 0.dp),
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        }
    }

    // 4b. Parametric EQ — only the models that report PEQ (EDGE 2 so far) get an entry.
    //     The editor reads and writes the whole band set, so this is a page, not a switch.
    if (peqSupported) {
        item {
            Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                BasicComponent(
                    title = stringResource(R.string.peq_title),
                    summary = stringResource(R.string.peq_summary),
                    onClick = onOpenPeq,
                    endActions = {
                        Icon(
                            imageVector = MiuixIcons.Basic.ArrowRight,
                            contentDescription = null,
                        )
                    },
                )
            }
        }
    }

    // 5. Head tracking.
    if (capabilities.headTrackingSupported) {
        item {
            Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                SwitchPreference(
                    title = stringResource(R.string.control_head_tracking_title),
                    summary = stringResource(R.string.control_head_tracking_summary),
                    checked = headTrackingEnabled,
                    onCheckedChange = onHeadTrackingChange,
                    enabled = controlEnabled(pending?.headTracking)
                )
            }
        }
    }

    // 6. Codec controls — LC3 / LDAC / LHDC share GAIA feature 0x10 and are
    //    mutually exclusive. Switching codec briefly disconnects the headset;
    //    the per-switch note keeps the user from being surprised. No group title.
    if (capabilities.lc3Supported) {
        item {
            Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                SwitchPreference(
                    title = stringResource(R.string.control_lc3_title),
                    summary = stringResource(R.string.control_lc3_reconnect_note),
                    checked = lc3Enabled,
                    onCheckedChange = onLc3Change,
                    enabled = controlEnabled(pending?.lc3)
                )
            }
        }
    }
    if (capabilities.ldacSupported) {
        item {
            Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                SwitchPreference(
                    title = stringResource(R.string.control_ldac_title),
                    summary = stringResource(R.string.control_ldac_reconnect_note),
                    checked = ldacEnabled,
                    onCheckedChange = onLdacChange,
                    enabled = controlEnabled(pending?.ldac)
                )
            }
        }
    }
    if (capabilities.lhdcSupported) {
        item {
            Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                SwitchPreference(
                    title = stringResource(R.string.control_lhdc_title),
                    summary = stringResource(R.string.control_lhdc_reconnect_note),
                    checked = lhdcEnabled,
                    onCheckedChange = onLhdcChange,
                    enabled = controlEnabled(pending?.lhdc)
                )
            }
        }
    }

    if (showAppSettingsEntry) {
        item {
            Card(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                BasicComponent(
                    title = stringResource(R.string.app_settings_entry),
                    summary = stringResource(R.string.app_settings_entry_summary),
                    onClick = onOpenAppSettings
                )
            }
        }
    }

    if (showSystemSettingsEntry) {
        item {
            Card(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 0.dp)
            ) {
                BasicComponent(
                    title = stringResource(R.string.system_headset_settings_entry),
                    summary = stringResource(R.string.system_headset_settings_entry_summary),
                    onClick = onOpenSystemSettings
                )
            }
        }
    }

    item {
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(bottomContentPadding))
    }
}

/**
 * Hi-Res switch with the official HI-RES WIRELESS badge right next to the title.
 * [SwitchPreference] only takes a plain-string title (a badge could only go to the far left
 * or beside the switch), so this mirrors it on top of the content-slot [BasicComponent].
 */
@Composable
private fun HiResSwitchPreference(
    title: String,
    summary: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val currentOnCheckedChange by rememberUpdatedState(onCheckedChange)
    // BasicComponentColors.color(enabled) is internal to miuix; pick the field directly.
    val titleColors = BasicComponentDefaults.titleColor()
    val summaryColors = BasicComponentDefaults.summaryColor()
    val titleColor = if (enabled) titleColors.color else titleColors.disabledColor
    val summaryColor = if (enabled) summaryColors.color else summaryColors.disabledColor
    BasicComponent(
        endActions = {
            Switch(
                checked = checked,
                onCheckedChange = currentOnCheckedChange,
                enabled = enabled,
                colors = SwitchDefaults.switchColors(),
            )
        },
        onClick = { if (enabled) onCheckedChange(!checked) },
        role = Role.Switch,
        enabled = enabled,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                fontSize = MiuixTheme.textStyles.headline1.fontSize,
                fontWeight = FontWeight.Medium,
                color = titleColor,
            )
            Image(
                painter = painterResource(R.drawable.ic_hires_badge),
                contentDescription = null,
                modifier = Modifier.padding(start = 6.dp).height(18.dp),
            )
        }
        Text(
            text = summary,
            fontSize = MiuixTheme.textStyles.body2.fontSize,
            color = summaryColor,
        )
    }
}
