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
import kotlin.math.tan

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
 * - A pinch that starts while the hand ray points at it holds it from afar ([ManipulationMath.oneHandFar]). So does
 *   one that starts within [farGrabGraceMs] of the ray last pointing at it, while the ray is still within
 *   [farGrabGraceDeg] of it: closing the fingers moves the ray, and the pinch grabs the object the ray was on.
 * - With both hands holding it, it moves, turns and scales between them ([ManipulationMath.twoHands]).
 * - When [bounds] is set and visible, a pinch at one of its handles drags that handle instead.
 * - [transformConstraints], when set, limit every result after [ObjectManipulatorConfig.constraints].
 *
 * A pinch that starts away from the object never grabs it, even when the hand then moves onto it. Letting go of one of
 * two hands continues with the other from where the object is. Pure state on the frames' clock.
 *
 * Two settings are off by default and recommended on a device: [smoothing] steadies the motion against tracking
 * jitter, and [rayPaddingDeg] makes the object easier to point at from a distance.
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
        set(value) { current = value; filter.reset(value, lastMs); restart() }

    /**
     * Smoothing of the object's motion while it is held, or null (the default) for none: the object then follows the
     * hands exactly, frame by frame. On real hand tracking set it (`ManipulationSmoothing()`), so a held object stays
     * steady while the hands move slowly and still keeps up with quick moves. When the last hand lets go the object
     * stays where it was drawn. Setting it during a grab takes effect from the next frame.
     */
    public var smoothing: ManipulationSmoothing? = null

    /**
     * How far, in degrees seen from the ray's origin, a hand ray may pass beside the object's bounds and still hit it
     * (for a far grab, hover and [ManipulationState.rayHits]). 0 (the default) hits the bounds only. A small object far
     * away is a small target: 1.5 to 2 degrees makes it easy to point at without making nearby objects overlap much.
     * A miss within the padding hits the bounds at the point nearest to the ray, where a cursor is drawn. See [rayHit].
     */
    public var rayPaddingDeg: Float = 0f

    /**
     * How long after the hand ray was last on the object (with [rayPaddingDeg]) a pinch still grabs it from afar,
     * milliseconds. Closing the fingers moves the hand, and with it the ray: on the frame the pinch is recognised the ray
     * has often slipped a few degrees off a small, far object it was on while the fingers were open. Within this time
     * (and [farGrabGraceDeg]) the pinch grabs the object the ray was on, the one drawn as hovered. 0 grabs only with
     * the ray on the object on the pinch's first frame. 200 (the default) is a starting point to tune on a device; the
     * same as `NearPinchConfig.aimGraceMs` for buttons. The grab starts from the ray as it is on that frame, so the
     * object does not jump. See [farGrabGrace].
     */
    public var farGrabGraceMs: Long = 200L

    /**
     * How far beyond [rayPaddingDeg], in degrees seen from the ray's origin, the ray may have moved off the object and
     * still grab it within [farGrabGraceMs]. A flick of the ray to something else does not grab the object it left.
     * 5 (the default) covers the ray's movement while the fingers close.
     */
    public var farGrabGraceDeg: Float = 5f

    /**
     * The system's own pointer on the object's entity, or null (the default) for the toolkit's hand ray only. Set it
     * on an Android XR device, with the entity's `InteractableComponent` feeding it
     * ([SystemRayInput.interactableComponent]), so that the cursor the wearer sees (the system's) is the one that
     * grabs from afar. Once it is [SystemRayInput.active] (attached, or its first event):
     *
     * - A far grab starts on the system's [SystemRayAction.DOWN] on the entity (or one of [bounds]' handles near it),
     *   follows the system's ray, pushes and pulls with the ray's origin (between thumb and index finger), and ends on
     *   its [SystemRayAction.UP] or [SystemRayAction.CANCEL]. It needs no hand tracking of its own.
     * - The toolkit's hand ray no longer grabs, hovers or marks the object from afar, so the two can never both start a
     *   grab. [ManipulationState.rays] is the system's ray; [ManipulationState.rayHits] leaves out where it meets the
     *   object, since the system draws its own cursor there, so an app that draws a dot at every `rayHits` entry shows
     *   one pointer ([SystemRayConfig.drawCursor] puts it back).
     * - Near grabs, near hover and the second hand of a two-handed grab still come from the hand frames. A system press
     *   with the same hand's pinch point within [ObjectManipulatorConfig.nearGrabM] of the bounds is left to the near
     *   grab. One grab per hand: whichever source starts first holds it.
     *
     * A pointer with no hand (a mouse, or gaze and pinch) acts as the right hand. Until it is active the toolkit's ray
     * works as before (simulated hands, the emulator's keyboard, recordings).
     */
    public var systemRay: SystemRayInput? = null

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
        var seenMs = 0L
        /** The last frame the ray was on the object, if [rayOnSeen]. */
        var rayOnMs = 0L
        var rayOnSeen = false
        /** The grab (mode) is the system pointer's: it ends on the system's release, not the hand's pinch. */
        var system = false
    }

    // An array, left then right: per-frame loops over it allocate nothing.
    private var hands: Array<Hand> = newHands()
    private var handConfig = config
    private var start = transform
    private var head: Pose3 = Pose3(Vec3(0f, 1.6f, 0f))
    private var wasActive = false
    private val filter = TransformFilter()
    private var lastMs = 0L

    private fun newHands() = arrayOf(Hand(HandSide.LEFT, config), Hand(HandSide.RIGHT, config))

    /** Lets go of everything (for example when the object is removed or hidden). */
    public fun release() {
        for (h in hands) { h.mode = null; h.system = false }
        bounds?.end()
        wasActive = false
        filter.clear()
    }

    /**
     * The distance along [ray] at which it hits the object's current bounds, with [rayPaddingDeg] of padding, or null
     * when it misses. The same test decides far grabs and hover, so use it to compare the object with other targets
     * along a ray (for example for an `InputArbiter`): the nearer one should win.
     */
    public fun rayHit(ray: Ray3): Float? = rayHit(box, ray)

    /**
     * When a pinch starting now with [side]'s hand ray at [ray] would grab the object from afar through
     * [farGrabGraceMs] alone, the object's distance along [ray] (the projection of its centre, at least 0); else null.
     * That is: [ObjectManipulatorConfig.farGrab] is on, the ray misses the object ([rayHit] is null), but it was on it
     * within [farGrabGraceMs] before [timeMs] (in the frames this manipulator has seen) and is within [farGrabGraceDeg]
     * of it. For an `InputArbiter`: use `rayHit(ray) ?: farGrabGrace(side, ray, timeMs)` as the object's distance, so
     * it keeps the hand while the ray slips off it as the fingers close and still sees the pinch, and a panel in front
     * of it still wins (docs/far-interaction.md, "Several engines on one hand").
     */
    public fun farGrabGrace(side: HandSide, ray: Ray3, timeMs: Long): Float? {
        if (!config.farGrab) return null
        val box = box
        if (rayHit(box, ray) != null || !inGrace(hands[if (side == HandSide.LEFT) 0 else 1], box, ray, timeMs)) return null
        return ((box.pose.position - ray.origin) dot ray.direction).coerceAtLeast(0f)
    }

    /** Whether [h]'s ray was on the object within [farGrabGraceMs] of [timeMs] and [ray] is within [farGrabGraceDeg]. */
    private fun inGrace(h: Hand, box: OrientedBox, ray: Ray3, timeMs: Long): Boolean {
        val grace = farGrabGraceMs
        if (grace <= 0L || !h.rayOnSeen) return false
        val since = timeMs - h.rayOnMs
        return since in 0L..grace && rayHit(box, ray, rayPaddingDeg.coerceAtLeast(0f) + farGrabGraceDeg.coerceAtLeast(0f)) != null
    }

    private fun rayHit(box: OrientedBox, ray: Ray3): Float? = rayHit(box, ray, rayPaddingDeg)

    private fun rayHit(box: OrientedBox, ray: Ray3, pad: Float): Float? {
        box.intersect(ray)?.let { return it }
        if (pad <= 0f) return null
        val c = box.pose.position
        val along = (c.x - ray.origin.x) * ray.direction.x + (c.y - ray.origin.y) * ray.direction.y + (c.z - ray.origin.z) * ray.direction.z
        if (along <= 0f) return null
        val r = along * tan(Math.toRadians(pad.toDouble()).toFloat())
        return OrientedBox(box.pose, Vec3(box.halfExtents.x + r, box.halfExtents.y + r, box.halfExtents.z + r)).intersect(ray)
    }

    /** Advances with [frame] and returns the state after it. */
    public fun update(frame: HandsFrame): ManipulationState {
        if (handConfig.pinch != config.pinch || handConfig.ray != config.ray) { release(); hands = newHands(); handConfig = config }
        frame.head?.let { head = it }
        val c = config.constraints
        val smooth = smoothing
        val sys = systemRay?.takeIf { it.active }
        var changed = false
        // 1. Read each hand; let go on release or loss of tracking.
        for (h in hands) {
            val hf = frame.hand(h.side)
            val grip = ManipulationMath.grip(hf)
            val sp = sys?.pointers?.get(if (h.side == HandSide.LEFT) 0 else 1)
            if (h.system && h.mode != null) {
                // Held by the system's pointer: its ray, its origin as the grip, its release.
                h.rayFinder.update(hf, frame.head, frame.timeMs)
                h.wasPinching = h.pinch.update(hf)
                h.justPinched = false
                val r = sp?.ray
                if (sys == null || sp == null || r == null || !sys.pressed(sp, frame.timeMs)) {
                    if (h.mode == Mode.HANDLE) bounds?.end()
                    h.mode = null; h.system = false
                    changed = true
                } else {
                    h.ray = r; h.lastRay = r
                    h.grip = Pose3(r.origin); h.seenMs = frame.timeMs
                    continue
                }
            }
            // A holding hand lost for a moment keeps holding with its last grip and ray (smoothing's tracking grace).
            if (grip == null && h.mode != null && smooth != null && frame.timeMs - h.seenMs <= smooth.trackingGraceMs) {
                h.justPinched = false
                continue
            }
            val own = h.rayFinder.update(hf, frame.head, frame.timeMs)
            // With the system's pointer serving the object, the ray for far hover and handles is the system's, while it
            // is on the object; the toolkit's own ray no longer reaches it.
            h.ray = if (sys == null || sp == null) own else if (sys.hovering(sp, frame.timeMs)) sp.ray else null
            h.ray?.let { h.lastRay = it }
            val pinching = h.pinch.update(hf)
            h.justPinched = pinching && !h.wasPinching
            h.wasPinching = pinching
            h.grip = grip
            if (grip != null) h.seenMs = frame.timeMs
            if (h.mode != null && !h.system && (!pinching || h.grip == null)) {
                if (h.mode == Mode.HANDLE) bounds?.end()
                h.mode = null
                changed = true
            }
        }
        // 2. New grabs: a pinch that starts at a handle, at the object, or with the ray on the object (or just off it,
        // within the far-grab grace).
        val box = box
        for (h in hands) {
            val grip = h.grip
            val ray = h.ray
            if (!h.justPinched || h.mode != null || grip == null) continue
            if (hands.any { it.mode == Mode.HANDLE }) continue // a handle drag is exclusive
            val b = bounds?.takeIf { it.visible && hands.none { o -> o.mode != null } }
            val nearHandle = b?.hitTest(box, grip.position, c)
            // Far grabs by the hand's pinch only without the system's pointer (it starts them below instead).
            val farHandle = if (nearHandle == null && sys == null) h.ray?.let { b?.hitTest(box, it, c) } else null
            when {
                nearHandle != null -> { b.begin(nearHandle, grip.position, current); h.mode = Mode.HANDLE; h.startRay = null }
                farHandle != null -> {
                    b!!.begin(farHandle.first, h.ray!!.at(farHandle.second), current)
                    h.mode = Mode.HANDLE; h.startRay = h.ray; h.startDistance = farHandle.second
                }
                box.distanceTo(grip.position) <= config.nearGrabM -> h.mode = Mode.NEAR
                // The ray on the object, or just off it after it was on it (the hover drawn on the frames before).
                sys == null && config.farGrab && ray != null && (rayHit(box, ray) != null || inGrace(h, box, ray, frame.timeMs)) -> h.mode = Mode.FAR
            }
            if (h.mode != null) changed = true
        }
        // 2b. Far grabs by the system's pointer: a press on the entity, taken once.
        if (sys != null) {
            for (h in hands) {
                val sp = sys.pointers[if (h.side == HandSide.LEFT) 0 else 1]
                if (!sys.takeDown(sp)) continue
                val r = sp.ray
                if (h.mode != null || r == null || !sys.pressed(sp, frame.timeMs)) continue // held already, or a tap
                if (hands.any { it.mode == Mode.HANDLE }) continue
                val grip = h.grip
                if (grip != null && box.distanceTo(grip.position) <= config.nearGrabM) continue // the near grab's
                val b = bounds?.takeIf { it.visible && hands.none { o -> o.mode != null } }
                val farHandle = b?.hitTest(box, r, c)
                when {
                    farHandle != null -> {
                        b.begin(farHandle.first, r.at(farHandle.second), current)
                        h.mode = Mode.HANDLE; h.startRay = r; h.startDistance = farHandle.second
                    }
                    config.farGrab -> h.mode = Mode.FAR
                    else -> continue
                }
                h.system = true; h.ray = r; h.lastRay = r; h.grip = Pose3(r.origin); h.seenMs = frame.timeMs
                changed = true
            }
        }
        // 3. Whenever the set of holding hands changes, continue from where the object is.
        if (changed) restart()
        // 4. Move the object.
        var holding = 0
        var handle: Hand? = null
        var holder: Hand? = null
        for (h in hands) {
            if (h.mode == null) continue
            holding++
            if (holder == null) holder = h
            if (h.mode == Mode.HANDLE && handle == null) handle = h
        }
        val before = current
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
                val h = holder!!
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
        // 5. Smooth what is drawn; on release the object stays where it was drawn.
        if (smooth != null && active) {
            if (started) filter.reset(before, frame.timeMs)
            current = filter.filter(current, frame.timeMs, smooth)
        } else if (!active) {
            filter.clear()
        }
        lastMs = frame.timeMs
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
        val sys = systemRay?.takeIf { it.active }
        // The system draws its cursor where its ray meets the entity: no hit for the app to draw there, unless asked for.
        val drawHits = sys == null || sys.config.drawCursor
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
                Mode.HANDLE -> { grabbing = grabbing or bit; if (h.startRay != null && ray != null && (drawHits || !h.system)) ray.at(h.startDistance) else null }
                Mode.FAR -> { grabbing = grabbing or bit; if (drawHits || !h.system) ray?.at(h.distance) else null }
                Mode.NEAR -> { grabbing = grabbing or bit; null }
                null -> {
                    val grip = h.grip
                    val nearHandle = if (grip != null) b?.hitTest(box, grip.position, c) else null
                    val farHandle = if (nearHandle == null && ray != null) b?.hitTest(box, ray, c) else null
                    if (hoveredHandle == null) hoveredHandle = nearHandle ?: farHandle?.first
                    val handleT = farHandle?.second
                    val t = if (ray != null) handleT ?: rayHit(box, ray) else null
                    val near = grip != null && box.distanceTo(grip.position) <= config.nearHoverM
                    if (near || t != null || nearHandle != null) hovered = hovered or bit
                    // The system's pointer on the entity hovers it, whether or not its ray meets the toolkit's bounds.
                    if (sys != null && ray != null) hovered = hovered or bit
                    // The hover a pinch soon after may still grab (farGrabGraceMs).
                    if (t != null && handleT == null) { h.rayOnMs = lastMs; h.rayOnSeen = true }
                    // A hit in the padding beside the bounds is drawn on the bounds, at the point nearest the ray.
                    if (t != null && drawHits) ray!!.at(t).let { if (handleT != null || rayPaddingDeg <= 0f) it else box.closestPoint(it) } else null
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
