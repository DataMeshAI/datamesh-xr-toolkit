// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeechGateTest {
    @Test fun keepsOnlyTheLatestTextUntilReady() {
        val g = SpeechGate()
        assertNull(g.speak("one"))
        assertNull(g.speak("two"))
        assertEquals("two", g.onReady(ok = true))
        assertEquals("three", g.speak("three"))
    }

    @Test fun nothingPendingMeansNothingOnReady() {
        assertNull(SpeechGate().onReady(ok = true))
    }

    @Test fun aFailedEngineSaysNothing() {
        val g = SpeechGate()
        g.speak("one")
        assertNull(g.onReady(ok = false))
        assertNull(g.speak("two"))
    }

    @Test fun stopAndCloseDropPendingText() {
        val g = SpeechGate()
        g.speak("one"); g.stop()
        assertNull(g.onReady(ok = true))
        val c = SpeechGate()
        c.speak("one"); c.close()
        assertNull(c.onReady(ok = true))
        assertNull(c.speak("two"))
    }
}
