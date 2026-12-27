// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.input.InputModality.CONTROLLER
import com.datamesh.xr.toolkit.input.InputModality.FOCUS
import com.datamesh.xr.toolkit.input.InputModality.HAND_POKE
import com.datamesh.xr.toolkit.input.InputModality.HAND_RAYCAST
import com.datamesh.xr.toolkit.input.InputModality.MOUSE
import com.datamesh.xr.toolkit.input.InputModality.VOICE
import com.datamesh.xr.toolkit.interaction.Interactor
import com.datamesh.xr.toolkit.interaction.InteractorKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** [InputModalityTracker] on a virtual clock: first report, hold before switching, cancelling, disabled, override. */
class InputModalityTrackerTest {
    private var now = 0L
    private fun tracker(config: ModalityConfig = ModalityConfig()) = InputModalityTracker(config) { now }

    /** Reports [m] every 16 ms from now until [untilMs] (inclusive of the start). */
    private fun InputModalityTracker.stream(m: InputModality, untilMs: Long) {
        while (now < untilMs) { report(m); now += 16 }
    }

    @Test fun nullUntilTheFirstReportWhichSwitchesAtOnce() {
        val t = tracker()
        assertNull(t.active.value)
        t.report(HAND_POKE)
        assertEquals(HAND_POKE, t.active.value)
    }

    @Test fun aNewModalitySwitchesOnlyAfterTheHoldTime() {
        val t = tracker()
        t.stream(HAND_POKE, 1_000)
        val start = now
        t.report(MOUSE)
        now = start + 799; t.report(MOUSE)
        assertEquals(HAND_POKE, t.active.value)
        now = start + 800; t.report(MOUSE)
        assertEquals(MOUSE, t.active.value)
    }

    @Test fun aSingleStrayReportNeverSwitches() {
        val t = tracker()
        t.report(HAND_RAYCAST)
        now = 100; t.report(VOICE)
        now = 5_000
        assertEquals(HAND_RAYCAST, t.active.value)
    }

    @Test fun aReportOfTheActiveModalityCancelsTheChange() {
        val t = tracker()
        t.report(HAND_POKE)
        now = 100; t.report(MOUSE)
        now = 500; t.report(HAND_POKE)
        // The mouse must start its hold again.
        now = 1_000; t.report(MOUSE)
        assertEquals(HAND_POKE, t.active.value)
        now = 1_799; t.report(MOUSE)
        assertEquals(HAND_POKE, t.active.value)
        now = 1_800; t.report(MOUSE)
        assertEquals(MOUSE, t.active.value)
    }

    @Test fun twoInputsAtOnceKeepTheActiveOne() {
        val t = tracker()
        t.report(HAND_RAYCAST)
        repeat(200) { now += 16; t.report(CONTROLLER); t.report(HAND_RAYCAST) }
        assertEquals(HAND_RAYCAST, t.active.value)
    }

    @Test fun aNewerCandidateRestartsTheHold() {
        val t = tracker()
        t.report(HAND_POKE)
        now = 100; t.report(MOUSE)
        now = 600; t.report(FOCUS)
        now = 1_000; t.report(MOUSE)
        assertEquals(HAND_POKE, t.active.value)
        now = 1_400; t.report(FOCUS)
        assertEquals("FOCUS was replaced as candidate by MOUSE at 1000", HAND_POKE, t.active.value)
        now = 2_200; t.report(FOCUS)
        assertEquals(FOCUS, t.active.value)
    }

    @Test fun disabledModalitiesAreIgnored() {
        val t = tracker(ModalityConfig(enabled = setOf(HAND_POKE, HAND_RAYCAST)))
        t.report(MOUSE)
        assertNull(t.active.value)
        t.report(HAND_POKE)
        t.stream(MOUSE, 5_000)
        assertEquals(HAND_POKE, t.active.value)
        t.stream(HAND_RAYCAST, 6_000)
        assertEquals(HAND_RAYCAST, t.active.value)
    }

    @Test fun zeroHoldSwitchesOnEveryNewModality() {
        val t = tracker(ModalityConfig(holdMs = 0))
        t.report(HAND_POKE); t.report(MOUSE)
        assertEquals(MOUSE, t.active.value)
        t.report(VOICE)
        assertEquals(VOICE, t.active.value)
    }

    @Test fun overrideWinsAndNullReturnsToTheAutomaticChoice() {
        val t = tracker()
        t.report(HAND_POKE)
        t.override(CONTROLLER)
        assertEquals(CONTROLLER, t.active.value)
        // Reports keep updating the automatic choice under the override.
        t.stream(MOUSE, 2_000)
        assertEquals(CONTROLLER, t.active.value)
        t.override(null)
        assertEquals(MOUSE, t.active.value)
        // An override before any report, then back to none.
        val fresh = tracker()
        fresh.override(VOICE)
        assertEquals(VOICE, fresh.active.value)
        fresh.override(null)
        assertNull(fresh.active.value)
    }

    @Test(expected = IllegalArgumentException::class) fun negativeHoldIsRejected() {
        ModalityConfig(holdMs = -1)
    }

    @Test fun interactorMapping() {
        assertEquals(HAND_POKE, Interactor(InteractorKind.POKE, HandSide.LEFT).toInputModality())
        assertEquals(HAND_RAYCAST, Interactor(InteractorKind.FAR_RAY, HandSide.RIGHT).toInputModality())
        assertEquals(InputModality.GAZE_DWELL, Interactor(InteractorKind.GAZE_DWELL).toInputModality())
        assertEquals(VOICE, Interactor(InteractorKind.VOICE).toInputModality())
        assertEquals(FOCUS, Interactor(InteractorKind.FOCUS).toInputModality())
        assertNull(Interactor(InteractorKind.TOUCH).toInputModality())
    }
}
