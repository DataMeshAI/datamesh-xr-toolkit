// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice

import android.speech.SpeechRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The pure parts of the platform adapter: reading results and mapping error codes. */
class SystemSpeechEngineTest {
    @Test fun resultsKeepOrderAndScores() {
        val r = speechResult(listOf("next", "nest"), floatArrayOf(0.9f, 0.1f), isFinal = true)!!
        assertEquals(listOf(SpeechAlternative("next", 0.9f), SpeechAlternative("nest", 0.1f)), r.alternatives)
        assertEquals("next", r.text)
    }

    @Test fun missingOrNegativeScoresAreNull() {
        assertEquals(listOf(SpeechAlternative("a"), SpeechAlternative("b")), speechResult(listOf("a", "b"), null, false)!!.alternatives)
        assertEquals(listOf(SpeechAlternative("a"), SpeechAlternative("b", 0.5f)),
            speechResult(listOf("a", "b"), floatArrayOf(-1f, 0.5f), false)!!.alternatives)
    }

    @Test fun nothingHeardIsNoResult() {
        assertNull(speechResult(null, null, true))
        assertNull(speechResult(listOf("", "  "), null, true))
    }

    @Test fun errorCodes() {
        assertNull(errorFor(SpeechRecognizer.ERROR_NO_MATCH))
        assertNull(errorFor(SpeechRecognizer.ERROR_SPEECH_TIMEOUT))
        assertEquals(SpeechError.NO_PERMISSION, errorFor(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS))
        assertEquals(SpeechError.NETWORK, errorFor(SpeechRecognizer.ERROR_NETWORK))
        assertEquals(SpeechError.BUSY, errorFor(SpeechRecognizer.ERROR_RECOGNIZER_BUSY))
        assertEquals(SpeechError.OTHER, errorFor(9999))
    }
}
