package com.nanawwa.hybridpods.pods.oppo

import com.nanawwa.hybridpods.pods.NoiseControlMode

/**
 * Decoded OPPO reply, in the same shape the GAIA side produces so the session layer can
 * treat both vendors identically.
 *
 * The OPPO protocol carries battery as `(component, value)` pairs where bit 7 of the value
 * is the charging flag and the low 7 bits are the level; ANC arrives either as a reply to
 * an explicit query or as an unsolicited push, and both use the same payload layout.
 */
sealed interface OppoReport {

    /** One battery cell; [charging] is bit 7 of the wire value. */
    data class Cell(val level: Int, val charging: Boolean)

    /**
     * Battery levels by component. A component that the reply did not mention is null and
     * the caller keeps its previous value, exactly like the GAIA three-way battery.
     */
    data class Battery(val left: Cell?, val right: Cell?, val case: Cell?) : OppoReport

    /** Current ANC mode as a shared [NoiseControlMode]. */
    data class Anc(val mode: NoiseControlMode, val raw: Int) : OppoReport

    /** Whether a feature switch (game mode / Hi-Res / dual connection) is on. */
    data class Feature(val featureId: Int, val enabled: Boolean) : OppoReport

    /** Six-digit product id, used to look the model up in the catalogue. */
    data class ProductId(val value: String) : OppoReport

    /** Spatial audio mode: 0 off / 1 fixed / 2 head tracking. */
    data class SpatialAudio(val mode: Int) : OppoReport

    /** A frame that parsed structurally but carries nothing this build consumes. */
    data class Ignored(val command: Int) : OppoReport
}
