// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.xr.runtime.Session
import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixedPoseLocator
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.render.directionalIndicatorConfig
import com.datamesh.xr.toolkit.solvers.CardPlacement
import com.datamesh.xr.toolkit.solvers.DirectionalIndicatorConfig
import com.datamesh.xr.toolkit.solvers.EntityIndicator
import com.datamesh.xr.toolkit.solvers.IndicatorState
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.ui.HighlightTone
import com.datamesh.xr.toolkit.ui.XrDirectionalArrow
import kotlin.math.tan

/**
 * The arrow toward pump B while it is out of view (device check D6): an [EntityIndicator] fed with pump B's fix, with
 * the device's indicator half angles ([directionalIndicatorConfig]; the toolkit's defaults without limits) and 1 degree
 * of hysteresis ([Base]). Pure: call
 * [update] once per frame with the head pose and the fix, then [pose] for where the arrow's panel goes while it shows.
 * A lost fix hides it. The arrow only shows roughly which way the pump is.
 */
class PumpArrow(limits: LayoutLimits?) {
    private val indicator = EntityIndicator(limits?.directionalIndicatorConfig(Base) ?: Base)

    /** The thresholds in use. */
    val config: DirectionalIndicatorConfig get() = indicator.indicator.config

    /** The arrow of the last [update]; [EntityIndicator.Hidden] before the first. */
    var state: IndicatorState = EntityIndicator.Hidden
        private set

    /** Whether the arrow shows: pump B is found and outside the indicator's half angles (with hysteresis). */
    val visible: Boolean get() = state.outOfView

    /** The arrow toward [fix] seen from [head]; returns [visible]. */
    fun update(head: Pose3, fix: EntityFix?): Boolean {
        state = indicator.update(head, fix)
        return state.outOfView
    }

    /** Hides the arrow and forgets the indicator's memory, as a lost fix does. */
    fun reset() {
        indicator.reset()
        state = EntityIndicator.Hidden
    }

    /**
     * The arrow panel's pose for [head]: head-locked, [DistanceM] ahead of the eye at the state's place on the view edge
     * (inside the indicator's half angles), facing the eye with the head's roll. Meaningful while [visible].
     */
    fun pose(head: Pose3): Pose3 {
        val c = config
        val s = state
        val x = s.x * DistanceM * tan(CardPlacement.rad(c.halfFovHorizontalDeg))
        val y = s.y * DistanceM * tan(CardPlacement.rad(c.halfFovVerticalDeg))
        return Pose3(head.transformPoint(Vec3(x, y, -DistanceM)), head.rotation)
    }

    companion object {
        /**
         * The toolkit's defaults with 1 degree of hysteresis instead of 3: pump B's centre is about 13.2 degrees below a
         * level gaze, close to the Aura's 15-degree vertical half angle, and with 3 a shown arrow would stay (hiding
         * only within 12) while pump B is plainly in view.
         */
        val Base: DirectionalIndicatorConfig = DirectionalIndicatorConfig(hysteresisDeg = 1f)

        /**
         * The arrow's panel this far ahead of the eye, metres: behind the cards' row (1 m), so where the arrow and a
         * card overlap in view the card is nearer and takes the system's pointer (a panel takes it drawn or not).
         */
        const val DistanceM = 1.3f

        /** The panel's side, metres: about 4 degrees at [DistanceM]. */
        const val SizeM = 0.09f
    }
}

/**
 * Draws [PumpArrow] on a small SceneCore panel of its own: once per frame of [hands] it updates the arrow from the
 * frame's head pose and pump B's fix in [locator], moves the panel to the arrow's pose and shows it only while the
 * arrow shows. Hidden while pump B is in view, while its fix is lost (before the pumps are placed, too) and while
 * there is no head pose. On the Android XR emulator the head pose turns with the emulator's view, so the arrow can be
 * checked there by turning the view.
 */
@Composable
fun PumpArrowPanel(
    session: Session,
    hands: HandSource?,
    locator: FixedPoseLocator,
    limits: LayoutLimits?,
) {
    val activity = LocalContext.current as ComponentActivity
    val parent = rememberCompositionContext()
    val arrow = remember(limits) { PumpArrow(limits) }
    var shown by remember { mutableStateOf(EntityIndicator.Hidden) }
    val panel = remember(session) {
        composePanel(session, activity, parent, "Pump B direction", PumpArrow.SizeM to PumpArrow.SizeM) {
            // The panel sits at the edge; the arrow is drawn at its centre, turned toward pump B, in the alarm colour as
            // pump B's outline is.
            BoxWithConstraints(Modifier.fillMaxSize()) {
                XrDirectionalArrow(
                    shown.copy(x = 0f, y = 0f), tone = HighlightTone.ALERT, modifier = Modifier.fillMaxSize(),
                    contentDescription = "Pump B is out of view", size = maxWidth * 0.8f, fadeMs = 0,
                )
            }
        }
    }
    DisposableEffect(panel) { onDispose { runCatching { panel?.setEnabled(false) } } }
    LaunchedEffect(panel, hands, arrow) {
        val e = panel ?: return@LaunchedEffect
        val source = hands ?: return@LaunchedEffect
        // Start hidden: an arrow left showing by an earlier run (new limits after a rule profile switch) is not kept.
        runCatching { e.setEnabled(false) }
        shown = EntityIndicator.Hidden
        var enabled = false
        source.frames.collect { f ->
            val h = f.head
            // No head pose this frame: hide the arrow rather than leave it at a stale pose.
            val visible = if (h == null) { arrow.reset(); false } else arrow.update(h, locator.fix(Pump.B.id))
            if (visible && h != null) {
                e.setPose(arrow.pose(h).toRuntime())
                shown = arrow.state
            }
            if (visible != enabled) {
                if (!visible) shown = EntityIndicator.Hidden
                runCatching { e.setEnabled(visible) }
                enabled = visible
                Log.i(PumpDevice.LogTag, "pump B arrow ${if (visible) "shown" else "hidden"}: yaw ${arrow.state.offset.yaw}, pitch ${arrow.state.offset.pitch}")
            }
        }
    }
}
