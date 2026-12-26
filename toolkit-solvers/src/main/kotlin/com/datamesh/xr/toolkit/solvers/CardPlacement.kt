// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tan

/**
 * Head follow for a card (a slate) in front of the wearer: where it goes and when it moves. The concept matches
 * MRTK3's Follow solver; the rules here are this toolkit's own.
 *
 * Pure maths in metres, free of the XR libraries so it is unit-tested. Frames are Android XR's: right-handed, +Y up,
 * -Z ahead. Every placement is yaw-only: the card turns with the wearer's heading (the head's forward vector projected
 * on the floor), never with pitch or roll, and its height comes from the standing eye height, not from where the
 * wearer looks.
 */
public object CardPlacement {
    /** The card centre's distance from the eye (Android XR spatial UI guidance: 1.75 m). */
    public const val DistanceM: Float = 1.75f

    /** The shortest distance a card may be placed at by hand (drag, debug setting). */
    public const val MinDistanceM: Float = 1.5f

    /** The longest distance a card may be placed at by hand. */
    public const val MaxDistanceM: Float = 2.0f

    /** The card centre rests this far below the horizon, degrees. */
    public const val BelowEyeDeg: Float = 5f

    /** The lower edge of the band the card centre never leaves, degrees from the horizon (seen from the eye). */
    public const val BandLowDeg: Float = -20f

    /** The upper edge of that band, degrees. */
    public const val BandHighDeg: Float = 10f

    /** The soft follow starts once the heading has turned this far, degrees. */
    public const val FollowYawDeg: Float = 30f

    /** The soft follow starts once the head has moved this far, metres. */
    public const val FollowMoveM: Float = 0.5f

    /** After an explicit recentre request, the card follows tightly for this long before following softly again. */
    public const val SnapMs: Long = 900L

    /** A head lower than the standing eye height by more than this is a crouch (the card may come down), metres. */
    public const val CrouchM: Float = 0.3f

    /** The card is out of view beyond this far from the heading, degrees. */
    public const val OffViewYawDeg: Float = 30f

    /** The card is out of view beyond this far from the gaze pitch, degrees. */
    public const val OffViewPitchDeg: Float = 20f

    /**
     * A point in metres.
     *
     * @property x right.
     * @property y up.
     * @property z toward the viewer.
     */
    public data class Point(val x: Float, val y: Float, val z: Float) {
        /** The component-wise difference. */
        public operator fun minus(o: Point): Point = Point(x - o.x, y - o.y, z - o.z)

        /** The component-wise sum. */
        public operator fun plus(o: Point): Point = Point(x + o.x, y + o.y, z + o.z)
    }

    /**
     * Where the head is and where it looks.
     *
     * @property eye the eye position.
     * @property heading degrees; 0 = -Z, positive = to the left.
     * @property pitch degrees; positive = up.
     */
    public data class Head(val eye: Point, val heading: Float, val pitch: Float)

    /**
     * A card spot in a yaw-only frame.
     *
     * @property centre the card's centre.
     * @property yaw its turn about +Y, degrees, so it faces the eye.
     */
    public data class Spot(val centre: Point, val yaw: Float)

    /**
     * Heading (degrees) of a direction projected on the floor: 0 = -Z (ahead), positive = to the left, which is the
     * right-handed turn about +Y (a turn of t takes -Z to (-sin t, 0, -cos t)).
     */
    public fun heading(dx: Float, dz: Float): Float = deg(atan2(-dx, -dz))

    /** Pitch (degrees) of a direction: positive = up. */
    public fun pitch(dx: Float, dy: Float, dz: Float): Float = deg(atan2(dy, hypot(dx, dz)))

    /** The forward vector (-Z) turned by the unit quaternion ([qx], [qy], [qz], [qw]). */
    public fun forward(qx: Float, qy: Float, qz: Float, qw: Float): Point {
        // v' = v + w t + q × t with t = 2 (q × v), v = (0, 0, -1).
        val tx = 2f * (qy * -1f - qz * 0f)
        val ty = 2f * (qz * 0f - qx * -1f)
        val tz = 2f * (qx * 0f - qy * 0f)
        return Point(
            0f + qw * tx + (qy * tz - qz * ty),
            0f + qw * ty + (qz * tx - qx * tz),
            -1f + qw * tz + (qx * ty - qy * tx),
        )
    }

