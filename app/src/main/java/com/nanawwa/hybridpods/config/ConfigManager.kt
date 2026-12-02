package com.nanawwa.hybridpods.config

import android.content.SharedPreferences
import com.nanawwa.hybridpods.device.SimulatedDevice
import com.nanawwa.hybridpods.hook.Log
import io.github.libxposed.service.XposedService
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Everything the app writes and the hooked processes read, in one serialisable object.
 *
 * Each predecessor grew its own settings: HyperDrop the MOONDROP capability overrides, the
 * official-app yield and debug-only simulated devices; OppoPods the LE Audio link, automatic
 * game mode, focus-notification behaviour and the Milink card features. Both sets are kept
 * because each is only meaningful for its own vendor, and a session reads the ones it needs.
 */
@Serializable
data class AppConfig(
    val fakeDeviceId: String = ConfigManager.DEFAULT_FAKE_DEVICE_ID,
    val logLevel: Int = ConfigManager.LOG_LEVEL_BASIC,
    val islandMode: Int = ConfigManager.ISLAND_MODE_OFFICIAL,
    val islandShowTimings: Set<Int> = emptySet(),
    val notificationClickAction: Int = ConfigManager.NOTIFICATION_CLICK_MODULE_POPUP,
    val moreClickAction: Int = ConfigManager.MORE_CLICK_MODULE,
    // MOONDROP: capability overrides (auto / force on / force off).
    val adaptiveCapabilityOverride: Int = ConfigManager.CAPABILITY_OVERRIDE_AUTO,
    val spatialAudioCapabilityOverride: Int = ConfigManager.CAPABILITY_OVERRIDE_AUTO,
    val spatialSoundSwitchCapabilityOverride: Int = ConfigManager.CAPABILITY_OVERRIDE_AUTO,
    val ancImplementationCapabilityOverride: Int = ConfigManager.CAPABILITY_OVERRIDE_AUTO,
    // MOONDROP: yield the control channel to the official app while it is running.
    val yieldToOfficialApp: Boolean = false,
    val officialAppPackages: List<String> = listOf(ConfigManager.DEFAULT_OFFICIAL_APP_PACKAGE),
    /** Debug-only virtual devices created from existing profiles (see SimulatedDevice). */
    val simulatedDevices: List<SimulatedDevice> = emptyList(),
    // OPPO: switch features and link behaviour.
    val milinkCardFeatures: Set<Int> = ConfigManager.DEFAULT_MILINK_CARD_FEATURES,
    val autoGameMode: Boolean = false,
    val focusNotification: Boolean = true,
    val forceHeadsetIcon: Boolean = true,
    val leAudio: LeAudioConfig = LeAudioConfig(),
    val focusNotificationQuickActions: Boolean = true,
    val autoSwitchAudioOutput: Boolean = false,
)

