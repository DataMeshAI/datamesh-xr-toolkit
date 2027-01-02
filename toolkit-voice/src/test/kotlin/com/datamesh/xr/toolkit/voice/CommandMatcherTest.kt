// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice

import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Non-Latin phrases are written as \u escapes: library sources contain no CJK characters.
class CommandMatcherTest {
    private fun cmd(label: String, enabled: Boolean = true) = XrCommand(label, null, CommandStyle.TONAL, enabled) {}

    private val commands = listOf(cmd("Next"), cmd("Next page"), cmd("Settings", enabled = false))
    private val matcher = CommandMatcher()

    @Test fun exactMatchWinsIgnoringCaseAndSpaces() {
        assertEquals("Next page", matcher.match("  next   PAGE ", commands)?.label)
        assertEquals("Next", matcher.match("next", commands)?.label)
    }

    @Test fun phraseContainingALabelMatches() {
        assertEquals("Next", matcher.match("go to next", commands)?.label)
    }

    @Test fun theLongestContainedPhraseWins() {
        assertEquals("Next page", matcher.match("go to the next page please", commands)?.label)
    }

    @Test fun disabledAndUnknownDoNotMatch() {
        assertNull(matcher.match("settings", commands))
        assertNull(matcher.match("hello", commands))
        assertNull(matcher.match("   ", commands))
        assertNull(matcher.match("?!", commands))
    }

    @Test fun punctuationIsIgnored() {
        assertEquals("Next page", matcher.match("Next, page!", commands)?.label)
        assertEquals("Next", matcher.match("\"next.\"", commands)?.label)
    }

    @Test fun latinPhrasesNeedWordBoundaries() {
        assertNull(matcher.match("nextdoor", commands))
        assertNull(matcher.match("annex texts", listOf(cmd("ex"))))
    }

    @Test fun fullWidthLettersAreFolded() {
        // FULLWIDTH N E X T.
        assertEquals("Next", matcher.match("\uFF2E\uFF25\uFF38\uFF34", commands)?.label)
    }

    @Test fun chineseContainsWorksWithoutSpaces() {
        val next = "\u4E0B\u4E00\u9875" // "next page"
        val confirm = "\u786E\u8BA4" // "confirm"
        val zh = listOf(cmd(confirm), cmd(next))
        // "please turn to the next page" (no spaces), and with a trailing full stop.
        assertEquals(next, matcher.match("\u8BF7\u7FFB\u5230\u4E0B\u4E00\u9875", zh)?.label)
        assertEquals(confirm, matcher.match("\u786E\u8BA4\u3002", zh)?.label)
        assertNull(matcher.match("\u53D6\u6D88", zh)) // "cancel"
    }

    @Test fun japaneseContainsWorksWithoutSpaces() {
        val next = "\u6B21\u3078" // "next"
        val ja = listOf(cmd(next), cmd("\u30E1\u30CB\u30E5\u30FC")) // "menu" ends with the long-vowel mark
        assertEquals(next, matcher.match("\u6B21\u3078\u9032\u3093\u3067", ja)?.label)
        assertEquals("\u30E1\u30CB\u30E5\u30FC", matcher.match("\u30E1\u30CB\u30E5\u30FC\u3092\u958B\u3044\u3066", ja)?.label)
    }

    @Test fun cyrillicKeepsWordBoundaries() {
        val next = "\u0414\u0430\u043B\u0435\u0435" // "next"
        val ru = listOf(cmd(next))
        assertEquals(next, matcher.match("\u0434\u0430\u043B\u0435\u0435!", ru)?.label)
        assertEquals(next, matcher.match("\u043F\u043E\u0436\u0430\u043B\u0443\u0439\u0441\u0442\u0430 \u0434\u0430\u043B\u0435\u0435", ru)?.label)
    }

    @Test fun localeAwareLowerCase() {
        val cancel = listOf(cmd("iptal"))
        // Capital I with a dot lower-cases to plain i only in Turkish.
        assertEquals("iptal", CommandMatcher(Locale.forLanguageTag("tr")).match("\u0130PTAL", cancel)?.label)
        assertNull(CommandMatcher().match("\u0130PTAL", cancel))
    }

    @Test fun aliasesMatchLikeLabels() {
        val m = CommandMatcher(mapOf("Next" to listOf("forward", "\u4E0B\u4E00\u4E2A")))
        assertEquals("Next", m.match("forward", commands)?.label)
        assertEquals("Next", m.match("go forward now", commands)?.label)
        assertEquals("Next", m.match("\u8BF7\u4E0B\u4E00\u4E2A", commands)?.label)
        val byLambda = CommandMatcher(aliases = { if (it.label == "Next page") listOf("page down") else emptyList() })
        assertEquals("Next page", byLambda.match("Page Down", commands)?.label)
    }

    @Test fun anExactAliasBeatsAContainedLabel() {
        val m = CommandMatcher(mapOf("Next page" to listOf("next please")))
        assertEquals("Next page", m.match("next please", commands)?.label)
    }

    @Test fun resultAlternativesAreTriedInOrder() {
        val r = SpeechResult(listOf(SpeechAlternative("nest", 0.6f), SpeechAlternative("next", 0.3f)), isFinal = true)
        assertEquals("Next", matcher.match(r, commands)?.label)
    }

    @Test fun phrasesListsEnabledLabelsAndAliases() {
        val m = CommandMatcher(mapOf("Next" to listOf("Forward!", "next")))
        assertEquals(listOf("next", "forward", "next page"), m.phrases(commands))
    }

