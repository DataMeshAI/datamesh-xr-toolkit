// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.interaction.InputArbiter
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.XrUiButton
import com.datamesh.xr.toolkit.spec.XrUiCard
import com.datamesh.xr.toolkit.spec.XrUiColumn
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiIssue
import com.datamesh.xr.toolkit.spec.XrUiKitNode
import com.datamesh.xr.toolkit.spec.XrUiNode
import com.datamesh.xr.toolkit.spec.XrUiSeverity
import com.datamesh.xr.toolkit.spec.XrUiSlot
import com.datamesh.xr.toolkit.spec.XrUiToggle
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A check a description must pass before it is shown, besides the parser's and the renderer's own: the validator
 * (layout, device and rule profiles), or an app's own pre-display checks. [XrUiHost] runs it off the main thread on
 * every description it is given; an [XrUiSeverity.ERROR] among the issues refuses the description as a whole (warnings
 * do not), and so does a check that throws.
 */
public fun interface XrUiCheck {
    /**
     * The problems of [doc] as shown by [host] (its actions and data, for reference checks). Called off the main thread;
     * read only thread-safe state.
     */
    public fun check(doc: XrUiDoc, host: XrUiHost): List<XrUiIssue>

    /** Constants. */
    public companion object {
        /**
         * No pre-display check at all, not even the default one of a host with layout limits
         * ([XrUiPreDisplayCheck]): only the parser's and the renderer's own checks. For tests and tools; a generated
         * view should not skip the checks.
         */
        @JvmField
        public val None: XrUiCheck = XrUiCheck { _, _ -> emptyList() }
    }
}

/**
 * A description [XrUiHost] refused: none of it was shown, and the view shown before stays.
 *
 * @property viewId the description's `id`, or null when it could not be parsed.
 * @property issues why: the parser's, the renderer's and the pre-display check's problems, errors first. The
 *   renderer's own code is `render.unsupported` (a node it cannot draw that has no fallback); a check that throws is
 *   `render.check`.
 */
public class XrUiRejection internal constructor(public val viewId: String?, public val issues: List<XrUiIssue>) {
    /** The errors among [issues]. */
    public val errors: List<XrUiIssue> get() = issues.filter { it.severity == XrUiSeverity.ERROR }

    override fun toString(): String = "XrUiRejection(${viewId ?: "unparsed"}):\n" + issues.joinToString("\n")
}

/**
 * Shows UI descriptions (docs/spec/ui.md) one view at a time: [submit] one, and when it passes every check it replaces
 * the current view; when it does not, none of it is shown, the current view stays and `onRejected` receives why.
 * Draw the current view with [XrUiHostContent]. Usually made with [rememberXrUiHost].
 *
 * - **Checks.** The parser's (limits, closed node set, IDs), the renderer's own (every node it cannot draw, such as a
 *   kit node, has a fallback), then the pre-display check: by default, with [limits], the validator and the
 *   geometry probe ([XrUiPreDisplayCheck]). Parsing and checks run on [worker]; the new view is swapped in on
 *   [scope]'s dispatcher (the main thread for [rememberXrUiHost]). When descriptions are submitted faster than they are
 *   checked, only the last one submitted is shown.
 * - **Actions** run only through [actions], by ID. A control whose action is not registered is drawn disabled. The
 *   confirmation is the stronger of the registered consequence and the button's `confirm`, raised to the rule
 *   profile's least confirmation for consequential actions when [limits] are given
 *   ([LayoutLimits.confirmationFor]): a button that needs one
 *   ([XrUiConfirm.CONFIRM] or [XrUiConfirm.HOLD]) runs only after a second step: a hold with a pointer or with the
 *   confirm key on the focused button (hold to confirm; a confirmation dialog may come later, and a hold is never
 *   weaker), or, when the app gives the words, TalkBack's arming action then its confirm action
 *   ([accessibilityConfirm]), or the button's phrase then a confirm word ([voiceConfirm]). It is left out of
 *   [commands], and is in [voiceCommands] only to arm it. A switch whose action needs a confirmation is drawn disabled.
 * - **Data** come only from [data]: a missing value is drawn as a dash.
 * - **Kits.** A kit node is drawn by its kit's renderer in [kits] when the description declares that kit at the
 *   renderer's major version and at most its minor version; otherwise its fallback shows (without [kits], every kit
 *   node's fallback). The kit checks its nodes before the view is shown, and the pre-display check sizes them by the
 *   kit's estimate.
 * - **Fields.** Kit nodes that take input set [fields] once the wearer confirmed a value; every action the host runs
 *   receives them ([XrActionCall.fields]). They stay across views until the app clears them.
 *
 * @param actions the registered actions.
 * @param data where the views' values come from.
 * @param scope where views are swapped in and `onRejected` runs; cancel it to stop pending submissions.
 * @param limits the effective layout limits (rule profile and device profile), or null for none: they set the default
 *   slot and the least confirmation of consequential actions, and a pre-display check can read them ([limits]).
 * @param check the pre-display check, or null for the default: [XrUiPreDisplayCheck] (the validator and the geometry
 *   probe) when [limits] are given, none otherwise. [XrUiCheck.None] turns it off.
 * @param onRejected receives every refused description.
 * @param defaultSlot where a card without a slot goes: the rule profile's default slot when [limits] are given,
 *   otherwise `below` (the default of industrial glasses).
 * @param worker where descriptions are parsed and checked.
 * @param kits the kit renderers installed in this host ([XrUiKitRenderer]), each kit once; none by default.
 * @property actions the registered actions.
 * @property data where the views' values come from.
 * @property limits the effective layout limits, or null.
 * @property defaultSlot where a card without a slot goes.
 */
