package com.nanawwa.hybridpods.peq

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * One band as it travels between the community, the editor and the firmware.
 *
 * Deliberately float-based here and *not* the protocol's [com.nanawwa.hybridpods.device.protocol.PeqBand]:
 * this type is the user-facing value (what a person types or a preset file contains), and the
 * editor converts it to the protocol's fixed-point form exactly once, at the write step. The
 * protocol type stays the source of truth for round-tripping a device read-back.
 */
@Serializable
data class PeqBandValue(
    val frequencyHz: Int,
    val q: Double,
    val gainDb: Double,
    val filter: Int = 0,
)

/** A preset: either a community one the user is previewing, or a local favourite. */
@Serializable
data class PeqPreset(
    val title: String,
    val author: String = "",
    /** The community uuid this came from, or null when the user built it by hand. */
    val sourceUuid: String? = null,
    val bands: List<PeqBandValue> = emptyList(),
    /** Pre-gain in dB. MOONDROP's EDGE line has no pre-gain stage, so this stays 0 there. */
    val preGainDb: Double = 0.0,
    /** Epoch millis; set when saved as a favourite. Zero for a fresh community download. */
    val savedAt: Long = 0L,
) {
    val summaryLine: String
        get() = buildString {
            if (author.isNotBlank()) append(author)
            if (bands.isNotEmpty()) {
                if (isNotEmpty()) append(" · ")
                append("${bands.size} 段")
            }
        }
}

/**
 * The user's own EQ library, stored locally so it works with no network.
 *
 * A favourite keeps the full band values rather than a reference to the community uuid: the
 * community can delete a preset, and a reference would then resolve to nothing. The uuid is
 * still recorded so a saved preset can show where it came from.
 */
class PeqFavoriteStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): List<PeqPreset> {
        val raw = prefs.getString(KEY_FAVORITES, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(PeqPreset.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    /** Adds [preset] under [title], replacing an entry with the same title. Returns the new list. */
    fun save(preset: PeqPreset, title: String? = null): List<PeqPreset> {
        val name = (title ?: preset.title).trim().ifEmpty { "未命名" }
        val entry = preset.copy(title = name, savedAt = System.currentTimeMillis())
        val updated = buildList {
            add(entry)
            addAll(load().filterNot { it.title.equals(name, ignoreCase = true) })
        }
        write(updated)
        return updated
    }

    fun rename(oldTitle: String, newTitle: String): List<PeqPreset> {
        val name = newTitle.trim().ifEmpty { return load() }
        val updated = load().map {
            if (it.title.equals(oldTitle, ignoreCase = true)) it.copy(title = name) else it
        }
        write(updated)
        return updated
    }

    fun delete(title: String): List<PeqPreset> {
        val updated = load().filterNot { it.title.equals(title, ignoreCase = true) }
        write(updated)
        return updated
    }

    private fun write(entries: List<PeqPreset>) {
        prefs.edit()
            .putString(KEY_FAVORITES, json.encodeToString(ListSerializer(PeqPreset.serializer()), entries))
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "hybridpods_peq"
        const val KEY_FAVORITES = "peq_favorites"

        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
