// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.spec.LayoutLimits
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tan

/** How an entity is highlighted. */
public enum class HighlightStyle {
    /** A thin outline round the entity: the default on an additive (optical see-through) display. */
    OUTLINE,

    /** A soft, wider glow round the entity. */
    GLOW,

    /** No highlight (the card and the arrow still follow the entity). */
    NONE,
}

/**
 * What to draw for an entity's highlight, from the style and the fix's confidence. An overlay only shows roughly where
 * the entity is; a solid line is never a claim that it sits exactly there.
 *
 * | Confidence | Drawn |
 * |---|---|
 * | `LOCKED` | the style, solid |
 * | `APPROXIMATE` | the style, dashed, with an "approximate position" caption: never drawn like a locked fix |
 * | `LOST` | nothing |
 *
 * @property style the style asked for.
 * @property visible whether to draw anything.
 * @property dashed whether the line is dashed (the fix is approximate).
 * @property captioned whether to show the approximate-position caption.
 */
public class EntityHighlight private constructor(
    public val style: HighlightStyle,
    public val visible: Boolean,
    public val dashed: Boolean,
    public val captioned: Boolean,
) {
    override fun equals(other: Any?): Boolean =
        other is EntityHighlight && style == other.style && visible == other.visible && dashed == other.dashed && captioned == other.captioned

    override fun hashCode(): Int = ((style.hashCode() * 31 + visible.hashCode()) * 31 + dashed.hashCode()) * 31 + captioned.hashCode()

    override fun toString(): String = "EntityHighlight(style=$style, visible=$visible, dashed=$dashed, captioned=$captioned)"

    /** The decision table. */
    public companion object {
        /** The highlight for [style] at [confidence]. */
        public fun of(style: HighlightStyle, confidence: FixConfidence): EntityHighlight {
            val approximate = confidence == FixConfidence.APPROXIMATE
            val drawn = style != HighlightStyle.NONE && confidence != FixConfidence.LOST
            return EntityHighlight(style, drawn, drawn && approximate, drawn && approximate)
        }

        /** The highlight for [style] and [fix] (nothing for a fix that is not found). */
        public fun of(style: HighlightStyle, fix: EntityFix?): EntityHighlight =
            of(style, if (fix == null || !fix.found) FixConfidence.LOST else fix.confidence)
    }
}

/**
 * A flat frame in front of an entity, facing the eye (about +Y only), sized to the entity as seen from the eye: where a
 * highlight panel goes. Its face (+Z) points at the eye.
 *
 * The frame is drawn at its size in metres, so a line a fixed number of dp wide gets thinner as the entity gets farther
 * away. [sizeForAngleM] gives the size in metres that keeps an angle (a stroke, a caption) the same at any distance.
 *
 * @property pose the frame's centre and rotation (ActivitySpace).
 * @property widthM the frame's width, metres.
 * @property heightM the frame's height, metres.
 * @property distanceM the distance from the eye to the frame's centre, metres.
 */
