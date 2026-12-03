package com.nanawwa.hybridpods.peq

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Read-only client for MOONDROP's public tuning community.
 *
 * The service exposes two unauthenticated GET endpoints and a file host:
 *
 * - `GET {api}/peq-configs/all?productUuid=&pageIndex=&pageSize=&title=` — a page of presets
 * - `GET {api}/peq-configs/{uuid}` — one preset's metadata
 * - `GET {cdn}/{file}` — the preset itself, a JSON array of band rows
 *
 * A band row is `{"frequency":"60","q":"0.3","gain":"1.5","filter":"0"}` with every field a
 * *string*, so nothing here trusts types: each value goes through [toDoubleOrNull].
 *
 * Everything is nullable/`Result`-shaped because the service is third-party: a firmware
 * release or a CDN change must degrade to "no presets right now", never to a crash in the
 * hooked app.
 */
object PeqCommunityClient {

    private const val TAG = "HybridPods-PeqCommunity"
    private const val API_BASE = "https://cdn-service.moondroplab.tech/api/v1/"
    private const val CDN_BASE = "https://cdn.moondroplab.tech/"
    private const val API_HOST = "cdn-service.moondroplab.tech"
    private const val CDN_HOST = "cdn.moondroplab.tech"

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 12_000
    private const val MAX_METADATA_BYTES = 2_000_000
    private const val MAX_PRESET_BYTES = 256_000

    /** One preset as the community lists it. */
    data class Summary(
        val uuid: String,
        val title: String,
        val author: String,
        val downloads: Int,
        val file: String,
        val type: String,
        val isFeatured: Boolean,
        val description: String,
    ) {
        val badge: String get() = when {
            isFeatured -> "精选"
            type.equals("OFFICIAL", ignoreCase = true) -> "官方"
            type.equals("STAR", ignoreCase = true) -> "星标"
            else -> ""
        }
    }

    data class Page(val presets: List<Summary>, val total: Int)

    /**
     * Fetches one page of the community list for [productUuid], newest first as the service
     * orders it. [query] filters by title server-side.
     */
    suspend fun list(
        productUuid: String,
        pageIndex: Int = 1,
        pageSize: Int = 40,
        query: String = "",
    ): Result<Page> = withContext(Dispatchers.IO) {
        runCatching {
            val params = buildString {
                append("peq-configs/all?productUuid=").append(urlEncode(productUuid))
                append("&pageIndex=").append(pageIndex)
                append("&pageSize=").append(pageSize)
                if (query.isNotBlank()) append("&title=").append(urlEncode(query.trim()))
            }
            val body = get(API_BASE + params, API_HOST, MAX_METADATA_BYTES)
                ?: throw IOException("community list unavailable")
            val root = JSONObject(body)
            if (root.optInt("code", -1) != 0) {
                throw IOException(root.optString("message", "community returned code ${root.optInt("code")}"))
            }
            val data = root.optJSONObject("data") ?: JSONObject()
            val array = data.optJSONArray("list") ?: JSONArray()
            val presets = (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let(::parseSummary)
            }
            Page(presets, data.optInt("total", presets.size))
        }.onFailure { Log.w(TAG, "list failed: ${it.message}") }
    }

    /**
     * Downloads and decodes one preset's bands.
     *
     * Returns [PeqPreset] with the community's own frequency / Q / gain values; the editor
     * decides how to apply them to a device with a different band count.
     */
    suspend fun fetchPreset(summary: Summary): Result<PeqPreset> = withContext(Dispatchers.IO) {
        runCatching {
            if (summary.file.isBlank()) throw IOException("preset has no file")
            val raw = get(CDN_BASE + summary.file.trimStart('/'), CDN_HOST, MAX_PRESET_BYTES)
                ?: throw IOException("preset file unavailable")
            val rows = JSONArray(raw)
            val bands = mutableListOf<PeqBandValue>()
            for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                val frequency = row.optString("frequency").toDoubleOrNull()?.toInt() ?: continue
                val q = row.optString("q").toDoubleOrNull() ?: 1.0
                val gain = row.optString("gain").toDoubleOrNull() ?: 0.0
                val filter = row.optString("filter").toIntOrNull() ?: 0
                bands += PeqBandValue(
                    frequencyHz = frequency.coerceIn(20, 20_000),
                    q = q.coerceIn(0.1, 10.0),
                    gainDb = gain.coerceIn(-24.0, 24.0),
                    filter = filter,
                )
            }
            if (bands.isEmpty()) throw IOException("preset had no usable bands")
            PeqPreset(
                title = summary.title,
                author = summary.author,
                sourceUuid = summary.uuid,
                bands = bands.take(MAX_BANDS),
            )
        }.onFailure { Log.w(TAG, "fetchPreset failed: ${it.message}") }
    }

    private fun parseSummary(json: JSONObject): Summary? {
        val uuid = json.optString("uuid").takeIf { it.isNotBlank() } ?: return null
        return Summary(
            uuid = uuid,
            title = json.optString("title").ifBlank { "未命名" },
            author = json.optString("username").ifBlank { "匿名" },
            downloads = json.optString("downloadcount").toIntOrNull() ?: 0,
            file = json.optString("file"),
            type = json.optString("type"),
            isFeatured = json.optBoolean("isFeatured", false),
            description = json.optString("desc"),
        )
    }

    private fun get(url: String, expectedHost: String, limit: Int): String? {
        var connection: HttpURLConnection? = null
        return try {
            val parsed = URL(url)
            // The host check keeps a redirected or tampered URL from turning this into an
            // arbitrary-request primitive inside the hooked process.
            if (!parsed.protocol.equals("https", ignoreCase = true) || parsed.host != expectedHost) {
                return null
            }
            connection = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("accept", "application/json, text/plain, */*")
                setRequestProperty("user-agent", "HybridPods/${android.os.Build.VERSION.RELEASE}")
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                Log.w(TAG, "HTTP $code for $url")
                return null
            }
            val bytes = connection.inputStream.use { input ->
                val buffer = ByteArray(16_384)
                val out = java.io.ByteArrayOutputStream()
                while (out.size() < limit) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
            bytes.toString(StandardCharsets.UTF_8)
        } catch (error: Exception) {
            Log.w(TAG, "GET failed: ${error.message}")
            null
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun urlEncode(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8")

    private const val MAX_BANDS = 10
}
