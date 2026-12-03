package com.nanawwa.hybridpods.artwork

/**
 * Offline-verifiable rules for pulling product artwork out of the MOONDROP Link app.
 *
 * Verified against `android-release.apk` (2.25.0c-260813ai, sha256 04756B49…D2D5):
 *
 * - The apk itself only ships UI graphics (`assets/flutter_assets/images/<density>/ic_<name>.png`, 133
 *   files, none of them product shots) plus 213 `res/drawable*` icons.
 * - Product artwork is fetched at runtime: the snapshot references `cached_network_image`,
 *   `flutter_cache_manager`, `path_provider` and the `CacheObject` metadata fields
 *   (`validTill`, `relativePath`, `eTag`, `maxNrOfCacheObjects`, `stalePeriod`), and the
 *   default cache folder name `libCachedImageData` is present verbatim.
 * - flutter_cache_manager therefore stores each picture as
 *   `<cacheDir>/libCachedImageData/<base64url-of-url>` (NO file extension) with a sibling
 *   `<base64url-of-url>.json` metadata file that carries the original `url`.
 *
 * Everything here is pure so it can be unit-tested on the JVM without a device.
 */
internal object MoondropArtworkSource {
    const val PACKAGE = "com.moondroplab.moondrop.moondrop_app"

    /** Default folder of `flutter_cache_manager`'s DefaultCacheManager. */
    const val CACHE_DIR_NAME = "libCachedImageData"

    /** Suffixes a downloaded picture may legitimately have when the app saves it with one. */
    val IMAGE_SUFFIXES = listOf(".png", ".jpg", ".jpeg", ".webp")

    /** Smallest edge we accept as a product shot (icons/textures are much smaller). */
    const val MIN_EDGE = 128

    /**
     * A flutter_cache_manager blob: long, extension-less key made of base64url characters
     * (letters, digits, `-`, `_`). Metadata files (`<key>.json`) are not blobs.
     */
    fun isCacheBlobName(name: String): Boolean {
        if (name.length >= 16 && !name.contains('.') &&
            name.all { it.isLetterOrDigit() || it == '-' || it == '_' }
        ) return true

        // Current MOONDROP cache entries can also use UUID names with an image suffix.
        val extension = IMAGE_SUFFIXES.firstOrNull { name.endsWith(it, ignoreCase = true) } ?: return false
        val key = name.removeSuffix(extension)
        return key.matches(Regex("(?i)[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}"))
    }

    /** Anonymous cache images are never safe to offer as product artwork. */
    fun isVerifiedProductCacheEntry(name: String, url: String?): Boolean =
        isCacheBlobName(name) && looksLikeProductImageUrl(url)

    /**
     * Whether a cached URL is worth showing as a product picture. The official app also caches
     * avatars, wallpapers, OTA art and marketing banners; those are not headset shots.
     */
    fun looksLikeProductImageUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase()
        if (!IMAGE_SUFFIXES.any { lower.contains(it) }) return false
        // Marketing banners and profile pictures are cached through the same manager.
        if (lower.contains("product-banner-img")) return false
        if (lower.contains("/profilepic")) return false
        if (lower.contains("wallpaper")) return false
        return lower.contains("/product") || lower.contains("oss") || lower.contains("cdn")
    }

    /** Human readable label: prefer the product file name in the URL over the cache key. */
    fun labelFor(url: String?, cacheKey: String): String {
        val fromUrl = url
            ?.substringBefore('?')
            ?.substringAfterLast('/')
            ?.removeSuffix("/")
            ?.substringBeforeLast('.')
            ?.takeIf { it.length in 2..60 }
        val label = fromUrl ?: cacheKey.take(12)
        return "水月雨 $label"
    }

    /** Magic-byte sniffing: the cache stores bytes without any extension. */
    fun sniffImageExtension(bytes: ByteArray): String? {
        if (bytes.size < 4) return null
        val png = bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
        if (png) return "png"
        val jpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
        if (jpeg) return "jpg"
        if (bytes.size >= 12 &&
            String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP"
        ) {
            return "webp"
        }
        if (String(bytes, 0, 3, Charsets.US_ASCII) == "GIF") return "gif"
        return null
    }

    /** Product shots are large; this filters out icons, avatars and 1x1 tracking pixels. */
    fun isAcceptableSize(width: Int, height: Int): Boolean =
        width >= MIN_EDGE && height >= MIN_EDGE

    /** The `url` field of a flutter_cache_manager `<key>.json` metadata file. */
    fun metadataUrl(json: String?): String? =
        json?.let { Regex("\"url\"\\s*:\\s*\"([^\"]+)\"").find(it)?.groupValues?.get(1) }
}
