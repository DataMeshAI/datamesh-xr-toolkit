// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.commands

import com.datamesh.xr.toolkit.input.HandAvailability
import com.datamesh.xr.toolkit.input.InputModality

/**
 * Which presenter shows a screen's commands, and why the hand menu fell back to the dock.
 *
 * - [MenuMode.FIXED]: the dock, always.
 * - [MenuMode.HAND]: the hand menu, except that the dock comes back (show a one-line hint) when the device has no hand
 *   tracking, when the permission is refused, or when no hand has been seen at all for `noHandMs` since the hand menu
 *   was chosen (or the app started in it), for example with gloves the tracker cannot see. Hands lowered after one was
 *   seen do NOT bring the dock back, however long they stay down: hands down means "don't show the menu". An explicit
 *   request (for example an "open menu" voice command) brings the dock.
 * - An explicit dock request (`dockRequested`) shows the dock in hand mode until the hand menu next opens.
 * - Focus only (the overload with `focusOnly`): with no hands and no spatial UI, for example on a monocular display
 *   driven by a touchpad or D-pad, the [Presenter.FOCUS_LIST], whatever the mode.
 * - The active input modality (the overload with `modality`): while a controller or mouse is in use, the hand menu
 *   gives way to the dock.
 */
public object PresenterPolicy {
    /** The default for how long no hand may be seen after entering the hand menu before the dock comes back. */
    public const val NoHandMs: Long = 5_000L

    /** Why the hand menu fell back to the dock. */
    public enum class Fallback {
        /** The device has no hand tracking. */
        NO_TRACKING,

        /** The hand-tracking permission is refused. */
        NO_PERMISSION,

        /** No hand has been seen since the hand menu was chosen. */
        NO_HAND,
    }

    /**
     * The decision.
     *
     * @property presenter where to show the commands.
     * @property fallback why the hand menu is not used, when it was asked for; null otherwise.
     */
    public data class Decision(val presenter: Presenter, val fallback: Fallback? = null)

    /**
     * Decides the presenter for [mode] given the hand source's [availability].
     *
     * @param handSeen a tracked hand has been seen since the hand menu was chosen.
     * @param sinceModeMs time since the hand menu was chosen (or tracking started in it).
     * @param dockRequested the user asked for the dock and the hand menu has not opened since.
     * @param noHandMs how long without any hand before falling back to the dock.
     */
    public fun decide(
        mode: MenuMode,
        availability: HandAvailability,
        handSeen: Boolean,
        sinceModeMs: Long,
        dockRequested: Boolean,
        noHandMs: Long = NoHandMs,
    ): Decision {
        if (mode == MenuMode.FIXED) return Decision(Presenter.DOCK)
        val fallback = when (availability) {
            HandAvailability.UNSUPPORTED -> Fallback.NO_TRACKING
            HandAvailability.NO_PERMISSION -> Fallback.NO_PERMISSION
            HandAvailability.RUNNING, HandAvailability.STARTING -> if (!handSeen && sinceModeMs >= noHandMs) Fallback.NO_HAND else null
            HandAvailability.OFF -> null
        }
        return when {
            fallback != null -> Decision(Presenter.DOCK, fallback)
            dockRequested -> Decision(Presenter.DOCK)
            else -> Decision(Presenter.HAND_MENU)
        }
    }

    /**
     * [decide], or the [Presenter.FOCUS_LIST] (with no fallback) when [focusOnly]: the screen has no hands and no
     * spatial UI, so one-dimensional focus (touchpad or D-pad) and voice are the only inputs. The menu mode does not
     * apply then. With [focusOnly] false the result is exactly [decide]'s.
     *
     * @param handSeen a tracked hand has been seen since the hand menu was chosen.
     * @param sinceModeMs time since the hand menu was chosen (or tracking started in it).
     * @param dockRequested the user asked for the dock and the hand menu has not opened since.
     * @param focusOnly the screen takes focus input only (no hands, no spatial UI).
     * @param noHandMs how long without any hand before falling back to the dock.
     */
    public fun decide(
        mode: MenuMode,
        availability: HandAvailability,
        handSeen: Boolean,
        sinceModeMs: Long,
        dockRequested: Boolean,
        focusOnly: Boolean,
        noHandMs: Long = NoHandMs,
    ): Decision =
        if (focusOnly) Decision(Presenter.FOCUS_LIST) else decide(mode, availability, handSeen, sinceModeMs, dockRequested, noHandMs)

    /**
     * The `focusOnly` [decide], also following the active input [modality] (from an
     * [com.datamesh.xr.toolkit.input.InputModalityTracker]): when the result would be the hand menu but the user is on
     * an [InputModality.CONTROLLER] or [InputModality.MOUSE], the dock instead, with no fallback (the reason is the
     * modality, which the caller knows). Any other modality, or null (not known yet), changes nothing, so with
     * `modality = null` the result is exactly the `focusOnly` overload's.
     *
     * @param handSeen a tracked hand has been seen since the hand menu was chosen.
     * @param sinceModeMs time since the hand menu was chosen (or tracking started in it).
     * @param dockRequested the user asked for the dock and the hand menu has not opened since.
     * @param focusOnly the screen takes focus input only (no hands, no spatial UI).
     * @param modality the active input modality, or null when not known.
     * @param noHandMs how long without any hand before falling back to the dock.
     */
    public fun decide(
        mode: MenuMode,
        availability: HandAvailability,
        handSeen: Boolean,
        sinceModeMs: Long,
        dockRequested: Boolean,
        focusOnly: Boolean,
        modality: InputModality?,
        noHandMs: Long = NoHandMs,
    ): Decision {
        val d = decide(mode, availability, handSeen, sinceModeMs, dockRequested, focusOnly, noHandMs)
        val pointerInHand = modality == InputModality.CONTROLLER || modality == InputModality.MOUSE
        return if (d.presenter == Presenter.HAND_MENU && pointerInHand) Decision(Presenter.DOCK) else d
    }
}
