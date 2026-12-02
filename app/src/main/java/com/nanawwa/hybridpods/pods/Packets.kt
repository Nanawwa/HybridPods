package com.nanawwa.hybridpods.pods

/**
 * Earbud state vocabulary shared by the MOONDROP and OPPO stacks, the hooks and the UI.
 *
 * Nothing here talks to a device. The MOONDROP wire protocol lives in `device/protocol/`,
 * the OPPO one in [OppoPackets] (same package, ported from OppoPods); both map what a bud
 * reports onto these types so the rest of the module never has to know which vendor it is
 * talking to. The names still say "Oppo" in places because both predecessors used OPPO's
 * vocabulary as their common language.
 */

/**
 * ANC mode values as they appear on the OPPO wire (used in SET commands).
 * OPPO payload is 01 01 [value], except Adaptive which uses 01 01 00 08.
 */
object AncMode {
    const val OFF = 0x01
    const val NOISE_CANCELLATION = 0x02
    // ANC intensity payloads from OPPO captures: Smart/Light/Medium/Deep.
    const val NOISE_CANCELLATION_SMART = 0x80
    const val NOISE_CANCELLATION_LIGHT = 0x40
    const val NOISE_CANCELLATION_MEDIUM = 0x20
    const val NOISE_CANCELLATION_DEEP = 0x10
    const val TRANSPARENCY = 0x04
    const val ADAPTIVE_HIGH = 0x00
    const val ADAPTIVE_LOW = 0x08
}

/** ANC protocol implementation variant. */
enum class AncImplementation {
    /** Standard: 0x01=Off, 0x02=NC. */
    STANDARD,
    /** Compatible: 0x01=NC, 0x02=Off. Used by some older devices. */
    COMPATIBLE;
}

/** Noise control mode enum for UI. */
enum class NoiseControlMode {
    OFF,
    NOISE_CANCELLATION,
    NOISE_CANCELLATION_SMART,
    NOISE_CANCELLATION_LIGHT,
    NOISE_CANCELLATION_MEDIUM,
    NOISE_CANCELLATION_DEEP,
    ADAPTIVE,
    TRANSPARENCY
}

fun NoiseControlMode.isNoiseCancellation(): Boolean {
    return when (this) {
        // Every mode the single HyperOS "Noise cancellation" button stands for. The union
        // of both vendors' flavours: MOONDROP buds report plain and adaptive ANC, OPPO buds
        // report plain ANC and its smart / light / medium / deep intensity tiers.
        NoiseControlMode.NOISE_CANCELLATION,
        NoiseControlMode.ADAPTIVE,
        NoiseControlMode.NOISE_CANCELLATION_SMART,
        NoiseControlMode.NOISE_CANCELLATION_LIGHT,
        NoiseControlMode.NOISE_CANCELLATION_MEDIUM,
        NoiseControlMode.NOISE_CANCELLATION_DEEP,
        -> true
        else -> false
    }
}

/**
 * Single source of truth for the HyperOS "status" integer carried by
 * ACTION_PODS_ANC_CHANGED / ACTION_ANC_SELECT broadcasts.
 */
fun ancModeFromUiStatus(status: Int): NoiseControlMode = when (status) {
    1 -> NoiseControlMode.OFF
    2 -> NoiseControlMode.NOISE_CANCELLATION
    3 -> NoiseControlMode.TRANSPARENCY
    4 -> NoiseControlMode.ADAPTIVE
    5 -> NoiseControlMode.NOISE_CANCELLATION_SMART
    6 -> NoiseControlMode.NOISE_CANCELLATION_LIGHT
    7 -> NoiseControlMode.NOISE_CANCELLATION_MEDIUM
    8 -> NoiseControlMode.NOISE_CANCELLATION_DEEP
    else -> NoiseControlMode.OFF
}

fun NoiseControlMode.toUiStatus(): Int = when (this) {
    NoiseControlMode.OFF -> 1
    NoiseControlMode.NOISE_CANCELLATION -> 2
    NoiseControlMode.TRANSPARENCY -> 3
    NoiseControlMode.ADAPTIVE -> 4
    NoiseControlMode.NOISE_CANCELLATION_SMART -> 5
    NoiseControlMode.NOISE_CANCELLATION_LIGHT -> 6
    NoiseControlMode.NOISE_CANCELLATION_MEDIUM -> 7
    NoiseControlMode.NOISE_CANCELLATION_DEEP -> 8
}

/** Battery component index in response payload. */
object BatteryComponent {
    const val LEFT = 1
    const val RIGHT = 2
    const val CASE = 3
}

/** Wearing-detection component/status values in active reports. */
object WearComponent {
    const val LEFT = 1
    const val RIGHT = 2
    const val CASE = 3
}

enum class WearState(val value: Int) {
    DISCONNECTED(0x00),
    IN_CASE(0x04),
    REMOVED(0x05),
    WEARING(0x07);

    companion object {
        fun fromValue(value: Int): WearState? = entries.firstOrNull { it.value == value }
    }
}

data class WearStatus(
    val left: WearState? = null,
    val right: WearState? = null,
    val case: WearState? = null
)

/** Spatial audio mode values. */
object SpatialAudioMode {
    const val OFF = 0x00
    const val FIXED = 0x01
    const val HEAD_TRACKING = 0x02
}

/**
 * Master EQ preset IDs for OPPO Enco X3 ("大师调音" / Master Tuning).
 * Values are non-contiguous because other products in the same protocol family
 * use the missing slots (4..6).
 */
object EqPreset {
    const val AUTHENTIC = 0  // 至臻原音 (Authentic)
    const val DETAIL = 1     // 高清解析 (Detail)
    const val VOCAL = 2      // 纯享人声 (Vocal)
    const val BASS = 3       // 澎湃低音 (Bass)
    const val DYNAUDIO = 7   // 丹拿特调 (Dynaudio tuned)
    /** All supported presets, in UI display order. */
    val ALL: List<Int> = listOf(AUTHENTIC, DETAIL, VOCAL, BASS, DYNAUDIO)
}