public class XrUiHost(
    public val actions: XrActionRegistry,
    public val data: XrUiData,
    private val scope: CoroutineScope,
    public val limits: LayoutLimits? = null,
    check: XrUiCheck? = null,
    private val onRejected: (XrUiRejection) -> Unit = {},
    public val defaultSlot: XrUiSlot = limits?.defaultSlot ?: XrUiSlot.BELOW,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
    kits: List<XrUiKitRenderer> = emptyList(),
) {
    internal val kitSet: XrUiKitSet = XrUiKitSet.from(kits)

    /** The kit renderers installed in this host. */
    public val kits: List<XrUiKitRenderer> get() = kitSet.renderers

    internal val check: XrUiCheck? = check ?: limits?.let { XrUiPreDisplayCheck() }
    private val fieldValues = mutableStateMapOf<String, String>()
    private val submitted = AtomicLong()
    private var view by mutableStateOf<RenderView?>(null)
    private val localToggles = mutableStateMapOf<String, Boolean>()

    /** The description shown now, or null before the first one is shown and after [clear]. */
    public val doc: XrUiDoc? get() = view?.doc

    /**
     * The confirmed values of the input fields, by field name (a copy): set by kit nodes once the wearer confirmed a
     * value, and passed to every action the host runs ([XrActionCall.fields]). They stay across views (a note taken in
     * one view goes with the record submitted from the next) until [clearField] or [clearFields]; clear them after the
     * record they belong to is submitted. A value heard but not confirmed is never here.
     */
    public val fields: Map<String, String> get() = HashMap(fieldValues)

    /** Sets field [name] to the confirmed [value]. For kit nodes, on the main thread. */
    public fun setField(name: String, value: String) {
        fieldValues[name] = value
    }

    /** Clears field [name]. */
    public fun clearField(name: String) {
        fieldValues.remove(name)
    }

    /** Clears every field, for example once the record they belong to is submitted. */
    public fun clearFields() {
        fieldValues.clear()
    }

    /**
     * The kit bindings of the current view's 3D content (kit nodes in a root `column` that a kit draws in the scene,
     * not in a card), in document order; empty when nothing is shown. A kit's scene code draws them.
     */
    public val sceneContent: List<XrUiKitBinding> get() = view?.scene ?: emptyList()

    /** The kit bindings of every node of the current view that a kit draws, in document order. */
    public val kitBindings: List<XrUiKitBinding> get() = view?.bindings?.list ?: emptyList()

    /** The slots the current view puts cards in, in the order of [XrUiSlot]; empty when nothing is shown. */
    public val slots: Set<XrUiSlot> get() = view?.cards?.mapTo(sortedSetOf()) { it.slot } ?: emptySet()

    /**
     * The label of the control the speech recognizer heard last (for example `VoiceCommands.heard`), drawn
     * highlighted; null for none.
     */
    public var heard: String? by mutableStateOf(null)

    /**
     * The words for confirming buttons that need a confirmation by voice ([XrUiVoiceConfirm]), or null (the default)
     * for none: then no phrase arms such a button, and [voiceCommands] is only the buttons and switches that run
     * without one. Remember the instance (`remember { XrUiVoiceConfirm(...) }`) and set it once.
     */
    public var voiceConfirm: XrUiVoiceConfirm? by mutableStateOf(null)

    /**
     * The words for confirming buttons that need a confirmation with TalkBack ([XrUiAccessibilityConfirm]), or null
     * (the default) for none: then such a button has no custom actions, and TalkBack can only hold it like a touch.
     * Remember the instance and set it once; the buttons redraw when it changes.
     */
    public var accessibilityConfirm: XrUiAccessibilityConfirm? by mutableStateOf(null)

    /**
     * How far a pointer or touch may move off the button it pressed and still tap or hold it, as an angle seen from the
     * eye, degrees (0 or more, below 45; a dp is an angle on Android XR, about 20 dp per degree). The press counts as on
     * the button while it stays within the button's bounds plus this margin; beyond it, the press is cancelled until
     * the pointer is lifted. Closing and opening a pinch moves the system's ray a little (docs/android-xr-gotchas.md).
     * 1 degree (the default) is a starting value to tune on a device, not a precision figure. Only the button the
     * press started on is ever tapped or held, even where the margin reaches a neighbour's edge. A drag that a
     * scrolling list takes is not a press, within the margin or not. Read when a press moves.
     */
    public var pressSlopDeg: Float = 1f
        set(value) {
            require(value >= 0f && value < 45f) { "pressSlopDeg must be in 0 until 45: $value" }
            field = value
        }

    /**
     * The hit margin round each card's panel in Full Space ([XrUiSpatialPanels]), as an angle seen from the eye, degrees
     * (0 or more, below 10): the panel is this much larger than the card on every side, drawn empty, so a pointer ray
     * that slips just past the card's edge stays on the card's panel instead of going on to whatever is behind it (a
     * panel takes the pointer wherever it is, drawn or not). A pointer press that goes down on the card's panel but on
     * no control (in the margin, or in the card's padding round its controls) counts as a press on a button only when
     * exactly one button is within [pressSlopDeg] of where it went down, the nearest by a clear gap (the next one at
     * least half the slop farther); otherwise it does nothing. (A card's controls are about 24 dp, over a degree, in
     * from its edge, so it is mostly presses in the padding that reach a button; the margin keeps the pointer on the
     * card's panel.) Such a press is then the
     * button's like any other: it may slip within the slop, a tap runs a button that needs no confirmation, and a
     * button that needs a hold still needs its whole hold. Never a button of another card or panel. Keys, TalkBack and
     * voice are unchanged. The margin is kept under half the gap to a neighbouring card. 0.75 degrees (the default) is
     * a starting value to tune on a device, not a precision figure. Read when the cards are placed.
     */
    public var cardHitMarginDeg: Float = 0.75f
        set(value) {
            require(value >= 0f && value < 10f) { "cardHitMarginDeg must be in 0 until 10: $value" }
            field = value
        }

    private var pendingConfirm by mutableStateOf<PendingConfirm?>(null)
    private var pendingTokens = 0L
    private var pendingTimeout: Job? = null

    /** The clock an armed button's timeout is measured on, milliseconds (tests step a virtual one). */
    internal var clockMs: () -> Long = { System.nanoTime() / 1_000_000 }

    /**
     * What the button armed by TalkBack or voice and waiting for its second step does: its action's registered name
     * ([XrAction.name]), or its label when the action has none; null when no button is armed. It is cleared when the
     * button runs, on [cancelConfirmation], on any other control or command, on a new view and after the timeout.
     */
    public val awaitingConfirmation: String? get() = pendingConfirm?.button?.let { confirmName(it) }

    /** Disarms the button waiting for its second step, if any: nothing runs. */
    public fun cancelConfirmation() {
        pendingTimeout?.cancel()
        pendingTimeout = null
        pendingConfirm = null
    }

    /**
     * Speech that matched no command, for `VoiceCommands.run(onUnmatched = { host.onUnmatchedSpeech(it.text) })`: when
     * a button was armed by voice and [text] is one of [voiceConfirm]'s confirm words on its own, runs it and returns
     * true. Any other text cancels the armed button. Pass the most likely text only.
     */
    public fun onUnmatchedSpeech(text: String): Boolean {
        val p = pendingConfirm
        if (p != null && p.input == XrConfirmInput.VOICE) {
            if (voiceConfirm?.matches(text) == true) return confirmPending(XrConfirmInput.VOICE, p.token)
            // Any other text only cancels: it is not dictated into a field.
            cancelConfirmation()
            return false
        }
        // No button waits for its voice confirmation: the view's kit nodes may take it (a dictated value), a node
        // that captures speech first.
        val v = view ?: return false
        val capturing = v.bindings.list.filter { it.capturesSpeech }
        if (capturing.isNotEmpty()) return capturing.any { it.onSpeech(text) }
        return v.bindings.list.any { it.onSpeech(text) }
    }

    /** Parses [json] and shows it if it passes every check. Returns the job that parses, checks and shows it. */
    public fun submit(json: String): Job = submitWith { XrUiPipeline.parse(json) }

    /** Parses UTF-8 [bytes] and shows them if they pass every check. */
    public fun submit(bytes: ByteArray): Job = submitWith { XrUiPipeline.parse(bytes) }

    /** Shows [doc] (for example a template built with `XrUi`) if it passes the renderer's checks and [check]. */
    public fun submit(doc: XrUiDoc): Job = submitWith { XrUiPipeline.Parsed(doc, emptyList()) }

    /** Shows nothing until the next description is shown. Pending submissions still complete. */
    public fun clear() {
        cancelConfirmation()
        waiting?.cancel()
        waiting = null
        pendingView = null
        if (transition !== XrUiViewTransition.None) transition.clear()
        view = null
    }

    /**
     * How a new view replaces the shown one (docs/render.md, "Switching views"): by default an [XrUiViewTransition]
     * without an arbiter, which swaps at once and fades the new view's cards in. Give it the app's [InputArbiter]
     * (`XrUiViewTransition(arbiter = arbiter)`) so a view waits while a hand is on a control, and register each view's
     * engines with [XrUiViewTransition.own]. [XrUiViewTransition.None] swaps at once without a fade. Set it before the
     * first [submit], on the main thread.
     */
    public var transition: XrUiViewTransition = XrUiViewTransition()

    /** A checked view waiting for [transition], or null. */
    private var pendingView: RenderView? = null
    private var waiting: Job? = null

    /** Whether the cards of the view shown now fade in, and which keep their place (by index) and do not. */
    internal var fadesIn: Boolean by mutableStateOf(false)
        private set
    internal var keptCards: BooleanArray = BooleanArray(0)
        private set

    private fun offer(next: RenderView) {
        val tr = transition
        if (tr === XrUiViewTransition.None) return show(next, fades = false, kept = BooleanArray(next.cards.size))
        val (nodes, cards) = XrUiViewTransition.ids(next.cards)
        pendingView = next
        if (tr.submit(next.doc.id, nodes + cards.filterNotNull())) {
            pendingView = null
            return show(next, fades = false, kept = BooleanArray(next.cards.size))
        }
        if (step()) return
        if (waiting?.isActive != true) waiting = scope.launch { while (!step()) delay(WAIT_STEP_MS) }
    }

    /** Swaps the waiting view in when [transition] lets it; true when none is waiting any more. */
    private fun step(): Boolean {
        val next = pendingView ?: return true
        val tr = transition
        if (!tr.update(clockMs())) return false
        pendingView = null
        val (_, cards) = XrUiViewTransition.ids(next.cards)
        show(next, fades = tr.config.fadeMs > 0, kept = BooleanArray(cards.size) { cards[it]?.let(tr.retained::contains) == true })
        return true
    }

    private fun show(next: RenderView, fades: Boolean, kept: BooleanArray) {
        cancelConfirmation()
        keptCards = kept
        fadesIn = fades
        view = next
    }

    /**
     * The current view's buttons and switches that run without a confirmation, as commands in document order (one per
     * label), for a presenter that lists commands: the focus list ([com.datamesh.xr.toolkit.commands.Presenter.FOCUS_LIST])
     * for a touchpad or D-pad, or the hand menu. A switch's command flips it. Read it again after the view changes.
     */
    public val commands: List<XrCommand> get() = buildCommands(withAliases = false)

    /**
     * [commands] plus the description's extra voice phrases (`voice`), for `VoiceCommands.run(commands = {
     * host.voiceCommands })`: labels are voice phrases. Kit nodes' own commands come first (a field's confirm word while
     * it waits for its confirmation), so they win over a button of the same label until the field is confirmed. While
     * a kit node captures speech ([XrUiKitBinding.capturesSpeech], a field being dictated), only the capturing nodes'
     * own commands are here, and the view's are not: a phrase inside the dictation never runs a view command. No phrase runs an action that needs a confirmation. With
     * [voiceConfirm] set, such a button's label (and its action's `voice` phrases) is in it too, but only arms the
     * button: it runs on a confirm word said on its own next ([onUnmatchedSpeech]). Any other command in it disarms
     * an armed button.
     */
    public val voiceCommands: List<XrCommand> get() = buildCommands(withAliases = true)

    private fun submitWith(parse: () -> XrUiPipeline.Parsed): Job {
        val seq = submitted.incrementAndGet()
        return scope.launch {
            val result = withContext(worker) { XrUiPipeline.prepare(parse(), this@XrUiHost) }
            when (result) {
                is RenderView -> if (seq == submitted.get()) offer(result)
                is XrUiRejection -> onRejected(result)
            }
        }
    }

    internal val current: RenderView? get() = view

    /** The confirmation [button] needs, or null when its action is not registered (drawn disabled). */
    internal fun confirmationOf(button: XrUiButton): XrUiConfirm? = actions.consequenceOf(button.actionId)?.let {
        limits?.confirmationFor(it, button.confirm) ?: strongest(it, button.confirm)
    }

    /**
     * The registered name [button] shows beside it, or null: its action's name ([XrAction.name]) when the action is
     * registered, needs a confirmation and has a name. The layout estimate sizes the button with it.
     */
    internal fun nameOf(button: XrUiButton): String? {
        val c = confirmationOf(button) ?: return null
        return if (c == XrUiConfirm.NONE) null else actions.nameOf(button.actionId)
    }

    /**
     * The name every confirmation prompt of [button] uses: its registered name, never the description's label, which
     * a model wrote; the label only when the action has no name (a view the rule profile let through with `V-ACT-004`).
     */
    internal fun confirmName(button: XrUiButton): String = nameOf(button) ?: button.label

    /** A tap on [button]: runs its action only when it needs no confirmation. Disarms any armed button. */
    internal fun tap(button: XrUiButton): Boolean {
        cancelConfirmation()
        return confirmationOf(button) == XrUiConfirm.NONE && actions.invoke(button.actionId, view?.doc?.id, null, XrUiConfirm.NONE, fields = fields)
    }

    /** A completed hold on [button] of the current view, with a pointer or the confirm key ([input]). */
    internal fun held(button: XrUiButton, input: XrConfirmInput = XrConfirmInput.POINTER_HOLD): Boolean {
        cancelConfirmation()
        if (view?.has(button) != true) return false
        return confirmationOf(button) != null && actions.invoke(button.actionId, view?.doc?.id, null, XrUiConfirm.HOLD, input, fields)
    }

    /** The button armed by TalkBack or voice, or null. */
    internal val pending: PendingConfirm? get() = pendingConfirm

    /**
     * Arms [button] of the current view for its second step by [input] (TalkBack or voice), when it needs a
     * confirmation and the app gave the words for [input]. Replaces any armed button; returns whether it armed.
     */
    internal fun arm(button: XrUiButton, input: XrConfirmInput): Boolean {
        val v = view ?: return false
        val c = confirmationOf(button)
        if (c == null || c == XrUiConfirm.NONE || !v.has(button)) return false
        val words: Pair<String, Long> = when (input) {
            XrConfirmInput.VOICE -> voiceConfirm?.let { it.prompt(confirmName(button)) to it.timeoutMs }
            XrConfirmInput.ACCESSIBILITY -> accessibilityConfirm?.let { it.prompt(confirmName(button)) to it.timeoutMs }
            XrConfirmInput.POINTER_HOLD, XrConfirmInput.KEY_HOLD -> null
        } ?: return false
        cancelConfirmation()
        val token = ++pendingTokens
        pendingConfirm = PendingConfirm(button, v.doc.id, input, words.first, clockMs(), words.second, token)
        pendingTimeout = scope.launch {
            delay(words.second)
            if (pendingConfirm?.token == token) pendingConfirm = null
        }
        return true
    }

    /**
     * The second step by [input] for the button armed as [token]: runs it if it is still armed by that input, still in
     * the view it was armed in and within its timeout. Disarms it either way.
     */
    internal fun confirmPending(input: XrConfirmInput, token: Long): Boolean {
        val p = pendingConfirm ?: return false
        if (p.input != input || p.token != token) return false
        cancelConfirmation()
        val v = view ?: return false
        if (v.doc.id != p.viewId || !v.has(p.button)) return false
        if (clockMs() - p.armedAtMs >= p.timeoutMs) return false
        val c = confirmationOf(p.button)
        if (c == null || c == XrUiConfirm.NONE) return false
        return actions.invoke(p.button.actionId, v.doc.id, null, XrUiConfirm.HOLD, input, fields)
    }

    /** Whether [toggle] can be used: its action is registered and needs no confirmation. */
    internal fun usable(toggle: XrUiToggle): Boolean = actions.consequenceOf(toggle.actionId) == XrUiConfirm.NONE

    /** The state of [toggle]: from its bound value, or kept here when it has none. */
    internal fun isOn(toggle: XrUiToggle): Boolean =
        toggle.dataId?.let { data.observe(it).value?.on } ?: (localToggles[toggle.actionId] ?: false)

    /** Sets [toggle] to [on] and runs its action with the new state. */
    internal fun setToggle(toggle: XrUiToggle, on: Boolean): Boolean {
        cancelConfirmation()
        if (!usable(toggle)) return false
        if (toggle.dataId == null) localToggles[toggle.actionId] = on
        return actions.invoke(toggle.actionId, view?.doc?.id, on, XrUiConfirm.NONE, fields = fields)
    }

    private fun buildCommands(withAliases: Boolean): List<XrCommand> {
        val v = view ?: return emptyList()
        val out = ArrayList<XrCommand>()
        val labels = HashSet<String>()
        val toggles = HashMap<String, XrUiToggle>()
        // Buttons that need a confirmation, by action: by voice they only arm, and only with the app's confirm words.
        val armable = HashMap<String, XrUiButton>()
        val byVoice = withAliases && voiceConfirm != null
        fun add(label: String, command: () -> XrCommand) { if (labels.add(label)) out += command() }
        if (withAliases) {
            // A node capturing speech (a field being dictated) takes it all: only its own commands match.
            val capturing = v.bindings.list.filter { it.capturesSpeech }
            if (capturing.isNotEmpty()) {
                for (b in capturing) for (c in b.voiceCommands) add(c.label) { c }
                return out
            }
            for (b in v.bindings.list) for (c in b.voiceCommands) add(c.label) { c }
        }
        fun visit(node: XrUiNode) {
            when (node) {
                is XrUiButton -> when (confirmationOf(node)) {
                    XrUiConfirm.NONE -> add(node.label) { XrCommand(node.label, node.icon?.let(XrUiGlyphs::of), CommandStyle.TONAL) { tap(node) } }
                    null -> Unit
                    else -> if (byVoice) {
                        armable.putIfAbsent(node.actionId, node)
                        add(node.label) { XrCommand(node.label, node.icon?.let(XrUiGlyphs::of), CommandStyle.TONAL) { arm(node, XrConfirmInput.VOICE) } }
                    }
                }
                is XrUiToggle -> if (usable(node)) {
                    toggles.putIfAbsent(node.actionId, node)
                    add(node.label) { XrCommand(node.label, null, CommandStyle.TONAL) { setToggle(node, !isOn(node)) } }
                }
                is XrUiKitNode -> if (v.bindings[node] == null) node.fallback?.let(::visit)
                else -> node.children.forEach(::visit)
            }
        }
        v.cards.forEach { card -> card.children.forEach(::visit) }
        if (withAliases) for (alias in v.doc.voice) {
            val toggle = toggles[alias.actionId]
            when {
                toggle != null -> add(alias.phrase) { XrCommand(alias.phrase, null, CommandStyle.TONAL) { setToggle(toggle, !isOn(toggle)) } }
                actions.consequenceOf(alias.actionId) == XrUiConfirm.NONE -> add(alias.phrase) {
                    XrCommand(alias.phrase, null, CommandStyle.TONAL) {
                        cancelConfirmation()
                        actions.invoke(alias.actionId, v.doc.id, null, XrUiConfirm.NONE, fields = fields)
                    }
                }
                else -> armable[alias.actionId]?.let { button ->
                    add(alias.phrase) { XrCommand(alias.phrase, null, CommandStyle.TONAL) { arm(button, XrConfirmInput.VOICE) } }
                }
            }
        }
        return out
    }
}

