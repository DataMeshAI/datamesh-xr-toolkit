// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiIssue
import com.datamesh.xr.toolkit.spec.XrUiKitNode
import com.datamesh.xr.toolkit.spec.XrUiKitSizes
import com.datamesh.xr.toolkit.spec.XrUiNode
import com.datamesh.xr.toolkit.spec.XrUiSizeDp
import com.datamesh.xr.toolkit.spec.XrUiVersion
import java.util.IdentityHashMap

/**
 * A kit's renderer: draws the nodes of one kit (`<kit>.<node>`) that the renderer's fixed table does not have. Give
 * the kits an app installs to its host (`rememberXrUiHost(..., kits = listOf(...))`); a host without kits shows every
 * kit node's fallback, as before.
 *
 * A description's kit node is drawn by the kit when the description declares the kit at this renderer's major version
 * and at most its minor version (the validator's rule for an installed kit); otherwise its `fallback` shows. The kit
 * is the only code that reads the node's properties, and it may read only the host's data, actions and fields: it
 * never runs code from a description.
 *
 * @property name the kit's name, as in `kits` (for example `industrial`).
 * @property version the kit's version: it draws descriptions that declare `name/major.minor` up to this minor.
 */
public interface XrUiKitRenderer {
    public val name: String
    public val version: XrUiVersion

    /** The layout estimate of this kit's nodes, which the validator, the slot poses and the probe use. */
    public val sizes: XrUiKitSizes

    /** Whether this kit version has the node [type] (`<kit>.<node>`). A node of the kit it does not have refuses the view. */
    public fun handles(type: String): Boolean

    /**
     * Whether [node] is 3D content (a child of a root `column` that is not drawn in a card: a cutaway, a highlight)
     * rather than content of a card. The host refuses a node of either kind in the other place.
     */
    public fun inScene(node: XrUiKitNode): Boolean

    /**
     * The problems of [node] at [path] (its properties, its references in [doc]) for [host]: an error refuses the
     * view as a whole. Called off the main thread before the view is shown; read only thread-safe state.
     */
    public fun check(node: XrUiKitNode, path: String, doc: XrUiDoc, host: XrUiHost): List<XrUiIssue>

    /** The state of [node] for one shown view of [host]; a new view gets new bindings. Called off the main thread. */
    public fun bind(node: XrUiKitNode, doc: XrUiDoc, host: XrUiHost): XrUiKitBinding
}

/**
 * One kit node as one view shows it: its drawing and, for nodes that take input, the voice commands and the speech it
 * takes. Made by [XrUiKitRenderer.bind] for each view.
 */
public interface XrUiKitBinding {
    /** The node this binding draws. */
    public val node: XrUiKitNode

    /** Draws the node in its card. 3D content ([XrUiKitRenderer.inScene]) is drawn by the kit's own scene code instead. */
    @Composable
    public fun Content(modifier: Modifier)

    /**
     * Voice commands the node adds to the host's [XrUiHost.voiceCommands] now, ahead of the view's own: a field's
     * confirm word while it waits for its confirmation. Read again when the view changes or the node's state does.
     */
    public val voiceCommands: List<XrCommand> get() = emptyList()

    /**
     * Speech that matched no command ([XrUiHost.onUnmatchedSpeech]), offered to the view's nodes in document order
     * when no button waits for a voice confirmation. Returns true when the node took it (a dictated value).
     */
    public fun onSpeech(text: String): Boolean = false

    /**
     * Whether the node takes all speech now (a field being dictated): then [XrUiHost.voiceCommands] holds only the
     * capturing nodes' own [voiceCommands], so no view command matches a phrase inside the dictation, and unmatched
     * speech goes to the capturing node first. The node itself must offer a way out (a stop phrase it matches in
     * [onSpeech]). Read again whenever speech arrives.
     */
    public val capturesSpeech: Boolean get() = false
}

