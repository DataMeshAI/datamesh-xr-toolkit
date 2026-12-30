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
 *   ([XrUiConfirm.CONFIRM] or [XrUiConfirm.HOLD]) runs only after a hold (hold to confirm; a confirmation dialog may
 *   come later, and a hold is never weaker), and is left out of [commands] and [voiceCommands]. A switch whose action
 *   needs a confirmation is drawn disabled.
 * - **Data** come only from [data]: a missing value is drawn as a dash.
 * - **Kits.** No kit renderer is installed yet: every kit node shows its fallback.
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
) {
    internal val check: XrUiCheck? = check ?: limits?.let { XrUiPreDisplayCheck() }
    private val submitted = AtomicLong()
    private var view by mutableStateOf<RenderView?>(null)
    private val localToggles = mutableStateMapOf<String, Boolean>()

    /** The description shown now, or null before the first one is shown and after [clear]. */
    public val doc: XrUiDoc? get() = view?.doc

    /** The slots the current view puts cards in, in the order of [XrUiSlot]; empty when nothing is shown. */
    public val slots: Set<XrUiSlot> get() = view?.cards?.mapTo(sortedSetOf()) { it.slot } ?: emptySet()

    /**
     * The label of the control the speech recognizer heard last (for example `VoiceCommands.heard`), drawn
     * highlighted; null for none.
     */
    public var heard: String? by mutableStateOf(null)

    /** Parses [json] and shows it if it passes every check. Returns the job that parses, checks and shows it. */
    public fun submit(json: String): Job = submitWith { XrUiPipeline.parse(json) }

    /** Parses UTF-8 [bytes] and shows them if they pass every check. */
    public fun submit(bytes: ByteArray): Job = submitWith { XrUiPipeline.parse(bytes) }

    /** Shows [doc] (for example a template built with `XrUi`) if it passes the renderer's checks and [check]. */
    public fun submit(doc: XrUiDoc): Job = submitWith { XrUiPipeline.Parsed(doc, emptyList()) }

    /** Shows nothing until the next description is shown. Pending submissions still complete. */
    public fun clear() {
        view = null
    }

    /**
     * The current view's buttons and switches that run without a confirmation, as commands in document order (one per
     * label), for a presenter that lists commands: the focus list ([com.datamesh.xr.toolkit.commands.Presenter.FOCUS_LIST])
     * for a touchpad or D-pad, or the hand menu. A switch's command flips it. Read it again after the view changes.
     */
    public val commands: List<XrCommand> get() = buildCommands(withAliases = false)

    /**
     * [commands] plus the description's extra voice phrases (`voice`), for `VoiceCommands.run(commands = {
     * host.voiceCommands })`: labels are voice phrases. Actions that need a confirmation are never in it, so no phrase
     * runs one.
     */
    public val voiceCommands: List<XrCommand> get() = buildCommands(withAliases = true)

    private fun submitWith(parse: () -> XrUiPipeline.Parsed): Job {
        val seq = submitted.incrementAndGet()
        return scope.launch {
            val result = withContext(worker) { XrUiPipeline.prepare(parse(), this@XrUiHost) }
            when (result) {
                is RenderView -> if (seq == submitted.get()) view = result
                is XrUiRejection -> onRejected(result)
            }
        }
    }

    internal val current: RenderView? get() = view

    /** The confirmation [button] needs, or null when its action is not registered (drawn disabled). */
    internal fun confirmationOf(button: XrUiButton): XrUiConfirm? = actions.consequenceOf(button.actionId)?.let {
        limits?.confirmationFor(it, button.confirm) ?: strongest(it, button.confirm)
    }

    /** A tap on [button]: runs its action only when it needs no confirmation. */
    internal fun tap(button: XrUiButton): Boolean =
        confirmationOf(button) == XrUiConfirm.NONE && actions.invoke(button.actionId, view?.doc?.id, null, XrUiConfirm.NONE)

    /** A completed hold on [button]. */
    internal fun held(button: XrUiButton): Boolean =
        confirmationOf(button) != null && actions.invoke(button.actionId, view?.doc?.id, null, XrUiConfirm.HOLD)

    /** Whether [toggle] can be used: its action is registered and needs no confirmation. */
    internal fun usable(toggle: XrUiToggle): Boolean = actions.consequenceOf(toggle.actionId) == XrUiConfirm.NONE

    /** The state of [toggle]: from its bound value, or kept here when it has none. */
    internal fun isOn(toggle: XrUiToggle): Boolean =
        toggle.dataId?.let { data.observe(it).value?.on } ?: (localToggles[toggle.actionId] ?: false)

    /** Sets [toggle] to [on] and runs its action with the new state. */
    internal fun setToggle(toggle: XrUiToggle, on: Boolean): Boolean {
        if (!usable(toggle)) return false
        if (toggle.dataId == null) localToggles[toggle.actionId] = on
        return actions.invoke(toggle.actionId, view?.doc?.id, on, XrUiConfirm.NONE)
    }

    private fun buildCommands(withAliases: Boolean): List<XrCommand> {
        val v = view ?: return emptyList()
        val out = ArrayList<XrCommand>()
        val labels = HashSet<String>()
        val toggles = HashMap<String, XrUiToggle>()
        fun add(label: String, command: () -> XrCommand) { if (labels.add(label)) out += command() }
        fun visit(node: XrUiNode) {
            when (node) {
                is XrUiButton -> if (confirmationOf(node) == XrUiConfirm.NONE) {
                    add(node.label) { XrCommand(node.label, node.icon?.let(XrUiGlyphs::of), CommandStyle.TONAL) { tap(node) } }
                }
                is XrUiToggle -> if (usable(node)) {
                    toggles.putIfAbsent(node.actionId, node)
                    add(node.label) { XrCommand(node.label, null, CommandStyle.TONAL) { setToggle(node, !isOn(node)) } }
                }
                is XrUiKitNode -> node.fallback?.let(::visit)
                else -> node.children.forEach(::visit)
            }
        }
        v.cards.forEach { card -> card.children.forEach(::visit) }
        if (withAliases) for (alias in v.doc.voice) {
            val toggle = toggles[alias.actionId]
            when {
                toggle != null -> add(alias.phrase) { XrCommand(alias.phrase, null, CommandStyle.TONAL) { setToggle(toggle, !isOn(toggle)) } }
                actions.consequenceOf(alias.actionId) == XrUiConfirm.NONE -> add(alias.phrase) {
                    XrCommand(alias.phrase, null, CommandStyle.TONAL) { actions.invoke(alias.actionId, v.doc.id, null, XrUiConfirm.NONE) }
                }
            }
        }
        return out
    }
}