object ConfigManager {
    private const val TAG = "HybridPods-Config"
    const val PREFS_NAME = "hybridpods_settings"
    const val PREF_KEY_CONFIG_JSON = "config_json"
    const val PREF_KEY_FAKE_DEVICE_ID = "fake_device_id"
    const val PREF_KEY_LOG_LEVEL = "log_level"
    const val PREF_KEY_ISLAND_MODE = "island_mode"
    const val PREF_KEY_ISLAND_SHOW_TIMINGS = "island_show_timings"
    const val PREF_KEY_NOTIFICATION_CLICK_ACTION = "notification_click_action"
    const val PREF_KEY_MORE_CLICK_ACTION = "more_click_action"
    const val PREF_KEY_ADAPTIVE_CAPABILITY_OVERRIDE = "adaptive_capability_override"
    const val PREF_KEY_SPATIAL_AUDIO_CAPABILITY_OVERRIDE = "spatial_audio_capability_override"
    const val PREF_KEY_SPATIAL_SOUND_SWITCH_CAPABILITY_OVERRIDE = "spatial_sound_switch_capability_override"
    const val PREF_KEY_ANC_IMPLEMENTATION_CAPABILITY_OVERRIDE = "anc_implementation_capability_override"
    const val PREF_KEY_MILINK_CARD_FEATURES = "milink_card_features"
    const val PREF_KEY_AUTO_GAME_MODE = "auto_game_mode"
    const val PREF_KEY_FOCUS_NOTIFICATION = "focus_notification"
    const val PREF_KEY_FORCE_HEADSET_ICON = "force_headset_icon"
    const val PREF_KEY_FOCUS_NOTIFICATION_QUICK_ACTIONS = "focus_notification_quick_actions"
    const val PREF_KEY_AUTO_SWITCH_AUDIO_OUTPUT = "auto_switch_audio_output"
    const val DEFAULT_FAKE_DEVICE_ID = "01010607"
    const val LOG_LEVEL_OFF = 0
    const val LOG_LEVEL_BASIC = 1
    const val LOG_LEVEL_DEBUG = 2
    const val ISLAND_MODE_NONE = 0
    const val ISLAND_MODE_OFFICIAL = 1
    const val ISLAND_MODE_MODULE = 2
    const val ISLAND_SHOW_TIMING_CONNECTED = 0
    const val ISLAND_SHOW_TIMING_WEARING = 1
    const val ISLAND_SHOW_TIMING_REMOVED = 2
    const val ISLAND_SHOW_TIMING_IN_CASE = 3
    const val NOTIFICATION_CLICK_MODULE_POPUP = 0
    const val NOTIFICATION_CLICK_SYSTEM_SETTINGS = 1
    const val NOTIFICATION_CLICK_HEYTAP = 2
    const val MORE_CLICK_HEYTAP = 0
    const val MORE_CLICK_SYSTEM_SETTINGS = 1
    const val MORE_CLICK_MODULE = 2
    const val SPATIAL_AUDIO_OFF = 0
    const val SPATIAL_AUDIO_FIXED = 1
    const val SPATIAL_AUDIO_HEAD_TRACKING = 2
    const val CAPABILITY_OVERRIDE_AUTO = 0
    const val CAPABILITY_OVERRIDE_FORCE_ENABLED = 1
    const val CAPABILITY_OVERRIDE_FORCE_DISABLED = 2
    const val MILINK_CARD_GAME_MODE = 0
    const val MILINK_CARD_SPATIAL_AUDIO = 1
    val DEFAULT_MILINK_CARD_FEATURES = setOf(MILINK_CARD_GAME_MODE, MILINK_CARD_SPATIAL_AUDIO)
    const val DEFAULT_OFFICIAL_APP_PACKAGE = "com.moondroplab.moondrop.moondrop_app"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    private var cachedConfig: AppConfig = AppConfig()

    fun init(prefs: SharedPreferences) {
        val oldConfig = cachedConfig
        cachedConfig = readConfig(prefs, "init")
        logConfigChange("init", oldConfig, cachedConfig)
    }

    fun refreshFromPrefs(prefs: SharedPreferences): AppConfig {
        val oldConfig = cachedConfig
        return readConfig(prefs, "refreshFromPrefs").also {
            cachedConfig = it
            logConfigChange("refreshFromPrefs", oldConfig, it)
        }
    }

    fun current(): AppConfig = cachedConfig

    // HyperDrop pinned this to one HyperOS compatibility ID for PUDDING; OppoPods let the
    // user pick it, because an OPPO bud has to pose as a specific Xiaomi model before the
    // popup and the device card accept it. The setting is kept and defaults to that same ID.
    fun fakeDeviceId(): String = current().fakeDeviceId.normalizedFakeDeviceId()

    fun logLevel(): Int = current().logLevel.coerceIn(LOG_LEVEL_OFF, LOG_LEVEL_DEBUG)

    fun islandMode(): Int = current().islandMode.coerceIn(ISLAND_MODE_NONE, ISLAND_MODE_MODULE)

    fun islandShowTimings(): Set<Int> = current().islandShowTimings.normalizedIslandShowTimings()

    fun notificationClickAction(): Int = current().notificationClickAction.coerceIn(NOTIFICATION_CLICK_MODULE_POPUP, NOTIFICATION_CLICK_HEYTAP)

