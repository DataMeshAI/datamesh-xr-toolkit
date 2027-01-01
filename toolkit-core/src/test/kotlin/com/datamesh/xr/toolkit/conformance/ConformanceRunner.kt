// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.conformance

import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import com.datamesh.xr.toolkit.input.AdaptivePinchRelease
import com.datamesh.xr.toolkit.input.FarPointer
import com.datamesh.xr.toolkit.input.FarPointerConfig
import com.datamesh.xr.toolkit.input.FarTarget
import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandRayConfig
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.NearPinchConfig
import com.datamesh.xr.toolkit.input.PalmUpConfig
import com.datamesh.xr.toolkit.input.PalmUpRecognizer
import com.datamesh.xr.toolkit.input.PanelMapping
import com.datamesh.xr.toolkit.input.PinchConfig
import com.datamesh.xr.toolkit.input.PinchDragStick
import com.datamesh.xr.toolkit.input.PinchDragStickConfig
import com.datamesh.xr.toolkit.input.PinchRecognizer
import com.datamesh.xr.toolkit.input.PokeButton
import com.datamesh.xr.toolkit.input.PokeConfig
import com.datamesh.xr.toolkit.input.PokeOrPinchButtons
import com.datamesh.xr.toolkit.input.PokeStateMachine
import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.input.RectM
import com.datamesh.xr.toolkit.input.TrackingGrace
import com.datamesh.xr.toolkit.input.recording.MiniJson
import com.datamesh.xr.toolkit.input.StickState
import com.datamesh.xr.toolkit.interaction.HoldConfig
import com.datamesh.xr.toolkit.kit.game.AxisShape
import com.datamesh.xr.toolkit.kit.game.FlightSticks
import com.datamesh.xr.toolkit.kit.game.FlightSticksConfig
import com.datamesh.xr.toolkit.interaction.HoldToConfirm
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.manipulation.BoundsControl
import com.datamesh.xr.toolkit.solvers.manipulation.ConstraintSpace
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationConstraints
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationMath
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationSmoothing
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationPhase
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationTransform
import com.datamesh.xr.toolkit.solvers.manipulation.ObjectManipulator
import com.datamesh.xr.toolkit.solvers.manipulation.ObjectManipulatorConfig
import com.datamesh.xr.toolkit.solvers.manipulation.OrientedBox
import com.datamesh.xr.toolkit.solvers.manipulation.TransformConstraint
import com.datamesh.xr.toolkit.solvers.manipulation.TransformConstraints
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.tan

/**
 * The Kotlin conformance runner: replays a recording through one subject as `conformance/README.md` describes and
 * gives one output line per frame. It also collects, for the generator's margin guard, every continuous value a
 * discrete decision compared with a threshold on each frame (shared subjects only).
 */
internal object ConformanceRunner {
    /** Subjects the margin guard applies to: every subject but `anchor-arrow`, which is scripted with margins instead. */
    val sharedSubjects = setOf("pinch", "poke", "pinch-drag-stick", "tracking-grace", "hold", "poke-or-pinch", "palm-up", "hand-menu", "far-pointer", "object-manipulation", "flight-sticks") +
        ScriptSubjects.names

    /** Keys holding continuous values, per subject; every other key is discrete. */
    val continuousKeys = mapOf(
        "pinch" to emptySet(),
        "poke" to setOf("proximity", "depth"),
        "pinch-drag-stick" to setOf("anchor", "offset", "axes"),
        "tracking-grace" to emptySet(),
        "hold" to setOf("progress"),
        "poke-or-pinch" to setOf("proximity", "depth"),
        "palm-up" to emptySet(),
        "hand-menu" to setOf("position"),
        "far-pointer" to emptySet(),
        "object-manipulation" to setOf("position", "rotation", "scale"),
        "flight-sticks" to setOf("throttle", "yaw", "pitch", "roll"),
        "anchor-arrow" to setOf("x", "y", "rotationDeg"),
        "beside-anchor" to setOf("x", "y", "z"),
    ) + ScriptSubjects.names.associateWith { emptySet<String>() }

    /** A value a decision compared with a threshold on frame [frame]. */
    data class Margin(val frame: Int, val what: String, val value: Float, val threshold: Float) {
        val gap: Float get() = abs(value - threshold)
    }

    /** The parsed scenario line. */
    class Scenario(val raw: Map<*, *>) {
        /** The recording, or null for a script case. */
        val recording: String? = raw["recording"] as String?
        /** The steps of a script case (`recording` null), else null. */
        val script: List<*>? = raw["script"] as List<*>?
        val subject: String = raw["subject"] as String
        val hand: HandSide? = (raw["hand"] as String?)?.let { HandSide.valueOf(it.uppercase(Locale.ROOT)) }
        val config: Map<*, *> = raw["config"] as Map<*, *>? ?: emptyMap<Any, Any>()
        val scene: Map<*, *> = raw["scene"] as Map<*, *>? ?: emptyMap<Any, Any>()
        val tolerance: Double = raw["tolerance"] as Double? ?: 0.001

        init {
            require(raw["format"] == "datamesh-xr-conformance") { "not a conformance file (format ${raw["format"]})" }
            require((raw["version"] as Double).toInt() == 1) { "unsupported version ${raw["version"]}" }
        }

        companion object {
            fun parse(line: String) = Scenario(MiniJson.parse(line) as Map<*, *>)
        }
    }

    /** The output of one run: one line (key to value, Kotlin types) per frame, and the margins. */
    class Run(val lines: List<Map<String, Any?>>, val margins: List<Margin>)

    /** Whether this runner implements [subject]. Check it before reading the case's recording. */
    fun implements(subject: String): Boolean = subject in continuousKeys

