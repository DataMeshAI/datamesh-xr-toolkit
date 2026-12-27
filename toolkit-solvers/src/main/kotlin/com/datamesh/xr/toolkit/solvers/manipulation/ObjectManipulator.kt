// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.input.HandRay
import com.datamesh.xr.toolkit.input.HandRayConfig
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.PinchConfig
import com.datamesh.xr.toolkit.input.PinchRecognizer
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3

/**
 * Tuning for [ObjectManipulator]. Starting points to tune on a device.
 *
 * @property constraints what grabs may change (move, rotate, scale, keep upright, scale limits).
 * @property nearGrabM a pinch that starts within this distance of the object's bounds grabs it near, metres.
 * @property nearHoverM a hand whose pinch point is within this distance of the bounds hovers it, metres.
 * @property farGrab whether a pinch while the hand ray points at the object grabs it from afar.
 * @property farDistanceGain how much a far-grabbed object moves along the ray per metre the hand moves toward or away
 *   from the eye.
 * @property minFarDistanceM a far-grabbed object comes no nearer than this along the ray, metres.
 * @property pinch the pinch thresholds.
 * @property ray the hand-ray pivot and smoothing.
 */
public data class ObjectManipulatorConfig(
    val constraints: ManipulationConstraints = ManipulationConstraints(),
    val nearGrabM: Float = 0.03f,
    val nearHoverM: Float = 0.08f,
    val farGrab: Boolean = true,
    val farDistanceGain: Float = 2f,
    val minFarDistanceM: Float = 0.2f,
    val pinch: PinchConfig = PinchConfig(),
    val ray: HandRayConfig = HandRayConfig(),
)

/** What an [ObjectManipulator] is doing. */
public enum class ManipulationPhase {
    /** Nothing holds the object. */
    IDLE,

    /** One hand holds it near (pinching at the object): it moves and turns with the hand. */
    NEAR,

    /** One hand holds it with its ray: it slides along the ray and nearer or farther as the hand pulls or pushes. */
    FAR,

    /** Two hands hold it: it moves, turns and scales with them. */
    TWO_HANDED,

    /** A hand drags one of the [BoundsControl]'s handles. */
    HANDLE,
}

/**
 * One frame of an [ObjectManipulator].
 *
 * @property phase what is happening.
 * @property transform the object's transform after this frame.
 * @property bounds the object's bounds after this frame.
 * @property grabbing the hands holding the object (or a handle).
 * @property hovered the hands near the object or pointing at it while not holding it.
 * @property rays each tracked hand's ray, for drawing.
 * @property rayHits where each hand's ray meets the bounds (or the grabbed handle), for a cursor.
 * @property handle the handle being dragged, or null.
 * @property hoveredHandle the handle a hand would grab now (near or with its ray), or null.
 * @property started a grab began this frame (the phase left [ManipulationPhase.IDLE]).
 * @property ended the last hand let go this frame.
 */
public data class ManipulationState(
    val phase: ManipulationPhase,
    val transform: ManipulationTransform,
    val bounds: OrientedBox,
    val grabbing: Set<HandSide> = emptySet(),
    val hovered: Set<HandSide> = emptySet(),
    val rays: Map<HandSide, Ray3> = emptyMap(),
    val rayHits: Map<HandSide, Vec3> = emptyMap(),
    val handle: BoundsHandle? = null,
    val hoveredHandle: BoundsHandle? = null,
    val started: Boolean = false,
    val ended: Boolean = false,
)

/**
 * Grab, move, turn and scale an object with the hands. Feed it every [HandsFrame] ([update]); it returns the object's
 * new [ManipulationTransform] for the caller to apply (for example with [applyManipulation]).
 *
 * - A pinch that starts at the object (within [ObjectManipulatorConfig.nearGrabM] of its bounds) holds it near: it
 *   moves and turns with the hand ([ManipulationMath.oneHandNear]).
 * - A pinch that starts while the hand ray points at it holds it from afar ([ManipulationMath.oneHandFar]).
 * - With both hands holding it, it moves, turns and scales between them ([ManipulationMath.twoHands]).
 * - When [bounds] is set and visible, a pinch at one of its handles drags that handle instead.
 * - [transformConstraints], when set, limit every result after [ObjectManipulatorConfig.constraints].
 *
 * A pinch that starts away from the object never grabs it, even when the hand then moves onto it. Letting go of one of
 * two hands continues with the other from where the object is. Pure state on the frames' clock.
 *
 * @param transform the object's transform to start from (see [ObjectManipulator.transform]).
 * @param halfExtents the object's unscaled half size along its local axes, metres (see [ObjectManipulator.halfExtents]).
 */
