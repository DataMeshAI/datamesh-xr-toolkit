// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.tan

/**
 * Thresholds for [ConstantViewSize]. Starting points to tune on a device.
 *
 * @property referenceDistanceM at this distance from the eye the content has its authored size (scale 1), metres.
 *   Farther away it grows, closer it shrinks, so its angular size stays the same. See [ConstantViewSize.referenceDistance]
 *   to derive it from an angular size.
 * @property minScale the scale never goes below this (content close to the eye stays legible).
 * @property maxScale the scale never goes above this (far content does not fill the room).
 * @property halfLifeMs smoothing: the gap to the target scale halves every this many milliseconds; 0 follows at once.
 */
public data class ConstantViewSizeConfig(
    val referenceDistanceM: Float = 1f,
    val minScale: Float = 0.5f,
    val maxScale: Float = 4f,
    val halfLifeMs: Float = 100f,
)

/**
 * Keeps content the same apparent (angular) size wherever it is: its scale grows in proportion to its distance from the
 * eye, within [ConstantViewSizeConfig.minScale] .. [ConstantViewSizeConfig.maxScale]. Use it for labels, tooltips and
 * cursors that must stay readable as they move away. The concept matches MRTK3's ConstantViewSize solver; the rules
 * here are this toolkit's own.
 *
 * Pure maths on a caller's clock: call [update] once per frame with the eye and the content's position, then apply
 * [scale] to the content (for example `entity.setScale(scale)`).
 *
 * Panels the system moves: Jetpack XR can scale those itself as they are moved nearer or farther (SceneCore
 * `MovableComponent.createSystemMovable(session, scaleInZ = true)`; Compose for XR's anchorable panels scale with
 * distance on their own). Use this class for 3D entities, custom-drawn content, and content the app moves itself. See
 * docs/solvers.md.
 *
 * @property config the thresholds.
 */
public class ConstantViewSize(public var config: ConstantViewSizeConfig = ConstantViewSizeConfig()) {
    /** The smoothed scale after the last [update], or 1 before the first. */
    public var scale: Float = 1f
        private set

    private var lastMs: Long? = null

    /**
     * Advances to [nowMs] with the eye at [eye] and the content at [position]; returns the smoothed scale. The first
     * call (and the first after [reset]) jumps straight to the target.
     */
    public fun update(eye: Vec3, position: Vec3, nowMs: Long): Float {
        val target = targetScale(position.distanceTo(eye), config)
        val last = lastMs
        lastMs = nowMs
        if (last == null || config.halfLifeMs <= 0f) {
            scale = target
            return scale
        }
        val dt = (nowMs - last).coerceAtLeast(0L)
        val k = 1f - exp(-ln(2f) * dt / config.halfLifeMs)
        scale += (target - scale) * k
        return scale
    }

    /** Forgets the smoothing state: the next [update] jumps to its target. */
    public fun reset() {
        lastMs = null
        scale = 1f
    }

    /** Pure helpers. */
    public companion object {
        /** The unsmoothed scale at [distanceM] from the eye: proportional to distance, clamped. */
        public fun targetScale(distanceM: Float, config: ConstantViewSizeConfig = ConstantViewSizeConfig()): Float {
            val ref = config.referenceDistanceM.coerceAtLeast(1e-4f)
            return (distanceM.coerceAtLeast(0f) / ref).coerceIn(config.minScale, config.maxScale)
        }

        /**
         * The distance at which content [sizeM] across subtends [angleDeg] at its authored size: pass it as
         * [ConstantViewSizeConfig.referenceDistanceM] to keep that content at that angular size.
         */
        public fun referenceDistance(sizeM: Float, angleDeg: Float): Float =
            sizeM / (2f * tan(CardPlacement.rad(angleDeg.coerceIn(0.01f, 179f)) / 2f))
    }
}
