// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.entity.FixedPoseLocator
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Highlight, arrow and beside-anchor placement for an entity, driven by a FixedPoseLocator and a turning head. */
class EntityAnchoringTest {
    private val eye = Vec3(0f, 1.6f, 0f)
    private fun head(yawDeg: Float, pitchDeg: Float = 0f) = Pose3(
        eye,
        Quat.axisAngle(Vec3.UP, CardPlacement.rad(yawDeg)) * Quat.axisAngle(Vec3.RIGHT, CardPlacement.rad(pitchDeg)),
    )
    private val pumpAt = Vec3(0f, 1.0f, -2.5f)
    private val pumpSize = Vec3(0.6f, 0.9f, 0.6f)
    private fun fix(c: FixConfidence = FixConfidence.LOCKED, at: Vec3 = pumpAt, extent: Vec3? = pumpSize) = EntityFix(Pose3(at), extent, c, 0)

    /** Yaw of [p] seen from the eye, degrees, positive to the left. */
    private fun yawOf(p: Vec3) = CardPlacement.deg(atan2(-(p.x - eye.x), -(p.z - eye.z)))

    @Test fun highlightTable() {
        for (style in HighlightStyle.entries) {
            val locked = EntityHighlight.of(style, FixConfidence.LOCKED)
            val approx = EntityHighlight.of(style, FixConfidence.APPROXIMATE)
            val lost = EntityHighlight.of(style, FixConfidence.LOST)
            val drawn = style != HighlightStyle.NONE
            assertEquals(drawn, locked.visible); assertFalse(locked.dashed); assertFalse(locked.captioned)
            assertEquals(drawn, approx.visible); assertEquals(drawn, approx.dashed); assertEquals(drawn, approx.captioned)
            assertFalse(lost.visible || lost.dashed || lost.captioned)
        }
        // An approximate fix is never drawn like a locked one.
        assertTrue(EntityHighlight.of(HighlightStyle.OUTLINE, FixConfidence.APPROXIMATE) != EntityHighlight.of(HighlightStyle.OUTLINE, FixConfidence.LOCKED))
        assertFalse(EntityHighlight.of(HighlightStyle.GLOW, null as EntityFix?).visible)
        assertFalse(EntityHighlight.of(HighlightStyle.GLOW, EntityFix(Pose3(pumpAt), null, FixConfidence.LOST, 0)).visible)
    }

    @Test fun highlightFrameSitsInFrontAndFacesTheEye() {
        val f = HighlightFrame.of(eye, fix(), marginM = 0.05f)!!
        assertEquals(-2.2f, f.pose.position.z, 1e-4f) // the near face of a 0.6 m deep box at 2.5 m
        assertEquals(0.7f, f.widthM, 1e-4f)
        assertEquals(1.0f, f.heightM, 1e-4f)
        assertEquals(1f, f.pose.rotation.rotate(Vec3(0f, 0f, 1f)).z, 1e-4f)
        // Turned 45 degrees about +Y, the box looks wider: its diagonal.
        val turned = EntityFix(Pose3(pumpAt, Quat.axisAngle(Vec3.UP, CardPlacement.rad(45f))), pumpSize, FixConfidence.LOCKED, 0)
        assertEquals(2 * 0.6f * 0.70711f + 0.1f, HighlightFrame.of(eye, turned)!!.widthM, 1e-3f)
        assertNull(HighlightFrame.of(eye, EntityFix.lost(0)))
        assertEquals(0.4f, HighlightFrame.of(eye, fix(extent = null), defaultExtentM = 0.3f)!!.widthM, 1e-4f)
    }

    @Test fun highlightFrameGivesSizesForAnAngleAtItsDistance() {
        val f = HighlightFrame.of(eye, fix(), marginM = 0.05f)!!
        assertEquals((f.pose.position - eye).length, f.distanceM, 1e-5f)
        // The same angle at 1, 3 and 6 m: the size grows with the distance, the angle stays.
        for (d in listOf(1f, 3f, 6f)) {
            val g = HighlightFrame.of(Vec3(0f, 1.6f, 0f), fix(at = Vec3(0f, 1.6f, -d - 0.3f)))!!
            assertEquals(d, g.distanceM, 1e-3f)
            val size = g.sizeForAngleM(0.2f)
            assertEquals(0.2, Math.toDegrees(kotlin.math.atan2(size, g.distanceM).toDouble()), 1e-4)
        }
        assertEquals(0f, f.sizeForAngleM(0f), 0f)
    }

