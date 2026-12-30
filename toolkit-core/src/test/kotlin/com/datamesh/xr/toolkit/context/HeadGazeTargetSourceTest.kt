// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.context

import com.datamesh.xr.toolkit.input.DwellConfig
import com.datamesh.xr.toolkit.input.FarHit
import com.datamesh.xr.toolkit.input.FarPointer
import com.datamesh.xr.toolkit.input.FarTarget
import com.datamesh.xr.toolkit.input.HeadGazeDwell
import com.datamesh.xr.toolkit.input.RectM
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The head-gaze target source over a simulated head turning across entities, on a virtual clock. */
class HeadGazeTargetSourceTest {
    private val config = DwellConfig(graceMs = 150)
    private val eye = Vec3(0f, 1.6f, 0f)

    /** A flat entity facing the head, centred at [centre], [halfWidthM] either side (no buttons, bounds only). */
    private fun entity(centre: Vec3, halfWidthM: Float = 0.3f) =
        FarTarget(Pose3(centre, Quat.lookRotation(centre - eye)), emptyList(), RectM(-halfWidthM, -0.3f, halfWidthM, 0.3f))

    // Pumps A and B side by side 2 m ahead, meeting straight ahead (A from about -17 to 0 degrees of yaw, B from 0 to
    // about +17); C on its own at +45 degrees (about +37 to +53); a menu panel at -60 degrees that is no entity.
    private val targets = listOf(
        FarTarget(Pose3(Vec3(-0.3f, 1.6f, -2f)), emptyList(), RectM(-0.3f, -0.3f, 0.3f, 0.3f)),
        FarTarget(Pose3(Vec3(0.3f, 1.6f, -2f)), emptyList(), RectM(-0.3f, -0.3f, 0.3f, 0.3f)),
        entity(eye + direction(45f) * 2f),
        entity(eye + direction(-60f) * 2f),
    )
    private val entities = listOf("entity:pump-a", "entity:pump-b", "entity:pump-c", null)

    /** The head's forward at [yawDeg] degrees to the right of straight ahead (-Z), level. */
    private fun direction(yawDeg: Float): Vec3 {
        val a = yawDeg * PI.toFloat() / 180f
        return Vec3(sin(a), 0f, -cos(a))
    }

    private fun head(yawDeg: Float) = Pose3(eye, Quat.lookRotation(direction(yawDeg)))

    private fun hit(yawDeg: Float): FarHit? = FarPointer.hitTest(HeadGazeDwell.ray(head(yawDeg)), targets, config.maxDistanceM)

    /** Feeds one 16 ms frame per yaw in [yaws] from [fromMs]; returns the targets after each frame. */
    private fun HeadGazeTargetSource.feed(yaws: List<Float>, fromMs: Long = 0L): List<String?> =
        yaws.mapIndexed { k, yaw -> update(hit(yaw), entities, fromMs + k * 16L) }

    /** Yaws from [from] to [to] degrees at [degPerS] degrees per second, one per 16 ms frame. */
    private fun sweep(from: Float, to: Float, degPerS: Float = 60f): List<Float> {
        val step = degPerS * 0.016f * if (to >= from) 1f else -1f
        val n = ((to - from) / step).toInt()
        return List(n + 1) { from + it * step }
    }

    /** The values in order, each run of equal values once. */
    private fun changes(values: List<String?>): List<String?> =
        values.filterIndexed { i, v -> i == 0 || v != values[i - 1] }

    @Test fun theHeadTurningAcrossThreeEntitiesThenOffThemAll() {
        val source = HeadGazeTargetSource(config)
        val seen = source.feed(sweep(-30f, 75f))
        assertEquals(listOf(null, "entity:pump-a", "entity:pump-b", null, "entity:pump-c", null), changes(seen))
        assertNull(seen.last())
        assertNull(source.target.value)
        assertEquals("head", source.kind)
    }

    @Test fun aNewEntityReplacesTheTargetOnlyAfterTheGraceTime() {
        val source = HeadGazeTargetSource(config)
        // On A from 0 ms: still null at 144 ms, A at 160 ms (the first frame at or after 150 ms).
        val onA = source.feed(List(12) { -8f })
        assertNull(onA[9])
        assertEquals("entity:pump-a", onA[10])
        assertEquals("entity:pump-a", source.target.value)
    }

    @Test fun jitterOnTheEdgeBetweenTwoEntitiesDoesNotFlicker() {
        val source = HeadGazeTargetSource(config)
        source.feed(List(20) { -5f })
        // Half a degree either side of the edge between A and B, every other frame, for two seconds.
        val jitter = source.feed(List(125) { if (it % 2 == 0) 0.5f else -0.5f }, fromMs = 320L)
        assertEquals(listOf("entity:pump-a"), changes(jitter))
    }

    @Test fun aShortGapKeepsTheTargetAndALongerOneDropsIt() {
        val source = HeadGazeTargetSource(config)
        source.feed(List(20) { 8f })
        // 112 ms off every entity (on the menu, which is no entity), then back: B all along.
        val brief = source.feed(List(7) { -60f } + List(10) { 8f }, fromMs = 320L)
        assertEquals(listOf("entity:pump-b"), changes(brief))
        // Tracking lost (no hit) for longer than the grace: null.
        var t = 600L
        var last: String? = "entity:pump-b"
        while (t <= 800L) { last = source.update(null, entities, t); t += 16L }
        assertNull(last)
    }

    @Test fun aGlanceAcrossAnEntityIsNotReported() {
        val source = HeadGazeTargetSource(config)
        // 200 degrees per second crosses C's 16 degrees in about 80 ms.
        val glance = source.feed(sweep(25f, 70f, degPerS = 200f))
        assertEquals(listOf<String?>(null), changes(glance))
    }

    @Test fun theHitOfHeadGazeDwellFeedsItToo() {
        val dwell = HeadGazeDwell(config)
        val source = HeadGazeTargetSource(config)
        var t = 0L
        repeat(20) { source.update(dwell.update(head(45f), targets, t).hit, entities, t); t += 16L }
        assertEquals("entity:pump-c", source.target.value)
    }

    @Test fun resetClearsAtOnce() {
        val source = HeadGazeTargetSource(config)
        source.feed(List(20) { 45f })
        source.reset()
        assertNull(source.target.value)
        // After a reset the grace time runs again.
        assertNull(source.update(hit(45f), entities, 1_000L))
        assertEquals("entity:pump-c", source.update(hit(45f), entities, 1_150L))
    }

    @Test fun aZeroGraceFollowsTheHitAtOnce() {
        val source = HeadGazeTargetSource(DwellConfig(graceMs = 0))
        assertEquals("entity:pump-a", source.update(hit(-8f), entities, 0L))
        assertNull(source.update(null, entities, 16L))
    }

    @Test fun entityInMapsTheTargetIndex() {
        val point = Vec3.ZERO
        assertEquals("b", FarHit(1, null, point, 1f).entityIn(listOf("a", "b")))
        assertNull(FarHit(0, 2, point, 1f).entityIn(listOf(null, "b")))
        assertNull(FarHit(2, null, point, 1f).entityIn(listOf("a", "b")))
        assertNull(FarHit(0, null, point, 1f).entityIn(emptyList()))
    }
}
