// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

package com.datamesh.xr.toolkit.input

/**
 * Tuning for [PinchRecognizer]: a pinch starts when the thumb and index tips come within [pinchM] and ends when they
 * part beyond [releaseM]. The gap between the two keeps a trembling pinch from chattering.
 *
 * @property pinchM start distance, metres.
 * @property releaseM release distance, metres; larger than [pinchM].
 */
public data class PinchConfig(val pinchM: Float = 0.02f, val releaseM: Float = 0.035f)

/**
 * Optional adaptive release for [PinchRecognizer]: while pinching, the release distance follows the closest the fingers
 * came, so a light pinch (fingers never fully closed) ends as soon as they open by [openM], instead of only beyond
 * [PinchConfig.releaseM]. The release distance is `closest + openM`, kept between `pinchM + minAboveStartM` and
 * `releaseM`. Off unless you pass it; compare it with the plain hysteresis on your device before switching.
 *
 * @property openM how far the fingers must open from their closest, metres.
 * @property minAboveStartM the release distance stays at least this far above [PinchConfig.pinchM], metres.
 */
public data class AdaptivePinchRelease(val openM: Float = 0.015f, val minAboveStartM: Float = 0.003f)

/**
 * Thumb-to-index pinch for one hand, with hysteresis. Use one instance per hand. An untracked or missing hand ends the
 * pinch. [FarPointer] uses it to select with a hand ray.
 *
 * Follows MRTK3's distance-based pinch with separate start and release thresholds. The secondary constructor adds an
 * [AdaptivePinchRelease].
 *
 * @param config the thresholds.
 */
public class PinchRecognizer(private val config: PinchConfig = PinchConfig()) {
    private var adaptive: AdaptivePinchRelease? = null
    private var closest = 0f

    /** A recognizer with [config] and, when not null, the [adaptive] release. */
    public constructor(config: PinchConfig, adaptive: AdaptivePinchRelease?) : this(config) { this.adaptive = adaptive }

    /** Whether the hand is pinching after the latest [update]. */
    public var pinching: Boolean = false
        private set

    /** Feeds [hand]'s latest frame and returns the pinch state after it. */
    public fun update(hand: HandFrame?): Boolean = step(gap(hand), config, adaptive)

    /** Feeds the pinch gap [d] (null: not tracked) with the given thresholds. Lets owners whose config changes reuse one recognizer. */
    internal fun step(d: Float?, config: PinchConfig, adaptive: AdaptivePinchRelease?): Boolean =
        step(d ?: Float.NaN, config, adaptive)

    /** [step] with the gap unboxed: NaN means not tracked. */
    internal fun step(d: Float, config: PinchConfig, adaptive: AdaptivePinchRelease?): Boolean {
        pinching = when {
            d.isNaN() -> false
            pinching -> { closest = minOf(closest, d); d <= releaseLimit(config, adaptive) }
            else -> (d < config.pinchM).also { if (it) closest = d }
        }
        return pinching
    }

    /** The release distance right now (spec 1): `releaseM`, or the adaptive limit. */
    internal fun releaseLimit(config: PinchConfig, adaptive: AdaptivePinchRelease?): Float {
        if (adaptive == null) return config.releaseM
        // clamp(closest + openM, pinchM + minAboveStartM, releaseM), written out so that a low bound above the high
        // one gives releaseM instead of throwing.
        return minOf(maxOf(closest + adaptive.openM, config.pinchM + adaptive.minAboveStartM), config.releaseM)
    }

    /** Pinch geometry helpers. */
    public companion object {
        /** Thumb tip to index tip in metres, or null when the hand is not tracked. */
        public fun distance(hand: HandFrame?): Float? = gap(hand).takeUnless { it.isNaN() }

        /** [distance] without boxing: NaN when the hand is not tracked. */
        internal fun gap(hand: HandFrame?): Float {
            if (hand == null || !hand.tracked) return Float.NaN
            val thumb = hand[HandJoint.THUMB_TIP] ?: return Float.NaN
            val index = hand[HandJoint.INDEX_TIP] ?: return Float.NaN
            return thumb.position.distanceTo(index.position)
        }
    }
}