    @Test fun arrowFollowsTheLocatorAsTheHeadTurns() = runBlocking {
        val locator = FixedPoseLocator(mapOf("pump" to fix(at = Vec3(0f, 1.6f, -2.5f))))
        val arrow = EntityIndicator(DirectionalIndicatorConfig(halfFovHorizontalDeg = 25f, halfFovVerticalDeg = 15f))
        // Looking at the pump: no arrow. Turned 40 degrees left (beyond the 25 degree half angle): an arrow on the right.
        assertFalse(arrow.update(head(0f), locator.locate("pump").first()).outOfView)
        assertFalse(arrow.update(head(20f), locator.locate("pump").first()).outOfView)
        val right = arrow.update(head(40f), locator.locate("pump").first())
        assertTrue(right.outOfView)
        assertEquals(0.9f, right.x, 1e-3f)
        assertEquals(0f, right.rotationDeg, 1e-3f)
        // Hysteresis: back at 23 degrees (inside 25, not inside 22) the arrow stays.
        assertTrue(arrow.update(head(23f), locator.locate("pump").first()).outOfView)
        assertFalse(arrow.update(head(21f), locator.locate("pump").first()).outOfView)
        // The entity moves behind the wearer on the left: the arrow points left.
        locator.set("pump", fix(at = Vec3(-2f, 1.6f, 0.5f)))
        val left = arrow.update(head(0f), locator.locate("pump").first())
        assertTrue(left.outOfView && left.x < 0f)
        // Lost: the arrow hides, and does not come back toward the stale spot.
        locator.set("pump", EntityFix.lost(10))
        assertEquals(EntityIndicator.Hidden, arrow.update(head(0f), locator.locate("pump").first()))
        assertEquals(EntityIndicator.Hidden, arrow.update(head(0f), null))
        // An approximate fix still shows the direction.
        locator.set("pump", fix(FixConfidence.APPROXIMATE, at = Vec3(3f, 1.6f, 0f)))
        assertTrue(arrow.update(head(0f), locator.locate("pump").first()).outOfView)
    }

    @Test fun theDefaultHalfAnglesAreKept() {
        // Without device values, the indicator is exactly the existing one.
        val a = EntityIndicator()
        assertEquals(DirectionalIndicatorConfig(), a.indicator.config)
        assertFalse(a.update(head(28f), fix(at = Vec3(0f, 1.6f, -2.5f))).outOfView)
        assertTrue(a.update(head(32f), fix(at = Vec3(0f, 1.6f, -2.5f))).outOfView)
    }

    /** The angular half width of the pump, and of a card [w] wide at [p], seen from the eye (degrees). */
    private fun halfDeg(w: Float, p: Vec3) = CardPlacement.deg(atan2(w / 2, hypot(p.x - eye.x, p.z - eye.z)))

    @Test fun theCardSitsBesideTheEntityAndDoesNotCoverIt() {
        val beside = BesideAnchor(BesideAnchorConfig(gapDeg = 2f, minDistanceM = 1f, maxDistanceM = 2f))
        val card = beside.update(head(0f), fix(), 0.4f)!!
        val p = card.position
        assertEquals(2f, p.distanceTo(eye), 1e-3f) // the pump is 2.6 m away; the card is held at 2 m
        assertTrue(beside.onRight)
        assertTrue(p.x > 0f)
        // Level with the pump's centre.
        assertEquals(CardPlacement.deg(atan2(pumpAt.y - eye.y, 2.5f)), CardPlacement.deg(atan2(p.y - eye.y, hypot(p.x, p.z))), 0.05f)
        // The gap between the pump's near edge and the card's edge, as seen from the eye, is the configured 2 degrees.
        val pumpEdge = CardPlacement.deg(atan2(0.3f, 2.2f))
        val cardEdge = abs(yawOf(p)) - halfDeg(0.4f, p)
        assertEquals(2f, cardEdge - pumpEdge, 0.05f)
        // Facing the eye about +Y.
        val face = card.rotation.rotate(Vec3(0f, 0f, 1f))
        assertEquals(0f, face.y, 1e-4f)
        assertTrue((face dot (eye - p).let { Vec3(it.x, 0f, it.z).normalized() }) > 0.999f)
    }