    fun moreClickAction(): Int = current().moreClickAction.coerceIn(MORE_CLICK_HEYTAP, MORE_CLICK_MODULE)

    fun milinkCardFeatures(): Set<Int> = current().milinkCardFeatures.normalizedMilinkCardFeatures()

    fun autoGameMode(): Boolean = current().autoGameMode

    fun focusNotification(): Boolean = current().focusNotification

    fun forceHeadsetIcon(): Boolean = current().forceHeadsetIcon

    fun adaptiveCapabilityOverride(): Int = current().adaptiveCapabilityOverride.normalizedCapabilityOverride()

    fun spatialAudioCapabilityOverride(): Int = current().spatialAudioCapabilityOverride.normalizedCapabilityOverride()

    fun spatialSoundSwitchCapabilityOverride(): Int = current().spatialSoundSwitchCapabilityOverride.normalizedCapabilityOverride()

    fun ancImplementationCapabilityOverride(): Int = current().ancImplementationCapabilityOverride.normalizedCapabilityOverride()

    fun yieldToOfficialApp(): Boolean = current().yieldToOfficialApp

    fun officialAppPackages(): List<String> = current().officialAppPackages.normalizedOfficialAppPackages()

    fun fakeSupport(): String = "${fakeDeviceId()},000000000000000010000000"

    fun updateFakeDeviceId(prefs: SharedPreferences, fakeDeviceId: String) {
        val config = current().copy(fakeDeviceId = fakeDeviceId.normalizedFakeDeviceId())
        save(prefs, config)
    }

    fun updateFakeDeviceId(prefs: SharedPreferences, service: XposedService?, fakeDeviceId: String) {
        val config = current().copy(fakeDeviceId = fakeDeviceId.normalizedFakeDeviceId())
        save(prefs, service, config)
    }

    fun updateLogLevel(prefs: SharedPreferences, service: XposedService?, logLevel: Int) {
        val config = current().copy(logLevel = logLevel.coerceIn(LOG_LEVEL_OFF, LOG_LEVEL_DEBUG))
        save(prefs, service, config)
    }

    fun updateIslandMode(prefs: SharedPreferences, service: XposedService?, islandMode: Int) {
        val config = current().copy(islandMode = islandMode.coerceIn(ISLAND_MODE_NONE, ISLAND_MODE_MODULE))
        save(prefs, service, config)
    }

    fun updateIslandShowTimings(prefs: SharedPreferences, service: XposedService?, timings: Set<Int>) {
        val config = current().copy(islandShowTimings = timings.normalizedIslandShowTimings())
        save(prefs, service, config)
    }

    fun updateNotificationClickAction(prefs: SharedPreferences, service: XposedService?, action: Int) {
        val config = current().copy(notificationClickAction = action.coerceIn(NOTIFICATION_CLICK_MODULE_POPUP, NOTIFICATION_CLICK_HEYTAP))
        save(prefs, service, config)
    }

    fun updateMoreClickAction(prefs: SharedPreferences, service: XposedService?, action: Int) {
        val config = current().copy(moreClickAction = action.coerceIn(MORE_CLICK_HEYTAP, MORE_CLICK_MODULE))
        save(prefs, service, config)
    }

    fun updateMilinkCardFeatures(prefs: SharedPreferences, service: XposedService?, features: Set<Int>) {
        save(prefs, service, current().copy(milinkCardFeatures = features.normalizedMilinkCardFeatures()))
    }

    fun updateAutoGameMode(prefs: SharedPreferences, service: XposedService?, enabled: Boolean) {
        save(prefs, service, current().copy(autoGameMode = enabled))
    }

    fun updateAutoSwitchAudioOutput(prefs: SharedPreferences, service: XposedService?, enabled: Boolean) {
        save(prefs, service, current().copy(autoSwitchAudioOutput = enabled))
    }

    fun updateFocusNotification(prefs: SharedPreferences, service: XposedService?, enabled: Boolean) {
        save(prefs, service, current().copy(focusNotification = enabled))
    }

