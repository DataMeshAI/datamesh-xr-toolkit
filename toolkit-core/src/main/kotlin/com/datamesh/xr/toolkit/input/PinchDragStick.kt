// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.math.inverseRotate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign

/**
 * Tuning for [PinchDragStick]. The defaults are starting points; tune them on your device.
 *
 * @property pinch the pinch thresholds.
 * @property adaptive the adaptive pinch release, or null (the default) for the plain hysteresis.
 * @property travelM how far the pinch must move from where it started for a full axis (1), metres.
 * @property deadZoneM moves shorter than this along an axis give 0, metres.
 * @property crossConeY suppresses the Y axis while the hand moves mostly along X: the Y dead zone grows to this times
 *   the X offset. 0 (the default) turns it off; 0.3 is a starting point.
 * @property crossConeX suppresses the X axis while the hand moves mostly along Y: the X dead zone grows to this times
 *   the Y offset. 0 (the default) turns it off; 0.45 is a starting point.
 * @property smoothingHz how quickly the offset follows the hand when it moves slowly (a low-pass corner frequency).
 * @property smoothingSpeedGain how much faster it follows when the hand moves fast: the corner frequency grows by this
 *   times the speed of the change.
 * @property openingFreezeSpeed fingers opening faster than this (metres per second) freeze the offset: the pinch point
 *   moves as the fingers part, which is not a drag.
 * @property openingFreezeMs the longest freeze; after it the offset follows again even while the fingers open.
 * @property lostGraceMs while the hand is lost for up to this long the stick stays active; after that it is released.
 */
public data class PinchDragStickConfig(
    val pinch: PinchConfig = PinchConfig(),
    val adaptive: AdaptivePinchRelease? = null,
    val travelM: Float = 0.06f,
    val deadZoneM: Float = 0.008f,
    val crossConeY: Float = 0f,
    val crossConeX: Float = 0f,
    val smoothingHz: Float = 6f,
    val smoothingSpeedGain: Float = 30f,
    val openingFreezeSpeed: Float = 0.08f,
    val openingFreezeMs: Long = 120,
    val lostGraceMs: Long = 300,
)

/**
 * What a [PinchDragStick] reports.
 *
 * @property active whether a stick is held (pinching, or briefly lost while pinching).
 * @property anchor where the pinch started (ActivitySpace), or null when not active.
 * @property offset the smoothed drag from [anchor] (ActivitySpace, metres); zero when not active.
 * @property axes the stick's axes, each -1..1, in the reference frame given to [PinchDragStick.update] (x right, y up,
 *   z toward the user); zero when not active or while the hand is lost.
 */
public data class StickState(val active: Boolean, val anchor: Vec3?, val offset: Vec3, val axes: Vec3)

/**
 * A virtual joystick made by pinching and dragging, for one hand (use one instance per hand). Pinch to set the stick's
 * centre where the pinch point is; moving the pinched hand away from it gives axes -1..1 per direction, with a dead
 * zone and full deflection at [PinchDragStickConfig.travelM]. Releasing the pinch recentres it.
 *
 * - The offset is smoothed, following faster when the hand moves fast.
 * - When the fingers open quickly (about to release), the offset holds still for up to
 *   [PinchDragStickConfig.openingFreezeMs], so the release does not kick the stick.
 * - Optional cross cones suppress one axis while the hand moves mostly along the other.
 * - With [followHand] on, a hand that overshoots full deflection takes the centre along, so moving back eases the stick
 *   at once.
 * - A short tracking loss (up to [PinchDragStickConfig.lostGraceMs]) keeps the stick; a longer one releases it, and a
 *   new stick then needs a new pinch.
 *
 * The axes are measured in a reference orientation the caller passes (for example the head's yaw), so "right" is the
 * user's right. All maths follows the conformance spec (version 1) in `conformance/README.md`, frame by frame. Time is
 * the caller's millisecond clock.
 *
 * @property config the tuning; may be replaced between updates.
 */
public class PinchDragStick(public var config: PinchDragStickConfig = PinchDragStickConfig()) {
    private val pinch = PinchRecognizer()
    private var active = false
    private var mustOpen = false
    private var anchor: Vec3? = null
    private var drag = Vec3.ZERO
    private var centerOffset = Vec3.ZERO
    private var lastGap = 0f
    private var opening = 0f
    private var frozenMs = 0L
    private var lastT = 0L
    private var hasLastT = false

    /**
     * Whether the stick's centre follows a hand that moves past full deflection. Off (the default), the centre stays where
     * the pinch started: a hand 12 cm out with a travel of 6 cm must come back 6 cm before the axis starts to fall. On, each
     * axis's centre trails the hand at [PinchDragStickConfig.travelM], so the axis falls as soon as the hand turns back.
     * The centre never passes the hand or the pinch start, so an axis changes sign only once the hand is back past where
     * the pinch started. Within the travel nothing changes. May be changed between updates.
     */
    public var followHand: Boolean = false

    /**
     * How far the centre has moved from [StickState.anchor] (ActivitySpace, metres): draw the stick at `anchor + center`.
     * Zero unless [followHand] is on and the hand has gone past full deflection.
     */
    public val center: Vec3 get() = centerOffset