    /** Runs a case: a script subject over its steps, any other subject over the recording [frames] returns. */
    fun run(s: Scenario, frames: () -> List<HandsFrame>): Run =
        if (s.subject in ScriptSubjects.all) ScriptSubjects.run(s) else run(s, frames())

    fun run(s: Scenario, frames: List<HandsFrame>): Run {
        val margins = mutableListOf<Margin>()
        val step: (Int, HandsFrame) -> Map<String, Any?> = when (s.subject) {
            "pinch" -> pinch(s, margins)
            "poke" -> poke(s, margins)
            "pinch-drag-stick" -> stick(s, margins)
            "tracking-grace" -> grace(s)
            "hold" -> hold(s, margins)
            "poke-or-pinch" -> pokeOrPinch(s, margins)
            "palm-up" -> palmUp(s, margins)
            "hand-menu" -> handMenu(s, margins)
            "far-pointer" -> farPointer(s, margins)
            "object-manipulation" -> objectManipulation(s, margins)
            "flight-sticks" -> flightSticks(s, margins)
            else -> throw IllegalArgumentException("unknown subject ${s.subject}")
        }
        val lines = frames.mapIndexed { i, f -> linkedMapOf<String, Any?>("i" to i, "t" to f.timeMs) + step(i, f) }
        return Run(lines, margins)
    }

    // ---- Subjects ----

    private fun pinch(s: Scenario, margins: MutableList<Margin>): (Int, HandsFrame) -> Map<String, Any?> {
        s.config.only("pinchM", "releaseM", "adaptive")
        val config = pinchConfig(s.config); val adaptive = adaptive(s.config)
        val left = GuardedPinch(config, adaptive, "left"); val right = GuardedPinch(config, adaptive, "right")
        return { i, f -> linkedMapOf("left" to left.update(i, f.left, margins), "right" to right.update(i, f.right, margins)) }
    }

    private fun poke(s: Scenario, margins: MutableList<Margin>): (Int, HandsFrame) -> Map<String, Any?> {
        val config = pokeConfig(s.config)
        val panel = pose(s.scene["panel"]); val buttons = buttons(s.scene["buttons"])
        val poke = PokeStateMachine(config)
        return { i, f ->
            val tip = tip(f.hand(s.hand!!))?.let { panel.inverseTransformPoint(it) }
            pokeMargins(i, tip, buttons, config, margins)
            val r = poke.update(tip, buttons, f.timeMs)
            pokeKeys(r.visuals, r.clicked)
        }
    }

