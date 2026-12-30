// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandShape
import com.datamesh.xr.toolkit.input.HandShapeModel
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A pinch held while the view changes, in the toolkit's own engines ([XrUiTargetEngines], made anew for each view):
 * a pinch that was already held when the new view's engines first see the hand presses nothing, and its release clicks
 * nothing. A new pinch then clicks.
 */
class XrUiTargetEnginesSwapTest {
    private val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()

    private fun engines(input: XrUiInput): Pair<XrUiTargetEngines, XrUiPlacedTarget> {
        val config = XrUiProbeConfig(inputs = mapOf(XrUiSlot.BELOW to input))
        val targets = XrUiProbe(limits, config).place(XrUiDoc.parse(Pump.json("pump-record")).orThrow(), Pump.actions())
        return XrUiTargetEngines(targets, config) to targets.first { it.label == "Submit" }
    }

    /** The right hand in [shape] with its index tip [aboveM] in front of [target]'s centre, fingers into the face. */
    private fun hand(target: XrUiPlacedTarget, shape: HandShape, aboveM: Float = 0.01f): HandFrame {
        val panel = target.panel!!
        val tip = HandShapeModel.local(HandSide.RIGHT, shape).getValue(HandJoint.INDEX_TIP).position
        val at = target.centre!! + panel.rotation.rotate(Vec3(0f, 0f, aboveM)) - panel.rotation.rotate(tip)
        return HandFrame(HandSide.RIGHT, true, HandShapeModel.joints(HandSide.RIGHT, Pose3(at, panel.rotation), shape))
    }

    private fun frame(hand: HandFrame, t: Long) = HandsFrame(right = hand, head = XrUiProbeConfig().head, timeMs = t)


    /** [step] is one frame: pinching or not, at time t; it returns what the engines clicked. */
    private fun heldAcrossTheSwap(name: String, submit: XrUiPlacedTarget, step: (pinching: Boolean, t: Long) -> XrUiPlacedTarget?) {
        var t = 0L
        // The first frame these engines see: the pinch is already held, over Submit.
        repeat(30) { assertNull("$name: held from the old view", step(true, t)); t += 16 }
        repeat(10) { assertNull("$name: its release clicks nothing", step(false, t)); t += 16 }
        t += 500
        // A new pinch clicks.
        var clicked: XrUiPlacedTarget? = null
        for (pinching in listOf(false, true, false)) repeat(10) { step(pinching, t)?.let { clicked = it }; t += 16 }
        assertEquals("$name: a new pinch", submit.path, clicked?.path)
    }

    @Test fun aNearPinchHeldAcrossANewViewClicksNothing() {
        val (engines, submit) = engines(XrUiInput.POKE)
        val pinched = hand(submit, HandShape.PINCHING)
        val open = hand(submit, HandShape.AIMING)
        heldAcrossTheSwap("near pinch", submit) { pinching, t -> engines.update(frame(if (pinching) pinched else open, t)) }
    }

    @Test fun aFarPinchHeldAcrossANewViewClicksNothing() {
        val (engines, submit) = engines(XrUiInput.FAR)
        val eye = XrUiProbeConfig().head.position
        val ray = Ray3(eye, (submit.centre!! - eye).normalized())
        heldAcrossTheSwap("far pinch", submit) { pinching, t -> engines.updateFar(ray, pinching, t) }
    }

    @Test fun aPinchWithinTheArmDelayClicksNothing() {
        val (engines, submit) = engines(XrUiInput.FAR)
        val eye = XrUiProbeConfig().head.position
        val ray = Ray3(eye, (submit.centre!! - eye).normalized())
        assertEquals(250L, engines.armDelayMs)
        var t = 0L
        fun run(pinching: Boolean, frames: Int): XrUiPlacedTarget? {
            var clicked: XrUiPlacedTarget? = null
            repeat(frames) { engines.updateFar(ray, pinching, t)?.let { clicked = it }; t += 16 }
            return clicked
        }
        // A whole pinch inside the first 250 ms, the ray already on Submit: nothing.
        assertNull(run(false, 3))
        assertNull(run(true, 4))
        assertNull(run(false, 4))
        assertTrue(engines.arming)
        assertNull(run(false, 20)) // past the far pointer's debounce of the dropped click too
        assertFalse(engines.arming)
        run(true, 4)
        assertEquals(submit.path, run(false, 4)?.path)
        // A reset waits again.
        engines.reset()
        assertTrue(engines.arming)
        assertNull(run(false, 3) ?: run(true, 4) ?: run(false, 4))
    }

    @Test fun withoutADelayTheyStillWaitForTheRelease() {
        val config = XrUiProbeConfig(inputs = mapOf(XrUiSlot.BELOW to XrUiInput.POKE))
        val targets = XrUiProbe(limits, config).place(XrUiDoc.parse(Pump.json("pump-record")).orThrow(), Pump.actions())
        val engines = XrUiTargetEngines(targets, config, armDelayMs = 0)
        val submit = targets.first { it.label == "Submit" }
        val pinched = hand(submit, HandShape.PINCHING)
        val open = hand(submit, HandShape.AIMING)
        heldAcrossTheSwap("near pinch, no delay", submit) { pinching, t -> engines.update(frame(if (pinching) pinched else open, t)) }
    }
}