    fun updateFocusNotificationQuickActions(prefs: SharedPreferences, service: XposedService?, enabled: Boolean) {
        save(prefs, service, current().copy(focusNotificationQuickActions = enabled))
    }

    fun updateForceHeadsetIcon(prefs: SharedPreferences, service: XposedService?, enabled: Boolean) {
        save(prefs, service, current().copy(forceHeadsetIcon = enabled))
    }

    fun updateLeAudio(prefs: SharedPreferences, service: XposedService?, config: LeAudioConfig) {
        save(prefs, service, current().copy(leAudio = config.normalized()))
    }

    fun updateAdaptiveCapabilityOverride(prefs: SharedPreferences, service: XposedService?, override: Int) {
        val config = current().copy(adaptiveCapabilityOverride = override.normalizedCapabilityOverride())
        save(prefs, service, config)
    }

    fun updateSpatialAudioCapabilityOverride(prefs: SharedPreferences, service: XposedService?, override: Int) {
        val config = current().copy(spatialAudioCapabilityOverride = override.normalizedCapabilityOverride())
        save(prefs, service, config)
    }

    fun updateSpatialSoundSwitchCapabilityOverride(prefs: SharedPreferences, service: XposedService?, override: Int) {
        val config = current().copy(spatialSoundSwitchCapabilityOverride = override.normalizedCapabilityOverride())
        save(prefs, service, config)
    }

    fun updateAncImplementationCapabilityOverride(prefs: SharedPreferences, service: XposedService?, override: Int) {
        val config = current().copy(ancImplementationCapabilityOverride = override.normalizedCapabilityOverride())
        save(prefs, service, config)
    }

    fun updateYieldToOfficialApp(prefs: SharedPreferences, service: XposedService?, enabled: Boolean) {
        val config = current().copy(yieldToOfficialApp = enabled)
        save(prefs, service, config)
    }

    fun simulatedDevices(): List<SimulatedDevice> = current().simulatedDevices.normalizedSimulatedDevices()

    fun updateSimulatedDevices(prefs: SharedPreferences, service: XposedService?, devices: List<SimulatedDevice>) {
        val config = current().copy(simulatedDevices = devices.normalizedSimulatedDevices())
        save(prefs, service, config)
    }

    fun save(prefs: SharedPreferences, config: AppConfig) {
        val oldConfig = cachedConfig
        val normalized = config.copy(
            fakeDeviceId = config.fakeDeviceId.normalizedFakeDeviceId(),
            leAudio = config.leAudio.normalized(),
        )
        cachedConfig = normalized
        writePrefs(prefs, normalized)
        logConfigChange("save", oldConfig, normalized)
    }

    fun save(prefs: SharedPreferences, service: XposedService?, config: AppConfig) {
        val oldConfig = cachedConfig
        val normalized = config.copy(
            fakeDeviceId = config.fakeDeviceId.normalizedFakeDeviceId(),
            leAudio = config.leAudio.normalized(),
        )
        cachedConfig = normalized
        writePrefs(prefs, normalized)
        service?.getRemotePreferences(PREFS_NAME)?.let { remotePrefs ->
            writePrefs(remotePrefs, normalized)
            Log.d(TAG, "save remote prefs class=${remotePrefs.javaClass.name} fakeDeviceId=${normalized.fakeDeviceId}")
        } ?: Log.w(TAG, "save remote prefs skipped: LSPosed service is null")
        logConfigChange("save", oldConfig, normalized)
    }

