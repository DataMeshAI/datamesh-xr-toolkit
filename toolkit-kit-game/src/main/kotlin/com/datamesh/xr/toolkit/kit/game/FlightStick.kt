// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.game

import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.PinchDragStickConfig
import com.datamesh.xr.toolkit.input.PinchRecognizer
import com.datamesh.xr.toolkit.input.StickState
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * One of [FlightSticks]' sticks: core's `PinchDragStick` (without `followHand`) with its state kept in scalars, so
 * a frame allocates nothing. Its operations are the stick's, in the same order, so the results are the same to the bit
 * (`FlightStickTest` compares the two on the flight recordings). [state] builds the stick's `StickState` on demand.
 *
 * A copy: when `PinchDragStick.update` changes, change this too; `FlightStickTest.sameAsPinchDragStickToTheBit` fails until both agree.
 */
internal class FlightStick(private val c: PinchDragStickConfig) {
    private val pinch = PinchRecognizer(c.pinch, c.adaptive)
    private var mustOpen = false
    private var hasLastT = false
    private var lastT = 0L
    private var lastGap = 0f
    private var opening = 0f
    private var frozenMs = 0L

    /** Whether the stick is placed (also during a short tracking loss). */
    var active: Boolean = false
        private set

    /** Whether the hand was tracked (both tips) in the latest [step]. */
    var tracked: Boolean = false
        private set

    var anchorX: Float = 0f; private set
    var anchorY: Float = 0f; private set
    var anchorZ: Float = 0f; private set

    /** The smoothed drag from the anchor, tracking space. */
    var dragX: Float = 0f; private set
    var dragY: Float = 0f; private set
    var dragZ: Float = 0f; private set

    // The stick's own axes (its config's travel, dead zone and cones), as PinchDragStick reports them.
    private var axisX = 0f
    private var axisY = 0f
    private var axisZ = 0f

    /** Feeds [hand] at [timeMs]; [frame] is the axes' reference rotation. */
    fun step(hand: HandFrame?, timeMs: Long, frame: Quat) {
        val thumb = if (hand != null && hand.tracked) hand[HandJoint.THUMB_TIP]?.position else null
        val index = if (thumb != null) hand!![HandJoint.INDEX_TIP]?.position else null
        val d = if (thumb != null && index != null) thumb.distanceTo(index) else Float.NaN
        if (d.isNaN() || thumb == null || index == null) {
            tracked = false
            if (active && hasLastT && timeMs - lastT > c.lostGraceMs) release()
            axisX = 0f; axisY = 0f; axisZ = 0f
            return
        }
        tracked = true
        val dt = if (hasLastT) timeMs - lastT else 0L
        lastT = timeMs; hasLastT = true
        val wasPinching = pinch.pinching
        val pinching = pinch.update(hand)
        val px = (thumb.x + index.x) * 0.5f
        val py = (thumb.y + index.y) * 0.5f
        val pz = (thumb.z + index.z) * 0.5f
        if (!pinching) {
            active = false; mustOpen = false; clear()
        } else if (!wasPinching && !mustOpen && !active) {
            active = true; anchorX = px; anchorY = py; anchorZ = pz
            dragX = 0f; dragY = 0f; dragZ = 0f
            lastGap = d; opening = 0f; frozenMs = 0
        } else if (active && dt > 0) {
            opening += ((d - lastGap) / (dt / 1000f) - opening) * blend(12f, dt)
            lastGap = d
            frozenMs = if (opening > c.openingFreezeSpeed) frozenMs + dt else 0
            if (frozenMs == 0L || frozenMs >= c.openingFreezeMs) {
                val cx = (px - anchorX) - dragX
                val cy = (py - anchorY) - dragY
                val cz = (pz - anchorZ) - dragZ
                val speed = sqrt(cx * cx + cy * cy + cz * cz) * c.smoothingHz * 2f * PI.toFloat()
                val k = blend(c.smoothingHz + c.smoothingSpeedGain * speed, dt)
                dragX += cx * k; dragY += cy * k; dragZ += cz * k
            }
        }
        if (!active) {
            axisX = 0f; axisY = 0f; axisZ = 0f
            return
        }
        val lx = StickShaping.localX(dragX, dragY, dragZ, frame)
        val ly = StickShaping.localY(dragX, dragY, dragZ, frame)
        val lz = StickShaping.localZ(dragX, dragY, dragZ, frame)
        axisX = shape(lx, maxOf(c.deadZoneM, c.crossConeX * abs(ly)), c.travelM)
        axisY = shape(ly, maxOf(c.deadZoneM, c.crossConeY * abs(lx)), c.travelM)
        axisZ = shape(lz, c.deadZoneM, c.travelM)
    }

    /** Ends the stick now; a hand still pinching must open before a new one. */
    fun release() {
        active = false; mustOpen = pinch.pinching; clear()
        axisX = 0f; axisY = 0f; axisZ = 0f
    }

    /** The stick's state after the latest [step], as `PinchDragStick.update` returns it (allocates). */
    fun state(): StickState =
        if (!active) INACTIVE
        else StickState(true, Vec3(anchorX, anchorY, anchorZ), Vec3(dragX, dragY, dragZ), Vec3(axisX, axisY, axisZ))

    private fun clear() {
        anchorX = 0f; anchorY = 0f; anchorZ = 0f
        dragX = 0f; dragY = 0f; dragZ = 0f
    }

    companion object {
        val INACTIVE = StickState(false, null, Vec3.ZERO, Vec3.ZERO)

        fun blend(hz: Float, dtMs: Long): Float = 1f - exp(-2f * PI.toFloat() * hz * dtMs / 1000f)

        fun shape(v: Float, dead: Float, travel: Float): Float =
            sign(v) * ((abs(v) - dead) / maxOf(travel - dead, 0.01f)).coerceIn(0f, 1f)
    }
}
