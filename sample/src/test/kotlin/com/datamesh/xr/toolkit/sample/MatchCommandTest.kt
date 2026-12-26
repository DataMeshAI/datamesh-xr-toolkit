// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MatchCommandTest {
    private val commands = listOf(
        XrCommand("Next", null, CommandStyle.TONAL) {},
        XrCommand("Next page", null, CommandStyle.TONAL) {},
        XrCommand("Settings", null, CommandStyle.TONAL, enabled = false) {},
    )

    @Test fun exactMatchWinsIgnoringCaseAndSpaces() {
        assertEquals("Next page", matchCommand("  next   PAGE ", commands)?.label)
        assertEquals("Next", matchCommand("next", commands)?.label)
    }

    @Test fun phraseContainingALabelMatches() {
        assertEquals("Next", matchCommand("go to next", commands)?.label)
    }

    @Test fun disabledAndUnknownDoNotMatch() {
        assertNull(matchCommand("settings", commands))
        assertNull(matchCommand("hello", commands))
        assertNull(matchCommand("   ", commands))
    }
}