public class HighlightFrame private constructor(
    public val pose: Pose3,
    public val widthM: Float,
    public val heightM: Float,
    public val distanceM: Float,
) {
    /** The size in metres, on the frame, that the eye sees under [deg] degrees. */
    public fun sizeForAngleM(deg: Float): Float = distanceM * tan(Math.toRadians(deg.toDouble())).toFloat()

    /**
     * This frame as seen from [eye], moved along the line of sight to [distanceM] from the eye and scaled so it covers
     * the same angle: it looks the same, but is drawn in front of what lies between (a part inside a larger entity,
     * highlighted in front of the entity). Itself when it is no farther than [distanceM] already.
     */
    public fun toward(eye: Vec3, distanceM: Float): HighlightFrame {
        if (distanceM >= this.distanceM || distanceM <= 0f) return this
        val k = distanceM / this.distanceM
        val at = eye + (pose.position - eye) * k
        return HighlightFrame(Pose3(at, pose.rotation), widthM * k, heightM * k, distanceM)
    }

    override fun equals(other: Any?): Boolean =
        other is HighlightFrame && pose == other.pose && widthM == other.widthM && heightM == other.heightM && distanceM == other.distanceM

    override fun hashCode(): Int = ((pose.hashCode() * 31 + widthM.hashCode()) * 31 + heightM.hashCode()) * 31 + distanceM.hashCode()

    override fun toString(): String = "HighlightFrame(pose=$pose, widthM=$widthM, heightM=$heightM, distanceM=$distanceM)"

    /** Pure helpers. */
    public companion object {
        /**
         * The frame for [fix] seen from [eye], or null when the fix is not found. The entity's box (its [EntityFix.extentM]
         * along its own axes, or a cube of [defaultExtentM] when unknown) is projected onto the frame's axes; the frame
         * sits at the box's near side and is [marginM] larger on every side.
         */
        public fun of(eye: Vec3, fix: EntityFix, marginM: Float = 0.05f, defaultExtentM: Float = 0.3f): HighlightFrame? {
            val pose = fix.pose
            if (pose == null || !fix.found) return null
            val e = fix.extentM ?: Vec3(defaultExtentM, defaultExtentM, defaultExtentM)
            val c = pose.position
            val flat = Vec3(c.x - eye.x, 0f, c.z - eye.z)
            val away = if (flat.length < PlacementGeometry.MIN_M) Vec3.FORWARD else flat.normalized()
            val right = Vec3(-away.z, 0f, away.x)
            val half = { axis: Vec3 -> span(pose, e, axis) / 2f }
            val at = c - away * half(away)
            val facing = FollowSolver.facing(at, eye)
            return HighlightFrame(facing, 2f * (half(right) + marginM), 2f * (half(Vec3.UP) + marginM), (at - eye).length)
        }

        /** The length of the box ([extent] along [pose]'s axes) projected on the unit [axis]. */
        internal fun span(pose: Pose3, extent: Vec3, axis: Vec3): Float {
            val r = pose.rotation
            return abs(r.rotate(Vec3.RIGHT) dot axis) * extent.x + abs(r.rotate(Vec3.UP) dot axis) * extent.y +
                abs(r.rotate(Vec3.FORWARD) dot axis) * extent.z
        }
    }
}

/**
 * The edge-of-view arrow toward an entity: a [DirectionalIndicator] fed from the entity's fixes. While the fix is not
 * found the arrow hides (no arrow toward a stale spot) and the indicator's memory is reset. An approximate fix still
 * gets an arrow: it shows the direction, not a spot.
 *
 * Pass the device's indicator half angles in [config] (on Android XR, from the device profile's layout limits:
 * toolkit-render's `LayoutLimits.directionalIndicatorConfig()`); the defaults are [DirectionalIndicatorConfig]'s.
 *
 * @param config the indicator's thresholds.
 */
public class EntityIndicator(config: DirectionalIndicatorConfig = DirectionalIndicatorConfig()) {
    /** The indicator, for its thresholds and state. */
    public val indicator: DirectionalIndicator = DirectionalIndicator(config)

    /** The arrow toward [fix] seen from [head]; hidden when [fix] is null or not found. */
    public fun update(head: Pose3, fix: EntityFix?): IndicatorState {
        val pose = fix?.pose
        if (pose == null || !fix.found) {
            indicator.reset()
            return Hidden
        }
        return indicator.update(head, pose.position)
    }

    /** Forgets the indicator's hysteresis and side memory. */
    public fun reset() {
        indicator.reset()
    }

    /** Constants. */
    public companion object {
        /** The state of a hidden arrow. */
        public val Hidden: IndicatorState = IndicatorState(false, 0f, -1f, -90f, CardPlacement.Offset(0f, 0f))
    }
}