    private fun writePrefs(prefs: SharedPreferences, config: AppConfig) {
        prefs.edit()
            .putString(PREF_KEY_CONFIG_JSON, json.encodeToString(AppConfig.serializer(), config))
            .putString(PREF_KEY_FAKE_DEVICE_ID, config.fakeDeviceId)
            .putInt(PREF_KEY_LOG_LEVEL, config.logLevel)
            .putInt(PREF_KEY_ISLAND_MODE, config.islandMode)
            .putStringSet(PREF_KEY_ISLAND_SHOW_TIMINGS, config.islandShowTimings.map { it.toString() }.toSet())
            .putInt(PREF_KEY_NOTIFICATION_CLICK_ACTION, config.notificationClickAction)
            .putInt(PREF_KEY_MORE_CLICK_ACTION, config.moreClickAction)
            .putInt(PREF_KEY_ADAPTIVE_CAPABILITY_OVERRIDE, config.adaptiveCapabilityOverride)
            .putInt(PREF_KEY_SPATIAL_AUDIO_CAPABILITY_OVERRIDE, config.spatialAudioCapabilityOverride)
            .putInt(PREF_KEY_SPATIAL_SOUND_SWITCH_CAPABILITY_OVERRIDE, config.spatialSoundSwitchCapabilityOverride)
            .putInt(PREF_KEY_ANC_IMPLEMENTATION_CAPABILITY_OVERRIDE, config.ancImplementationCapabilityOverride)
            .putStringSet(PREF_KEY_MILINK_CARD_FEATURES, config.milinkCardFeatures.map(Int::toString).toSet())
            .putBoolean(PREF_KEY_AUTO_GAME_MODE, config.autoGameMode)
            .putBoolean(PREF_KEY_FOCUS_NOTIFICATION, config.focusNotification)
            .putBoolean(PREF_KEY_FOCUS_NOTIFICATION_QUICK_ACTIONS, config.focusNotificationQuickActions)
            .putBoolean(PREF_KEY_FORCE_HEADSET_ICON, config.forceHeadsetIcon)
            .putBoolean(PREF_KEY_AUTO_SWITCH_AUDIO_OUTPUT, config.autoSwitchAudioOutput)
            .commit()
    }

