// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.render.MutableXrUiData
import com.datamesh.xr.toolkit.render.XrUiInput
import com.datamesh.xr.toolkit.render.XrUiProbe
import com.datamesh.xr.toolkit.render.XrUiProbeConfig
import com.datamesh.xr.toolkit.render.XrUiTargetEngines
import com.datamesh.xr.toolkit.sim.SimSweepOutcome
import com.datamesh.xr.toolkit.sim.SimTarget
import com.datamesh.xr.toolkit.sim.SimTargetKind
import com.datamesh.xr.toolkit.sim.SimTargetSweep
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiSlot
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pre-display checks on the example's views, and the full check (stage 3, CI and debug only): simulated hands
 * press every control the toolkit handles, through the same engines the probe uses. On the glasses the card's buttons
 * are pressed with the system's pointer, which nothing can simulate; here the `below` slot is handled as poke buttons
 * instead, so the sweep can press them.
 */
class FullCheckTest {
    private val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
    private val actions = PumpActions.registry()
    private val data = MutableXrUiData().also { FakeDataSource().update(it, 0L) }

    private fun doc(asset: String) = XrUiDoc.parse(File("src/main/assets/$asset").readText()).orThrow()

    @Test fun simulatedHandsPressEveryButtonOnce() {
        val config = XrUiProbeConfig(inputs = mapOf(XrUiSlot.BELOW to XrUiInput.POKE, XrUiSlot.BESIDE_ANCHOR to XrUiInput.POKE))
        for (view in PumpViews.all) {
            val targets = XrUiProbe(limits, config).place(doc(view), actions)
            val engines = XrUiTargetEngines(targets, config)
            val sims = targets.filter { it.enabled && it.input != XrUiInput.SYSTEM }.map { t ->
                SimTarget(t.path, SimTargetKind.POKE) { t.centre?.let { Pose3(it, t.panel!!.rotation) } }
            }
            assertEquals("$view: one sim target per button", doc(view).actionIds().size, sims.size)
            val results = SimTargetSweep(config.head).run(sims) { frame -> engines.update(frame)?.path }
            assertTrue("$view: ${results.joinToString()}", results.all { it.outcome == SimSweepOutcome.ONCE })
        }
    }

    @Test fun thePreDisplayCheckPassesEveryViewAndDoesNotPretendToProbeSystemInput() {
        val host = com.datamesh.xr.toolkit.render.XrUiHost(
            actions, data, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined), limits,
        )
        for (view in PumpViews.all) {
            val check = PumpViews.check()
            val issues = check.check(doc(view), host)
            assertTrue("$view: ${issues.joinToString()}", issues.none { it.severity == com.datamesh.xr.toolkit.spec.XrUiSeverity.ERROR })
            val probe = check.last!!.probe!!
            assertTrue(view, probe.probed.isEmpty())
            assertEquals(view, doc(view).actionIds().size, probe.notProbed.size)
        }
    }

    @Test fun theRuntimeCheckWithTheSceneReportsNoCoverAt5m() {
        // As the app wires it: the scene from the eye the pumps and cards are placed from and the locator's fixes.
        val host = com.datamesh.xr.toolkit.render.XrUiHost(
            actions, data, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined), limits,
        )
        val level = Pose3(com.datamesh.xr.toolkit.math.Vec3(0f, 1.6f, 0f), com.datamesh.xr.toolkit.math.Quat.IDENTITY)
        fun locator(nearerM: Float) = com.datamesh.xr.toolkit.entity.FixedPoseLocator().also { l ->
            for ((i, p) in PumpLayout.poses(level).withIndex()) {
                val at = Pose3(p.position + com.datamesh.xr.toolkit.math.Vec3(0f, 0f, nearerM), p.rotation)
                l.set(Pump.entries[i].id, PumpLayout.fix(at, 0L))
                if (i == 1) l.set(PumpLayout.SensorEntity, PumpLayout.sensorFix(at, 0L))
            }
        }
        val at5m = locator(0f)
        val warnings = ArrayList<String>()
        for (view in PumpViews.all) {
            val check = PumpViews.check(scene = { PumpViews.scene(level, at5m) }, onReport = { warnings += PumpViews.warnings(it) })
            val issues = check.check(doc(view), host)
            assertTrue("$view: ${issues.joinToString()}", issues.none { it.severity == com.datamesh.xr.toolkit.spec.XrUiSeverity.ERROR })
            assertTrue("$view: ${check.last!!.probe}", check.last!!.probe!!.notes.none { "cover not checked" in it })
        }
        assertTrue("$warnings", warnings.isEmpty())
        // A made-up layout 3 m ahead, which the example never uses: the overview may cover pump B, logged, still shown.
        val near = locator(2f)
        val check = PumpViews.check(scene = { PumpViews.scene(level, near) }, onReport = { warnings += PumpViews.warnings(it) })
        check.check(doc(PumpViews.Overview), host)
        assertTrue("$warnings", warnings.any { "probe.cover" in it && Pump.B.id in it } && check.last!!.ok)
        // Before the pumps are placed there is no scene: as before, with a note.
        val none = PumpViews.check(scene = { PumpViews.scene(null, near) })
        none.check(doc(PumpViews.Overview), host)
        assertTrue(none.last!!.probe!!.notes.contains("no scene: cover not checked"))
    }
}
