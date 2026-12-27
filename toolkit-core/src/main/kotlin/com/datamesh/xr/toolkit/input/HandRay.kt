// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.pow

/**
 * Tuning for [HandRay]. The ray starts at the index knuckle and points away from a pivot near the shoulder. The pivot
 * is placed in the HEAD frame (x right, y up, -z ahead, metres) and moves a little with the hand, after MRTK3's hand
 * ray: `x = clamp(pivotBaseX + pivotGainX * hand.x, pivotMinX, pivotMaxX)` (mirrored for the left hand),
 * `y = clamp(pivotBaseY + min(pivotGainY * hand.y, 0), pivotMinY, pivotMaxY)`, `z = -pivotAheadM`. Defaults are
 * MRTK3's; tune them on your device.
 *
 * @property pivotBaseX the pivot's sideways offset before the hand's contribution (right hand), metres.
 * @property pivotGainX how much of the hand's sideways position the pivot follows.
 * @property pivotMinX the pivot's least sideways offset (right hand), metres.
 * @property pivotMaxX the pivot's greatest sideways offset (right hand), metres.
 * @property pivotBaseY the pivot's height below the eye before the hand's contribution, metres (negative = below).
 * @property pivotGainY how much of the hand's height below the eye the pivot follows.
 * @property pivotMinY the pivot's lowest height, metres.
 * @property pivotMaxY the pivot's highest height, metres.
 * @property pivotAheadM how far ahead of the eye the pivot sits, metres.
 * @property palmTowardHeadMax no ray while the palm faces the user more than this (dot of the palm normal and the
 *   head's backward direction; negative disables the check). Keeps the palm-up hand (the hand menu) from pointing.
 * @property palmUpMax no ray while the palm faces up more than this (dot with world up; negative disables the check).
 * @property smoothingHalfLifeMs how quickly the smoothed ray follows the hand: after this long it has moved half of
 *   the way. 0 turns smoothing off.
 */
public data class HandRayConfig(
    val pivotBaseX: Float = 0.03f,
    val pivotGainX: Float = 0.65f,
    val pivotMinX: Float = 0.08f,
    val pivotMaxX: Float = 0.15f,
    val pivotBaseY: Float = -0.1f,
    val pivotGainY: Float = 0.65f,
    val pivotMinY: Float = -0.6f,
    val pivotMaxY: Float = -0.2f,
    val pivotAheadM: Float = 0.08f,
    val palmTowardHeadMax: Float = 0.5f,
    val palmUpMax: Float = 0.8f,
    val smoothingHalfLifeMs: Long = 10L,
)

/**
 * A far-pointing ray for one hand (use one instance per hand): from the index knuckle, along the line from an estimated
 * shoulder pivot through the knuckle, so it stays steady while the fingers pinch. [update] smooths it over time
 * ([HandRayConfig.smoothingHalfLifeMs]); [compute] is the raw, stateless ray.
 *
 * Follows MRTK3's hand ray (knuckle origin, dynamic shoulder pivot, hidden while the palm faces the eye or up).
 *
 * @param config the pivot and smoothing.
 */
public class HandRay(private val config: HandRayConfig = HandRayConfig()) {
    private var origin: Vec3? = null
    private var direction: Vec3? = null
    private var lastMs = 0L

    /** The smoothed ray after the latest [update], or null. */
    public var ray: Ray3? = null
        private set

    /**
     * Feeds [hand] and the [head] pose at [timeMs] and returns the smoothed ray, or null when the hand is untracked,
     * there is no head pose, or the palm faces the eye or up (then the smoothing restarts).
     */
    public fun update(hand: HandFrame?, head: Pose3?, timeMs: Long): Ray3? {
        val raw = compute(hand, head, config)
        if (raw == null) { reset(); return null }
        val o = origin; val d = direction
        if (o == null || d == null || config.smoothingHalfLifeMs <= 0) {
            origin = raw.origin; direction = raw.direction
        } else {
            val dt = (timeMs - lastMs).coerceIn(0L, 200L)
            val keep = 0.5.pow(dt.toDouble() / config.smoothingHalfLifeMs).toFloat()
            origin = raw.origin + (o - raw.origin) * keep
            direction = (raw.direction + (d - raw.direction) * keep).normalized().takeIf { it != Vec3.ZERO } ?: raw.direction
        }
        lastMs = timeMs
        return Ray3(origin!!, direction!!).also { ray = it }
    }

    /** Forgets the smoothing state. */
    public fun reset() { origin = null; direction = null; ray = null }

    /** Stateless hand-ray geometry. */
    public companion object {
        /** The ray's origin for [hand]: the index knuckle (INDEX_PROXIMAL), else the palm, or null when untracked. */
        public fun origin(hand: HandFrame?): Vec3? {
            if (hand == null || !hand.tracked) return null
            return (hand[HandJoint.INDEX_PROXIMAL] ?: hand[HandJoint.PALM])?.position
        }

        /** The shoulder pivot (ActivitySpace) for [side]'s hand with its knuckle at [origin], given the [head] pose. */
        public fun pivot(origin: Vec3, head: Pose3, side: HandSide, config: HandRayConfig = HandRayConfig()): Vec3 {
            val h = head.inverseTransformPoint(origin)
            val y = (config.pivotBaseY + minOf(config.pivotGainY * h.y, 0f)).coerceIn(config.pivotMinY, config.pivotMaxY)
            val x = if (side == HandSide.RIGHT) (config.pivotBaseX + config.pivotGainX * h.x).coerceIn(config.pivotMinX, config.pivotMaxX)
            else (-config.pivotBaseX + config.pivotGainX * h.x).coerceIn(-config.pivotMaxX, -config.pivotMinX)
            return head.transformPoint(Vec3(x, y, -config.pivotAheadM))
        }

        /**
         * Whether [hand]'s palm is turned so that it should not point: facing back toward the [head] or facing up, beyond
         * [HandRayConfig.palmTowardHeadMax] / [HandRayConfig.palmUpMax]. False when the palm joint is missing.
         */
        public fun palmBlocks(hand: HandFrame, head: Pose3, config: HandRayConfig = HandRayConfig()): Boolean {
            val palm = hand[HandJoint.PALM] ?: return false
            // The palm faces -Y of the PALM joint (see Hands.kt): normal = -up. Written without the negated temporaries:
            // (-up) . (-forward) is up . forward, and (-up) . UP is -up.y.
            val up = palm.up
            if (config.palmTowardHeadMax >= 0f && (up dot head.forward) > config.palmTowardHeadMax) return true
            if (config.palmUpMax >= 0f && -up.y > config.palmUpMax) return true
            return false
        }

        /** The raw (unsmoothed) ray for [hand] given the [head] pose, or null (see [HandRay.update]). */
        public fun compute(hand: HandFrame?, head: Pose3?, config: HandRayConfig = HandRayConfig()): Ray3? {
            val o = origin(hand) ?: return null
            if (head == null || palmBlocks(hand!!, head, config)) return null
            val d = (o - pivot(o, head, hand.side, config)).normalized()
            if (d == Vec3.ZERO) return null
            return Ray3(o, d)
        }
    }
}