    private fun readConfig(prefs: SharedPreferences, source: String): AppConfig {
        val directFakeDeviceId = prefs.getString(PREF_KEY_FAKE_DEVICE_ID, null)
        val directLogLevel = prefs.getInt(PREF_KEY_LOG_LEVEL, Int.MIN_VALUE)
        val directIslandMode = prefs.getInt(PREF_KEY_ISLAND_MODE, Int.MIN_VALUE)
        val directIslandShowTimings = prefs.getStringSet(PREF_KEY_ISLAND_SHOW_TIMINGS, null)?.mapNotNull { it.toIntOrNull() }?.toSet()
        val directNotificationClickAction = prefs.getInt(PREF_KEY_NOTIFICATION_CLICK_ACTION, Int.MIN_VALUE)
        val directMoreClickAction = prefs.getInt(PREF_KEY_MORE_CLICK_ACTION, Int.MIN_VALUE)
        val directAdaptiveCapabilityOverride = prefs.getInt(PREF_KEY_ADAPTIVE_CAPABILITY_OVERRIDE, Int.MIN_VALUE)
        val directSpatialAudioCapabilityOverride = prefs.getInt(PREF_KEY_SPATIAL_AUDIO_CAPABILITY_OVERRIDE, Int.MIN_VALUE)
        val directSpatialSoundSwitchCapabilityOverride = prefs.getInt(PREF_KEY_SPATIAL_SOUND_SWITCH_CAPABILITY_OVERRIDE, Int.MIN_VALUE)
        val directAncImplementationCapabilityOverride = prefs.getInt(PREF_KEY_ANC_IMPLEMENTATION_CAPABILITY_OVERRIDE, Int.MIN_VALUE)
        val directMilinkCardFeatures = prefs.getStringSet(PREF_KEY_MILINK_CARD_FEATURES, null)
            ?.mapNotNull(String::toIntOrNull)
            ?.toSet()
        // Booleans are only read back when the key exists: a missing key must keep the
        // JSON value rather than silently become false.
        val directAutoGameMode = prefs.takeIf { it.contains(PREF_KEY_AUTO_GAME_MODE) }
            ?.getBoolean(PREF_KEY_AUTO_GAME_MODE, false)
        val directFocusNotification = prefs.takeIf { it.contains(PREF_KEY_FOCUS_NOTIFICATION) }
            ?.getBoolean(PREF_KEY_FOCUS_NOTIFICATION, true)
        val directQuickActions = prefs.takeIf { it.contains(PREF_KEY_FOCUS_NOTIFICATION_QUICK_ACTIONS) }
            ?.getBoolean(PREF_KEY_FOCUS_NOTIFICATION_QUICK_ACTIONS, true)
        val directForceHeadsetIcon = prefs.takeIf { it.contains(PREF_KEY_FORCE_HEADSET_ICON) }
            ?.getBoolean(PREF_KEY_FORCE_HEADSET_ICON, true)
        val directAutoSwitchAudioOutput = prefs.takeIf { it.contains(PREF_KEY_AUTO_SWITCH_AUDIO_OUTPUT) }
            ?.getBoolean(PREF_KEY_AUTO_SWITCH_AUDIO_OUTPUT, false)
        val raw = prefs.getString(PREF_KEY_CONFIG_JSON, null)
        logPrefsSnapshot(source, prefs, directFakeDeviceId, raw)
        val config = raw?.let {
            runCatching { json.decodeFromString(AppConfig.serializer(), it) }.getOrNull()
        } ?: AppConfig()
        val migratedMoreClickAction = if (prefs.getBoolean("open_heytap", false)) MORE_CLICK_HEYTAP else config.moreClickAction
        // Individually written keys win over the JSON blob so a partially migrated
        // preference file still yields the values the user last set.
        return config.copy(
            fakeDeviceId = (directFakeDeviceId?.takeIf { it.isNotBlank() } ?: config.fakeDeviceId).normalizedFakeDeviceId(),
            logLevel = directLogLevel.takeIf { it != Int.MIN_VALUE } ?: config.logLevel,
            islandMode = directIslandMode.takeIf { it != Int.MIN_VALUE } ?: config.islandMode,
            islandShowTimings = directIslandShowTimings ?: config.islandShowTimings,
            notificationClickAction = directNotificationClickAction.takeIf { it != Int.MIN_VALUE } ?: config.notificationClickAction,
            moreClickAction = directMoreClickAction.takeIf { it != Int.MIN_VALUE } ?: migratedMoreClickAction,
            adaptiveCapabilityOverride = directAdaptiveCapabilityOverride.takeIf { it != Int.MIN_VALUE } ?: config.adaptiveCapabilityOverride,
            spatialAudioCapabilityOverride = directSpatialAudioCapabilityOverride.takeIf { it != Int.MIN_VALUE } ?: config.spatialAudioCapabilityOverride,
            spatialSoundSwitchCapabilityOverride = directSpatialSoundSwitchCapabilityOverride.takeIf { it != Int.MIN_VALUE } ?: config.spatialSoundSwitchCapabilityOverride,
            ancImplementationCapabilityOverride = directAncImplementationCapabilityOverride.takeIf { it != Int.MIN_VALUE } ?: config.ancImplementationCapabilityOverride,
            milinkCardFeatures = directMilinkCardFeatures ?: config.milinkCardFeatures,
            autoGameMode = directAutoGameMode ?: config.autoGameMode,
            focusNotification = directFocusNotification ?: config.focusNotification,
            focusNotificationQuickActions = directQuickActions ?: config.focusNotificationQuickActions,
            forceHeadsetIcon = directForceHeadsetIcon ?: config.forceHeadsetIcon,
            autoSwitchAudioOutput = directAutoSwitchAudioOutput ?: config.autoSwitchAudioOutput,
        ).normalized()
    }