/**
 * An [XrUiHost] that lives as long as the composition, swapping views in on the main thread. [check] and [onRejected]
 * may change between compositions; the latest ones are used. Pass the same [actions] and [data] each time (remember
 * them, and [kits] as a remembered list): a new instance makes a new host, which starts with no view.
 *
 * ```kotlin
 * val host = rememberXrUiHost(actions, data, onRejected = { log(it.toString()) })
 * LaunchedEffect(json) { host.submit(json) }
 * XrUiHostContent(host, Modifier.width(420.dp))
 * ```
 */
@Composable
public fun rememberXrUiHost(
    actions: XrActionRegistry,
    data: XrUiData,
    check: XrUiCheck? = null,
    onRejected: (XrUiRejection) -> Unit = {},
    kits: List<XrUiKitRenderer> = emptyList(),
): XrUiHost {
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onRejected)
    val latestCheck by rememberUpdatedState(check)
    return remember(actions, data, scope, kits) {
        XrUiHost(actions, data, scope, check = { doc, host -> latestCheck?.check(doc, host) ?: emptyList() }, onRejected = { latest(it) },
            kits = kits)
    }
}

/**
 * [rememberXrUiHost] with the effective layout limits ([LayoutLimits.of] a rule profile and a device profile): cards
 * without a slot go to the rule profile's default slot, consequential actions need at least its confirmation, and a
 * pre-display check can read the limits from [XrUiHost.limits]. Every description must pass the validator and the
 * geometry probe ([XrUiPreDisplayCheck]) unless [check] says otherwise ([XrUiCheck.None] for none). Remember [limits] too
 * (`remember { LayoutLimits.of(rule, device).orThrow() }`): a new instance makes a new host.
 */