/** The kits installed in a host, and their nodes' sizes for the layout estimate. */
internal class XrUiKitSet(val renderers: List<XrUiKitRenderer>) {
    private val byName: Map<String, XrUiKitRenderer> = renderers.associateBy { it.name }

    init {
        require(byName.size == renderers.size) { "kits: each kit once, by name" }
    }

    /** The installed kits as the validator takes them, `<kit>/<major>.<minor>`. */
    val ids: List<String> = renderers.map { "${it.name}/${it.version}" }

    /** The kits' sizes, or null without kits (the nominal size: the estimate as before). */
    val sizes: XrUiKitSizes? = if (renderers.isEmpty()) null else XrUiKitSizes { n, f -> byName[n.kit]?.sizes?.sizeDp(n, f) }

    /**
     * The kits [doc] declares that this set draws: same major version, at least the declared minor. With [actions],
     * buttons whose action needs a confirmation are sized with its registered name under them.
     */
    fun of(doc: XrUiDoc, actions: XrActionRegistry? = null): XrUiDocKits {
        val levels = actions?.levels() ?: emptyMap()
        val names = actions?.names() ?: emptyMap()
        val installed = HashMap<String, XrUiKitRenderer>()
        if (renderers.isNotEmpty()) {
            for (k in doc.kits) {
                val r = byName[k.name] ?: continue
                if (r.version.major == k.version.major && r.version.minor >= k.version.minor) installed[k.name] = r
            }
        }
        if (names.isEmpty()) return if (installed.isEmpty()) XrUiDocKits.NONE else XrUiDocKits(installed, sizes)
        return XrUiDocKits(if (installed.isEmpty()) emptyMap() else installed, if (installed.isEmpty()) null else sizes, levels, names)
    }

    companion object {
        val NONE = XrUiKitSet(emptyList())

        fun from(kits: List<XrUiKitRenderer>): XrUiKitSet = if (kits.isEmpty()) NONE else XrUiKitSet(kits.toList())
    }
}

/** For one description: which kit nodes a kit draws, and what shows for each node. */
internal class XrUiDocKits(
    private val installed: Map<String, XrUiKitRenderer>,
    val sizes: XrUiKitSizes?,
    private val levels: Map<String, XrUiConfirm> = emptyMap(),
    private val actionNames: Map<String, String> = emptyMap(),
) {
    /** The names of the installed kits the description declares, for the layout estimate. */
    val names: Set<String> = installed.keys

    /** The kit that draws [n], or null when its fallback shows. */
    fun rendererOf(n: XrUiNode): XrUiKitRenderer? = if (n is XrUiKitNode) n.kit?.let { installed[it] } else null

    /** Whether a kit draws [n]. */
    fun drawn(n: XrUiNode): Boolean = rendererOf(n) != null

    /** What shows for [n]: itself, or its fallback when it is a kit node no installed kit draws. */
    fun shown(n: XrUiNode): XrUiNode? = if (n is XrUiKitNode && !drawn(n)) n.fallback else n

    /** [n]'s layout estimate with text scaled by [fontScale]. */
    fun sizeDp(n: XrUiNode, fontScale: Double): XrUiSizeDp =
        if (actionNames.isEmpty()) com.datamesh.xr.toolkit.spec.XrUiLayout.sizeDp(n, fontScale, names, sizes)
        else com.datamesh.xr.toolkit.spec.XrUiLayout.sizeDp(n, fontScale, names, sizes, levels, actionNames)

    companion object {
        val NONE = XrUiDocKits(emptyMap(), null)
    }
}

/** The kit bindings of one shown view, by node identity. */
internal class XrUiKitBindings(val list: List<XrUiKitBinding>) {
    private val byNode = IdentityHashMap<XrUiKitNode, XrUiKitBinding>().also { m -> list.forEach { m[it.node] = it } }

    operator fun get(node: XrUiKitNode): XrUiKitBinding? = byNode[node]

    companion object {
        val NONE = XrUiKitBindings(emptyList())
    }
}