    private fun AppConfig.normalized(): AppConfig = copy(
        leAudio = leAudio.normalized(),
        fakeDeviceId = fakeDeviceId.normalizedFakeDeviceId(),
        logLevel = logLevel.coerceIn(LOG_LEVEL_OFF, LOG_LEVEL_DEBUG),
        islandMode = islandMode.coerceIn(ISLAND_MODE_NONE, ISLAND_MODE_MODULE),
        islandShowTimings = islandShowTimings.normalizedIslandShowTimings(),
        notificationClickAction = notificationClickAction.coerceIn(NOTIFICATION_CLICK_MODULE_POPUP, NOTIFICATION_CLICK_HEYTAP),
        moreClickAction = moreClickAction.coerceIn(MORE_CLICK_HEYTAP, MORE_CLICK_MODULE),
        milinkCardFeatures = milinkCardFeatures.normalizedMilinkCardFeatures(),
        adaptiveCapabilityOverride = adaptiveCapabilityOverride.normalizedCapabilityOverride(),
        spatialAudioCapabilityOverride = spatialAudioCapabilityOverride.normalizedCapabilityOverride(),
        spatialSoundSwitchCapabilityOverride = spatialSoundSwitchCapabilityOverride.normalizedCapabilityOverride(),
        ancImplementationCapabilityOverride = ancImplementationCapabilityOverride.normalizedCapabilityOverride(),
        officialAppPackages = officialAppPackages.normalizedOfficialAppPackages(),
        simulatedDevices = simulatedDevices.normalizedSimulatedDevices(),
    )

    private fun String.normalizedFakeDeviceId(): String = trim().takeIf { it.isNotEmpty() } ?: DEFAULT_FAKE_DEVICE_ID

    private fun Int.normalizedCapabilityOverride(): Int = coerceIn(CAPABILITY_OVERRIDE_AUTO, CAPABILITY_OVERRIDE_FORCE_DISABLED)

    private fun Set<Int>.normalizedMilinkCardFeatures(): Set<Int> = filterTo(mutableSetOf()) {
        it == MILINK_CARD_GAME_MODE || it == MILINK_CARD_SPATIAL_AUDIO
    }

    private fun Set<Int>.normalizedIslandShowTimings(): Set<Int> = filterTo(mutableSetOf()) {
        it in ISLAND_SHOW_TIMING_CONNECTED..ISLAND_SHOW_TIMING_IN_CASE
    }

