// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.audio

import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.PressVisual

/**
 * Audio feedback settings. Off-the-shelf values are starting points: on an open-ear headset quiet sounds carry far.
 *
 * @property enabled whether any sound plays.
 * @property volume 0..1, applied on top of the device volume.
 * @property hover whether hovering plays [XrSound.HOVER] (some apps find it busy with many controls).
 */
public data class XrAudioFeedback(
    val enabled: Boolean = true,
    val volume: Float = 0.5f,
    val hover: Boolean = true,
) {
    /** Plays [sound] on [player] when enabled (and, for hover, when [hover] is on). */
    public fun play(player: XrSoundPlayer, sound: XrSound) {
        if (!enabled || (sound == XrSound.HOVER && !hover)) return
        player.play(sound, volume.coerceIn(0f, 1f))
    }

    /** Constants. */
    public companion object {
        /** No sound. */
        public val Off: XrAudioFeedback = XrAudioFeedback(enabled = false)
    }
}

/**
 * The sounds for a control going from [previous] to [current], as drawn from poke or far pointing: hover when it starts
 * to glow, press when it latches down, release when it comes back up. Pure.
 */
public fun soundsFor(previous: PressVisual, current: PressVisual): List<XrSound> = soundsFor(
    SoundInput(previous.phase != PressPhase.IDLE, previous.phase == PressPhase.PRESSED),
    SoundInput(current.phase != PressPhase.IDLE, current.phase == PressPhase.PRESSED),
)

/** The sound for a toggle (checkbox, switch, toggle button) turned to [on]. */
public fun toggleSound(on: Boolean): XrSound = if (on) XrSound.TOGGLE_ON else XrSound.TOGGLE_OFF

/** What a control's sound depends on. */
internal data class SoundInput(val hovered: Boolean, val pressed: Boolean, val toggled: Boolean? = null)

/** Hover on hover start (not while pressing), press on latch, release on unlatch, toggle on a toggled change. */
internal fun soundsFor(previous: SoundInput, current: SoundInput): List<XrSound> = buildList {
    if (current.pressed && !previous.pressed) add(XrSound.PRESS)
    if (!current.pressed && previous.pressed) add(XrSound.RELEASE)
    if (current.hovered && !previous.hovered && !current.pressed) add(XrSound.HOVER)
    val t = current.toggled
    if (t != null && previous.toggled != null && t != previous.toggled) add(toggleSound(t))
}
