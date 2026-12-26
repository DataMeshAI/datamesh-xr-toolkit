// Copyright 2026 The DataMesh XR Toolkit Authors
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
 * Thumb-to-index pinch for one hand, with hysteresis. Use one instance per hand. An untracked or missing hand ends the
 * pinch. Not yet wired into a component (far pinch is on the roadmap).
 *
 * Follows MRTK3's distance-based pinch with separate start and release thresholds.
 *
 * @param config the thresholds.
 */
public class PinchRecognizer(private val config: PinchConfig = PinchConfig()) {
    /** Whether the hand is pinching after the latest [update]. */
    public var pinching: Boolean = false
        private set

    /** Feeds [hand]'s latest frame and returns the pinch state after it. */
    public fun update(hand: HandFrame?): Boolean {
        val d = distance(hand)
        pinching = when {
            d == null -> false
            pinching -> d <= config.releaseM
            else -> d < config.pinchM
        }
        return pinching
    }

    /** Pinch geometry helpers. */
    public companion object {
        /** Thumb tip to index tip in metres, or null when the hand is not tracked. */
        public fun distance(hand: HandFrame?): Float? {
            if (hand == null || !hand.tracked) return null
            val thumb = hand[HandJoint.THUMB_TIP] ?: return null
            val index = hand[HandJoint.INDEX_TIP] ?: return null
            return thumb.position.distanceTo(index.position)
        }
    }
}