@Composable
public fun rememberXrUiHost(
    limits: LayoutLimits,
    actions: XrActionRegistry,
    data: XrUiData,
    check: XrUiCheck? = null,
    onRejected: (XrUiRejection) -> Unit = {},
    kits: List<XrUiKitRenderer> = emptyList(),
): XrUiHost {
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onRejected)
    val latestCheck by rememberUpdatedState(check)
    return remember(limits, actions, data, scope, kits) {
        val default = XrUiPreDisplayCheck()
        XrUiHost(actions, data, scope, limits = limits, check = { doc, host -> (latestCheck ?: default).check(doc, host) },
            onRejected = { latest(it) }, kits = kits)
    }
}

/**
 * A view ready to draw: the description, its cards, each in its slot, the bindings of the kit nodes a kit draws and,
 * of those, the 3D content of a root column ([scene]).
 */
internal class RenderView(
    val doc: XrUiDoc,
    val cards: List<RenderCard>,
    val bindings: XrUiKitBindings = XrUiKitBindings.NONE,
    val scene: List<XrUiKitBinding> = emptyList(),
) {
    /** True when [node] (by identity) is drawn in this view, a kit node's fallback included. */
    fun has(node: XrUiNode): Boolean {
        fun visit(n: XrUiNode): Boolean = n === node ||
            (if (n is XrUiKitNode) bindings[n] == null && n.fallback?.let(::visit) == true else n.children.any(::visit))
        return cards.any { card -> card.children.any(::visit) }
    }
}

