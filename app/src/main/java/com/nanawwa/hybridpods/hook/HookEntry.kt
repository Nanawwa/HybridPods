package com.nanawwa.hybridpods.hook

import android.content.SharedPreferences
import android.os.Build
import androidx.annotation.RequiresApi
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam
import com.nanawwa.hybridpods.config.A2dpPreferences
import com.nanawwa.hybridpods.config.ConfigManager
import com.nanawwa.hybridpods.hook.leaudio.OppoLeAudioHook
import com.nanawwa.hybridpods.hook.milink.MiLinkServiceHook
import com.nanawwa.hybridpods.hook.settings.SettingsLhdcHook

/**
 * Installs every hook into the process that needs it.
 *
 * Both predecessors' hook sets live here: HyperDrop's, which cover MOONDROP control and the
 * system integration both vendors use, and OppoPods', which add the OPPO-specific link work
 * (LE Audio, A2DP codec parameters, the settings-page LHDC switch, the status-bar icon
 * guard). A hook that is irrelevant to the connected earbud simply finds nothing to do.
 */
class HookEntry : XposedModule() {
    private val TAG = "HybridPods-HookEntry"
    private val configListeners = mutableListOf<SharedPreferences.OnSharedPreferenceChangeListener>()

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onPackageLoaded(param: PackageLoadedParam) {
        if (!param.isFirstPackage) return

        when (param.packageName) {
            "com.android.systemui" -> {
                loadHook(SystemUIPluginHook, param.defaultClassLoader, param.packageName)
            }
            "com.android.bluetooth" -> {
                loadHook(OppoLeAudioHook(), param.defaultClassLoader, param.packageName)
                loadHook(HeadsetStateDispatcher, param.defaultClassLoader, param.packageName)
                loadHook(BluetoothUpstreamHeadsetHook(), param.defaultClassLoader, param.packageName)
                loadHook(ForceStatusBarHeadsetIconGuard, param.defaultClassLoader, param.packageName)
                // The A2DP hook reads its own preference file (written by the app process),
                // so it is set up by hand rather than through loadHook.
                runCatching {
                    A2dpSampleRateHook(getRemotePreferences(A2dpPreferences.PREFS_NAME)).apply {
                        module = this@HookEntry
                        appClassLoader = param.defaultClassLoader
                        onHook()
                    }
                }.onFailure { Log.w(TAG) { "A2DP sample rate hook unavailable" } }
            }
            "com.milink.service" -> {
                loadHook(MiLinkServiceHook, param.defaultClassLoader, param.packageName)
            }
            "com.xiaomi.bluetooth" -> {
                loadHook(MiBluetoothToastHook, param.defaultClassLoader, param.packageName)
                loadHook(BluetoothUpstreamHeadsetHook(), param.defaultClassLoader, param.packageName)
                // HyperOS' HeadsetIconShowManager hides the wireless_headset icon in this
                // process; the guard keeps the module able to show and hide it deliberately.
                loadHook(ForceStatusBarHeadsetIconGuard, param.defaultClassLoader, param.packageName)
            }
            "com.android.settings" -> {
                loadHook(SettingsHeadsetHook, param.defaultClassLoader, param.packageName)
                // The device detail page hides the "HD audio / LHDC" switch behind MIUI's
                // whitelist; this hook makes it visible for OPPO earbuds too.
                loadHook(SettingsLhdcHook, param.defaultClassLoader, param.packageName)
            }
            "com.moondroplab.moondrop.moondrop_app" -> {
                loadHook(OfficialAppPresenceHook(), param.defaultClassLoader, param.packageName)
            }
        }
    }

    private fun loadHook(hook: HookContext, classLoader: ClassLoader, packageName: String) {
        Log.module = this
        Log.process = packageName
        hook.module = this
        hook.appClassLoader = classLoader
        hook.packageName = packageName
        hook.prefs = getRemotePreferences(ConfigManager.PREFS_NAME)
        Log.d(TAG) { "loadHook package=$packageName hook=${hook.javaClass.simpleName}" }
        ConfigManager.init(hook.prefs)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, key ->
            if (key == ConfigManager.PREF_KEY_CONFIG_JSON) ConfigManager.refreshFromPrefs(sharedPreferences)
        }
        configListeners.add(listener)
        hook.prefs.registerOnSharedPreferenceChangeListener(listener)
        // One failing hook install must not kill the others in the same process.
        runCatching { hook.onHook() }.onFailure {
            Log.e(TAG) { "hook install failed: ${hook.javaClass.simpleName}" }
        }
    }
}