    @Test fun normalizeCollapsesAndTrims() {
        assertEquals("a b c", matcher.normalize("  A,\tb...C  "))
        assertTrue(containsPhrase("go next", "next"))
        assertFalse(containsPhrase("gonext", "next"))
    }

    // ---- Leading words (prefixMatching) ----

    private val view = listOf(cmd("Details"), cmd("Fill in record"), cmd("Sensor location"), cmd("Back"), cmd("Submit record"))

    @Test fun leadingWordsAreOffUnlessAskedFor() {
        assertNull(CommandMatcher().match("fill", view))
        assertNull(CommandMatcher().match("fill in records", view))
        assertFalse(CommandMatcher().prefixMatching)
        assertTrue(CommandMatcher.forGlasses().prefixMatching)
    }

    @Test fun anUtteranceStartingWithACommandsLeadingWordsNamesIt() {
        val m = CommandMatcher.forGlasses()
        for (said in listOf("fill", "Fill in", "fill in records", "fill in the form please", "fill in record now", "sensor", "sensors location", "detail")) {
            val expected = if (said.startsWith("sensor")) "Sensor location" else if (said.startsWith("detail")) "Details" else "Fill in record"
            assertEquals(said, expected, m.match(said, view)?.label)
        }
    }

    @Test fun anAmbiguousOrTooShortPrefixNamesNothing() {
        val m = CommandMatcher.forGlasses()
        val both = listOf(cmd("Fill in record"), cmd("Fill in note"))
        assertNull("two commands start with fill in", m.match("fill in", both))
        assertNull(m.match("fill in the form", both))
        // The one that matches more leading words wins.
        assertEquals("Fill in note", m.match("fill in notes", both)?.label)
        // At least three letters, whole words only, and the first word must match.
        assertNull(m.match("in", listOf(cmd("In place"), cmd("Back"))))
        assertNull("two letters", m.match("go", listOf(cmd("Go home"))))
        assertEquals("Go home", m.match("go home", listOf(cmd("Go home")))?.label)
        assertNull(m.match("fil", view))
        assertNull(m.match("record", view))
        assertNull(m.match("please fill in", listOf(cmd("Fill in record"), cmd("Fill in note"))))
        // Disabled commands do not count, for the match nor for the tie.
        assertEquals("Fill in record", m.match("fill in", listOf(cmd("Fill in record"), cmd("Fill in note", enabled = false)))?.label)
    }

    @Test fun exactAndContainsStillComeFirst() {
        val m = CommandMatcher.forGlasses()
        // "Submit record" is named whole, not taken as the leading word of another command.
        assertEquals("Submit record", m.match("submit record", view)?.label)
        assertEquals("Back", m.match("go back", view)?.label)
    }

    @Test fun pluralsAreTakenForTheirSingular() {
        assertTrue(sameWord("records", "record"))
        assertTrue(sameWord("boxes", "box"))
        assertTrue(sameWord("record", "records"))
        assertFalse(sameWord("class", "clas"))
        assertFalse(sameWord("bus", "bu"))
    }

    // ---- Keywords ----

    @Test fun aKeywordNamesItsCommandWhenTheRestIsMisheard() {
        val m = CommandMatcher.forGlasses().apply { keywordsByLabel(mapOf("Fill in record" to listOf("record"), "Sensor location" to listOf("location"))) }
        // What the recogniser returned on an XREAL Aura for "fill in record".
        for (heard in listOf("billion record", "feeling record", "Fillion record", "Philly in record", "phillian record", "feel any record", "Philly and record")) {
            assertEquals(heard, "Fill in record", m.match(heard, view)?.label)
        }
        assertEquals("Fill in record", m.match("the records", view)?.label)
        // Its other alternatives name nothing.
        for (heard in listOf("billion", "pillion", "Fillion", ".", "Killian", "feeling red heart", "feeling red card")) {
            assertNull(heard, m.match(heard, view))
        }
        // The first alternative that names a command wins.
        val alternatives = SpeechResult(listOf("billion", "pillion", "Fillion record").map { SpeechAlternative(it) }, isFinal = true)
        assertEquals("Fill in record", m.match(alternatives, view)?.label)
    }

    @Test fun aKeywordOfTwoCommandsNamesNeither() {
        val m = CommandMatcher().apply { keywordsByLabel(mapOf("Fill in record" to listOf("record"), "Sensor location" to listOf("location"))) }
        assertNull("two commands' keywords", m.match("record location", view))
        val shared = CommandMatcher().apply { keywordsByLabel(mapOf("Add note" to listOf("note"), "Save note" to listOf("note"))) }
        assertNull("the same keyword on two commands", shared.match("a note", listOf(cmd("Add note"), cmd("Save note"))))
        // Only the current view's enabled commands count: with Save note disabled, "note" names Add note.
        assertEquals("Add note", shared.match("a note", listOf(cmd("Add note"), cmd("Save note", enabled = false)))?.label)
        // Whole words only, and no keywords unless declared.
        assertNull(m.match("recordings", view))
        assertNull(CommandMatcher().match("billion record", view))
    }

    @Test fun earlierRulesStillComeFirst() {
        val m = CommandMatcher.forGlasses().apply { keywordsByLabel(mapOf("Fill in record" to listOf("record"))) }
        assertEquals("Submit record", m.match("submit record", view)?.label)
        assertEquals("Back", m.match("go back to the record", view)?.label)
    }
}