/**
 * One card of a view: a card node, or a root column's other child (a fallback) shown as a card in the default slot.
 *
 * @property children the card's content.
 */
internal class RenderCard(val slot: XrUiSlot, val anchorId: String?, val children: List<XrUiNode>)

/** Parsing and the renderer's own checks (no validation rules: those are the pre-display check's). */
internal object XrUiPipeline {
    class Parsed(val doc: XrUiDoc?, val issues: List<XrUiIssue>)

    fun parse(json: String): Parsed = XrUiDoc.parse(json).let { Parsed(it.doc, it.issues) }

    fun parse(bytes: ByteArray): Parsed = XrUiDoc.parse(bytes).let { Parsed(it.doc, it.issues) }

    /** A [RenderView], or the [XrUiRejection] that says why not. */
    fun prepare(parsed: Parsed, host: XrUiHost): Any {
        val doc = parsed.doc ?: return XrUiRejection(null, parsed.issues)
        val issues = ArrayList<XrUiIssue>()
        val kits = host.kitSet.of(doc, host.actions)
        val drawnByKit = ArrayList<Pair<XrUiKitNode, String>>()
        val cards = layout(doc, host.defaultSlot, issues, kits, drawnByKit)
        if (issues.isEmpty()) {
            for ((node, path) in drawnByKit) {
                try {
                    issues += kits.rendererOf(node)!!.check(node, path, doc, host)
                } catch (e: Exception) {
                    issues += XrUiIssue(XrUiSeverity.ERROR, "render.check", path, "the kit's check of \"${node.type}\" failed: $e", 0, 0)
                }
            }
        }
        if (issues.none { it.severity == XrUiSeverity.ERROR }) {
            val check = host.check
            if (check != null) {
                try {
                    issues += check.check(doc, host)
                } catch (e: Exception) {
                    issues += XrUiIssue(XrUiSeverity.ERROR, "render.check", "", "the pre-display check failed: $e", 0, 0)
                }
            }
        }
        if (issues.any { it.severity == XrUiSeverity.ERROR }) {
            val all = (issues + parsed.issues).sortedWith(compareBy<XrUiIssue> { it.severity.ordinal }.thenBy { it.path }.thenBy { it.code })
            return XrUiRejection(doc.id, all)
        }
        if (drawnByKit.isEmpty()) return RenderView(doc, cards)
        val bindings = drawnByKit.map { (node, _) -> kits.rendererOf(node)!!.bind(node, doc, host) }
        val scene = bindings.filter { b -> (doc.root as? XrUiColumn)?.children?.any { it === b.node } == true }
        return RenderView(doc, cards, XrUiKitBindings(bindings), scene)
    }

