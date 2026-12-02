package com.nanawwa.hybridpods.device

/**
 * Which ecosystem an earbud belongs to. The two are not just different vendors: they speak
 * entirely different wire protocols (GAIA v3/v4 for MOONDROP, OPOv1 for OPPO), so the
 * session layer picks a codec from this value rather than sniffing bytes.
 */
enum class PodVendor {
    /** MOONDROP / 水月雨 — Qualcomm GAIA over SPP or GATT. */
    MOONDROP,

    /** OPPO / OnePlus / realme Enco family — OPOv1 over RFCOMM. */
    OPPO,
}
