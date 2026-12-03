package com.nanawwa.hybridpods.artwork

import android.util.Log
import java.io.ByteArrayOutputStream
import com.nanawwa.hybridpods.utils.RootManager

internal data class MelodyImageCandidate(
    val label: String,
    val imageDir: String,
    val boxPath: String,
    val leftPath: String,
    val rightPath: String,
    val boxBytes: ByteArray,
)

internal object MelodyArtworkImporter {
    private const val TAG = "HybridPods-MelodyImport"
    private val melodyImagePathRegex = Regex(
        "^/(data/(data|user/\\d+|user_de/\\d+)|data_mirror/data_(ce|de)/null/\\d+)/com\\.heytap\\.headset/files/melody-model-download/control_[A-Za-z0-9_-]+/res/image/img_(detail|left|right)\\.png$"
    )
    private val melodyDirPathRegex = Regex(
        "^/(data/(data|user/\\d+|user_de/\\d+)|data_mirror/data_(ce|de)/null/\\d+)/com\\.heytap\\.headset/files/melody-model-download$"
    )
    private val melodyModelDirs = listOf(
        "/data_mirror/data_ce/null/0/com.heytap.headset/files/melody-model-download",
        "/data_mirror/data_de/null/0/com.heytap.headset/files/melody-model-download",
        "/data/data/com.heytap.headset/files/melody-model-download",
        "/data/user/0/com.heytap.headset/files/melody-model-download",
        "/data/user_de/0/com.heytap.headset/files/melody-model-download",
    )

    /**
     * Directories the MOONDROP Link app keeps its product artwork in. Flutter apps usually put
     * downloaded pictures under files/ or cache/, one folder per product, so a recursive scan
     * for large images finds them without knowing the exact filename scheme.
     */
    private const val MOONDROP_PACKAGE = "com.moondroplab.moondrop.moondrop_app"
    private val moondropRoots = listOf(
        "/data_mirror/data_ce/null/0/$MOONDROP_PACKAGE/files",
        "/data_mirror/data_ce/null/0/$MOONDROP_PACKAGE/cache",
        "/data/data/$MOONDROP_PACKAGE/files",
        "/data/data/$MOONDROP_PACKAGE/cache",
        "/data/user/0/$MOONDROP_PACKAGE/files",
        "/data/user/0/$MOONDROP_PACKAGE/cache",
    )
    private val genericImageSuffixes = listOf(".png", ".jpg", ".jpeg", ".webp")

    fun scan(): List<MelodyImageCandidate>? {
        if (!RootManager.hasRootAccess()) return null
        // Both official apps are offered: HeyTap/欢律 (OPPO) uses a fixed folder layout, while
        // MOONDROP Link is a Flutter app whose artwork lands wherever its downloader put it.
        return scanMelody() + scanMoondrop()
    }