public class ObjectManipulator(
    transform: ManipulationTransform,
    halfExtents: Vec3,
    /** The thresholds and constraints; changing the pinch or ray tuning lets go of the object. */
    public var config: ObjectManipulatorConfig = ObjectManipulatorConfig(),
) {
    private var current: ManipulationTransform = transform

    /**
     * The object's transform. Set it to move the object from code; a grab in progress continues from there. A value
     * set here is taken as it is: [transformConstraints] do not change it (they restart from it during a grab).
     */
    public var transform: ManipulationTransform
        get() = current
        set(value) { current = value; restart() }

    /** The object's unscaled half size along its local axes, metres. */
    public var halfExtents: Vec3 = halfExtents

    /** Handles around the object (scale and rotate), or null for none. They can be grabbed while visible. */
    public var bounds: BoundsControl? = null

    /**
     * Extra limits on every result of a grab (near, far, two-handed and handle drags), run in list order after
     * [ObjectManipulatorConfig.constraints]; a later entry overrides an earlier one. Each one's
     * [TransformConstraint.start] is called when a grab begins, whenever the set of holding hands changes, and when
     * this list is replaced during a grab. Empty (the default) changes nothing. See [TransformConstraints].
     */
    public var transformConstraints: List<TransformConstraint> = emptyList()
        set(value) { field = value; if (holdingPhase() != ManipulationPhase.IDLE) startConstraints() }

    /** The object's current bounds. */
    public val box: OrientedBox get() = OrientedBox.of(current, halfExtents)

    private enum class Mode { NEAR, FAR, HANDLE }

    private class Hand(val side: HandSide, config: ObjectManipulatorConfig) {
        val pinch = PinchRecognizer(config.pinch)
        val rayFinder = HandRay(config.ray)
        var wasPinching = false
        var justPinched = false
        var mode: Mode? = null
        var grip: Pose3? = null
        var ray: Ray3? = null
        var lastRay: Ray3? = null
        var startGrip: Pose3 = Pose3()
        var startRay: Ray3? = null
        var startDistance = 0f
        var distance = 0f
    }

    // An array, left then right: per-frame loops over it allocate nothing.
    private var hands: Array<Hand> = newHands()
    private var handConfig = config
    private var start = transform
    private var head: Pose3 = Pose3(Vec3(0f, 1.6f, 0f))
    private var wasActive = false

    private fun newHands() = arrayOf(Hand(HandSide.LEFT, config), Hand(HandSide.RIGHT, config))

    /** Lets go of everything (for example when the object is removed or hidden). */
    public fun release() {
        for (h in hands) h.mode = null
        bounds?.end()
        wasActive = false
    }

    /** Advances with [frame] and returns the state after it. */
    public fun update(frame: HandsFrame): ManipulationState {
        if (handConfig.pinch != config.pinch || handConfig.ray != config.ray) { release(); hands = newHands(); handConfig = config }
        frame.head?.let { head = it }
        val c = config.constraints
        var changed = false
        // 1. Read each hand; let go on release or loss of tracking.
        for (h in hands) {
            val hf = frame.hand(h.side)
            h.ray = h.rayFinder.update(hf, frame.head, frame.timeMs)
            h.ray?.let { h.lastRay = it }
            val pinching = h.pinch.update(hf)
            h.justPinched = pinching && !h.wasPinching
            h.wasPinching = pinching
            h.grip = ManipulationMath.grip(hf)
            if (h.mode != null && (!pinching || h.grip == null)) {
                if (h.mode == Mode.HANDLE) bounds?.end()
                h.mode = null
                changed = true
            }
        }
        // 2. New grabs: a pinch that starts at a handle, at the object, or with the ray on the object.
        val box = box
        for (h in hands) {
            val grip = h.grip
            if (!h.justPinched || h.mode != null || grip == null) continue
            if (hands.any { it.mode == Mode.HANDLE }) continue // a handle drag is exclusive
            val b = bounds?.takeIf { it.visible && hands.none { o -> o.mode != null } }
            val nearHandle = b?.hitTest(box, grip.position, c)
            val farHandle = if (nearHandle == null) h.ray?.let { b?.hitTest(box, it, c) } else null
            when {
                nearHandle != null -> { b.begin(nearHandle, grip.position, current); h.mode = Mode.HANDLE; h.startRay = null }
                farHandle != null -> {
                    b!!.begin(farHandle.first, h.ray!!.at(farHandle.second), current)
                    h.mode = Mode.HANDLE; h.startRay = h.ray; h.startDistance = farHandle.second
                }
                box.distanceTo(grip.position) <= config.nearGrabM -> h.mode = Mode.NEAR
                config.farGrab && h.ray?.let { box.intersect(it) } != null -> h.mode = Mode.FAR
            }
            if (h.mode != null) changed = true
        }
        // 3. Whenever the set of holding hands changes, continue from where the object is.
        if (changed) restart()
        // 4. Move the object.
        val holding = hands.count { it.mode != null }
        val handle = hands.firstOrNull { it.mode == Mode.HANDLE }
        current = when {
            handle != null -> {
                val h = handle
                val point = if (h.startRay != null) (h.ray ?: h.lastRay)?.at(h.startDistance) else h.grip?.position
                point?.let { bounds?.drag(it, c) } ?: current
            }
            holding >= 2 -> {
                val a = hands[0]; val b = hands[1]
                ManipulationMath.twoHands(a.startGrip.position, b.startGrip.position, a.grip!!.position, b.grip!!.position, start, c)
            }
            holding == 1 -> {
                val h = hands.first { it.mode != null }
                if (h.mode == Mode.NEAR) ManipulationMath.oneHandNear(h.startGrip, h.grip!!, start, c) else {
                    val r = h.ray; val sr = h.startRay
                    if (r == null || sr == null) current // the ray is hidden for a moment: hold still
                    else {
                        h.distance = ManipulationMath.farDistance(h.startDistance, head.position, h.startGrip.position, h.grip!!.position,
                            config.farDistanceGain, config.minFarDistanceM)
                        ManipulationMath.oneHandFar(sr, h.startDistance, r, h.distance, start, c)
                    }
                }
            }
            else -> current
        }
        val constraints = transformConstraints
        if (holding > 0 && constraints.isNotEmpty()) {
            current = ManipulationMath.applyConstraints(current, constraints, ConstraintContext(head, holdingPhase()))
        }
        val active = holding > 0
        val started = active && !wasActive
        val ended = !active && wasActive
        wasActive = active
        return state(started, ended)
    }

    /** Takes the current transform and the holding hands' current grips and rays as the new start. */
    private fun restart() {
        start = current
        val box = box
        for (h in hands) {
            if (h.mode == null || h.mode == Mode.HANDLE) continue
            h.startGrip = h.grip ?: h.startGrip
            if (h.mode == Mode.FAR) {
                val r = h.ray ?: h.lastRay
                h.startRay = r
                h.startDistance = r?.let { box.intersect(it) ?: ((current.pose.position - it.origin) dot it.direction).coerceAtLeast(0f) } ?: 0f
                h.distance = h.startDistance
            }
        }
        if (transformConstraints.isNotEmpty() && holdingPhase() != ManipulationPhase.IDLE) startConstraints()
    }

    /** Calls [TransformConstraint.start] on each of [transformConstraints] with the current transform. */
    private fun startConstraints() {
        val constraints = transformConstraints
        if (constraints.isEmpty()) return
        val context = ConstraintContext(head, holdingPhase())
        for (i in constraints.indices) constraints[i].start(current, context)
    }

    /** The phase the holding hands make. */
    private fun holdingPhase(): ManipulationPhase {
        var count = 0
        var near = false
        for (h in hands) {
            when (h.mode) {
                Mode.HANDLE -> return ManipulationPhase.HANDLE
                Mode.NEAR -> { count++; near = true }
                Mode.FAR -> count++
                null -> {}
            }
        }
        return when {
            count == 0 -> ManipulationPhase.IDLE
            count >= 2 -> ManipulationPhase.TWO_HANDED
            near -> ManipulationPhase.NEAR
            else -> ManipulationPhase.FAR
        }
    }

    private fun state(started: Boolean, ended: Boolean): ManipulationState {
        val box = box
        val c = config.constraints
        val b = bounds?.takeIf { it.visible }
        // The sides as flags (bit 0 left, bit 1 right), turned into shared constant sets below; the maps only when needed.
        var grabbing = 0
        var hovered = 0
        var rays: HashMap<HandSide, Ray3>? = null
        var hits: HashMap<HandSide, Vec3>? = null
        var hoveredHandle: BoundsHandle? = null
        for (h in hands) {
            val side = h.side
            val bit = if (side == HandSide.LEFT) 1 else 2
            val ray = h.ray
            if (ray != null) (rays ?: HashMap<HandSide, Ray3>(2).also { rays = it })[side] = ray
            val hit: Vec3? = when (h.mode) {
                Mode.HANDLE -> { grabbing = grabbing or bit; if (h.startRay != null && ray != null) ray.at(h.startDistance) else null }
                Mode.FAR -> { grabbing = grabbing or bit; ray?.at(h.distance) }
                Mode.NEAR -> { grabbing = grabbing or bit; null }
                null -> {
                    val grip = h.grip
                    val nearHandle = if (grip != null) b?.hitTest(box, grip.position, c) else null
                    val farHandle = if (nearHandle == null && ray != null) b?.hitTest(box, ray, c) else null
                    if (hoveredHandle == null) hoveredHandle = nearHandle ?: farHandle?.first
                    val t = if (ray != null) farHandle?.second ?: box.intersect(ray) else null
                    val near = grip != null && box.distanceTo(grip.position) <= config.nearHoverM
                    if (near || t != null || nearHandle != null) hovered = hovered or bit
                    if (t != null) ray!!.at(t) else null
                }
            }
            if (hit != null) (hits ?: HashMap<HandSide, Vec3>(2).also { hits = it })[side] = hit
        }
        val phase = holdingPhase()
        return ManipulationState(phase, current, box, SIDES[grabbing], SIDES[hovered], rays ?: emptyMap(), hits ?: emptyMap(),
            b?.active, hoveredHandle, started, ended)
    }

    private companion object {
        /** The sets of hands by flags (bit 0 left, bit 1 right): shared, so a frame needs no new set. */
        val SIDES: Array<Set<HandSide>> = arrayOf(emptySet(), setOf(HandSide.LEFT), setOf(HandSide.RIGHT), setOf(HandSide.LEFT, HandSide.RIGHT))
    }
}
