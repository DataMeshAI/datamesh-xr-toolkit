// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sim

import android.view.KeyEvent
import com.datamesh.xr.toolkit.input.HandSide

/**
 * Keyboard control of [SimulatedHandSource] with the emulator's keyboard (your activity forwards key-down events).
 * Nudges move the RIGHT hand in the head frame (x right, y up, -z ahead):
 *
 *  - H: left hand palm up; again: palm away (and back).
 *  - J: right hand pointing at the default spot ahead; again: hide it.
 *  - Left / Right arrow: right index 1 cm left / right.   Up / Down arrow: 1 cm up / down.
 *  - I / K: 1 cm ahead (into a panel in front) / back.   U / O: 2 mm ahead / back (fine depth for a press).
 *  - F: right hand aiming its far ray at the default spot ahead; again: hide it. The arrows then steer the ray.
 *  - P: right hand pinch; again: release (aims first if the hand is not aiming).
 *  - 0: hide both hands.
 */
public object SimKeyboard {
    /** One coarse nudge, metres. */
    public const val STEP_M: Float = 0.01f

    /** One fine nudge, metres. */
    public const val FINE_STEP_M: Float = 0.002f

    /** Handles [keyCode] (`KeyEvent.KEYCODE_*`) on [source]; true when it was one of the keys above. */
    public fun handle(keyCode: Int, source: SimulatedHandSource): Boolean {
        val r = HandSide.RIGHT
        when (keyCode) {
            KeyEvent.KEYCODE_H ->
                if (source.gesture(HandSide.LEFT) == SimulatedHandSource.Gesture.PALM_UP) source.palmAway(HandSide.LEFT) else source.palmUp(HandSide.LEFT)
            KeyEvent.KEYCODE_J ->
                if (source.gesture(r) == SimulatedHandSource.Gesture.POINTING) source.hide(r) else source.pointer(r)
            KeyEvent.KEYCODE_DPAD_LEFT -> source.nudge(r, -STEP_M, 0f, 0f)
            KeyEvent.KEYCODE_DPAD_RIGHT -> source.nudge(r, STEP_M, 0f, 0f)
            KeyEvent.KEYCODE_DPAD_UP -> source.nudge(r, 0f, STEP_M, 0f)
            KeyEvent.KEYCODE_DPAD_DOWN -> source.nudge(r, 0f, -STEP_M, 0f)
            KeyEvent.KEYCODE_I -> source.nudge(r, 0f, 0f, -STEP_M)
            KeyEvent.KEYCODE_K -> source.nudge(r, 0f, 0f, STEP_M)
            KeyEvent.KEYCODE_U -> source.nudge(r, 0f, 0f, -FINE_STEP_M)
            KeyEvent.KEYCODE_O -> source.nudge(r, 0f, 0f, FINE_STEP_M)
            KeyEvent.KEYCODE_F ->
                if (source.gesture(r) == SimulatedHandSource.Gesture.AIMING) source.hide(r) else source.aim(r)
            KeyEvent.KEYCODE_P -> source.pinch(r, !source.pinching(r))
            KeyEvent.KEYCODE_0 -> source.hideAll()
            else -> return false
        }
        return true
    }
}