    /**
     * 水月雨 official app artwork: any reasonably sized picture under the app's files/cache
     * directories. The picture is used for all three slots because the official app ships one
     * product shot per model, not a left/right/case triple.
     */
    private fun scanMoondrop(): List<MelodyImageCandidate> {
        val roots = moondropRoots.filter { dir ->
            dir.substringAfter("/0/", dir).isNotEmpty() && isDirectory(dir)
        }
        if (roots.isEmpty()) return emptyList()
        val found = LinkedHashMap<String, MelodyImageCandidate>()

        // 1) The real source: the shared image cache of the official app. Pictures land in
        //    <cache>/libCachedImageData/<base64url> with no extension and a sibling .json that
        //    records the original URL, so name-based filtering cannot find them.
        roots.filter { it.endsWith("/cache") }.forEach { root ->
            // DefaultCacheManager's folder; if the app ever pins a different cache name, the
            // metadata gate below still keeps this precise, so fall back to the whole cache.
            val named = "$root/${MoondropArtworkSource.CACHE_DIR_NAME}"
            val cacheDir = if (isDirectory(named)) named else root
            val blobs = RootManager.runRootText(
                "find ${cacheDir.shellQuote()} -maxdepth 1 -type f ! -name '*.json' -size +8k " +
                    "2>/dev/null | head -120",
            )?.lineSequence()?.map { it.trim() }
                ?.filter { it.startsWith("$cacheDir/") && !it.contains("..") }
                ?.distinct()?.toList().orEmpty()
            blobs.forEach { path ->
                val name = path.substringAfterLast('/')
                val url = MoondropArtworkSource.metadataUrl(readTextFile("$path.json"))
                // Cache directories also contain wallpapers, banners and lifestyle photos.
                // Never infer product identity from filename, extension, size or dimensions.
                if (!MoondropArtworkSource.isVerifiedProductCacheEntry(name, url)) return@forEach
                val candidate = candidateFrom(path, url, name) ?: return@forEach
                found.putIfAbsent(path, candidate)
            }
        }

        // 2) Plain files with an extension (older builds / manual exports under files/).
        // Do not scan cache/ here: it contains unrelated high-resolution wallpaper images.
        roots.filter { it.endsWith("/files") }.forEach { root ->
            val find = "find ${root.shellQuote()} -type f " +
                "\\( -iname '*.png' -o -iname '*.jpg' -o -iname '*.jpeg' -o -iname '*.webp' \\) " +
                "-size +20k 2>/dev/null | head -80"
            RootManager.runRootText(find)
                ?.lineSequence()
                ?.map { it.trim() }
                ?.filter { it.startsWith("/") && it.endsWithAny(genericImageSuffixes) && !it.contains("..") }
                ?.distinct()
                ?.forEach { path ->
                    found.putIfAbsent(path, candidateFrom(path, url = null, name = path.substringAfterLast('/')) ?: return@forEach)
                }
        }
        return found.values.take(40).toList()
    }

    /** Reads one picture, checks it really is a large image and wraps it as a candidate. */
    private fun candidateFrom(path: String, url: String?, name: String): MelodyImageCandidate? {
        val bytes = readAnyImage(path) ?: return null
        if (MoondropArtworkSource.sniffImageExtension(bytes) == null) return null
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (!MoondropArtworkSource.isAcceptableSize(bounds.outWidth, bounds.outHeight)) return null
        return MelodyImageCandidate(
            label = MoondropArtworkSource.labelFor(url, name),
            imageDir = path.substringBeforeLast('/', ""),
            boxPath = path,
            leftPath = path,
            rightPath = path,
            boxBytes = bytes,
        ).also { android.util.Log.d(TAG, "moondrop artwork candidate name=$name bytes=${bytes.size} url=$url") }
    }

    /** Root-readable small text file (the cache metadata), null when unreadable. */
    private fun readTextFile(path: String): String? = runCatching {
        val process = ProcessBuilder("su", "-c", "cat ${path.shellQuote()}")
            .redirectErrorStream(false)
            .start()
        val text = process.inputStream.bufferedReader().use { it.readText() }
        if (process.waitFor() == 0 && text.isNotBlank() && text.length <= 8192) text else null
    }.getOrNull()

    private fun isDirectory(path: String): Boolean =
        RootManager.runRootText("test -d ${path.shellQuote()} && echo yes")?.trim() == "yes"

    private fun String.endsWithAny(suffixes: List<String>): Boolean =
        suffixes.any { endsWith(it, ignoreCase = true) }

    private fun scanMelody(): List<MelodyImageCandidate> {
        val modelDir = melodyModelDirs.firstOrNull { dir ->
            dir.matches(melodyDirPathRegex) && RootManager.runRootText("test -d ${dir.shellQuote()} && echo yes")?.trim() == "yes"
        } ?: return emptyList()

        val command = "for d in ${modelDir.shellQuote()}/control_*; do test -f \"\$d/res/image/img_detail.png\" && echo \"\$d/res/image/img_detail.png\"; done 2>/dev/null"
        val detailPaths = RootManager.runRootText(command)
            ?.lineSequence()
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() && it.matches(melodyImagePathRegex) }
            ?.distinct()
            ?.toList()
            .orEmpty()