    private fun List<String>.normalizedOfficialAppPackages(): List<String> =
        map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(DEFAULT_OFFICIAL_APP_PACKAGE) }.distinct()

    private fun List<SimulatedDevice>.normalizedSimulatedDevices(): List<SimulatedDevice> =
        mapNotNull { device ->
            val profileId = device.profileId.trim()
            val address = device.address.trim().uppercase()
            val displayName = device.displayName.trim()
            if (profileId.isEmpty() || displayName.isEmpty() || !MAC_ADDRESS_REGEX.matches(address)) {
                null
            } else {
                device.copy(profileId = profileId, address = address, displayName = displayName)
            }
        }.distinctBy { it.address }

    private val MAC_ADDRESS_REGEX = Regex("^([0-9A-F]{2}:){5}[0-9A-F]{2}$")

    private fun logConfigChange(source: String, oldConfig: AppConfig, newConfig: AppConfig) {
        val changes = changedFields(oldConfig, newConfig)
        if (changes.isEmpty()) {
            Log.d(TAG) { "$source config unchanged: $newConfig" }
        } else {
            Log.i(TAG) { "$source config changed: ${changes.joinToString()}" }
        }
    }

    private fun logPrefsSnapshot(source: String, prefs: SharedPreferences, directFakeDeviceId: String?, rawConfig: String?) {
        val all = runCatching { prefs.all }.getOrElse { error -> mapOf("<getAllError>" to error.message) }
        Log.d(
            TAG,
            "$source prefs snapshot class=${prefs.javaClass.name} keys=${all.keys.sorted()} " +
                "$PREF_KEY_FAKE_DEVICE_ID=$directFakeDeviceId $PREF_KEY_CONFIG_JSON=$rawConfig all=$all"
        )
    }

    private fun changedFields(oldConfig: AppConfig, newConfig: AppConfig): List<String> {
        return buildList {
            if (oldConfig.fakeDeviceId != newConfig.fakeDeviceId) {
                add("fakeDeviceId=${oldConfig.fakeDeviceId}->${newConfig.fakeDeviceId}")
            }
            if (oldConfig.logLevel != newConfig.logLevel) {
                add("logLevel=${oldConfig.logLevel}->${newConfig.logLevel}")
            }
            if (oldConfig.islandMode != newConfig.islandMode) {
                add("islandMode=${oldConfig.islandMode}->${newConfig.islandMode}")
            }
            if (oldConfig.islandShowTimings != newConfig.islandShowTimings) {
                add("islandShowTimings=${oldConfig.islandShowTimings}->${newConfig.islandShowTimings}")
            }
            if (oldConfig.notificationClickAction != newConfig.notificationClickAction) {
                add("notificationClickAction=${oldConfig.notificationClickAction}->${newConfig.notificationClickAction}")
            }
            if (oldConfig.moreClickAction != newConfig.moreClickAction) {
                add("moreClickAction=${oldConfig.moreClickAction}->${newConfig.moreClickAction}")
            }
            if (oldConfig.milinkCardFeatures != newConfig.milinkCardFeatures) {
                add("milinkCardFeatures=${oldConfig.milinkCardFeatures}->${newConfig.milinkCardFeatures}")
            }
            if (oldConfig.autoGameMode != newConfig.autoGameMode) {
                add("autoGameMode=${oldConfig.autoGameMode}->${newConfig.autoGameMode}")
            }
            if (oldConfig.autoSwitchAudioOutput != newConfig.autoSwitchAudioOutput) {
                add("autoSwitchAudioOutput=${oldConfig.autoSwitchAudioOutput}->${newConfig.autoSwitchAudioOutput}")
            }
            if (oldConfig.focusNotification != newConfig.focusNotification) {
                add("focusNotification=${oldConfig.focusNotification}->${newConfig.focusNotification}")
            }
            if (oldConfig.focusNotificationQuickActions != newConfig.focusNotificationQuickActions) {
                add("focusNotificationQuickActions=${oldConfig.focusNotificationQuickActions}->${newConfig.focusNotificationQuickActions}")
            }
            if (oldConfig.forceHeadsetIcon != newConfig.forceHeadsetIcon) {
                add("forceHeadsetIcon=${oldConfig.forceHeadsetIcon}->${newConfig.forceHeadsetIcon}")
            }
            if (oldConfig.leAudio != newConfig.leAudio) {
                add("leAudio=${oldConfig.leAudio}->${newConfig.leAudio}")
            }
            if (oldConfig.adaptiveCapabilityOverride != newConfig.adaptiveCapabilityOverride) {
                add("adaptiveCapabilityOverride=${oldConfig.adaptiveCapabilityOverride}->${newConfig.adaptiveCapabilityOverride}")
            }
            if (oldConfig.spatialAudioCapabilityOverride != newConfig.spatialAudioCapabilityOverride) {
                add("spatialAudioCapabilityOverride=${oldConfig.spatialAudioCapabilityOverride}->${newConfig.spatialAudioCapabilityOverride}")
            }
            if (oldConfig.spatialSoundSwitchCapabilityOverride != newConfig.spatialSoundSwitchCapabilityOverride) {
                add("spatialSoundSwitchCapabilityOverride=${oldConfig.spatialSoundSwitchCapabilityOverride}->${newConfig.spatialSoundSwitchCapabilityOverride}")
            }
            if (oldConfig.ancImplementationCapabilityOverride != newConfig.ancImplementationCapabilityOverride) {
                add("ancImplementationCapabilityOverride=${oldConfig.ancImplementationCapabilityOverride}->${newConfig.ancImplementationCapabilityOverride}")
            }
            if (oldConfig.yieldToOfficialApp != newConfig.yieldToOfficialApp) {
                add("yieldToOfficialApp=${oldConfig.yieldToOfficialApp}->${newConfig.yieldToOfficialApp}")
            }
            if (oldConfig.officialAppPackages != newConfig.officialAppPackages) {
                add("officialAppPackages=${oldConfig.officialAppPackages}->${newConfig.officialAppPackages}")
            }
            if (oldConfig.simulatedDevices != newConfig.simulatedDevices) {
                add("simulatedDevices=${oldConfig.simulatedDevices}->${newConfig.simulatedDevices}")
            }
        }
    }
}