    /**
     * The view's cards in document order, reporting every node the renderer cannot draw. Kit nodes that an installed
     * kit draws go to [drawnByKit] with their paths; those in a root column are 3D content, not cards.
     */
    fun layout(
        doc: XrUiDoc,
        defaultSlot: XrUiSlot,
        issues: MutableList<XrUiIssue>,
        kits: XrUiDocKits = XrUiDocKits.NONE,
        drawnByKit: MutableList<Pair<XrUiKitNode, String>> = ArrayList(),
    ): List<RenderCard> {
        val cards = ArrayList<RenderCard>()
        fun card(node: XrUiCard, path: String) {
            node.children.forEachIndexed { i, c -> drawable(c, "$path.children[$i]", issues, kits, drawnByKit, inScene = false) }
            cards += RenderCard(node.slot ?: defaultSlot, node.anchorId, node.children)
        }
        when (val root = doc.root) {
            is XrUiCard -> card(root, "root")
            is XrUiColumn -> root.children.forEachIndexed { i, child ->
                val path = "root.children[$i]"
                if (child is XrUiKitNode && kits.drawn(child)) {
                    kitNode(child, path, issues, kits, drawnByKit, inScene = true)
                    return@forEachIndexed
                }
                val shown = if (child is XrUiKitNode) child.fallback.also { if (it == null) unsupported(child, path, issues) } else child
                when (shown) {
                    null -> Unit
                    is XrUiCard -> card(shown, if (shown === child) path else "$path.fallback")
                    else -> {
                        drawable(shown, "$path.fallback", issues, kits, drawnByKit, inScene = false)
                        cards += RenderCard(defaultSlot, null, listOf(shown))
                    }
                }
            }
            else -> issues += XrUiIssue(XrUiSeverity.ERROR, "render.unsupported", "root", "the root must be a card or a column", 0, 0)
        }
        return cards
    }