        return detailPaths.mapNotNull { boxPath ->
            val imageDir = boxPath.removeSuffix("/img_detail.png")
            val leftPath = "$imageDir/img_left.png"
            val rightPath = "$imageDir/img_right.png"
            if (!leftPath.matches(melodyImagePathRegex) || !rightPath.matches(melodyImagePathRegex)) return@mapNotNull null
            val hasAll = RootManager.runRootText("test -f ${leftPath.shellQuote()} -a -f ${rightPath.shellQuote()} && echo yes")
                ?.trim() == "yes"
            if (!hasAll) return@mapNotNull null
            val boxBytes = readMelodyImage(boxPath) ?: return@mapNotNull null
            MelodyImageCandidate(
                label = imageDir.substringBeforeLast("/res/image").substringAfterLast('/'),
                imageDir = imageDir,
                boxPath = boxPath,
                leftPath = leftPath,
                rightPath = rightPath,
                boxBytes = boxBytes,
            )
        }
    }

    /**
     * Reads a picture found by the MOONDROP scan; only paths inside its scanned roots.
     *
     * Cache blobs have no extension, so the suffix check only applies when the file does not
     * sit in the flutter_cache_manager folder.
     */
    private fun readAnyImage(path: String): ByteArray? {
        if (!path.startsWith("/") || path.contains("..")) return null
        val inCache = moondropRoots.any { path.startsWith("$it/") }
        if (!inCache) return null
        val isBlob = path.substringAfterLast('/').let(MoondropArtworkSource::isCacheBlobName)
        if (!isBlob && !path.endsWithAny(genericImageSuffixes)) return null
        return runCatching {
            val process = ProcessBuilder("su", "-c", "cat ${path.shellQuote()}")
                .redirectErrorStream(false)
                .start()
            val bytes = ByteArrayOutputStream().use { output ->
                process.inputStream.use { input -> input.copyTo(output) }
                output.toByteArray()
            }
            val exitCode = process.waitFor()
            if (exitCode == 0 && bytes.isNotEmpty() && bytes.size <= 32 * 1024 * 1024) bytes else null
        }.onFailure { Log.e(TAG, "read failed path=$path", it) }.getOrNull()
    }

    private fun readMelodyImage(path: String): ByteArray? {
        if (!path.matches(melodyImagePathRegex)) {
            return null
        }
        return runCatching {
            val process = ProcessBuilder("su", "-c", "cat ${path.shellQuote()}")
                .redirectErrorStream(false)
                .start()
            val bytes = ByteArrayOutputStream().use { output ->
                process.inputStream.use { input -> input.copyTo(output) }
                output.toByteArray()
            }
            val exitCode = process.waitFor()
            if (exitCode == 0 && bytes.isNotEmpty()) bytes else null
        }.onFailure { Log.e(TAG, "read failed path=$path", it) }.getOrNull()
    }

    fun readImages(candidate: MelodyImageCandidate): Map<PodImageResource, ByteArray> {
        // A 水月雨 picture is a single product shot used for every slot.
        if (candidate.boxPath == candidate.leftPath && candidate.boxPath == candidate.rightPath) {
            val bytes = readAnyImage(candidate.boxPath) ?: return emptyMap()
            return PodImageResource.entries.associateWith { bytes }
        }
        return mapOf(
            PodImageResource.BOX to candidate.boxPath,
            PodImageResource.LEFT to candidate.rightPath,
            PodImageResource.RIGHT to candidate.leftPath,
        ).mapNotNull { (slot, path) ->
            readMelodyImage(path)?.let { slot to it }
        }.toMap()
    }

    private fun String.shellQuote(): String = "'" + replace("'", "'\\''") + "'"
}