/**
 * Thresholds for [BesideAnchor]. The numbers come from the app (on Android XR, from the layout limits of the rule and
 * device profiles); this module does not read profiles.
 *
 * @property gapDeg the gap between the entity's edge and the card's, as seen from the eye, degrees.
 * @property minDistanceM the card is never nearer the eye than this, metres.
 * @property maxDistanceM the card is never farther from the eye than this, metres. Between the two it sits at the
 *   entity's distance.
 * @property maxYawFromGazeDeg the card's outer edge should stay within this angle of the gaze, left or right, degrees:
 *   when it would not on its side and would on the other side, the card moves to the other side; when it would on
 *   neither, [BesideAnchor.fits] is false. [halfLimitDeg] gives it from a field of view.
 * @property preferRight whether the card starts on the entity's right (as seen from the eye).
 * @property defaultExtentM the entity's size when its fix has no extent, metres.
 * @property maxPitchFromGazeDeg the card's top and bottom edges should stay within this angle of the gaze, up or down,
 *   degrees; [BesideAnchor.fits] is false when they would not. The default (90) checks nothing.
 */
public class BesideAnchorConfig(
    public val gapDeg: Float = 2f,
    public val minDistanceM: Float = 0.8f,
    public val maxDistanceM: Float = 2.5f,
    public val maxYawFromGazeDeg: Float = 27.5f,
    public val preferRight: Boolean = true,
    public val defaultExtentM: Float = 0.3f,
    public val maxPitchFromGazeDeg: Float = 90f,
) {
    init {
        require(minDistanceM > 0f && maxDistanceM >= minDistanceM) { "need 0 < minDistanceM <= maxDistanceM" }
        require(gapDeg >= 0f && maxYawFromGazeDeg > 0f && maxPitchFromGazeDeg > 0f && defaultExtentM >= 0f) { "negative thresholds" }
    }

    override fun toString(): String =
        "BesideAnchorConfig(gapDeg=$gapDeg, minDistanceM=$minDistanceM, maxDistanceM=$maxDistanceM, " +
            "maxYawFromGazeDeg=$maxYawFromGazeDeg, preferRight=$preferRight, defaultExtentM=$defaultExtentM, " +
            "maxPitchFromGazeDeg=$maxPitchFromGazeDeg)"

    /** Helpers. */
    public companion object {
        /**
         * How far from the gaze a card may reach on one axis, degrees: half the device's field of view on that axis
         * less [com.datamesh.xr.toolkit.spec.LayoutLimits.FOV_EDGE_MARGIN_DEG] (1 degree) when it is known
         * ([fovDeg] not null), half the view budget ([viewBudgetDeg]) otherwise.
         */
        @JvmStatic
        public fun halfLimitDeg(fovDeg: Double?, viewBudgetDeg: Double): Float =
            (if (fovDeg != null) fovDeg / 2 - LayoutLimits.FOV_EDGE_MARGIN_DEG else viewBudgetDeg / 2).toFloat()
    }
}

/**
 * Where a card goes beside an anchored entity (the `beside-anchor` slot): level with the entity's centre, just past its
 * left or right edge as seen from the eye, facing the eye (about +Y only), so it never covers the entity. The
 * angular gap holds at any card distance, so a card nearer than the entity does not cover it either.
 *
 * The card keeps its side until that side would put it beyond [BesideAnchorConfig.maxYawFromGazeDeg] while the other
 * side would not, so it does not swap sides (and sweep across the entity) as the head moves. When neither side keeps
 * it within [BesideAnchorConfig.maxYawFromGazeDeg] across and [BesideAnchorConfig.maxPitchFromGazeDeg] up and down,
 * it stays on its side and [fits] is false: put the card somewhere else (the renderer puts it in the `below` row).
 *
 * Use it on its own, or as the first step of a [SolverChain] ([step]), which smooths the result.
 *
 * @property config the thresholds.
 */
public class BesideAnchor(public var config: BesideAnchorConfig = BesideAnchorConfig()) {
    private var right: Boolean? = null

    /** Whether the card is on the entity's right (as seen from the eye) after the last [update]. */
    public val onRight: Boolean get() = right ?: config.preferRight

    /**
     * Whether the card of the last [update] is within the config's angles of the gaze on its side (true before the
     * first and when the entity is not found).
     */
    public var fits: Boolean = true
        private set

