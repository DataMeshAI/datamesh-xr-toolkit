// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The voice demo's matcher. The matching rules themselves are tested in toolkit-voice (CommandMatcherTest). */
class MatchCommandTest {
    private val commands = listOf("Confirm", "Next", "Back").map { XrCommand(it, null, CommandStyle.TONAL) {} } +
        XrCommand("Settings", null, CommandStyle.TONAL, enabled = false) {}

    @Test fun labelsMatch() {
        assertEquals("Next", sampleMatcher.match("  NEXT ", commands)?.label)
        assertEquals("Next", sampleMatcher.match("go to next", commands)?.label)
    }

    @Test fun aliasesMatch() {
        assertEquals("Confirm", sampleMatcher.match("OK!", commands)?.label)
        assertEquals("Back", sampleMatcher.match("please go back", commands)?.label)
    }

    @Test fun disabledAndUnknownDoNotMatch() {
        assertNull(sampleMatcher.match("settings", commands))
        assertNull(sampleMatcher.match("hello", commands))
    }
}
