// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.perf

import com.datamesh.xr.toolkit.context.HeadGazeTargetSource
import com.datamesh.xr.toolkit.input.DwellTimer
import com.datamesh.xr.toolkit.input.FarPointer
import com.datamesh.xr.toolkit.input.FarTarget
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandRay
import com.datamesh.xr.toolkit.input.HandShape
import com.datamesh.xr.toolkit.input.HandShapeModel
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadGazeDwell
import com.datamesh.xr.toolkit.input.PalmUpRecognizer
import com.datamesh.xr.toolkit.input.PinchDragStick
import com.datamesh.xr.toolkit.input.PinchRecognizer
import com.datamesh.xr.toolkit.input.PokeButton
import com.datamesh.xr.toolkit.input.PokeOrPinchButtons
import com.datamesh.xr.toolkit.input.PokeStateMachine
import com.datamesh.xr.toolkit.input.RectM
import com.datamesh.xr.toolkit.input.TrackingGrace
import com.datamesh.xr.toolkit.input.FourFingerPalmUpRecognizer
import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.recording.HandRecording
import com.datamesh.xr.toolkit.interaction.HoldToConfirm
import com.datamesh.xr.toolkit.interaction.InteractionRegistry
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.interaction.Interactor
import com.datamesh.xr.toolkit.interaction.InteractorKind
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.testing.Allocations
import com.datamesh.xr.toolkit.testing.Allocations.assertAtMost
import com.datamesh.xr.toolkit.testing.Allocations.perFrame
import com.datamesh.xr.toolkit.testing.Recordings
import org.junit.Test

/**
 * Allocation budgets of toolkit-core's per-frame paths, replaying the conformance recordings (docs/performance.md has
 * the table and the tiers). A budget of 0 is a promise; the others are the measured value plus 10 %.
 */
class AllocationBudgetTest {
    // The conformance scene: a panel 1.2 m up, 0.45 m ahead, turned 20 degrees, with three buttons.
    private val panel = Pose3(Vec3(0.1f, 1.2f, -0.45f), Quat(0f, 0.173648f, 0f, 0.984808f))
    private val buttons = listOf(
        PokeButton(RectM(-0.075f, -0.02f, -0.035f, 0.02f)), PokeButton(RectM(-0.02f, -0.02f, 0.02f, 0.02f)),
        PokeButton(RectM(0.035f, -0.02f, 0.075f, 0.02f)),
    )
    private val farPanel = Pose3(Vec3(0.1958f, 1.2614f, -1.5291f), Quat(-0.013774f, -0.028688f, -0.000395f, 0.999493f))
    private val farTargets = listOf(FarTarget(farPanel, buttons))

    /** Frames without hands (tracking lost or idle), 30 Hz. */
    private val noHands = List(90) { HandsFrame(timeMs = it * 33L) }

    private var sink: Any? = null
    private var flag = false

    // ---- Recognizers returning Boolean: 0 B/frame ----

    @Test fun pinchRecognizer() {
        val frames = Recordings.frames("pinch-basic")
        assertAtMost("PinchRecognizer.update", perFrame(frames, { PinchRecognizer() }) { r, f -> flag = r.update(f.right) }, 0.0)
        assertAtMost("PinchRecognizer.update, no hand", perFrame(noHands, { PinchRecognizer() }) { r, f -> flag = r.update(f.right) }, 0.0)
    }

    @Test fun fourFingerPalmUp() {
        // Synthetic frames: the pose held (on after 200 ms), then a fist; and no hands.
        val head = Pose3(Vec3(0f, 1.6f, 0f))
        val palm = Pose3(Vec3(0.15f, 1.3f, -0.4f), Quat.axisAngle(Vec3.RIGHT, -0.17f) * Quat.axisAngle(Vec3(0f, 0f, 1f), Math.PI.toFloat()))
        val open = HandFrame(HandSide.RIGHT, true, HandShapeModel.joints(HandSide.RIGHT, palm, HandShape.OPEN))
        val fist = HandFrame(HandSide.RIGHT, true, HandShapeModel.joints(HandSide.RIGHT, palm, HandShape(thumb = 1f, index = 1f, middle = 1f, ring = 1f, little = 1f)))
        val frames = (0 until 120).map { i -> HandsFrame(null, if (i < 80) open else fist, head, i * 16L) }
        assertAtMost("FourFingerPalmUpRecognizer.update", perFrame(frames, { FourFingerPalmUpRecognizer() }) { r, f -> flag = r.update(f) }, 0.0)
        assertAtMost("FourFingerPalmUpRecognizer.update, no hand", perFrame(noHands, { FourFingerPalmUpRecognizer() }) { r, f -> flag = r.update(f) }, 0.0)
    }

