package com.nanawwa.hybridpods.artwork

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Offline rules for the MOONDROP Link artwork import.
 *
 * These encode what was verified from `android-release.apk` (2.25.0c-260813ai): the official
 * app caches product pictures with flutter_cache_manager, so the files carry NO extension and
 * sit next to a `<key>.json` metadata file. The previous importer only accepted `.png/.jpg`
 * suffixes and therefore found nothing at all.
 */
class MoondropArtworkSourceTest {

    private val cacheKey = "aHR0cHM6Ly9jZG4ubW9vbmRyb3BsYWIudGVjaC9wcm9kdWN0cy9FREdFMg"

    @Test
    fun cacheBlobsAreTheExtensionlessBase64UrlKeys() {
        assertTrue(MoondropArtworkSource.isCacheBlobName(cacheKey))
        assertTrue(MoondropArtworkSource.isCacheBlobName("AbC123-_xyz9876543210"))

        // Metadata and named files are not blobs.
        assertFalse(MoondropArtworkSource.isCacheBlobName("$cacheKey.json"))
        assertFalse(MoondropArtworkSource.isCacheBlobName("edge2.png"))
        assertTrue(MoondropArtworkSource.isCacheBlobName("7fe1b031-ef08-11f1-a403-1dba4fd5758b.png"))
        assertFalse(MoondropArtworkSource.isCacheBlobName("7fe1b031-ef08-11f1-a403-1dba4fd5758b.txt"))
        assertFalse(MoondropArtworkSource.isCacheBlobName("short"))
        assertFalse(MoondropArtworkSource.isCacheBlobName("has space in the name 12345"))
        assertFalse(MoondropArtworkSource.isCacheBlobName("sub/dir/keykeykeykeykey"))
    }

    @Test
    fun onlyProductShotsQualify() {
        assertTrue(MoondropArtworkSource.looksLikeProductImageUrl("https://cdn.moondroplab.tech/products/EDGE2.png"))
        assertTrue(MoondropArtworkSource.looksLikeProductImageUrl("https://oss.moondroplab.tech/a/b.webp"))
        // Same cache manager, different kinds of picture.
        assertFalse(MoondropArtworkSource.looksLikeProductImageUrl("https://cdn.moondroplab.tech/product-banner-img/x.png-bannersmall"))
        assertFalse(MoondropArtworkSource.looksLikeProductImageUrl("https://cdn.moondroplab.tech/profilepicss/me.jpg"))
        assertFalse(MoondropArtworkSource.looksLikeProductImageUrl("https://cdn.moondroplab.tech/wallpapers/w1.png"))
        assertFalse(MoondropArtworkSource.looksLikeProductImageUrl("https://cdn.moondroplab.tech/api/v1/products/all"))
        assertFalse(MoondropArtworkSource.looksLikeProductImageUrl(null))
        assertFalse(MoondropArtworkSource.looksLikeProductImageUrl(""))
    }

    @Test
    fun cacheImageRequiresVerifiedProductUrl() {
        val uuidImage = "7fe1b031-ef08-11f1-a403-1dba4fd5758b.png"
        assertTrue(
            MoondropArtworkSource.isVerifiedProductCacheEntry(
                uuidImage,
                "https://cdn.moondroplab.tech/products/EDGE2.png",
            ),
        )
        assertFalse(MoondropArtworkSource.isVerifiedProductCacheEntry(uuidImage, null))
        assertFalse(
            MoondropArtworkSource.isVerifiedProductCacheEntry(
                uuidImage,
                "https://cdn.moondroplab.tech/wallpapers/forest.png",
            ),
        )
        assertFalse(
            MoondropArtworkSource.isVerifiedProductCacheEntry(
                "forest-wallpaper.png",
                "https://cdn.moondroplab.tech/products/EDGE2.png",
            ),
        )
    }

    @Test
    fun labelPrefersTheFileNameFromTheUrl() {
        assertEquals(
            "水月雨 EDGE2",
            MoondropArtworkSource.labelFor("https://cdn.moondroplab.tech/products/EDGE2.png?x=1", cacheKey),
        )
        // Without metadata the cache key is all we have.
        assertTrue(MoondropArtworkSource.labelFor(null, cacheKey).startsWith("水月雨 "))
    }

    @Test
    fun metadataUrlIsReadFromTheCacheJson() {
        val json = """{"key":"$cacheKey","url":"https://cdn.moondroplab.tech/products/EDGE2.png",
            |"validTill":"2024-01-01T00:00:00.000Z","relativePath":"x/y.png","eTag":"abc"}""".trimMargin()
        assertEquals("https://cdn.moondroplab.tech/products/EDGE2.png", MoondropArtworkSource.metadataUrl(json))
        assertNull(MoondropArtworkSource.metadataUrl("""{"key":"x"}"""))
        assertNull(MoondropArtworkSource.metadataUrl(null))
    }

    @Test
    fun extensionIsSniffedFromTheBytes() {
        assertEquals("png", MoondropArtworkSource.sniffImageExtension(
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13),
        ))
        assertEquals("jpg", MoondropArtworkSource.sniffImageExtension(
            byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 0, 0, 0, 0, 0, 0, 0),
        ))
        assertEquals("webp", MoondropArtworkSource.sniffImageExtension(
            "RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray(Charsets.US_ASCII),
        ))
        assertEquals("gif", MoondropArtworkSource.sniffImageExtension(
            "GIF89a....".toByteArray(Charsets.US_ASCII),
        ))
        assertNull(MoondropArtworkSource.sniffImageExtension("not an image at all".toByteArray()))
        assertNull(MoondropArtworkSource.sniffImageExtension(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun sizeGateRejectsIconsButKeepsProductShots() {
        assertFalse(MoondropArtworkSource.isAcceptableSize(48, 48))
        assertFalse(MoondropArtworkSource.isAcceptableSize(127, 900))
        assertTrue(MoondropArtworkSource.isAcceptableSize(512, 512))
        assertTrue(MoondropArtworkSource.isAcceptableSize(1024, 300))
    }
}
