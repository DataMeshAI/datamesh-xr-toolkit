// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.context

import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** PartGuess and the fixed context sources. */
class ContextSourcesTest {
    @Test fun aGuessNeedsAPartAndAScoreFromZeroToOne() {
        assertTrue(runCatching { PartGuess("", 0.5f, 0) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { PartGuess("part:a", -0.1f, 0) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { PartGuess("part:a", 1.1f, 0) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { PartGuess("part:a", Float.NaN, 0) }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(0f, PartGuess("part:a", 0f, 0).confidence)
        assertEquals(1f, PartGuess("part:a", 1f, 0).confidence)
    }

    @Test fun guessesCompareByValue() {
        assertEquals(PartGuess("part:a", 0.8f, 3), PartGuess("part:a", 0.8f, 3))
        assertEquals(PartGuess("part:a", 0.8f, 3).hashCode(), PartGuess("part:a", 0.8f, 3).hashCode())
        assertNotEquals(PartGuess("part:a", 0.8f, 3), PartGuess("part:b", 0.8f, 3))
        assertNotEquals(PartGuess("part:a", 0.8f, 3), PartGuess("part:a", 0.7f, 3))
        assertNotEquals(PartGuess("part:a", 0.8f, 3), PartGuess("part:a", 0.8f, 4))
    }

    @Test fun sourcesStartEmptyOrWithTheGivenValue() {
        assertNull(FixedGazeTargetSource().target.value)
        assertNull(FixedRecognisedPartSource().part.value)
        assertNull(FixedTaskStepSource().step.value)
        assertEquals("fixed", FixedGazeTargetSource().kind)
        assertEquals("head", FixedGazeTargetSource(kind = "head").kind)
        assertEquals("entity:a", FixedGazeTargetSource("entity:a").target.value)
        assertEquals(PartGuess("part:a", 0.5f, 1), FixedRecognisedPartSource(PartGuess("part:a", 0.5f, 1)).part.value)
        assertEquals("step:1", FixedTaskStepSource("step:1").step.value)
    }

    @Test fun collectorsSeeEveryChangeAndNoRepeats() = runTest(UnconfinedTestDispatcher()) {
        val gaze = FixedGazeTargetSource()
        val parts = FixedRecognisedPartSource()
        val steps = FixedTaskStepSource("step:1")
        val seenGaze = mutableListOf<String?>()
        val seenParts = mutableListOf<PartGuess?>()
        val seenSteps = mutableListOf<String?>()
        val jobs = listOf(
            launch { gaze.target.take(3).toList(seenGaze) },
            launch { parts.part.take(3).toList(seenParts) },
            launch { steps.step.take(3).toList(seenSteps) },
        )
        gaze.set("entity:a")
        gaze.set("entity:a") // unchanged: no emission
        gaze.set(null)
        parts.set(PartGuess("part:a", 0.4f, 1))
        parts.set(PartGuess("part:a", 0.4f, 1)) // equal: no emission
        parts.set(PartGuess("part:a", 0.9f, 2))
        steps.set("step:2")
        steps.set(null)
        jobs.forEach { it.join() }
        assertEquals(listOf(null, "entity:a", null), seenGaze)
        assertEquals(listOf(null, PartGuess("part:a", 0.4f, 1), PartGuess("part:a", 0.9f, 2)), seenParts)
        assertEquals(listOf("step:1", "step:2", null), seenSteps)
    }
}