    @Test fun trackingGrace() {
        val frames = Recordings.frames("stick-lost-500")
        assertAtMost("TrackingGrace.update", perFrame(frames, { TrackingGrace() }) { g, f -> flag = g.update(f.right?.tracked == true, f.timeMs) }, 0.0)
    }

    // ---- Paths returning an object: measured + 10 % ----

    @Test fun palmUp() {
        assertAtMost("PalmUpRecognizer.update", perFrame(Recordings.frames("palm-up"), { PalmUpRecognizer() }) { r, f -> sink = r.update(f) }, 123.0)
        assertAtMost("PalmUpRecognizer.update, no hand", perFrame(noHands, { PalmUpRecognizer() }) { r, f -> sink = r.update(f) }, 0.0)
    }

    @Test fun poke() {
        val inputs = Recordings.frames("poke-button").map { f ->
            f.timeMs to f.right?.takeIf { it.tracked }?.get(HandJoint.INDEX_TIP)?.position?.let { panel.inverseTransformPoint(it) }
        }
        assertAtMost("PokeStateMachine.update", perFrame(inputs, { PokeStateMachine() }) { p, (t, tip) -> sink = p.update(tip, buttons, t) }, 109.0)
        assertAtMost("PokeStateMachine.update, no hand", perFrame(noHands, { PokeStateMachine() }) { p, f -> sink = p.update(null, buttons, f.timeMs) }, 2.0)
    }

    @Test fun pokeOrPinch() {
        val step = { b: PokeOrPinchButtons, f: HandsFrame -> sink = b.update(f.right, panel, buttons, f.timeMs) }
        assertAtMost("PokeOrPinchButtons.update, poke", perFrame(Recordings.frames("poke-button"), { PokeOrPinchButtons() }, step = step), 250.0)
        assertAtMost("PokeOrPinchButtons.update, pinch", perFrame(Recordings.frames("near-pinch-button"), { PokeOrPinchButtons() }, step = step), 249.0)
        assertAtMost("PokeOrPinchButtons.update, no hand", perFrame(noHands, { PokeOrPinchButtons() }, step = step), 37.0)
    }

    @Test fun pinchDragStick() {
        val frame = Pose3()
        val step = { s: PinchDragStick, f: HandsFrame -> sink = s.update(f.right, f.timeMs, frame) }
        assertAtMost("PinchDragStick.update", perFrame(Recordings.frames("stick-drag-right"), { PinchDragStick() }, step = step), 170.0)
        val following = perFrame(Recordings.frames("stick-overshoot"), { PinchDragStick().apply { followHand = true } }, step = step)
        assertAtMost("PinchDragStick.update, followHand", following, 282.0)
        assertAtMost("PinchDragStick.update, no hand", perFrame(noHands, { PinchDragStick() }, step = step), 0.0)
    }

    @Test fun holdToConfirm() {
        val inputs = Recordings.frames("pinch-hold").let { frames ->
            val pinch = PinchRecognizer()
            frames.map { f -> f.timeMs to pinch.update(f.right) }
        }
        assertAtMost("HoldToConfirm.update", perFrame(inputs, { HoldToConfirm() }) { h, (t, pressed) -> sink = h.update(pressed, t) }, 20.0)
    }

    @Test fun dwellTimer() {
        // Two seconds on one key, one second on nothing.
        val key = "button"
        val inputs = List(90) { k -> (k * 33L) to (if (k < 60) key else null) }
        assertAtMost("DwellTimer.update", perFrame(inputs, { DwellTimer() }) { d, (t, on) -> sink = d.update(on, t) }, 20.0)
    }