    /**
     * The card's pose for [cardWidthM] beside [fix] seen from [head], or null when the fix is not found (keep the card
     * where it was, or hide it).
     */
    public fun update(head: Pose3, fix: EntityFix, cardWidthM: Float): Pose3? = update(head, fix, cardWidthM, 0f)

    /**
     * [update] for a card [cardHeightM] tall as well, so [fits] checks its top and bottom edges against
     * [BesideAnchorConfig.maxPitchFromGazeDeg].
     */
    public fun update(head: Pose3, fix: EntityFix, cardWidthM: Float, cardHeightM: Float): Pose3? {
        val pose = fix.pose
        fits = true
        if (pose == null || !fix.found) return null
        val eye = head.position
        val c = pose.position
        val e = fix.extentM ?: Vec3(config.defaultExtentM, config.defaultExtentM, config.defaultExtentM)
        val flat = Vec3(c.x - eye.x, 0f, c.z - eye.z)
        val dFlat = flat.length
        val away = if (dFlat < PlacementGeometry.MIN_M) Vec3.FORWARD else flat.normalized()
        val across = Vec3(-away.z, 0f, away.x)
        val halfW = HighlightFrame.span(pose, e, across) / 2f
        val halfD = HighlightFrame.span(pose, e, away) / 2f
        // The entity's half width as an angle; the near face is what the eye sees.
        val near = max(dFlat - halfD, PlacementGeometry.MIN_M)
        val alpha = atan2(halfW, near)
        val distance = c.distanceTo(eye).coerceIn(config.minDistanceM, config.maxDistanceM)
        val pitch = atan2(c.y - eye.y, max(dFlat, PlacementGeometry.MIN_M))
        val beta = atan2(cardWidthM / 2f, distance * cos(pitch))
        val heading = atan2(-away.x, -away.z) // yaw of the entity, positive to the left
        val step = alpha + CardPlacement.rad(config.gapDeg) + beta
        val gaze = head.forward.let { f -> if (hypot(f.x, f.z) < 1e-4f) heading else atan2(-f.x, -f.z) }
        fun outer(r: Boolean): Float {
            val yaw = if (r) heading - step else heading + step
            return abs(CardPlacement.deg(wrap(yaw - gaze))) + CardPlacement.deg(beta)
        }
        var side = right ?: config.preferRight
        val limit = config.maxYawFromGazeDeg
        if (outer(side) > limit && outer(!side) <= limit) side = !side
        right = side
        // Up and down: the card is level with the entity, so its edges are its half height from the entity's pitch.
        val gazePitch = atan2(head.forward.y, hypot(head.forward.x, head.forward.z))
        val gamma = atan2(cardHeightM / 2f, distance)
        val outerV = abs(CardPlacement.deg(pitch - gazePitch)) + CardPlacement.deg(gamma)
        fits = outer(side) <= limit && outerV <= config.maxPitchFromGazeDeg
        val yaw = if (side) heading - step else heading + step
        val dir = Vec3(-sin(yaw) * cos(pitch), sin(pitch), -cos(yaw) * cos(pitch))
        return FollowSolver.facing(eye + dir * distance, eye)
    }

    /** Forgets the side: the next [update] starts on the preferred side. */
    public fun reset() {
        right = null
    }

    /**
     * A [SolverChain] step that puts the goal beside the entity [fix] returns now, for a card [cardWidthM] wide; the
     * goal passes through while the entity is not found. Follow it with [PoseSteps.faceUser] or other steps as needed.
     * The step keeps this solver's side memory.
     */
    public fun step(cardWidthM: Float, fix: () -> EntityFix?): PoseStep = PoseStep { goal, frame ->
        val f = fix()
        if (f == null) goal else update(frame.head, f, cardWidthM) ?: goal
    }

    private fun wrap(r: Float): Float {
        var a = r
        val tau = (2.0 * Math.PI).toFloat()
        while (a > Math.PI) a -= tau
        while (a < -Math.PI) a += tau
        return a
    }
}
