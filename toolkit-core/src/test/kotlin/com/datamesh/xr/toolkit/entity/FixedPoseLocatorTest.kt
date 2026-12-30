// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.entity

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** EntityFix and FixedPoseLocator. */
class FixedPoseLocatorTest {
    private val pump = Pose3(Vec3(0.5f, 1f, -2f))

    @Test fun aFixWithoutAPoseMustBeLost() {
        assertTrue(runCatching { EntityFix(null, null, FixConfidence.APPROXIMATE, 0) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { EntityFix(pump, Vec3(-1f, 1f, 1f), FixConfidence.LOCKED, 0) }.exceptionOrNull() is IllegalArgumentException)
        assertFalse(EntityFix.lost(5).found)
        assertFalse(EntityFix(pump, null, FixConfidence.LOST, 0).found)
        assertTrue(EntityFix(pump, null, FixConfidence.APPROXIMATE, 0).found)
    }

    @Test fun fixesCompareByValue() {
        assertEquals(EntityFix(pump, Vec3(1f, 1f, 1f), FixConfidence.LOCKED, 3), EntityFix(pump, Vec3(1f, 1f, 1f), FixConfidence.LOCKED, 3))
        assertEquals(EntityFix.lost(3).hashCode(), EntityFix.lost(3).hashCode())
        assertNotEquals(EntityFix(pump, null, FixConfidence.LOCKED, 3), EntityFix(pump, null, FixConfidence.APPROXIMATE, 3))
    }

    @Test fun anUnknownEntityIsLost() = runTest {
        val locator = FixedPoseLocator()
        assertEquals("fixed", locator.kind)
        assertEquals(EntityFix.lost(0), locator.locate("entity:a").first())
    }

    @Test fun collectorsSeeEveryChangeAndNoRepeats() = runTest(UnconfinedTestDispatcher()) {
        val locator = FixedPoseLocator(mapOf("a" to EntityFix(pump, null, FixConfidence.LOCKED, 1)))
        val seen = mutableListOf<EntityFix>()
        val job = launch { locator.locate("a").take(3).toList(seen) }
        locator.set("b", EntityFix(pump, null, FixConfidence.LOCKED, 2)) // another entity: no emission for a
        locator.set("a", EntityFix(pump, null, FixConfidence.APPROXIMATE, 3))
        locator.remove("a")
        job.join()
        assertEquals(listOf(FixConfidence.LOCKED, FixConfidence.APPROXIMATE, FixConfidence.LOST), seen.map { it.confidence })
        assertEquals(EntityFix.lost(0), locator.fix("a"))
        assertEquals(2L, locator.fix("b").timeMs)
    }
}
