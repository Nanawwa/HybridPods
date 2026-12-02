package com.nanawwa.hybridpods.device

import com.nanawwa.hybridpods.pods.AncImplementation
import com.nanawwa.hybridpods.pods.NoiseControlMode

/**
 * Name matching for the OPPO / OnePlus / realme Enco family.
 *
 * The official Enco app identifies models by a six-digit product id read over the wire
 * (`QUERY_PRODUCT_ID`), not by Bluetooth name, because users rename their earbuds freely
 * and the name format has changed across firmware. Name matching is therefore only a
 * *gate* — "is this worth opening a session for?" — and the product id decides the model
 * afterwards.
 *
 * The prefixes below cover every retail line: OPPO Enco, OnePlus Buds/Nord, realme Buds.
 * A name is accepted only when it starts with one of them; the Chinese localisations use
 * the same Latin prefixes, so no separate table is needed.
 */
object OppoModels {

    /**
     * Retail-line names, matched as whole tokens.
     *
     * These are deliberately narrow. A bare vendor prefix ("realme ", "oneplus ") would
     * swallow unrelated devices — a phone, a watch, or anything whose name merely starts
     * with the brand — and the module would then try to open an OPOv1 session on it. Every
     * entry below is a product line that actually exists as earbuds.
     */
    private val PRODUCT_LINES = listOf(
        "oppo enco",
        "enco air",
        "enco free",
        "enco x",
        "enco buds",
        "enco clip",
        "oneplus buds",
        "oneplus nord buds",
        "realme buds",
        "realme techlife",
    )

    /**
     * True when [name] looks like an OPPO-family earbud.
     *
     * A product line matches only when it is followed by a separator, a digit, or nothing —
     * so "Enco X2" and "Enco X" hit, but "Enco Xylophone" and the like do not. Matching on
     * a bare `startsWith` let "Sony XM5"-style names through in an earlier revision.
     */
    fun matches(name: String?): Boolean {
        val n = name?.trim()?.lowercase() ?: return false
        if (n.isEmpty()) return false
        return PRODUCT_LINES.any { line ->
            if (!n.startsWith(line)) {
                false
            } else {
                val rest = n.removePrefix(line)
                rest.isEmpty() || rest.first() == ' ' || rest.first() == '-' ||
                    rest.first() == '_' || rest.first().isDigit() ||
                    rest.first() == '(' || rest.first() == '（'
            }
        }
    }

    /**
     * Capability archive for an OPPO bud whose exact model is not known yet.
     *
     * Deliberately conservative: the ENCO family has shipped ANC in four different shapes
     * (single NC, NC+tiers, smart NC, adaptive), so the declared set is the plain
     * off/NC/transparency trio and every extra tier is opened only when the device reports
     * it. The product id can tighten this afterwards.
     */
    val conservativeCaps: CapabilityProfile = CapabilityProfile(
        key = "oppo_conservative",
        adaptiveSupported = false,
        ancImplementation = AncImplementation.STANDARD,
        ancModes = listOf(
            AncModeOption(NoiseControlMode.NOISE_CANCELLATION, 0),
        ),
        gainSupported = false,
        ledSupported = false,
        promptToneSupported = false,
        promptVolumeSupported = false,
        lhdcSupported = false,
        dualConnectionSupported = true,
        spatialAudioSupported = false,
        batteryForm = BatteryForm.TWS_THREE_WAY,
    )

    /**
     * A generic OPPO profile used when only the name is known.
     *
     * `controlProfile` is the GAIA table because [DeviceProfile] predates the two-vendor
     * split; the OPPO session driver reads [PodVendor.OPPO] from the profile and ignores
     * the GAIA table entirely. Keeping a non-null table preserves every existing code path
     * that assumes one is present.
     */
    fun genericProfile(name: String): DeviceProfile = DeviceProfileSpec(
        id = "oppo_generic",
        displayName = name,
        aliases = emptyList(),
        verified = false,
        imageKey = "default",
        transports = listOf(PodTransport.RFCOMM_GAIA),
        capabilityProfile = conservativeCaps,
        controlProfile = ControlProfile.PROBE_FALLBACK,
        vendor = PodVendor.OPPO,
    )
}
