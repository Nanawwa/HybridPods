package com.nanawwa.hybridpods.peq

/**
 * Maps a MOONDROP earbud to its entry in the official tuning community.
 *
 * The community is keyed on a `productUuid`, not on the Bluetooth name or the GAIA model id,
 * so every supported model needs its own entry here. The uuids come from the official
 * catalogue and are stable; a model without one simply has no community presets, which the
 * UI reports rather than guessing at another model's list.
 */
object PeqCommunityCatalog {

    /**
     * A model that has a community presence.
     *
     * [matchNames] are lower-case, punctuation-stripped substrings of the Bluetooth name,
     * checked in order; the first entry that matches wins. They are deliberately permissive
     * because users rename their earbuds and the firmware reports different suffixes across
     * revisions ("MOONDROP EDGE 2" / "EDGE 2" / "EDGE-2").
     */
    data class Entry(
        val productUuid: String,
        val displayName: String,
        val matchNames: List<String>,
    )

    /** Longest name first so "EDGE 2" is tested before "EDGE". */
    private val ENTRIES: List<Entry> = listOf(
        Entry(
            productUuid = "6acdf4b2-1a95-4072-8505-02e6c4d1c929",
            displayName = "EDGE 2",
            matchNames = listOf("edge2", "edge 2", "羽翼2", "羽翼二代", "md-hp-033"),
        ),
        Entry(
            productUuid = "196a50a7-08ea-4b88-a672-325d5f874a77",
            displayName = "EDGE",
            matchNames = listOf("moondrop edge", "羽翼一代", "羽翼1"),
        ),
        Entry(
            productUuid = "6772a0d5-3f1c-4567-967a-210e61be2308",
            displayName = "CHU2 DSP",
            matchNames = listOf("chu2 dsp", "chu2", "竹2 dsp", "竹二"),
        ),
        Entry(
            productUuid = "7898e618-1559-4bf4-8edc-79924a796906",
            displayName = "MM3A",
            matchNames = listOf("mm3a"),
        ),
        Entry(
            productUuid = "069eed07-c968-427e-9243-32663ad6eb25",
            displayName = "DAWN PRO2",
            matchNames = listOf("dawn pro2", "dawnpro2"),
        ),
        Entry(
            productUuid = "22a34fac-c91d-465a-ad5c-1898c773fff6",
            displayName = "MOONRIVER 3",
            matchNames = listOf("moonriver 3", "moonriver3"),
        ),
        Entry(
            productUuid = "c0a224c7-b6e1-4245-9f30-7f5233e082a5",
            displayName = "AG Rays",
            matchNames = listOf("ag rays"),
        ),
        Entry(
            productUuid = "23d46ee2-3926-4c84-8b40-2fc6f08e12f0",
            displayName = "Rays",
            matchNames = listOf("moondrop rays"),
        ),
    )

    /** The community entry for [deviceName], or null when the model has no community list. */
    fun forDevice(deviceName: String?): Entry? {
        val name = normalize(deviceName) ?: return null
        return ENTRIES.firstOrNull { entry -> entry.matchNames.any { name.contains(normalize(it)!!) } }
    }

    fun all(): List<Entry> = ENTRIES

    private fun normalize(value: String?): String? {
        val trimmed = value?.trim()?.lowercase() ?: return null
        if (trimmed.isEmpty()) return null
        return trimmed.replace(Regex("[^a-z0-9\\u4e00-\\u9fff]"), "")
    }
}