    private fun stick(s: Scenario, margins: MutableList<Margin>): (Int, HandsFrame) -> Map<String, Any?> {
        val config = stickConfig(s.config)
        val frame = pose(s.scene["frame"] ?: listOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0))
        val stick = PinchDragStick(config).apply { followHand = s.config["followHand"] == true }
        val shadow = GuardedPinch(config.pinch, config.adaptive, "pinch")
        var lastT: Long? = null
        return { i, f ->
            val hand = f.hand(s.hand!!)
            val tracked = PinchRecognizer.distance(hand) != null
            // The stick feeds its recognizer only on tracked frames; so does the shadow that measures the margins.
            if (tracked) shadow.update(i, hand, margins)
            val st = stick.update(hand, f.timeMs, frame)
            if (tracked) {
                val dt = lastT?.let { f.timeMs - it } ?: 0L
                lastT = f.timeMs
                if (st.active && dt > 0) margins += Margin(i, "opening speed", stick.openingSpeed, config.openingFreezeSpeed)
            }
            linkedMapOf("active" to st.active, "anchor" to st.anchor?.list(), "offset" to st.offset.list(), "axes" to st.axes.list())
        }
    }

    /**
     * Two sticks and their shaping, as [FlightSticks.update] runs them (checked against it on every frame), with the
     * pinch and opening-speed margins of each hand.
     */
    private fun flightSticks(s: Scenario, margins: MutableList<Margin>): (Int, HandsFrame) -> Map<String, Any?> {
        val config = flightConfig(s.config)
        val identity = listOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0)
        val leftFrame = pose(s.scene["leftFrame"] ?: identity); val rightFrame = pose(s.scene["rightFrame"] ?: identity)
        val sticks = FlightSticks(config)
        class Hand(val side: HandSide, val c: PinchDragStickConfig) {
            val stick = PinchDragStick(c)
            val shadow = GuardedPinch(c.pinch, c.adaptive, side.name.lowercase(Locale.ROOT))
            var lastT: Long? = null
            fun update(i: Int, f: HandsFrame, frame: Pose3): Pair<StickState, Boolean> {
                val hand = f.hand(side)
                val tracked = PinchRecognizer.distance(hand) != null
                if (tracked) shadow.update(i, hand, margins)
                val st = stick.update(hand, f.timeMs, frame)
                if (tracked) {
                    val dt = lastT?.let { f.timeMs - it } ?: 0L
                    lastT = f.timeMs
                    if (st.active && dt > 0) margins += Margin(i, "${shadow.name} opening speed", stick.openingSpeed, c.openingFreezeSpeed)
                }
                return st to tracked
            }
        }
        val left = Hand(HandSide.LEFT, config.left); val right = Hand(HandSide.RIGHT, config.right)
        return { i, f ->
            val (l, lt) = left.update(i, f, leftFrame); val (r, rt) = right.update(i, f, rightFrame)
            val a = FlightSticks.axes(l, lt, leftFrame.rotation, r, rt, rightFrame.rotation, config)
            val b = sticks.update(f, leftFrame, rightFrame)
            check(a.toString() == b.toString()) { "frame $i: FlightSticks.update gave $b, the runner $a" }
            linkedMapOf("left" to a.leftActive, "right" to a.rightActive,
                "throttle" to a.throttle, "yaw" to a.yaw, "pitch" to a.pitch, "roll" to a.roll)
        }
    }

    private fun grace(s: Scenario): (Int, HandsFrame) -> Map<String, Any?> {
        s.config.only("graceMs")
        val g = TrackingGrace(s.config.long("graceMs", TrackingGrace().graceMs))
        return { _, f -> linkedMapOf("tracked" to g.update(PinchRecognizer.distance(f.hand(s.hand!!)) != null, f.timeMs)) }
    }

    private fun hold(s: Scenario, margins: MutableList<Margin>): (Int, HandsFrame) -> Map<String, Any?> {
        s.config.only("holdMs", "pinch")
        val hold = HoldToConfirm(HoldConfig(s.config.long("holdMs", HoldConfig().holdMs)))
        val pinch = GuardedPinch(pinchConfig(s.config.obj("pinch")), null, "pinch")
        return { i, f ->
            val pressed = pinch.update(i, f.hand(s.hand!!), margins)
            val h = hold.update(pressed, f.timeMs)
            linkedMapOf("pressed" to pressed, "fired" to h.fired, "progress" to h.progress)
        }
    }

    private fun pokeOrPinch(s: Scenario, margins: MutableList<Margin>): (Int, HandsFrame) -> Map<String, Any?> {
        s.config.only("poke", "nearPinch")
        val poke = pokeConfig(s.config.obj("poke"))
        val near = nearPinchConfig(s.config.obj("nearPinch"))
        val panel = pose(s.scene["panel"]); val buttons = buttons(s.scene["buttons"])
        val subject = PokeOrPinchButtons(poke, near)
        val shadow = GuardedPinch(near.pinch, null, "pinch")
        return { i, f ->
            val hand = f.hand(s.hand!!)
            val tracked = PinchRecognizer.distance(hand) != null
            if (tracked) {
                val tip = panel.inverseTransformPoint(tip(hand)!!)
                val point = panel.inverseTransformPoint(pinchPoint(hand!!))
                val pinching = shadow.update(i, hand, margins)
                aimMargins(i, tip, point, buttons, near, margins)
                // Without a pinch the poke sees the fingertip (a pinch press always ends when the pinch does).
                if (!pinching) pokeMargins(i, tip, buttons, poke, margins)
            }
            val r = subject.update(hand, panel, buttons, f.timeMs)
            pokeKeys(r.visuals, r.clicked) + linkedMapOf("pressed" to r.pressed, "aimed" to r.aimed)
        }
    }

    private fun palmUp(s: Scenario, margins: MutableList<Margin>): (Int, HandsFrame) -> Map<String, Any?> {
        val d = PalmUpConfig()
        s.config.only("facingAngleDeg", "hideAngleDeg", "openDistanceM", "dwellMs", "graceMs")
        val config = PalmUpConfig(
            s.config.float("facingAngleDeg", d.facingAngleDeg), s.config.float("hideAngleDeg", d.hideAngleDeg),
            s.config.float("openDistanceM", d.openDistanceM), s.config.long("dwellMs", d.dwellMs), s.config.long("graceMs", d.graceMs),
        )
        val r = PalmUpRecognizer(config)
        return { i, f ->
            palmMargins(i, f, config, margins)
            r.update(f).let { linkedMapOf("shown" to it.shown, "side" to it.side?.name?.lowercase(Locale.ROOT)) }
        }
    }

    private fun handMenu(s: Scenario, margins: MutableList<Margin>): (Int, HandsFrame) -> Map<String, Any?> {
        s.config.only()
        val count = (s.scene["buttonCount"] as Double).toInt()
        val metresPerDp = (s.scene["metresPerDp"] as Double).toFloat()
        val engine = HandMenuEngine()
        val n = count.coerceAtMost(HandMenuLayout.MaxButtons)
        val buttons = PanelMapping(HandMenuLayout.width(n), HandMenuLayout.height(n), metresPerDp).buttons(HandMenuLayout.buttons(n))
        return { i, f ->
            palmMargins(i, f, PalmUpConfig(), margins)
            val m = engine.update(f, count, { true }, metresPerDp)
            val pose = m.pose
            if (m.shown && pose != null) {
                // The other hand's fingertip in the (smoothed) menu's frame, as the engine's poke sees it.
                val other = if (m.side == HandSide.LEFT) f.right else f.left
                other?.takeIf { it.tracked }?.get(HandJoint.INDEX_TIP)?.let { pokeMargins(i, pose.inverseTransformPoint(it.position), buttons, PokeConfig(), margins) }
            }
            linkedMapOf(
                "shown" to m.shown, "side" to m.side?.name?.lowercase(Locale.ROOT), "clicked" to m.clicked,
                "phase" to m.visuals.map { it.phase.name }, "position" to m.pose?.position?.list(),
            )
        }
    }

    private fun farPointer(s: Scenario, margins: MutableList<Margin>): (Int, HandsFrame) -> Map<String, Any?> {
        s.config.only()
        val panel = pose(s.scene["panel"]); val buttons = buttons(s.scene["buttons"])
        s.scene.only("panel", "buttons", "pressSlopDeg")
        val config = FarPointerConfig()
        val pointer = FarPointer(config)
        pointer.pressSlopDeg = s.scene.float("pressSlopDeg", 0f)
        val slopTan = tan(pointer.pressSlopDeg * PI / 180).toFloat()
        var pressedButton: Int? = null
        val shadow = GuardedPinch(config.pinch, null, "pinch")
        return { i, f ->
            val hand = f.hand(s.hand!!)
            shadow.update(i, hand, margins)
            val head = f.head
            if (hand != null && hand.tracked && head != null) rayMargins(i, hand, head, config.ray, margins)
            val r = pointer.update(hand, f.head, listOf(FarTarget(panel, buttons)), f.timeMs)
            r.ray?.let { hitMargins(i, it, panel, buttons, config.maxDistanceM, margins) }
            // While a press holds: the ray against the pressed button's margin (the slop seen from the head).
            val ray = r.ray
            val held = pressedButton
            if (held != null && ray != null && head != null && slopTan > 0f) {
                val local = ray.toLocal(panel)
                if (local.origin.z > 0f && local.direction.z < 0f) {
                    val t = -local.origin.z / local.direction.z
                    val p = local.at(t)
                    rectMargins(i, "ray in slop of button $held", p.x, p.y, buttons[held].rect, head.position.distanceTo(ray.at(t)) * slopTan, margins)
                }
            }
            pressedButton = r.targets[0].visuals.indexOfFirst { it.phase == PressPhase.PRESSED }.takeIf { it >= 0 }
            linkedMapOf(
                "pinching" to r.pinching, "clicked" to r.clicked?.let { listOf(it.first, it.second) },
                "phase" to r.targets[0].visuals.map { it.phase.name },
            )
        }
    }

    private fun objectManipulation(s: Scenario, margins: MutableList<Margin>): (Int, HandsFrame) -> Map<String, Any?> {
        val config = manipulatorConfig(s.config)
        s.scene.only("pose", "halfExtents", "constraints", "bounds", "smoothing", "rayPaddingDeg", "farGrabGraceMs", "farGrabGraceDeg")
        val half = (s.scene["halfExtents"] as List<*>).map { (it as Double).toFloat() / 1000f }.let { Vec3(it[0], it[1], it[2]) }
        val m = ObjectManipulator(ManipulationTransform(pose(s.scene["pose"])), half, config)
        m.transformConstraints = (s.scene["constraints"] as List<*>? ?: emptyList<Any>()).map { constraint(it) }
        if (s.scene["bounds"] == true) m.bounds = BoundsControl().also { it.visible = true }
        m.smoothing = (s.scene["smoothing"] as Map<*, *>?)?.let { smoothing(it) }
        m.rayPaddingDeg = s.scene.float("rayPaddingDeg", 0f)
        m.farGrabGraceMs = s.scene.long("farGrabGraceMs", 200L)
        m.farGrabGraceDeg = s.scene.float("farGrabGraceDeg", 5f)
        val shadows = HandSide.entries.map { GuardedPinch(config.pinch, null, it.name.lowercase(Locale.ROOT)) }
        var holding = emptySet<HandSide>()
        // Per hand: the last frame its ray was on the box while not holding (index, time, box, ray), for the grace.
        val lastOn = arrayOfNulls<Triple<Pair<Int, Long>, OrientedBox, Ray3>>(2)
        return { i, f ->
            val box = m.box // the bounds a new grab is tested against: the transform before this frame
            val wasHolding = holding
            val just = HandSide.entries.filterIndexed { k, side ->
                val was = shadows[k].pinching
                shadows[k].update(i, f.hand(side), margins) && !was
            }
            val st = m.update(f)
            holding = st.grabbing
            for (side in HandSide.entries) {
                val hand = f.hand(side)
                val name = side.name.lowercase(Locale.ROOT)
                val ray = st.rays[side]
                if (side in just && side !in wasHolding) {
                    val grip = ManipulationMath.grip(hand)
                    val b = m.bounds
                    if (grip != null && b != null && b.visible && wasHolding.isEmpty()) handleMargins(i, name, b, box, grip.position, config.constraints, margins)
                    val near = grip?.let { box.distanceTo(it.position) }
                    if (near != null) margins += Margin(i, "$name near grab distance", near, config.nearGrabM)
                    if (near == null || near > config.nearGrabM) {
                        if (hand != null && hand.tracked && f.head != null) rayMargins(i, hand, f.head!!, config.ray, margins)
                        if (ray != null) slabMargins(i, name, box, ray, margins)
                        if (ray != null && m.rayPaddingDeg > 0f) paddedMargins(i, name, box, ray, m.rayPaddingDeg, margins)
                        // A far grab through the grace: the time since the ray was last on the box, that frame's test,
                        // and the wider test now.
                        val on = lastOn[side.ordinal]
                        if (ray != null && config.farGrab && m.farGrabGraceMs > 0L && on != null && paddedHit(box, ray, m.rayPaddingDeg) == null) {
                            margins += Margin(i, "$name far grab grace time", (f.timeMs - on.first.second).toFloat(), m.farGrabGraceMs.toFloat())
                            slabMargins(on.first.first, "$name last on", on.second, on.third, margins)
                            if (m.rayPaddingDeg > 0f) paddedMargins(on.first.first, "$name last on", on.second, on.third, m.rayPaddingDeg, margins)
                            paddedMargins(i, "$name grace", box, ray, m.rayPaddingDeg + m.farGrabGraceDeg, margins)
                        }
                    }
                }
                if (side !in st.grabbing && st.hoveredHandle == null && ray != null && m.rayHit(ray) != null) lastOn[side.ordinal] = Triple(i to f.timeMs, m.box, ray)
                // A far grab holds still while its ray is hidden: the palm checks must be clear while it holds.
                if (st.phase == ManipulationPhase.FAR && side in st.grabbing && hand != null && hand.tracked && f.head != null) {
                    rayMargins(i, hand, f.head!!, config.ray, margins)
                }
            }
            val p = st.transform.pose
            linkedMapOf(
                "phase" to st.phase.name, "position" to p.position.list(),
                "rotation" to listOf(p.rotation.x, p.rotation.y, p.rotation.z, p.rotation.w), "scale" to st.transform.scale,
            )
        }
    }

    // ---- Margins ----

    /** A [PinchRecognizer] fed like the subject's, recording how close each decision came to its threshold. */
    private class GuardedPinch(val config: PinchConfig, val adaptive: AdaptivePinchRelease?, val name: String) {
        val r = PinchRecognizer(config, adaptive)
        val pinching: Boolean get() = r.pinching

        fun update(i: Int, hand: HandFrame?, margins: MutableList<Margin>): Boolean {
            val d = PinchRecognizer.distance(hand)
            val was = r.pinching
            val now = r.step(d, config, adaptive)
            if (d != null) {
                margins += if (was) Margin(i, "$name gap vs release", d, r.releaseLimit(config, adaptive))
                else Margin(i, "$name gap vs start", d, config.pinchM)
            }
            return now
        }
    }

    private const val EPS = 1e-4f

    /** Rectangle containment of (x, y) in [r] grown by [m]: the edge margins, when the other coordinate is inside. */
    private fun rectMargins(i: Int, what: String, x: Float, y: Float, r: RectM, m: Float, margins: MutableList<Margin>) {
        val l = r.left - m; val b = r.bottom - m; val rt = r.right + m; val t = r.top + m
        if (y in b - EPS..t + EPS) { margins += Margin(i, "$what x vs left", x, l); margins += Margin(i, "$what x vs right", x, rt) }
        if (x in l - EPS..rt + EPS) { margins += Margin(i, "$what y vs bottom", y, b); margins += Margin(i, "$what y vs top", y, t) }
    }

    private fun inside(x: Float, y: Float, r: RectM, m: Float) = x in r.left - m - EPS..r.right + m + EPS && y in r.bottom - m - EPS..r.top + m + EPS

    private fun pokeMargins(i: Int, tip: Vec3?, buttons: List<PokeButton>, c: PokeConfig, margins: MutableList<Margin>) {
        if (tip == null) return
        buttons.forEachIndexed { k, b ->
            rectMargins(i, "poke tip on button $k", tip.x, tip.y, b.rect, 0f, margins)
            if (!inside(tip.x, tip.y, b.rect, 0f)) return@forEachIndexed
            margins += Margin(i, "poke z vs start", tip.z, c.startPushM)
            margins += Margin(i, "poke z vs near", tip.z, c.nearDistanceM)
            val depth = (c.startPushM - tip.z) / c.pressTravelM
            if (depth > 0f && depth < 1f) {
                margins += Margin(i, "poke depth vs press", depth, c.pressThreshold)
                margins += Margin(i, "poke depth vs release", depth, c.releaseThreshold)
            }
        }
    }

    private fun aimMargins(i: Int, tip: Vec3, point: Vec3, buttons: List<PokeButton>, c: NearPinchConfig, margins: MutableList<Margin>) {
        val candidates = mutableListOf<Pair<Int, Float>>()
        buttons.forEachIndexed { k, b ->
            if (!b.enabled) return@forEachIndexed
            val centre = Vec3((b.rect.left + b.rect.right) / 2f, (b.rect.bottom + b.rect.top) / 2f, 0f)
            for ((name, p) in listOf("tip" to tip, "point" to point)) {
                val zIn = abs(p.z) <= c.aimDepthM + EPS
                if (zIn) rectMargins(i, "aim $name on button $k", p.x, p.y, b.rect, c.aimMarginM, margins)
                if (inside(p.x, p.y, b.rect, c.aimMarginM)) margins += Margin(i, "aim $name depth on button $k", abs(p.z), c.aimDepthM)
                if (zIn && inside(p.x, p.y, b.rect, c.aimMarginM)) candidates += k to p.distanceTo(centre)
            }
        }
        val best = candidates.minByOrNull { it.second } ?: return
        candidates.filter { it.first != best.first }.forEach { margins += Margin(i, "aim tie ${best.first}/${it.first}", it.second, best.second) }
    }

    /** Palm up: the open-fingers average and the facing angle of every hand that could qualify. */
    private fun palmMargins(i: Int, f: HandsFrame, c: PalmUpConfig, margins: MutableList<Margin>) {
        val head = f.head ?: return
        for (side in HandSide.entries) {
            val hand = f.hand(side)?.takeIf { it.tracked } ?: continue
            val palm = hand[HandJoint.PALM] ?: continue
            val tips = listOf(HandJoint.INDEX_TIP, HandJoint.MIDDLE_TIP, HandJoint.RING_TIP).mapNotNull { hand[it] }
            if (tips.size < 3) continue
            val open = (tips.sumOf { it.position.distanceTo(palm.position).toDouble() } / tips.size).toFloat()
            val name = side.name.lowercase(Locale.ROOT)
            margins += Margin(i, "$name fingers open", open, c.openDistanceM)
            if (open <= c.openDistanceM) continue
            val angle = PalmUpRecognizer.palmFacingAngleDeg(palm, head.position)
            margins += Margin(i, "$name palm angle vs facing", angle, c.facingAngleDeg)
            margins += Margin(i, "$name palm angle vs hide", angle, c.hideAngleDeg)
        }
    }

    /** Hand ray: the palm-turned checks that hide the ray. */
    private fun rayMargins(i: Int, hand: HandFrame, head: Pose3, c: HandRayConfig, margins: MutableList<Margin>) {
        val palm = hand[HandJoint.PALM] ?: return
        val normal = -palm.up
        if (c.palmTowardHeadMax >= 0f) margins += Margin(i, "palm toward head", normal dot -head.forward, c.palmTowardHeadMax)
        if (c.palmUpMax >= 0f) margins += Margin(i, "palm up", normal dot Vec3.UP, c.palmUpMax)
    }

    /** Far hit: the front-face test, the distance limit and the button edges where the (smoothed) ray meets the panel. */
    private fun hitMargins(i: Int, ray: Ray3, panel: Pose3, buttons: List<PokeButton>, maxDistanceM: Float, margins: MutableList<Margin>) {
        val local = ray.toLocal(panel)
        margins += Margin(i, "ray origin in front", local.origin.z, 0f)
        margins += Margin(i, "ray direction into the face", local.direction.z, 0f)
        if (local.origin.z <= 0f || local.direction.z >= 0f) return
        val t = -local.origin.z / local.direction.z
        margins += Margin(i, "hit distance vs max", t, maxDistanceM)
        val p = local.at(t)
        buttons.forEachIndexed { k, b -> rectMargins(i, "ray on button $k", p.x, p.y, b.rect, 0f, margins) }
    }

    /** A pinch at [point]: the handles within reach (and how far the nearest is from the next one). */
    private fun handleMargins(i: Int, name: String, b: BoundsControl, box: OrientedBox, point: Vec3, c: ManipulationConstraints, margins: MutableList<Margin>) {
        val d = b.handles(box, c).map { it.position.distanceTo(point) }.sorted()
        for (k in d.indices.take(3)) margins += Margin(i, "$name handle radius", d[k], b.config.nearRadiusM)
        if (d.size > 1 && d[0] <= b.config.nearRadiusM) margins += Margin(i, "$name handle tie", d[1], d[0])
    }

    /** The slab test of [ray] against [box]: how far the ray's entry is before its exit (a hit needs both >= 0). */
    private fun slabMargins(i: Int, name: String, box: OrientedBox, ray: Ray3, margins: MutableList<Margin>) {
        val local = ray.toLocal(box.pose)
        val o = listOf(local.origin.x, local.origin.y, local.origin.z)
        val d = listOf(local.direction.x, local.direction.y, local.direction.z)
        val h = listOf(box.halfExtents.x, box.halfExtents.y, box.halfExtents.z)
        var near = Float.NEGATIVE_INFINITY
        var far = Float.POSITIVE_INFINITY
        for (a in 0..2) {
            if (abs(d[a]) < 1e-8f) { margins += Margin(i, "$name ray on box (parallel)", abs(o[a]), h[a]); continue }
            val t1 = (-h[a] - o[a]) / d[a]; val t2 = (h[a] - o[a]) / d[a]
            near = maxOf(near, minOf(t1, t2)); far = minOf(far, maxOf(t1, t2))
        }
        margins += Margin(i, "$name ray on box", far - near, 0f)
        margins += Margin(i, "$name ray box ahead", far, 0f)
    }

    /** Where [ray] hits [box] grown by [padDeg] as the manipulator tests it, or null. */
    private fun paddedHit(box: OrientedBox, ray: Ray3, padDeg: Float): Float? {
        box.intersect(ray)?.let { return it }
        if (padDeg <= 0f) return null
        val along = (box.pose.position - ray.origin) dot ray.direction
        if (along <= 0f) return null
        val r = along * kotlin.math.tan(Math.toRadians(padDeg.toDouble()).toFloat())
        return OrientedBox(box.pose, Vec3(box.halfExtents.x + r, box.halfExtents.y + r, box.halfExtents.z + r)).intersect(ray)
    }

    /** The padded box a far grab is tested against when the exact one misses ([ObjectManipulator.rayPaddingDeg]). */
    private fun paddedMargins(i: Int, name: String, box: OrientedBox, ray: Ray3, padDeg: Float, margins: MutableList<Margin>) {
        val along = (box.pose.position - ray.origin) dot ray.direction
        margins += Margin(i, "$name padded box ahead", along, 0f)
        if (along <= 0f) return
        val r = along * kotlin.math.tan(Math.toRadians(padDeg.toDouble()).toFloat())
        slabMargins(i, "$name padded", OrientedBox(box.pose, Vec3(box.halfExtents.x + r, box.halfExtents.y + r, box.halfExtents.z + r)), ray, margins)
    }

    /** A [ManipulationSmoothing] with the defaults of spec version 1 and the given overrides. */
    private fun smoothing(o: Map<*, *>): ManipulationSmoothing {
        o.only("positionMinCutoffHz", "positionBeta", "rotationMinCutoffHz", "rotationBeta", "scaleMinCutoffHz", "scaleBeta", "derivativeCutoffHz", "trackingGraceMs")
        val d = ManipulationSmoothing()
        return ManipulationSmoothing(o.float("positionMinCutoffHz", d.positionMinCutoffHz), o.float("positionBeta", d.positionBeta),
            o.float("rotationMinCutoffHz", d.rotationMinCutoffHz), o.float("rotationBeta", d.rotationBeta),
            o.float("scaleMinCutoffHz", d.scaleMinCutoffHz), o.float("scaleBeta", d.scaleBeta),
            o.float("derivativeCutoffHz", d.derivativeCutoffHz), o.long("trackingGraceMs", d.trackingGraceMs))
    }

    // ---- Config and scene ----

    private fun Map<*, *>.only(vararg keys: String) {
        val extra = this.keys.map { it.toString() } - keys.toSet()
        require(extra.isEmpty()) { "unknown config keys $extra" }
    }

    private fun Map<*, *>.float(key: String, default: Float) = (this[key] as Double?)?.toFloat() ?: default
    private fun Map<*, *>.long(key: String, default: Long) = (this[key] as Double?)?.toLong() ?: default
    private fun Map<*, *>.obj(key: String): Map<*, *> = this[key] as Map<*, *>? ?: emptyMap<Any, Any>()

    private fun pinchConfig(m: Map<*, *>): PinchConfig {
        val d = PinchConfig()
        return PinchConfig(m.float("pinchM", d.pinchM), m.float("releaseM", d.releaseM))
    }

    private fun adaptive(m: Map<*, *>): AdaptivePinchRelease? {
        val a = m["adaptive"] as Map<*, *>? ?: return null
        a.only("openM", "minAboveStartM")
        val d = AdaptivePinchRelease()
        return AdaptivePinchRelease(a.float("openM", d.openM), a.float("minAboveStartM", d.minAboveStartM))
    }

    private fun pokeConfig(m: Map<*, *>): PokeConfig {
        m.only("nearDistanceM", "startPushM", "pressTravelM", "pressThreshold", "releaseThreshold", "debounceMs")
        val d = PokeConfig()
        return PokeConfig(
            m.float("nearDistanceM", d.nearDistanceM), m.float("startPushM", d.startPushM), m.float("pressTravelM", d.pressTravelM),
            m.float("pressThreshold", d.pressThreshold), m.float("releaseThreshold", d.releaseThreshold), m.long("debounceMs", d.debounceMs),
        )
    }

    private fun nearPinchConfig(m: Map<*, *>): NearPinchConfig {
        m.only("pinch", "aimMarginM", "aimDepthM", "aimGraceMs")
        val d = NearPinchConfig()
        return NearPinchConfig(
            pinchConfig(m.obj("pinch").also { it.only("pinchM", "releaseM") }),
            m.float("aimMarginM", d.aimMarginM), m.float("aimDepthM", d.aimDepthM), m.long("aimGraceMs", d.aimGraceMs),
        )
    }

    /** A stick config: [d] (the defaults, or a preset's stick) with the overrides in [m]. */
    private fun stickConfig(m: Map<*, *>, d: PinchDragStickConfig = PinchDragStickConfig()): PinchDragStickConfig {
        m.only(
            "pinch", "adaptive", "travelM", "deadZoneM", "crossConeY", "crossConeX", "smoothingHz", "smoothingSpeedGain",
            "openingFreezeSpeed", "openingFreezeMs", "lostGraceMs",
            "followHand", // a property of the stick, not of its config
        )
        val pinch = m.obj("pinch").also { it.only("pinchM", "releaseM") }
        return PinchDragStickConfig(
            pinch = PinchConfig(pinch.float("pinchM", d.pinch.pinchM), pinch.float("releaseM", d.pinch.releaseM)),
            adaptive = if ("adaptive" in m) adaptive(m) else d.adaptive,
            travelM = m.float("travelM", d.travelM), deadZoneM = m.float("deadZoneM", d.deadZoneM),
            crossConeY = m.float("crossConeY", d.crossConeY), crossConeX = m.float("crossConeX", d.crossConeX),
            smoothingHz = m.float("smoothingHz", d.smoothingHz), smoothingSpeedGain = m.float("smoothingSpeedGain", d.smoothingSpeedGain),
            openingFreezeSpeed = m.float("openingFreezeSpeed", d.openingFreezeSpeed),
            openingFreezeMs = m.long("openingFreezeMs", d.openingFreezeMs), lostGraceMs = m.long("lostGraceMs", d.lostGraceMs),
        )
    }

    /** An axis shape: [d] with the overrides in [m]. */
    private fun axisShape(m: Map<*, *>, d: AxisShape): AxisShape {
        m.only("travelM", "deadZoneM", "crossCone", "expo")
        return AxisShape(m.float("travelM", d.travelM), m.float("deadZoneM", d.deadZoneM), m.float("crossCone", d.crossCone), m.float("expo", d.expo))
    }

    /** The flight sticks' config: [FlightSticks.Mode2Hands] with the overrides in [m] (`rightRadial` null: per axis). */
    private fun flightConfig(m: Map<*, *>): FlightSticksConfig {
        m.only("left", "right", "yaw", "throttle", "roll", "pitch", "rightRadial")
        val d = FlightSticks.Mode2Hands
        val radial = when {
            "rightRadial" !in m -> d.rightRadial
            m["rightRadial"] == null -> null
            else -> axisShape(m.obj("rightRadial"), d.rightRadial ?: AxisShape())
        }
        return FlightSticksConfig(
            left = stickConfig(m.obj("left"), d.left).also { require("followHand" !in m.obj("left")) { "no followHand here" } },
            right = stickConfig(m.obj("right"), d.right).also { require("followHand" !in m.obj("right")) { "no followHand here" } },
            yaw = axisShape(m.obj("yaw"), d.yaw), throttle = axisShape(m.obj("throttle"), d.throttle),
            roll = axisShape(m.obj("roll"), d.roll), pitch = axisShape(m.obj("pitch"), d.pitch), rightRadial = radial,
        )
    }

    private fun manipulatorConfig(m: Map<*, *>): ObjectManipulatorConfig {
        m.only("constraints", "nearGrabM", "nearHoverM", "farGrab", "farDistanceGain", "minFarDistanceM", "pinch")
        val d = ObjectManipulatorConfig()
        val c = m.obj("constraints").also { it.only("allowMove", "allowRotate", "allowScale", "keepUpright", "minScale", "maxScale") }
        val dc = ManipulationConstraints()
        return ObjectManipulatorConfig(
            constraints = ManipulationConstraints(
                c["allowMove"] as Boolean? ?: dc.allowMove, c["allowRotate"] as Boolean? ?: dc.allowRotate,
                c["allowScale"] as Boolean? ?: dc.allowScale, c["keepUpright"] as Boolean? ?: dc.keepUpright,
                c.float("minScale", dc.minScale), c.float("maxScale", dc.maxScale),
            ),
            nearGrabM = m.float("nearGrabM", d.nearGrabM), nearHoverM = m.float("nearHoverM", d.nearHoverM),
            farGrab = m["farGrab"] as Boolean? ?: d.farGrab, farDistanceGain = m.float("farDistanceGain", d.farDistanceGain),
            minFarDistanceM = m.float("minFarDistanceM", d.minFarDistanceM),
            pinch = pinchConfig(m.obj("pinch").also { it.only("pinchM", "releaseM") }),
        )
    }

    /** A scene constraint: an object with one key, a [TransformConstraints] factory name, and its arguments. */
    private fun constraint(v: Any?): TransformConstraint {
        val o = v as Map<*, *>
        require(o.size == 1) { "a constraint is an object with one key: $o" }
        val (name, args) = o.entries.single()
        fun axes(): List<Boolean> = (args as List<*>).let { a -> require(a.size == 3 || (a.size == 4 && name == "moveAxes")) { "$name takes [x, y, z]" }; a.take(3).map { it as Boolean } }
        fun obj(vararg keys: String): Map<*, *> = (args as Map<*, *>? ?: emptyMap<Any, Any>()).also { it.only(*keys) }
        return when (name) {
            "moveAxes" -> axes().let { a ->
                val space = when ((args as List<*>).getOrNull(3)) { null, "world" -> ConstraintSpace.WORLD; "local" -> ConstraintSpace.LOCAL; else -> throw IllegalArgumentException("moveAxes space") }
                TransformConstraints.moveAxes(a[0], a[1], a[2], space)
            }
            "rotationAxes" -> axes().let { a -> TransformConstraints.rotationAxes(a[0], a[1], a[2]) }
            "faceUser" -> obj("yawOnly", "back").let { a -> TransformConstraints.faceUser(a["yawOnly"] as Boolean? ?: true, a["back"] as Boolean? ?: false) }
            "fixedDistance" -> obj().let { TransformConstraints.fixedDistance() }
            "fixedRotationToUser" -> obj().let { TransformConstraints.fixedRotationToUser() }
            "fixedRotationToWorld" -> obj().let { TransformConstraints.fixedRotationToWorld() }
            "onlyIn" -> obj("phases", "constraint").let { a ->
                val phases = (a["phases"] as List<*>).map { ManipulationPhase.valueOf(it as String) }.toSet()
                TransformConstraints.onlyIn(phases, constraint(a["constraint"]))
            }
            else -> throw IllegalArgumentException("unknown constraint $name")
        }
    }

    /** A scene pose: x, y, z in millimetres and the quaternion x, y, z, w. */
    private fun pose(v: Any?): Pose3 {
        val n = (v as List<*>).map { (it as Double).toFloat() }
        require(n.size == 7) { "a pose has 7 numbers" }
        return Pose3(Vec3(n[0] / 1000f, n[1] / 1000f, n[2] / 1000f), Quat(n[3], n[4], n[5], n[6]))
    }

    private fun buttons(v: Any?): List<PokeButton> = (v as List<*>).map { b ->
        val o = b as Map<*, *>
        val r = (o["rect"] as List<*>).map { (it as Double).toFloat() / 1000f }
        PokeButton(RectM(r[0], r[1], r[2], r[3]), o["enabled"] as Boolean? ?: true)
    }

    private fun tip(hand: HandFrame?): Vec3? =
        if (PinchRecognizer.distance(hand) == null) null else hand!![HandJoint.INDEX_TIP]!!.position

    private fun pinchPoint(hand: HandFrame): Vec3 = (hand[HandJoint.THUMB_TIP]!!.position + hand[HandJoint.INDEX_TIP]!!.position) * 0.5f

    private fun pokeKeys(visuals: List<PressVisual>, clicked: Int?): Map<String, Any?> = linkedMapOf(
        "phase" to visuals.map { it.phase.name }, "clicked" to clicked,
        "proximity" to visuals.map { it.proximity }, "depth" to visuals.map { it.depth },
    )

    private fun Vec3.list() = listOf(x, y, z)

    // ---- Expected lines ----

    /** [line] as JSON; continuous numbers (Float) with 5 decimals. */
    fun toJson(line: Map<String, Any?>): String = buildString { value(line) }

    private fun StringBuilder.value(v: Any?) {
        when (v) {
            null -> append("null")
            is Boolean -> append(v)
            is Int, is Long -> append(v)
            is Float -> append(number(v))
            is String -> append('"').append(v).append('"')
            is List<*> -> { append('['); v.forEachIndexed { k, e -> if (k > 0) append(','); value(e) }; append(']') }
            is Map<*, *> -> {
                append('{')
                v.entries.forEachIndexed { k, (key, e) -> if (k > 0) append(','); append('"').append(key).append("\":"); value(e) }
                append('}')
            }
            else -> throw IllegalArgumentException("cannot write $v")
        }
    }

    private fun number(v: Float): String {
        require(v.isFinite()) { "non-finite output $v" }
        var s = String.format(Locale.ROOT, "%.5f", v.toDouble())
        if ('.' in s) s = s.trimEnd('0').trimEnd('.')
        return if (s == "-0") "0" else s
    }

    /**
     * Compares one expected line with the actual one by the README's rules: discrete keys equal, continuous keys within
     * [tolerance]. Returns the mismatches as text.
     */
    fun compare(expected: Map<*, *>, actual: Map<*, *>, continuous: Set<String>, tolerance: Double): List<String> {
        val out = mutableListOf<String>()
        for (key in (expected.keys + actual.keys).map { it.toString() }.distinct()) {
            val e = expected[key]; val a = actual[key]
            val ok = if (key in continuous) close(e, a, tolerance) else e == a
            if (!ok) out += "$key: expected ${text(e)} actual ${text(a)}"
        }
        return out
    }

    private fun close(e: Any?, a: Any?, tol: Double): Boolean = when {
        e == null || a == null -> e == a
        e is Double && a is Double -> abs(e - a) <= tol + 1e-9
        e is List<*> && a is List<*> -> e.size == a.size && e.indices.all { close(e[it], a[it], tol) }
        else -> false
    }

    private fun text(v: Any?): String = when (v) {
        is List<*> -> v.joinToString(",", "[", "]") { text(it) }
        is Double -> if (v == Math.floor(v) && abs(v) < 1e15) v.toLong().toString() else v.toString()
        else -> v.toString()
    }
}
