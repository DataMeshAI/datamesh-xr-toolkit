// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

@file:OptIn(ExperimentalComposeRuntimeApi::class)

package com.datamesh.xr.toolkit.ui.perf

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ControlledComposition
import androidx.compose.runtime.ExperimentalComposeRuntimeApi
import androidx.compose.runtime.RecomposeScope
import androidx.compose.runtime.currentComposer
import androidx.compose.runtime.currentRecomposeScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.tooling.CompositionObserver
import androidx.compose.runtime.tooling.ObservableComposition
import androidx.compose.runtime.tooling.setObserver
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.ui.CommandDock
import com.datamesh.xr.toolkit.ui.HandMenu
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Recomposition counts of the per-frame components (docs/performance.md), with Compose's experimental composition
 * observer (test code only). A host recomposes on every frame, as an app driven by a hand source does, and passes the
 * component its inputs; the counter reports on how many frames anything below the host recomposed.
 *
 * Budgets: unchanged inputs for 120 frames, no recomposition; each input change, at most one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecompositionTest {
    @get:Rule val rule = createComposeRule()

    private val commands = List(4) { i -> XrCommand("Command $i", null, CommandStyle.TONAL) {} }
    private val idle = List(4) { PressVisual.IDLE }
    private var frame by mutableIntStateOf(0)
    private val counter = Counter()
    private var composition: ControlledComposition? = null

    /**
     * Counts the frames on which the component recomposed. Within a pass that starts at the host, the content lambda
     * is one level below the host (it takes the frame, so it runs every frame), the component two (it may start and
     * skip there) and the component's own children three: an entry at that depth, or a pass that starts anywhere but
     * at the host (a child invalidated on its own), counts.
     */
    private class Counter : CompositionObserver {
        var host: RecomposeScope? = null
        var frames = 0
        private var depth = 0
        private var counted = false

        override fun onBeginComposition(composition: ObservableComposition) { depth = 0; counted = false }
        override fun onScopeEnter(scope: RecomposeScope) {
            if ((depth == 0 && scope !== host) || depth >= 3) counted = true
            depth++
        }
        override fun onScopeExit(scope: RecomposeScope) { depth-- }
        override fun onEndComposition(composition: ObservableComposition) { if (counted) frames++ }
        override fun onReadInScope(scope: RecomposeScope, value: Any) {}
        override fun onScopeInvalidated(scope: RecomposeScope, value: Any?) {}
        override fun onScopeDisposed(scope: RecomposeScope) {}
    }

    /** Reads the frame counter (so it recomposes every frame) and shows [content] for that frame. */
    @Composable private fun Host(content: @Composable (frame: Int) -> Unit) {
        val f = frame
        counter.host = currentRecomposeScope
        composition = currentComposer.composition
        content(f)
    }

    private var runs = 0

    /** Called first by every content lambda: it uses the frame (so the lambda runs every frame) and counts the runs. */
    private fun ran(frame: Int) { if (frame >= 0) runs++ }

    /**
     * Sets [content] in a host, then counts recompositions over [frames] frames ([change] runs before each). [content]
     * must call [ran] first: the count only means something if the content ran on every frame.
     */
    private fun count(frames: Int = 120, change: (Int) -> Unit = {}, content: @Composable (frame: Int) -> Unit): Int {
        rule.setContent { Host(content) }
        rule.waitForIdle()
        composition!!.setObserver(counter)
        counter.frames = 0
        repeat(frames) { k ->
            change(k)
            frame++
            rule.waitForIdle()
        }
        assertTrue("the content ran on $runs frames, not every frame", runs > frames)
        return counter.frames
    }

    @Test fun hostRecomposesEveryFrameAndTheCounterSeesAChange() {
        // Calibration: a component given a new value on every frame recomposes on every frame.
        val n = count { f -> ran(f); HandMenu(commands, List(4) { PressVisual(PressPhase.NEAR, (f % 2).toFloat(), 0f) }) }
        assertEquals(120, n)
    }

    @Test fun handMenuWithTheSameListsDoesNotRecompose() {
        assertEquals(0, count { f -> ran(f); HandMenu(commands, idle) })
    }

    @Test fun handMenuWithANewEqualVisualsListDoesNotRecompose() {
        // A hand-menu engine returns a new HandMenuState, and so a new (equal) visuals list, on every frame. toolkit-ui's
        // stability configuration makes List (and PressVisual) stable, so the menu compares the lists with equals and
        // skips.
        assertEquals(0, count { f -> ran(f); HandMenu(commands, List(4) { PressVisual.IDLE }) })
    }

    @Test fun handMenuWithANewEqualCommandsListDoesNotRecompose() {
        // A new commands list each frame, of the same command instances: XrCommand is declared stable too, so equal
        // lists skip.
        assertEquals(0, count { f -> ran(f); HandMenu(commands.toList(), List(4) { PressVisual.IDLE }) })
    }

    @Test fun handMenuWithCommandsBuiltWithNewLambdasRecomposesEveryFrame() {
        // XrCommand compares onClick by reference: commands rebuilt with new lambdas on every frame are not equal. (The
        // Compose compiler remembers a lambda written in a composable while its captures stay equal; this one captures
        // the frame, so it is new on every frame.) Remember the commands to let the menu skip.
        assertEquals(120, count { f -> ran(f); HandMenu(List(4) { i -> XrCommand("Command $i", null, CommandStyle.TONAL) { ran(f + i) } }, idle) })
    }

    @Test fun handMenuWithAStateOfVisualsDoesNotRecomposeForEqualLists() {
        // As an app driven by a hand-menu engine: each frame sets the state to the engine's new (equal) visuals list.
        val visuals = mutableStateOf(idle)
        assertEquals(0, count(change = { visuals.value = List(4) { PressVisual.IDLE } }) { f -> ran(f); HandMenu(commands, visuals) })
    }

    @Test fun handMenuWithAStateOfVisualsRecomposesOncePerChange() {
        val visuals = mutableStateOf(idle)
        val phases = listOf(PressPhase.NEAR, PressPhase.PRESSED, PressPhase.NEAR, PressPhase.IDLE)
        var phase = PressPhase.IDLE
        val n = count(change = { k ->
            if (k % 10 == 0) phase = phases[(k / 10) % 4]
            visuals.value = idle.toMutableList().also { it[1] = PressVisual(phase, 1f, 0.5f) }
        }) { f -> ran(f); HandMenu(commands, visuals) }
        assertEquals(12, n)
    }

    @Test fun handMenuRecomposesAtMostOncePerChange() {
        var visuals by mutableStateOf(idle)
        val phases = listOf(PressPhase.NEAR, PressPhase.PRESSED, PressPhase.NEAR, PressPhase.IDLE)
        // A change every 10 frames: 12 changes over 120 frames.
        val n = count(change = { k -> if (k % 10 == 0) visuals = idle.toMutableList().also { it[1] = PressVisual(phases[(k / 10) % 4], 1f, 0.5f) } }) { f ->
            ran(f)
            HandMenu(commands, visuals)
        }
        assertTrue("12 changes recomposed on $n frames", n in 1..12)
    }

    @Test fun commandDockWithTheSameInputsDoesNotRecompose() {
        val state = { _: Int -> InteractionState.IDLE }
        assertEquals(0, count { f -> ran(f); CommandDock(commands, 400.dp, state) })
        rule.waitForIdle()
    }

    @Test fun commandDockRecomposesAtMostOncePerChange() {
        var hovered by mutableIntStateOf(-1)
        val hover = InteractionState(proximity = 1f, hoveredBy = setOf(com.datamesh.xr.toolkit.interaction.Interactor(com.datamesh.xr.toolkit.interaction.InteractorKind.FAR_RAY)))
        val n = count(change = { k -> if (k % 10 == 0) hovered = (k / 10) % 4 }) { f ->
            ran(f)
            val h = hovered
            CommandDock(commands, 400.dp) { i -> if (i == h) hover else InteractionState.IDLE }
        }
        assertTrue("12 changes recomposed on $n frames", n in 1..12)
    }
}
