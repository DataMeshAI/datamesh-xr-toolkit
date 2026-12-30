// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import androidx.compose.ui.graphics.vector.ImageVector
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.spec.XrUiConfirm

/*
 * Actions: a UI description names what a button or switch does only by an action ID. The app registers each action
 * before it shows a description, with the code it runs and its consequence, which the app alone decides. A
 * description may ask for a stronger confirmation than the registered one, never a weaker one, and cannot create an
 * action or change what it does (docs/spec/ui.md, "Actions").
 */

/**
 * One action an app offers to UI descriptions.
 *
 * @property id the stable ID descriptions name it by, for example `record.submit`: a letter or digit, then letters,
 *   digits and `.` `_` `:` `/` `-`, at most 128 characters (the format's ID syntax).
 * @property consequence how it must be confirmed. [XrUiConfirm.NONE] runs it on a tap or a voice phrase;
 *   [XrUiConfirm.CONFIRM] and [XrUiConfirm.HOLD] need a confirmation, which this renderer asks for as hold to confirm
 *   (a pointer, or the confirm key on the focused button) or as a two-step confirmation by TalkBack or voice (see
 *   [XrUiHost]). The app decides it; a description can only make it stronger.
 * @property onInvoke what it does. Runs on the main thread.
 */
public class XrAction(
    public val id: String,
    public val consequence: XrUiConfirm,
    public val onInvoke: (XrActionCall) -> Unit,
) {
    init {
        require(ID.matches(id)) { "\"$id\" is not an action ID: [A-Za-z0-9][A-Za-z0-9._:/-]{0,127}" }
    }

    override fun toString(): String = "XrAction($id, $consequence)"

    private companion object {
        val ID = Regex("[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}")
    }
}

/**
 * One invocation of an [XrAction].
 *
 * @property actionId the action's ID.
 * @property viewId the ID of the view it was invoked from, or null when it was not invoked from a view.
 * @property on the new state, for an action invoked by a switch (`toggle`); null otherwise.
 * @property confirmedBy how the wearer confirmed it: [XrUiConfirm.NONE] for a tap or a voice phrase,
 *   [XrUiConfirm.HOLD] for hold to confirm or a two-step confirmation by TalkBack or voice ([confirmedWith] says which).
 * @property fields the confirmed values of the host's input fields, by field name ([XrUiHost.fields]): kit nodes
 *   such as a voice field set them once the wearer confirmed a value. Without the kit they fall back to hints and set
 *   nothing, so an action must handle missing fields (for example refuse an empty record).
 * @property confirmedWith the input that gave the confirmation (a pointer hold, a key hold, TalkBack or voice), or null
 *   for an action run without one.
 */
public class XrActionCall internal constructor(
    public val actionId: String,
    public val viewId: String?,
    public val on: Boolean?,
    public val confirmedBy: XrUiConfirm,
    public val fields: Map<String, String>,
    public val confirmedWith: XrConfirmInput?,
) {
    override fun toString(): String =
        "XrActionCall($actionId, view=$viewId, on=$on, confirmedBy=$confirmedBy" + (confirmedWith?.let { ", with=$it" } ?: "") + ")"
}

/**
 * The actions an app offers to UI descriptions, by ID. Register them before showing a description; an action a
 * description names but the app did not register is shown disabled and never runs.
 *
 * ```kotlin
 * val actions = XrActionRegistry()
 *     .register(XrAction("view.sensor", XrUiConfirm.NONE) { host.submit(sensorViewJson) })
 *     .register(XrAction("record.submit", XrUiConfirm.HOLD) { call -> submitRecord(call.fields) })
 * ```
 *
 * Safe to read from any thread (a pre-display check runs off the main thread).
 */
public class XrActionRegistry {
    private val actions = LinkedHashMap<String, XrAction>()

    /** Registers [action] and returns this registry. Throws [IllegalArgumentException] if its ID is taken. */
    @Synchronized
    public fun register(action: XrAction): XrActionRegistry {
        require(action.id !in actions) { "action \"${action.id}\" is already registered" }
        actions[action.id] = action
        return this
    }

    /** The action registered as [id], or null. */
    @Synchronized
    public operator fun get(id: String): XrAction? = actions[id]

    /** True when an action is registered as [id]. */
    @Synchronized
    public operator fun contains(id: String): Boolean = id in actions

    /** The registered IDs, in the order they were registered (a copy). */
    public val ids: List<String> @Synchronized get() = actions.keys.toList()

    /** The registered consequence of [id], or null when it is not registered. */
    public fun consequenceOf(id: String): XrUiConfirm? = get(id)?.consequence

    /**
     * The action [id] as an [XrCommand] with [label], [icon] and [style], for code that shows commands itself (a dock,
     * the hand menu, voice). Only for an action registered as [XrUiConfirm.NONE]: a command runs on one click or one
     * voice phrase, so an action that needs a confirmation cannot be one. Throws [IllegalArgumentException] if [id] is
     * not registered or needs a confirmation. [XrCommand] itself is unchanged.
     */
    public fun toCommand(id: String, label: String, icon: ImageVector? = null, style: CommandStyle = CommandStyle.TONAL): XrCommand {
        val action = requireNotNull(get(id)) { "action \"$id\" is not registered" }
        require(action.consequence == XrUiConfirm.NONE) {
            "action \"$id\" is registered as ${action.consequence}: it needs a confirmation, so it cannot be a command"
        }
        return XrCommand(label, icon, style) { invoke(id, viewId = null, on = null, confirmedBy = XrUiConfirm.NONE) }
    }

    /**
     * Runs [id] if it is registered and [confirmedBy] is at least its registered consequence; returns whether it ran.
     * Every path that runs an action goes through here, so a confirmation can never be skipped.
     */
    internal fun invoke(
        id: String,
        viewId: String?,
        on: Boolean?,
        confirmedBy: XrUiConfirm,
        with: XrConfirmInput? = null,
        fields: Map<String, String> = emptyMap(),
    ): Boolean {
        val action = get(id) ?: return false
        if (!confirmedBy.satisfies(action.consequence)) return false
        action.onInvoke(XrActionCall(id, viewId, on, confirmedBy, fields, with))
        return true
    }
}

/** True when a confirmation given as this is enough for [required]. A hold is the strongest; CONFIRM needs one too. */
internal fun XrUiConfirm.satisfies(required: XrUiConfirm): Boolean = when (required) {
    XrUiConfirm.NONE -> true
    XrUiConfirm.CONFIRM -> this == XrUiConfirm.CONFIRM || this == XrUiConfirm.HOLD
    XrUiConfirm.HOLD -> this == XrUiConfirm.HOLD
}

/** The stronger of two confirmation levels (NONE < CONFIRM < HOLD). */
internal fun strongest(a: XrUiConfirm, b: XrUiConfirm?): XrUiConfirm = if (b != null && b.ordinal > a.ordinal) b else a