    /** Reports every kit node under [node] (itself included) that has no fallback and that no installed kit draws. */
    private fun drawable(
        node: XrUiNode,
        path: String,
        issues: MutableList<XrUiIssue>,
        kits: XrUiDocKits,
        drawnByKit: MutableList<Pair<XrUiKitNode, String>>,
        inScene: Boolean,
    ) {
        if (node is XrUiKitNode) {
            if (kits.drawn(node)) return kitNode(node, path, issues, kits, drawnByKit, inScene)
            val fallback = node.fallback ?: return unsupported(node, path, issues)
            return drawable(fallback, "$path.fallback", issues, kits, drawnByKit, inScene)
        }
        node.children.forEachIndexed { i, c -> drawable(c, "$path.children[$i]", issues, kits, drawnByKit, inScene) }
    }

    /** A kit node an installed kit draws: of a type the kit has, in the place its kind goes ([inScene]). */
    private fun kitNode(
        node: XrUiKitNode,
        path: String,
        issues: MutableList<XrUiIssue>,
        kits: XrUiDocKits,
        drawnByKit: MutableList<Pair<XrUiKitNode, String>>,
        inScene: Boolean,
    ) {
        val kit = kits.rendererOf(node)!!
        when {
            !kit.handles(node.type) -> issues += XrUiIssue(XrUiSeverity.ERROR, "render.unsupported", "$path.type",
                "the kit \"${kit.name}/${kit.version}\" has no node \"${node.type}\"", 0, 0)
            kit.inScene(node) != inScene -> issues += XrUiIssue(XrUiSeverity.ERROR, "render.unsupported", "$path.type",
                if (inScene) "\"${node.type}\" goes in a card, not in the root column" else "\"${node.type}\" is 3D content: put it in the root column, not in a card",
                0, 0)
            else -> drawnByKit += node to path
        }
    }

    private fun unsupported(node: XrUiKitNode, path: String, issues: MutableList<XrUiIssue>) {
        issues += XrUiIssue(XrUiSeverity.ERROR, "render.unsupported", "$path.type",
            "\"${node.type}\" is not installed in this renderer and has no fallback: add a fallback of core nodes", 0, 0)
    }
}

/** How often a view waiting for the hands asks [XrUiViewTransition.update] again, milliseconds. */
private const val WAIT_STEP_MS = 16L
