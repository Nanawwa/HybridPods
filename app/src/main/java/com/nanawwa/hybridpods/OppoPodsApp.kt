package com.nanawwa.hybridpods

import android.app.Application
import com.nanawwa.hybridpods.artwork.PodImagePrefs
import com.nanawwa.hybridpods.config.A2dpPreferences
import com.nanawwa.hybridpods.config.ConfigManager
import com.nanawwa.hybridpods.config.ConnectionPopupPreferences
import com.nanawwa.hybridpods.hook.Log
import com.nanawwa.hybridpods.utils.AppVisibility
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.CopyOnWriteArraySet

class OppoPodsApp : Application(), XposedServiceHelper.OnServiceListener {
    override fun onCreate() {
        super.onCreate()
        AppVisibility.install(this)
        XposedServiceHelper.registerListener(this)
    }

    override fun onServiceBind(service: XposedService) {
        Log.i(TAG) { "LSPosed service bound api=${service.apiVersion} framework=${service.frameworkName}/${service.frameworkVersionCode}" }
        xposedService = service
        // The hooked processes read their settings through the remote preferences LSPosed
        // exposes; push the app-side state once the service is there to carry it.
        val prefs = getSharedPreferences(ConfigManager.PREFS_NAME, MODE_PRIVATE)
        PodImagePrefs.syncToService(prefs, service)
        ConnectionPopupPreferences.sync(prefs, service)
        A2dpPreferences.sync(getSharedPreferences(A2dpPreferences.PREFS_NAME, MODE_PRIVATE), service)
        notifyListeners(service)
    }

    override fun onServiceDied(service: XposedService) {
        if (xposedService == service) {
            Log.d(TAG) { "LSPosed service died" }
            xposedService = null
            notifyListeners(null)
        }
    }

    private fun notifyListeners(service: XposedService?) {
        listeners.forEach { it(service) }
    }

    companion object {
        private const val TAG = "HybridPods-App"

        @Volatile
        var xposedService: XposedService? = null
            private set

        private val listeners = CopyOnWriteArraySet<(XposedService?) -> Unit>()

        fun addServiceListener(listener: (XposedService?) -> Unit) {
            listeners.add(listener)
            listener(xposedService)
        }

        fun removeServiceListener(listener: (XposedService?) -> Unit) {
            listeners.remove(listener)
        }
    }
}
