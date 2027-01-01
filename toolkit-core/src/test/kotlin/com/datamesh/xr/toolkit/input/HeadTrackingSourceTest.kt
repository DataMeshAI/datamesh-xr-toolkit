// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadTrackingSourceTest {
    private open class Plain : HandSource {
        override val frames: StateFlow<HandsFrame> = MutableStateFlow(HandsFrame.EMPTY)
        override val availability: StateFlow<HandAvailability> = MutableStateFlow(HandAvailability.RUNNING)
        override fun start(scope: CoroutineScope) {}
        override fun stop() {}
    }

    private class Tracking : Plain(), HeadTrackingSource {
        override val headTracked = MutableStateFlow(false)
    }

    @Test fun aSourceThatCannotTellIsTakenAtItsWord() {
        assertTrue(Plain().isHeadTracked())
    }

    @Test fun aSourceThatCanTellSaysSo() {
        val s = Tracking()
        assertFalse(s.isHeadTracked())
        s.headTracked.value = true
        assertTrue(s.isHeadTracked())
    }
}
