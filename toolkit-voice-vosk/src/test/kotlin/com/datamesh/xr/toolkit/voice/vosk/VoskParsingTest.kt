// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice.vosk

import com.datamesh.xr.toolkit.voice.SpeechAlternative
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Vosk's JSON and grammar, without the native library. */
class VoskParsingTest {
    @Test fun finalText() {
        val r = parseVosk("""{"text" : "next page"}""", isFinal = true)!!
        assertEquals("next page", r.text)
        assertTrue(r.isFinal)
    }

    @Test fun partialText() {
        val r = parseVosk("""{"partial" : "next"}""", isFinal = false)!!
        assertEquals("next", r.text)
        assertFalse(r.isFinal)
    }

    @Test fun alternativesInOrderWithoutScores() {
        val json = """{"alternatives":[{"confidence":231.5,"text":"next"},{"confidence":198.0,"text":"nest"},{"confidence":1.0,"text":"next"}]}"""
        assertEquals(listOf(SpeechAlternative("next"), SpeechAlternative("nest")), parseVosk(json, true)!!.alternatives)
    }

    @Test fun emptyUnknownAndBrokenGiveNothing() {
        assertNull(parseVosk("""{"text" : ""}""", true))
        assertNull(parseVosk("""{"text" : "[unk]"}""", true))
        assertNull(parseVosk("""{"partial" : ""}""", false))
        assertNull(parseVosk("not json", true))
        assertNull(parseVosk(null, true))
    }

    @Test fun unknownWordsAreDropped() {
        assertEquals("next", parseVosk("""{"text" : "[unk] next"}""", true)!!.text)
    }

    @Test fun grammarIsALowerCaseJsonArrayEndingInUnknown() {
        assertEquals("""["next page","confirm","[unk]"]""", voskGrammar(listOf(" Next Page", "confirm", "next page", "")))
        // Non-ASCII survives the JSON encoding ("next" in Russian).
        assertEquals("[\"\u0434\u0430\u043B\u0435\u0435\",\"[unk]\"]", voskGrammar(listOf("\u0414\u0430\u043B\u0435\u0435")))
    }
}
