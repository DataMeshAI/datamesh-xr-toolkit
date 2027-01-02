// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.voice.CommandMatcher
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The example's voice keywords ([PumpVoice.Keywords]) against its views and what the recogniser heard on the glasses. */
class PumpVoiceTest {
    /** The button labels of [view], as its voice commands are named. */
    private fun labels(view: String): List<String> =
        Regex(""""type": "button", "label": "([^"]+)"""").findAll(File("src/main/assets/$view").readText()).map { it.groupValues[1] }.toList()

    private fun commands(view: String) = labels(view).map { XrCommand(it, null, CommandStyle.TONAL) {} }

    private val matcher = CommandMatcher.forGlasses().apply { keywordsByLabel(PumpVoice.Keywords) }

    @Test fun everyKeywordIsUniqueInItsView() {
        for (view in PumpViews.all) {
            val ls = labels(view)
            assertTrue("$view has buttons", ls.isNotEmpty())
            val words = ls.flatMap { l -> PumpVoice.Keywords[l].orEmpty().map { it to l } }
            for ((w, l) in words) assertEquals("$view: \"$w\" on more than one command", listOf(l), words.filter { it.first == w }.map { it.second })
        }
        assertTrue("Submit has no keyword: it needs its confirmation", PumpVoice.Keywords["Submit"].isNullOrEmpty())
    }

    @Test fun whatTheAuraHeardForFillInRecord() {
        val overview = commands(PumpViews.Overview)
        for (heard in listOf("billion record", "feeling record", "Fillion record", "Philly in record", "phillian record", "feel any record", "Philly and record", "fill in records", "fill")) {
            assertEquals(heard, "Fill in record", matcher.match(heard, overview)?.label)
        }
        for (heard in listOf("billion", "pillion", "Fillion", ".", "Killian", "feeling red heart", "feeling red card", "feel in red heart")) {
            assertNull(heard, matcher.match(heard, overview))
        }
    }
}