    @Test fun farPointer() {
        val step = { p: FarPointer, f: HandsFrame -> sink = p.update(f.right, f.head, farTargets, f.timeMs) }
        assertAtMost("FarPointer.update", perFrame(Recordings.frames("far-pointer"), { FarPointer() }, step = step), 998.0)
        assertAtMost("FarPointer.update, no hand", perFrame(noHands, { FarPointer() }, step = step), 39.0)
        // A press whose ray slips off its button within the slop: the margin test is scalar maths and allocates
        // nothing. The slipping run costs a little more only because it reports the held button as PRESSED on frames
        // where, without a slop, the ray on the gap reports nothing (the shared idle results).
        val slipping = Recordings.frames("far-pointer-slip")
        val without = perFrame(slipping, { FarPointer() }, step = step)
        val with = perFrame(slipping, { FarPointer().apply { pressSlopDeg = 1f } }, step = step)
        assertAtMost("FarPointer.update, slipping, no slop", without, 998.0)
        assertAtMost("FarPointer.update, slipping", with, 998.0)
    }

    @Test fun handRay() {
        val step = { r: HandRay, f: HandsFrame -> sink = r.update(f.right, f.head, f.timeMs) }
        assertAtMost("HandRay.update", perFrame(Recordings.frames("far-pointer"), { HandRay() }, step = step), 416.0)
        assertAtMost("HandRay.update, no hand", perFrame(noHands, { HandRay() }, step = step), 0.0)
    }

    @Test fun headGazeDwell() {
        val head = Pose3(Vec3(0f, 1.6f, 0f))
        val heads = List(90) { k -> k * 33L to Pose3(head.position, Quat.lookRotation(farPanel.position - head.position)) }
        assertAtMost("HeadGazeDwell.update", perFrame(heads, { HeadGazeDwell() }) { d, (t, h) -> sink = d.update(h, farTargets, t) }, 655.0)
    }

    @Test fun headGazeTargetSource() {
        // The head turning to and fro across two entities and off them, 3 s at 30 Hz; the hits are the caller's.
        val head = Pose3(Vec3(0f, 1.6f, 0f))
        val bounds = RectM(-0.3f, -0.3f, 0.3f, 0.3f)
        val entityTargets = listOf(
            FarTarget(Pose3(Vec3(-0.3f, 1.6f, -2f)), emptyList(), bounds),
            FarTarget(Pose3(Vec3(0.3f, 1.6f, -2f)), emptyList(), bounds),
        )
        val entities = listOf("entity:a", "entity:b")
        val hits = List(90) { k ->
            val x = -0.9f + 1.8f * (if (k < 45) k else 90 - k) / 45f
            val h = Pose3(head.position, Quat.lookRotation(Vec3(x, 0f, -2f)))
            k * 33L to FarPointer.hitTest(HeadGazeDwell.ray(h), entityTargets)
        }
        // The workload changes the target (on A, on B, on nothing), so the emit path is measured too.
        check(hits.map { it.second?.target }.toSet() == setOf(0, 1, null))
        assertAtMost(
            "HeadGazeTargetSource.update",
            perFrame(hits, { HeadGazeTargetSource() }) { s, (t, hit) -> sink = s.update(hit, entities, t) },
            0.0,
        )
    }

    @Test fun interactionRegistry() {
        val poke = Interactor(InteractorKind.POKE, HandSide.RIGHT)
        val same = mapOf("a" to InteractionState(hoveredBy = setOf(poke), proximity = 0.5f))
        val registry = { InteractionRegistry<String>().apply { register("a"); register("b"); register("c") } }
        assertAtMost("InteractionRegistry.report, unchanged", perFrame(noHands, registry) { r, _ -> r.report(poke, same) }, 42.0)
    }

    // ---- Hand sources: recorded in the baseline only (the API returns a new HandFrame per hand per frame) ----

    @Test fun handSources() {
        val recording = HandRecording(Recordings.frames("stick-drag-right"))
        val times = List(90) { it * 16L }
        Allocations.record("HandRecording.frameAt", perFrame(times) { t -> sink = recording.frameAt(t, loop = true) })
        val palm = Pose3(Vec3(0.12f, 1.1f, -0.35f))
        Allocations.record("HandShapeModel.joints (simulated hand)", perFrame(times) { _ -> sink = HandShapeModel.joints(HandSide.RIGHT, palm, HandShape.AIMING) })
    }
}
