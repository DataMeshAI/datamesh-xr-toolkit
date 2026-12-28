// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.solvers.RenderedPanel
import kotlin.math.tan

/**
 * Where the app puts things in the room, from the main panel as the system first drew it in Full Space (`home`).
 * The system puts that panel in front of the wearer, so whatever lies within its outline, near its plane, is in view
 * from wherever the wearer looks at it. The layout keeps everything there: the main panel (sized to the card, then
 * moved left) and the model to its right fit inside home's width, and the simulated head the emulator's hands use
 * looks at home from in front.
 *
 * Not from the head pose: an emulator's is fixed and not where its camera is, and a device's can be taken while the
 * wearer looks elsewhere (the toolkit sample's SidePanels does the same). All poses are ActivitySpace; "drawn" sizes
 * are as the wearer sees them ([RenderedPanel]), metres. Pure geometry, tested in SceneLayoutTest.
 */
object SceneLayout {
    /** The eye's distance in front of the main panel when no head pose is in front of it, metres (the sample's). */
    const val DefaultEyeM: Float = 1.75f

    /**
     * How far in front of the main panel the simulated hands' head is, metres. Nearer than the eye really is (about
     * 1.5 m on the Android XR emulator, measured from its screenshots; 1.75 m on an XREAL Aura), so the simulated
     * palm, the hand menu beside it and the fingertips are between the wearer and the card, in view. At the eye's
     * distance or beyond, they are at or behind the camera and fall off the bottom of the view.
     */
    const val SimHeadM: Float = 1.2f

    /** Space between the main panel's right edge and the model, metres as drawn. */
    const val GapM: Float = 0.08f

    /** How much nearer the eye than the main panel the model is, metres. */
    const val ModelNearerM: Float = 0.15f

    /** The part of home's half width the panel and the model may use: a margin inside its edges. */
    const val HomeFill: Float = 0.9f

    /** The model turned from facing the eye: a three-quarter view, so it reads as a solid (radians about up). */
    private val ModelTurn: Quat = Quat.axisAngle(Vec3.UP, -0.45f)

    /** [main]'s upright frame: its centre, turned to its heading (its +Z flattened onto the floor), +Z to the viewer. */
    fun upright(main: Pose3): Pose3 {
        val n = main.rotation.rotate(Vec3(0f, 0f, 1f))
        val flat = Vec3(n.x, 0f, n.z).normalized().let { if (it == Vec3.ZERO) Vec3(0f, 0f, 1f) else it }
        // lookRotation points -Z along its argument: away from the viewer, into the panel.
        return Pose3(main.position, Quat.lookRotation(-flat))
    }

    /**
     * The eye for [home]: [head] when it is in front of home (0.3 m to 4 m out along its face), else [distanceM]
     * straight out from home's centre and as high as the system puts a panel below the eye
     * ([ArPlacement.BelowEyeDeg]). Looking toward home's centre, level (heading only), -Z forward as a head pose.
     */
    fun eye(home: RenderedPanel, head: Vec3? = null, distanceM: Float = DefaultEyeM): Pose3 {
        val frame = upright(home.pose)
        val above = distanceM * tan(Math.toRadians(ArPlacement.BelowEyeDeg.toDouble())).toFloat()
        val at = head?.takeIf { frame.inverseTransformPoint(it).z in 0.3f..4f } ?: frame.transformPoint(Vec3(0f, above, distanceM))
        val toPanel = home.pose.position - at
        val flat = Vec3(toPanel.x, 0f, toPanel.z).normalized().let { if (it == Vec3.ZERO) Vec3(0f, 0f, -1f) else it }
        return Pose3(at, Quat.lookRotation(flat))
    }

    /** The simulated hands' head for [home]: [SimHeadM] out, otherwise as [eye]. */
    fun simulatedHead(home: RenderedPanel): Pose3 = eye(home, head = null, distanceM = SimHeadM)

    /**
     * How far to move the main panel along home's right axis (negative: left) once it is [drawnWidthM] wide, so it and
     * a model [modelWidthM] wide beside it are centred on home. Zero if they would not fit in home anyway.
     */
    fun panelShiftM(home: RenderedPanel, drawnWidthM: Float, modelWidthM: Float): Float {
        val group = drawnWidthM + GapM + modelWidthM
        return if (group <= home.widthM * HomeFill) -(GapM + modelWidthM) / 2 else 0f
    }

    /**
     * The centre of a model of [halfDrawn] (half its size as drawn) beside the [current] main panel: right of it,
     * level with its centre, [ModelNearerM] nearer the eye, facing the way home faces and turned a little. Kept inside
     * home's width and height (its right edge within [HomeFill] of home's half width), even if that overlaps the panel.
     */
    fun modelPose(home: RenderedPanel, current: RenderedPanel, halfDrawn: Vec3): Pose3 {
        val frame = upright(home.pose)
        val panel = frame.inverseTransformPoint(current.pose.position)
        val maxX = home.widthM / 2 * HomeFill - halfDrawn.x
        val maxY = home.heightM / 2 * HomeFill - halfDrawn.y
        val x = (panel.x + current.widthM / 2 + GapM + halfDrawn.x).coerceAtMost(maxX)
        val y = panel.y.coerceIn(-maxY, maxY)
        val z = panel.z + ModelNearerM
        return Pose3(frame.transformPoint(Vec3(x, y, z)), frame.rotation * ModelTurn)
    }

    /** Where a model of [halfDrawn] goes without a main panel to put it beside: ahead of and below [eye]. */
    fun modelPoseAhead(eye: Pose3, halfDrawn: Vec3): Pose3 =
        Pose3(eye.transformPoint(Vec3(halfDrawn.x, -0.2f, -1.0f)), eye.rotation * ModelTurn)
}
