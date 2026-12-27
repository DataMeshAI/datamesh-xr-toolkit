// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.commands

import androidx.compose.ui.graphics.vector.ImageVector

/*
 * Commands and presenters: a screen's commands are defined once and shown by a presenter: the fixed dock under a
 * card, the hand menu, or voice only. Your app maps its own command type onto XrCommand. Voice registration stays
 * with your app (labels are the voice commands), so hiding a presenter never silences a command. This is the
 * toolkit's take on MRTK3's "see it, say it".
 */

/** How a command button is drawn (Material 3 roles). */
public enum class CommandStyle {
    /** The screen's main action. */
    FILLED,

    /** Any other action. */
    TONAL,

    /** De-emphasised actions: close, back, more. */
    TEXT,

    /** Destructive actions, such as ending a call. */
    DANGER,
}

/**
 * One command as a presenter shows it.
 *
 * @property label the visible label. It is also the command's voice phrase and must be unique among the commands
 *   shown together.
 * @property icon an optional icon, drawn above or beside the label.
 * @property style how the button is drawn.
 * @property enabled whether the command can be run.
 * @property heard whether the speech recognizer just heard it: drawn highlighted for a moment. Keyboard, D-pad and
 *   touchpad focus does not need it: the toolkit's buttons show their own focus (an `InteractionState` hovered by
 *   `InteractorKind.FOCUS`), so apps need not set this for focus.
 * @property onClick runs the command.
 */
public data class XrCommand(
    val label: String,
    val icon: ImageVector?,
    val style: CommandStyle,
    val enabled: Boolean = true,
    val heard: Boolean = false,
    val onClick: () -> Unit,
)

/** The user's menu preference: the fixed dock (default) or the hand menu. */
public enum class MenuMode {
    /** Commands in a dock fixed under the card. */
    FIXED,

    /** Commands in a menu beside the raised palm. */
    HAND,
    ;

    /** Defaults and parsing. */
    public companion object {
        /** The default mode, [FIXED]. */
        public val DEFAULT: MenuMode = FIXED

        /** The mode stored as [wire] (its name), or [DEFAULT] when null or unknown. */
        public fun of(wire: String?): MenuMode = entries.firstOrNull { it.name == wire } ?: DEFAULT
    }
}

/** Where a screen's commands are shown right now. */
public enum class Presenter {
    /** The fixed dock. */
    DOCK,

    /** The hand menu. */
    HAND_MENU,

    /** No visible buttons; voice only. */
    VOICE_ONLY,

    /**
     * A vertical list moved through with one-dimensional input (a touchpad swipe or D-pad up and down) and run with
     * Enter, the D-pad centre or a touchpad tap: for screens with no hands and no spatial UI, such as a monocular
     * display. Added in 0.5; a `when` over [Presenter] that lists every constant needs one more branch.
     */
    FOCUS_LIST,
}