    /** The smoothed opening speed of the fingers after the latest update, metres per second (for tests). */
    internal val openingSpeed: Float get() = opening

    /**
     * Feeds [hand]'s frame at [timeMs] and returns the stick. [frame] is the axes' reference orientation (only its
     * rotation is used): for example the head pose turned level.
     */
    public fun update(hand: HandFrame?, timeMs: Long, frame: Pose3 = Pose3()): StickState {
        val c = config
        val d = PinchRecognizer.gap(hand)
        val thumb = hand?.get(HandJoint.THUMB_TIP)?.position
        val index = hand?.get(HandJoint.INDEX_TIP)?.position
        if (d.isNaN() || thumb == null || index == null) {
            if (active && hasLastT && timeMs - lastT > c.lostGraceMs) release()
            return if (active) StickState(true, anchor, drag, Vec3.ZERO) else INACTIVE
        }
        val dt = if (hasLastT) timeMs - lastT else 0L
        lastT = timeMs; hasLastT = true
        val wasPinching = pinch.pinching
        val pinching = pinch.step(d, c.pinch, c.adaptive)
        val point = (thumb + index) * 0.5f
        val start = anchor
        if (!pinching) {
            active = false; mustOpen = false; anchor = null; drag = Vec3.ZERO; centerOffset = Vec3.ZERO
        } else if (!wasPinching && !mustOpen && !active) {
            active = true; anchor = point; drag = Vec3.ZERO; centerOffset = Vec3.ZERO; lastGap = d; opening = 0f; frozenMs = 0
        } else if (active && dt > 0 && start != null) {
            opening += ((d - lastGap) / (dt / 1000f) - opening) * blend(12f, dt)
            lastGap = d
            frozenMs = if (opening > c.openingFreezeSpeed) frozenMs + dt else 0
            if (frozenMs == 0L || frozenMs >= c.openingFreezeMs) {
                val change = (point - start) - drag
                val speed = change.length * c.smoothingHz * 2f * PI.toFloat()
                drag += change * blend(c.smoothingHz + c.smoothingSpeedGain * speed, dt)
            }
        }
        val a = anchor
        if (!active || a == null) return INACTIVE
        val local = frame.rotation.inverseRotate(drag)
        if (followHand) return StickState(true, a, drag, followedAxes(local, frame, c))
        centerOffset = Vec3.ZERO
        val axes = Vec3(
            shape(local.x, maxOf(c.deadZoneM, c.crossConeX * abs(local.y)), c.travelM),
            shape(local.y, maxOf(c.deadZoneM, c.crossConeY * abs(local.x)), c.travelM),
            shape(local.z, c.deadZoneM, c.travelM),
        )
        return StickState(true, a, drag, axes)
    }

    /** Moves the centre after the hand at [local] (the drag in [frame]) and measures the axes from it. */
    private fun followedAxes(local: Vec3, frame: Pose3, c: PinchDragStickConfig): Vec3 {
        val old = frame.rotation.inverseRotate(centerOffset)
        val moved = Vec3(follow(old.x, local.x, c.travelM), follow(old.y, local.y, c.travelM), follow(old.z, local.z, c.travelM))
        centerOffset = frame.rotation.rotate(moved)
        val rest = local - moved
        // The cones compare the hand's own path, so each shrinks with what is left of its axis's drag.
        return Vec3(
            shape(rest.x, maxOf(c.deadZoneM, c.crossConeX * abs(local.y) * remaining(rest.x, local.x)), c.travelM),
            shape(rest.y, maxOf(c.deadZoneM, c.crossConeY * abs(local.x) * remaining(rest.y, local.y)), c.travelM),
            shape(rest.z, c.deadZoneM, c.travelM),
        )
    }

    /**
     * Ends the stick now (for example when the app pauses). If the hand is still pinching, a new stick starts only after
     * the pinch has ended.
     */
    public fun release() {
        active = false; anchor = null; drag = Vec3.ZERO; centerOffset = Vec3.ZERO; mustOpen = pinch.pinching
    }

    internal companion object {
        /** The result while no stick is active (immutable, so one instance serves every frame). */
        private val INACTIVE = StickState(false, null, Vec3.ZERO, Vec3.ZERO)

        /** The fraction an exponential low-pass at [hz] moves in [dtMs]. */
        fun blend(hz: Float, dtMs: Long): Float = 1f - exp(-2f * PI.toFloat() * hz * dtMs / 1000f)

        /** One axis's centre: at most [travel] from [hand], and between the pinch start (0) and [hand]. */
        fun follow(center: Float, hand: Float, travel: Float): Float =
            center.coerceIn(hand - travel, hand + travel).coerceIn(minOf(0f, hand), maxOf(0f, hand))

        /** The share of the drag [hand] that is left as [rest] once the centre has moved. */
        fun remaining(rest: Float, hand: Float): Float = if (hand == 0f) 1f else rest / hand

        /** One axis: 0 inside [dead], then linear to ±1 at [travel]. */
        fun shape(v: Float, dead: Float, travel: Float): Float =
            sign(v) * ((abs(v) - dead) / maxOf(travel - dead, 0.01f)).coerceIn(0f, 1f)
    }
}
