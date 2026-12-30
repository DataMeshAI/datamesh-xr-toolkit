// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.anchors.AnchorTracking
import com.datamesh.xr.toolkit.anchors.InMemoryWorldAnchors
import com.datamesh.xr.toolkit.anchors.SimPlane
import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ManualLocator: a person places the entity with tap to place; the fix is never more than approximate. */
class ManualLocatorTest {
    private val eye = Vec3(0f, 1.6f, 0f)
    private val floor = SimPlane(Vec3.ZERO, Vec3.UP)
    private fun towards(p: Vec3) = Ray3.of(eye, p - eye)
    private fun ManualLocator.now(e: String) = runBlocking { locate(e).first() }

    @Test fun placingByHandGivesAnApproximateFix() {
        val anchors = InMemoryWorldAnchors(listOf(floor))
        val m = ManualLocator(anchors, TapToPlaceConfig(surfaceOffsetM = 0f))
        assertEquals("manual", m.kind)
        assertEquals(EntityFix.lost(0), m.now("pump"))
        m.start("pump", Vec3(0.6f, 0.9f, 0.6f))
        assertEquals("pump", m.placing)
        assertFalse(m.confirm(0)) // nothing aimed yet
        m.aim(towards(Vec3(0.5f, 0f, -2f)))
        assertEquals(-2f, m.preview!!.position.z, 1e-3f)
        assertEquals(EntityFix.lost(0), m.now("pump")) // a preview is not a fix
        assertTrue(m.confirm(100))
        assertNull(m.placing)
        val fix = m.now("pump")
        assertEquals(FixConfidence.APPROXIMATE, fix.confidence)
        assertEquals(0.5f, fix.pose!!.position.x, 1e-3f)
        assertEquals(Vec3(0.6f, 0.9f, 0.6f), fix.extentM)
        assertEquals(100L, fix.timeMs)
    }

    @Test fun trackingMapsToConfidence() {
        val anchors = InMemoryWorldAnchors(listOf(floor))
        val m = ManualLocator(anchors)
        m.start("pump"); m.aim(towards(Vec3(0f, 0f, -2f))); m.confirm(0)
        val anchor = anchors.anchors.single()
        anchors.setTracking(anchor, AnchorTracking.PAUSED)
        m.update(16)
        assertEquals(FixConfidence.APPROXIMATE, m.now("pump").confidence) // held, never LOCKED
        anchors.setTracking(anchor, AnchorTracking.STOPPED)
        m.update(32)
        assertEquals(FixConfidence.LOST, m.now("pump").confidence)
        assertNull(m.now("pump").pose)
    }

    @Test fun cancelKeepsTheOldSpotAndClearLosesIt() {
        val anchors = InMemoryWorldAnchors(listOf(floor))
        val m = ManualLocator(anchors)
        m.start("pump"); m.aim(towards(Vec3(0f, 0f, -2f))); m.confirm(0)
        val before = m.now("pump")
        m.start("pump"); m.aim(towards(Vec3(1f, 0f, -2f))); m.cancel()
        m.update(16)
        assertEquals(before.pose!!.position.x, m.now("pump").pose!!.position.x, 1e-3f)
        // Starting another entity cancels this one's placing; an entity cancelled before any placement stays lost.
        m.start("valve"); m.start("pump"); m.cancel()
        assertEquals(FixConfidence.LOST, m.now("valve").confidence)
        m.clear("pump", 50)
        assertEquals(EntityFix.lost(50), m.now("pump"))
        assertTrue(anchors.anchors.isEmpty())
    }

    @Test fun noNewFixesWhileNothingIsPlacedOrNothingMoves() {
        val m = ManualLocator(InMemoryWorldAnchors(listOf(floor)))
        m.start("pump", Vec3(0.6f, 0.9f, 0.6f))
        m.aim(towards(Vec3(0f, 0f, -2f)))
        m.update(16); m.update(32)
        assertEquals(EntityFix.lost(0), m.now("pump"))
        m.confirm(40)
        repeat(60) { m.update(48L + it * 16) } // the world lock settles
        val settled = m.now("pump")
        m.update(5000)
        assertEquals(settled, m.now("pump"))
    }
}
