package com.nanawwa.hybridpods.utils

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.nanawwa.hybridpods.R
import com.nanawwa.hybridpods.artwork.PodImagePrefs
import com.nanawwa.hybridpods.artwork.PodImageResource
import com.nanawwa.hybridpods.artwork.imageUri
import com.nanawwa.hybridpods.config.DeviceImageCatalog
import com.nanawwa.hybridpods.config.DeviceImageSet
import com.nanawwa.hybridpods.device.DeviceModels

/**
 * The one entry point the hooked processes use to draw an earphone.
 *
 * The two predecessors each shipped a copy of this loader bound to its own preference
 * model, and both wrote the same preference key — so whichever copy won, the other vendor's
 * pictures stopped resolving: an OPPO earbud never found its imported artwork through
 * HyperDrop's lookup, and a MOONDROP earbud fell back to the generic placeholder instead of
 * its bundled model art. Both resolution chains now live here, in this order:
 *
 * 1. A picture the user picked or imported for this earphone. It is served by this
 *    module's [com.nanawwa.hybridpods.config.PodImageProvider] over a content URI, because
 *    the calling process is the Bluetooth or SystemUI app and cannot read the module's
 *    files directly.
 * 2. The bundled MOONDROP model art, chosen by the earphone's device profile. An OPPO
 *    earbud has no such profile, so this step yields nothing for it.
 * 3. The caller's generic placeholder.
 */
object PodImageLoader {
    private const val MODULE_PACKAGE = "com.nanawwa.hybridpods"

    fun loadBitmap(
        context: Context,
        prefs: SharedPreferences,
        address: String,
        resource: PodImageResource,
        fallbackResId: Int,
    ): Bitmap? {
        loadCustomBitmap(context, prefs, address, resource)?.let { return it }

        val moduleContext = runCatching {
            context.createPackageContext(MODULE_PACKAGE, Context.CONTEXT_IGNORE_SECURITY)
        }.getOrNull() ?: return null
        return BitmapFactory.decodeResource(
            moduleContext.resources,
            resolveFallbackRes(prefs, address, resource, fallbackResId),
        )
    }

    /**
     * Same as [loadBitmap], but when the asked-for picture is missing the box picture is
     * tried before anything else: the island draws a left and a right bud, and an earphone
     * that only has a box shot should still show that rather than the placeholder.
     */
    fun loadBitmapWithCustomFallback(
        context: Context,
        prefs: SharedPreferences,
        address: String,
        resource: PodImageResource,
        customFallbackResource: PodImageResource,
        fallbackResId: Int,
    ): Bitmap? {
        loadCustomBitmap(context, prefs, address, resource)?.let { return it }
        loadCustomBitmap(context, prefs, address, customFallbackResource)?.let { return it }

        val moduleContext = runCatching {
            context.createPackageContext(MODULE_PACKAGE, Context.CONTEXT_IGNORE_SECURITY)
        }.getOrNull() ?: return null
        return BitmapFactory.decodeResource(
            moduleContext.resources,
            resolveFallbackRes(prefs, address, resource, fallbackResId),
        )
    }

    private fun loadCustomBitmap(
        context: Context,
        prefs: SharedPreferences,
        address: String,
        resource: PodImageResource,
    ): Bitmap? {
        val earphone = runCatching { PodImagePrefs.findOrLatest(prefs, address) }.getOrNull()
        return runCatching {
            earphone?.imageUri(resource)?.let { uri -> decodeUri(context, uri) }
        }.getOrNull()
    }

    /**
     * Picks the bundled MOONDROP drawable for an earphone. Custom pictures are handled
     * before this; it only resolves the bundled art, and an earphone without a MOONDROP
     * profile keeps the caller's placeholder.
     */
    private fun resolveFallbackRes(
        prefs: SharedPreferences,
        address: String,
        resource: PodImageResource,
        genericResId: Int,
    ): Int {
        val earphone = runCatching { PodImagePrefs.findOrLatest(prefs, address) }.getOrNull()
        if (earphone == null) return genericResId
        val profile = DeviceModels.match(earphone.name) ?: return genericResId
        val art: DeviceImageSet = DeviceImageCatalog.resolve(profile.imageKey)
        return when (resource) {
            PodImageResource.BOX -> art.box
            PodImageResource.LEFT -> art.left
            PodImageResource.RIGHT -> art.right
        }
    }

    fun loadBoxBitmap(context: Context, prefs: SharedPreferences, address: String): Bitmap? {
        return loadBitmap(context, prefs, address, PodImageResource.BOX, R.drawable.img_box)
    }

    fun loadIslandLeftBitmap(context: Context, prefs: SharedPreferences, address: String): Bitmap? {
        return loadBitmapWithCustomFallback(
            context = context,
            prefs = prefs,
            address = address,
            resource = PodImageResource.LEFT,
            customFallbackResource = PodImageResource.BOX,
            fallbackResId = R.drawable.img_left,
        )
    }

    fun loadIslandRightBitmap(context: Context, prefs: SharedPreferences, address: String): Bitmap? {
        return loadBitmapWithCustomFallback(
            context = context,
            prefs = prefs,
            address = address,
            resource = PodImageResource.RIGHT,
            customFallbackResource = PodImageResource.BOX,
            fallbackResId = R.drawable.img_right,
        )
    }

    private fun decodeUri(context: Context, uri: android.net.Uri): Bitmap? {
        return runCatching {
            context.contentResolver.openInputStream(uri).use { input ->
                input?.let { BitmapFactory.decodeStream(it) }
            }
        }.getOrNull()
    }
}