/**
 * An [XrUiHost] that lives as long as the composition, swapping views in on the main thread. [check] and [onRejected]
 * may change between compositions; the latest ones are used. Pass the same [actions] and [data] each time (remember
 * them): a new instance makes a new host, which starts with no view.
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
): XrUiHost {
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onRejected)
    val latestCheck by rememberUpdatedState(check)
    return remember(actions, data, scope) {
        XrUiHost(actions, data, scope, check = { doc, host -> latestCheck?.check(doc, host) ?: emptyList() }, onRejected = { latest(it) })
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
): XrUiHost {
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onRejected)
    val latestCheck by rememberUpdatedState(check)
    return remember(limits, actions, data, scope) {
        val default = XrUiPreDisplayCheck()
        XrUiHost(actions, data, scope, limits = limits, check = { doc, host -> (latestCheck ?: default).check(doc, host) },
            onRejected = { latest(it) })
    }
}

/** A view ready to draw: the description and its cards, each in its slot. */
internal class RenderView(val doc: XrUiDoc, val cards: List<RenderCard>)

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
        val cards = layout(doc, host.defaultSlot, issues)
        if (issues.isEmpty()) {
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
        return RenderView(doc, cards)
    }

    /** The view's cards in document order, reporting every node the renderer cannot draw. */
    fun layout(doc: XrUiDoc, defaultSlot: XrUiSlot, issues: MutableList<XrUiIssue>): List<RenderCard> {
        val cards = ArrayList<RenderCard>()
        fun card(node: XrUiCard, path: String) {
            node.children.forEachIndexed { i, c -> drawable(c, "$path.children[$i]", issues) }
            cards += RenderCard(node.slot ?: defaultSlot, node.anchorId, node.children)
        }
        when (val root = doc.root) {
            is XrUiCard -> card(root, "root")
            is XrUiColumn -> root.children.forEachIndexed { i, child ->
                val path = "root.children[$i]"
                val shown = if (child is XrUiKitNode) child.fallback.also { if (it == null) unsupported(child, path, issues) } else child
                when (shown) {
                    null -> Unit
                    is XrUiCard -> card(shown, if (shown === child) path else "$path.fallback")
                    else -> {
                        drawable(shown, "$path.fallback", issues)
                        cards += RenderCard(defaultSlot, null, listOf(shown))
                    }
                }
            }
            else -> issues += XrUiIssue(XrUiSeverity.ERROR, "render.unsupported", "root", "the root must be a card or a column", 0, 0)
        }
        return cards
    }

    /** Reports every kit node under [node] (itself included) that has no fallback. */
    private fun drawable(node: XrUiNode, path: String, issues: MutableList<XrUiIssue>) {
        if (node is XrUiKitNode) {
            val fallback = node.fallback ?: return unsupported(node, path, issues)
            return drawable(fallback, "$path.fallback", issues)
        }
        node.children.forEachIndexed { i, c -> drawable(c, "$path.children[$i]", issues) }
    }

    private fun unsupported(node: XrUiKitNode, path: String, issues: MutableList<XrUiIssue>) {
        issues += XrUiIssue(XrUiSeverity.ERROR, "render.unsupported", "$path.type",
            "\"${node.type}\" is not installed in this renderer and has no fallback: add a fallback of core nodes", 0, 0)
    }
}