    /** The head from an [eye] position and the head's rotation quaternion. */
    public fun head(eye: Point, qx: Float, qy: Float, qz: Float, qw: Float): Head {
        val f = forward(qx, qy, qz, qw)
        return Head(eye, heading(f.x, f.z), pitch(f.x, f.y, f.z))
    }

    /**
     * The standing eye height to keep on record after seeing the head at [headY]: the first height seen, or a higher
     * one. A lower head (bowed over a workbench, leaning, crouching) does not lower the record.
     */
    public fun standingEye(headY: Float, standing: Float?): Float = if (standing == null || headY > standing) headY else standing

    /**
     * The eye height to rest the card at when the wearer recentres with the head at [headY]: the standing eye height,
     * unless the wearer crouches (lower by more than [CrouchM]); then the crouched eye, so the card comes down with them.
     */
    public fun restingEye(headY: Float, standing: Float?): Float {
        val record = standingEye(headY, standing)
        return if (record - headY > CrouchM) headY else record
    }

    /** The card centre's height at rest: [belowDeg] under the horizon of an eye at [eyeY], [distance] away. */
    public fun restingY(eyeY: Float, distance: Float = DistanceM, belowDeg: Float = BelowEyeDeg): Float =
        eyeY - distance * tan(rad(belowDeg))

    /** [cardY] kept in the band ([BandLowDeg] .. [BandHighDeg]) seen from an eye at [eyeY], [distance] away horizontally. */
    public fun clampToBand(cardY: Float, eyeY: Float, distance: Float): Float {
        val d = max(distance, 0.01f)
        return cardY.coerceIn(eyeY + d * tan(rad(BandLowDeg)), eyeY + d * tan(rad(BandHighDeg)))
    }

    /** The card's elevation (degrees) seen from an eye at [eyeY]. */
    public fun elevation(cardY: Float, eyeY: Float, distance: Float): Float = deg(atan((cardY - eyeY) / max(distance, 0.01f)))

    /**
     * A dragged card centre [proposed], seen from [eye] (same frame): its horizontal distance kept in
     * [MinDistanceM] .. [MaxDistanceM], its elevation in the band, its bearing as dragged; turned about +Y to face the eye.
     */
    public fun clampDrag(proposed: Point, eye: Point): Spot {
        val r = proposed - eye
        val bearing = heading(r.x, r.z)
        val distance = hypot(r.x, r.z).coerceIn(MinDistanceM, MaxDistanceM)
        val y = clampToBand(proposed.y, eye.y, distance)
        val a = rad(bearing)
        // The card's +Z (its face) turned by `bearing` points back at the eye: a turn of t takes +Z to (sin t, 0, cos t).
        return Spot(Point(eye.x - sin(a) * distance, y, eye.z - cos(a) * distance), bearing)
    }

    /**
     * How far the card centre is from where the head looks.
     *
     * @property yaw heading difference, degrees.
     * @property pitch pitch difference, degrees.
     */
    public data class Offset(val yaw: Float, val pitch: Float) {
        /** Whether the card is out of view at the default limits. */
        public val outOfView: Boolean get() = outOfView()

        /** Whether the card is out of view beyond [yawDeg] or [pitchDeg]. */
        public fun outOfView(yawDeg: Float = OffViewYawDeg, pitchDeg: Float = OffViewPitchDeg): Boolean = abs(yaw) > yawDeg || abs(pitch) > pitchDeg
    }

    /** The [Offset] of a card centred at [card] from where [head] looks. */
    public fun offset(head: Head, card: Point): Offset {
        val r = card - head.eye
        return Offset(wrap(heading(r.x, r.z) - head.heading), pitch(r.x, r.y, r.z) - head.pitch)
    }

    /** An angle wrapped into (-180, 180] degrees. */
    public fun wrap(degrees: Float): Float {
        var a = degrees % 360f
        if (a > 180f) a -= 360f
        if (a <= -180f) a += 360f
        return a
    }

