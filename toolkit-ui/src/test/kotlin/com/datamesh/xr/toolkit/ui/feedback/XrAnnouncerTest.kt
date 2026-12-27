// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.feedback

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The announcer's host as TalkBack sees it: polite live regions carrying the text, and repeats announced again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class XrAnnouncerTest {
    @get:Rule val rule = createComposeRule()

    private val regions = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    /** The content description of each live region, in order (empty when it has none). */
    private fun texts(): List<String> = rule.onAllNodes(regions).fetchSemanticsNodes().map {
        it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: ""
    }

    @Test fun hostIsTwoPoliteLiveRegionsAndCarriesTheText() {
        val announcer = XrAnnouncer()
        rule.setContent { XrAnnouncerHost(announcer) }
        assertEquals(listOf("", ""), texts())

        rule.runOnIdle { announcer.announce("Card grabbed") }
        assertEquals(listOf("Card grabbed"), texts().filter { it.isNotEmpty() })
    }

    @Test fun theSameTextTwiceMovesToTheOtherRegion() {
        val announcer = XrAnnouncer()
        rule.setContent { XrAnnouncerHost(announcer) }
        rule.runOnIdle { announcer.announce("Card released") }
        val first = texts()
        rule.runOnIdle { announcer.announce("Card released") }
        val second = texts()
        // Each time one region goes from empty to the text, which is what makes TalkBack read it again.
        assertEquals(1, first.count { it == "Card released" })
        assertEquals(1, second.count { it == "Card released" })
        assertNotEquals(first.indexOf("Card released"), second.indexOf("Card released"))
    }

    @Test fun blankTextIsIgnored() {
        val announcer = XrAnnouncer()
        rule.setContent { XrAnnouncerHost(announcer) }
        rule.runOnIdle { announcer.announce("Placed"); announcer.announce("  ") }
        assertEquals(listOf("Placed"), texts().filter { it.isNotEmpty() })
    }
}