    @Test fun theCardChangesSidesOnlyWhenItMustAndThenStays() {
        val beside = BesideAnchor(BesideAnchorConfig(maxYawFromGazeDeg = 27.5f))
        // Pump 20 degrees to the right of a head looking ahead: on its right the card would be beyond 27.5 degrees.
        val at = Vec3(2.5f * kotlin.math.sin(CardPlacement.rad(20f)), 1.6f, -2.5f * kotlin.math.cos(CardPlacement.rad(20f)))
        val p = beside.update(head(0f), fix(at = at), 0.4f)!!.position
        assertFalse(beside.onRight)
        assertTrue(yawOf(p) > yawOf(at)) // left of the pump
        // Turning to face the pump does not swap it back: it stays on the left.
        beside.update(head(-20f), fix(at = at), 0.4f)
        assertFalse(beside.onRight)
        beside.reset()
        beside.update(head(-20f), fix(at = at), 0.4f)
        assertTrue(beside.onRight)
    }

    @Test fun aCardThatFitsOnNeitherSideSaysSo() {
        // The pump straight ahead, a card too wide for 12 degrees either side: it keeps the preferred side, not fitting.
        val beside = BesideAnchor(BesideAnchorConfig(maxYawFromGazeDeg = 12f))
        assertTrue(beside.fits)
        assertNotNull(beside.update(head(0f), fix(at = Vec3(0f, 1.6f, -2.5f)), 0.4f))
        assertTrue(beside.onRight)
        assertFalse(beside.fits)
        // A narrow one fits.
        beside.update(head(0f), fix(at = Vec3(0f, 1.6f, -2.5f), extent = Vec3(0.1f, 0.1f, 0.1f)), 0.05f)
        assertTrue(beside.fits)
        // A lost entity: nothing to fit.
        assertNull(beside.update(head(0f), EntityFix.lost(0), 0.4f))
        assertTrue(beside.fits)
    }

    @Test fun theCardsHeightIsCheckedUpAndDown() {
        // The pump 20 degrees below a level gaze, a card 0.3 m tall at 2 m (about 4.3 degrees half height).
        val at = Vec3(0f, 1.6f - 2.5f * kotlin.math.tan(CardPlacement.rad(20f)), -2.5f)
        val beside = BesideAnchor(BesideAnchorConfig(maxPitchFromGazeDeg = 20f, maxDistanceM = 2f))
        beside.update(head(0f), fix(at = at, extent = Vec3(0.1f, 0.1f, 0.1f)), 0.2f, 0.3f)
        assertFalse(beside.fits)
        // Looking at the pump, the card is level with the gaze.
        beside.update(head(0f, -20f), fix(at = at, extent = Vec3(0.1f, 0.1f, 0.1f)), 0.2f, 0.3f)
        assertTrue(beside.fits)
        // Without a height (the three-argument update) only the centre counts: 20 degrees is within 20.5.
        val loose = BesideAnchor(BesideAnchorConfig(maxPitchFromGazeDeg = 20.5f, maxDistanceM = 2f))
        loose.update(head(0f), fix(at = at, extent = Vec3(0.1f, 0.1f, 0.1f)), 0.2f)
        assertTrue(loose.fits)
    }

    @Test fun theHalfLimitIsTheFieldOfViewsLessAMarginOrTheBudgets() {
        assertEquals(61.4f / 2 - 1f, BesideAnchorConfig.halfLimitDeg(61.4, 55.0), 1e-4f)
        assertEquals(27.5f, BesideAnchorConfig.halfLimitDeg(null, 55.0), 1e-4f)
    }

    @Test fun aNearCardKeepsTheGap() {
        val beside = BesideAnchor(BesideAnchorConfig(minDistanceM = 1f, maxDistanceM = 1.2f))
        val p = beside.update(head(0f), fix(at = Vec3(0f, 1.6f, -4f)), 0.4f)!!.position
        assertEquals(1.2f, p.distanceTo(eye), 1e-3f)
        val pumpEdge = CardPlacement.deg(atan2(0.3f, 3.7f))
        assertTrue(abs(yawOf(p)) - halfDeg(0.4f, p) > pumpEdge + 1.9f)
    }

    @Test fun aLostEntityGivesNoPoseAndTheChainStepPassesThrough() {
        val beside = BesideAnchor()
        assertNull(beside.update(head(0f), EntityFix.lost(0), 0.4f))
        var current: EntityFix? = null
        val chain = SolverChain(listOf(beside.step(0.4f) { current }), halfLifeMs = 0f)
        val start = Pose3(Vec3(1f, 1f, -1f))
        assertEquals(start, chain.update(SolverFrame(head(0f), 0), start))
        current = fix()
        val placed = chain.update(SolverFrame(head(0f), 16), start)
        assertNotNull(placed)
        assertTrue(placed.position.x > 0.3f && placed.position.z < -1f)
    }
}
