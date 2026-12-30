// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.industrial

/**
 * The industrial kit's own text, in English by default: give your own for another language. The labels of buttons
 * are also their voice phrases. A description's text (labels, units) is shown as it is.
 *
 * @property manualReading the tag on every number confirmed with `industrial.numberConfirm`: the number is what the
 *   wearer read by hand, never a measurement of the system. It cannot be blank.
 * @property done the confirm button of a voice field, and the word that confirms it while it waits.
 * @property change the button and word that clear a value to say it again.
 * @property correct the button and word that confirm one digit of a number.
 * @property stop the word that stops a voice field listening (or a number's digit check), so the view's commands
 *   match again.
 * @property dictate the button and word that start a stopped voice field listening again.
 * @property stopped what a stopped voice field shows.
 * @property sayText what an empty voice field shows.
 * @property sayNumber what an empty number field shows.
 * @property notANumber what a number field shows when what it heard is not a number.
 * @property tooLong what a voice field shows when what it heard is longer than its `maxChars`.
 * @property outOfRange what a number field shows when the number is outside its range (the number, the range's ends).
 * @property readBack what is spoken when a value is heard (shown as it is too).
 * @property digitPrompt what is spoken for each digit to confirm (the digit, its position from 1, the count).
 * @property confirmed what is spoken once a value is confirmed.
 * @property approximate the caption of a highlight whose part's position is approximate.
 * @property cutaway the caption of a cutaway: the model shown is the app's, not the real thing.
 */
public class IndustrialWords(
    public val manualReading: String = "Manual reading",
    public val done: String = "Done",
    public val change: String = "Change",
    public val correct: String = "Correct",
    public val stop: String = "Stop",
    public val dictate: String = "Dictate",
    public val stopped: String = "Not listening",
    public val sayText: String = "Say it now",
    public val sayNumber: String = "Say the number you read",
    public val notANumber: String = "Not a number: say it again",
    public val tooLong: String = "Too long: say it shorter",
    public val outOfRange: (number: String, min: String, max: String) -> String = { n, a, b -> "$n is outside $a to $b: say it again" },
    public val readBack: (text: String) -> String = { "Heard $it" },
    public val digitPrompt: (digit: Char, position: Int, count: Int) -> String = { d, i, n -> "Digit $i of $n: $d?" },
    public val confirmed: (text: String) -> String = { "$it confirmed" },
    public val approximate: String = "Approximate position",
    public val cutaway: String = "Cutaway model, not to scale",
) {
    init {
        require(manualReading.isNotBlank()) { "manualReading cannot be blank: a confirmed number is always labelled as read by hand" }
        val phrases = listOf("done" to done, "change" to change, "correct" to correct, "stop" to stop, "dictate" to dictate)
        for ((n, v) in phrases) require(v.isNotBlank()) { "$n cannot be blank" }
        require(phrases.map { it.second.trim().lowercase() }.toSet().size == phrases.size) {
            "done, change, correct, stop and dictate must differ: they are voice phrases"
        }
    }
}