    /** Degrees to radians. */
    public fun rad(degrees: Float): Float = Math.toRadians(degrees.toDouble()).toFloat()

    /** Radians to degrees. */
    public fun deg(radians: Float): Float = Math.toDegrees(radians.toDouble()).toFloat()

    /**
     * A follow subspace measured in dp. Its trailing frame sits at the head's x / z and heading, at ActivitySpace height
     * 0 (y is not tracked), and its content starts [builtInM] ahead (the view target's own offset, scaled). Panel
     * offsets are in dp of [metresPerDp] (the subspace's scale included).
     *
     * @property metresPerDp metres per dp inside the subspace.
     * @property builtInM how far ahead of the eye the subspace's content origin is, metres.
     */
    public class Frame(public val metresPerDp: Float, public val builtInM: Float) {
        /** The panel's z offset (dp, negative = ahead) for a card [distance] metres ahead of the eye. */
        public fun zDp(distance: Float): Float = -max(distance - builtInM, 0f) / metresPerDp

        /** The card's distance ahead (metres) for a panel z offset [zDp]. */
        public fun distance(zDp: Float): Float = builtInM - zDp * metresPerDp

        /**
         * The panel's y offset (dp, up) that puts the visible card's centre at height [cardY] (ActivitySpace metres).
         * The panel is [panelHeight] dp tall with the card ([cardHeight] dp) drawn [clearance] dp above its bottom edge.
         */
        public fun yDp(cardY: Float, panelHeight: Float, clearance: Float, cardHeight: Float = ArPlacement.NominalCardHeight): Float =
            cardY / metresPerDp + panelHeight / 2 - clearance - cardHeight / 2

        /** The card centre's height (metres) for a panel y offset [yDp]; the inverse of [yDp]. */
        public fun cardY(yDp: Float, panelHeight: Float, clearance: Float, cardHeight: Float = ArPlacement.NominalCardHeight): Float =
            (yDp - panelHeight / 2 + clearance + cardHeight / 2) * metresPerDp
    }
}

/**
 * Decides when a card has been out of view long enough to say so: an arrow at the edge of view after [hintMs], a
 * spoken hint with it (at most once per [cooldownMs]), an earcon after [earconMs]; each once per episode. The hint
 * never moves the card. With [spoken] off: arrow and earcon only. The app renders the signals.
 *
 * @param hintMs out of view this long before the arrow (and spoken hint) shows.
 * @param earconMs out of view this long before the earcon plays.
 * @property cooldownMs the minimum time between two spoken hints.
 * @property spoken whether to ask for spoken hints.
 */
public class OffViewWatch(
    private val hintMs: Long = 1_500,
    private val earconMs: Long = 5_000,
    public var cooldownMs: Long = 60_000,
    public var spoken: Boolean = true,
) {
    /**
     * What to present after an [update].
     *
     * @property arrow show the edge-of-view arrow.
     * @property speak speak the hint now.
     * @property earcon play the earcon now.
     */
    public data class Signal(val arrow: Boolean, val speak: Boolean = false, val earcon: Boolean = false)

    private var since: Long? = null
    private var spokeThisEpisode = false
    private var earconThisEpisode = false
    private var lastSpoken: Long? = null

    /** Out-of-view episodes so far (usable as a key for the spoken hint). */
    public var episode: Int = 0
        private set

    /** Feeds the time [now] and whether the card is [outOfView]; returns what to present. */
    public fun update(now: Long, outOfView: Boolean): Signal {
        if (!outOfView) {
            since = null; spokeThisEpisode = false; earconThisEpisode = false
            return Signal(arrow = false)
        }
        val start = since ?: now.also { since = it; episode++ }
        val elapsed = now - start
        if (elapsed < hintMs) return Signal(arrow = false)
        val speak = spoken && !spokeThisEpisode && lastSpoken.let { it == null || now - it >= cooldownMs }
        if (speak) { spokeThisEpisode = true; lastSpoken = now }
        val earcon = !earconThisEpisode && elapsed >= earconMs && lastSpoken.let { it == null || now - it >= cooldownMs || spokeThisEpisode }
        if (earcon) earconThisEpisode = true
        return Signal(arrow = true, speak = speak, earcon = earcon)
    }
}
