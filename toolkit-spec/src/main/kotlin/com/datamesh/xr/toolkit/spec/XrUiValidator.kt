// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min

/**
 * One problem the validator found, written for an AI to fix the description.
 *
 * @property rule the rule's ID (an [XrUiRules] ID), for example `V-LAYOUT-001`.
 * @property severity [XrUiSeverity.ERROR]: the view is refused; [XrUiSeverity.WARNING]: it is shown and the finding
 * logged.
 * @property path where it is, as in docs/spec/ui.md (`root.children[3].label`); the empty string for the whole
 * description.
 * @property message what is wrong and what to change, in English. Not part of the specification: tests compare rule,
 * severity and path.
 */
public class Finding(
    public val rule: String,
    public val severity: XrUiSeverity,
    public val path: String,
    public val message: String,
) {
    override fun equals(other: Any?): Boolean =
        other is Finding && other.rule == rule && other.severity == severity && other.path == path && other.message == message

    override fun hashCode(): Int = (rule.hashCode() * 31 + severity.hashCode()) * 31 + path.hashCode()

    /** For example `error V-ACT-001 at root.children[1].action: ...`. */
    override fun toString(): String =
        "${severity.name.lowercase()} $rule at ${if (path.isEmpty()) "the document" else path}: $message"
}

/**
 * What [XrUiValidator.validate] found.
 *
 * @property findings every finding, sorted: errors first, then by path (comparing UTF-16 code units), then by rule.
 * @property hash a SHA-256 (lower-case hexadecimal) of the description, the limits and every registry answer the
 * validation used: the same inputs always give the same hash, so a result can be cached.
 */
public class ValidationReport internal constructor(public val findings: List<Finding>, public val hash: String) {
    /** True when no finding is an error: the view may be shown. */
    public val ok: Boolean get() = findings.none { it.severity == XrUiSeverity.ERROR }

    /** The errors among [findings]. */
    public val errors: List<Finding> get() = findings.filter { it.severity == XrUiSeverity.ERROR }

    /** The warnings among [findings]. */
    public val warnings: List<Finding> get() = findings.filter { it.severity == XrUiSeverity.WARNING }

    override fun toString(): String = if (findings.isEmpty()) "ok" else findings.joinToString("\n")
}

/**
 * Checks a UI description against effective [limits] and the app's registries (docs/spec/validation.md). The check
 * is deterministic and needs no rendering or device, so CI, an emulator and a headset reach the same verdict.
 *
 * It works in three stages: structure (the parser's checks, as `V-SCHEMA-*`; a description that fails them gets no
 * further), references (actions, data, kits) and rules (layout, text, targets, voice, display, wording). A finding of
 * a configurable rule takes the rule profile's level; a rule at [RuleLevel.OFF] is not checked. Nothing is ever fixed
 * up: a description with an error is refused as a whole.
 *
 * The validator is not a sandbox: the renderer checks references and limits again.
 *
 * @property limits the effective limits ([LayoutLimits.of]).
 * @property actions the registered actions, each with its registered confirmation level.
 * @property data whether the app's data source has a data ID.
 * @property audit whether an audit sink is configured.
 * @property kits the installed kits, as `<kit>/<major>.<minor>` (for example `industrial/1.0`). A kit node whose kit
 * is installed at the same major version and at least its declared minor version shows as itself; otherwise its
 * fallback shows.
 * @property lightFills whether the renderer's theme draws light fills (on an optical see-through display, `V-SEE-001`).
 * @property kitSizes the layout estimate of the installed kits' nodes ([XrUiKitSizes]), or null for the nominal
 * 320 x 160 dp of each.
 * @property names the wearer-facing names the app registered for its actions, by action ID (`XrAction.name`): a button
 * whose action needs a confirmation shows its name beside it and in every confirmation prompt, and one without a name is
 * a `V-ACT-004` finding. Empty unless set with the constructor that takes it.
 * @property sceneEntities whether the app's scene has entities a view may be about (its locator tracks at least one): a
 * view with cards in view and no anchor is then a `V-ANCHOR-001` finding. False unless set with the constructor that
 * takes it.
 */
public class XrUiValidator @JvmOverloads constructor(
    public val limits: LayoutLimits,
    public val actions: Map<String, XrUiConfirm>,
    public val data: (String) -> Boolean,
    public val audit: Boolean = false,
    public val kits: Collection<String> = emptyList(),
    public val lightFills: Boolean = false,
    public val kitSizes: XrUiKitSizes? = null,
) {
    /**
     * A validator that also knows the [names] the app registered for its actions, by action ID. A button whose action
     * needs a confirmation is sized with its name beside it, and is a `V-ACT-004` finding when its action has none.
     */
    @JvmOverloads
    public constructor(
        limits: LayoutLimits,
        actions: Map<String, XrUiConfirm>,
        names: Map<String, String>,
        data: (String) -> Boolean,
        audit: Boolean = false,
        kits: Collection<String> = emptyList(),
        lightFills: Boolean = false,
        kitSizes: XrUiKitSizes? = null,
    ) : this(limits, actions, data, audit, kits, lightFills, kitSizes) {
        namesValue = names.toMap()
    }

    /**
     * A validator that also knows the [names] the app registered and whether the scene has entities
     * ([sceneEntities]): a view with cards in view and no anchor is then a `V-ANCHOR-001` finding.
     */
    public constructor(
        limits: LayoutLimits,
        actions: Map<String, XrUiConfirm>,
        names: Map<String, String>,
        data: (String) -> Boolean,
        audit: Boolean,
        kits: Collection<String>,
        lightFills: Boolean,
        kitSizes: XrUiKitSizes?,
        sceneEntities: Boolean,
    ) : this(limits, actions, data, audit, kits, lightFills, kitSizes) {
        namesValue = names.toMap()
        sceneValue = sceneEntities
    }

    private var namesValue: Map<String, String> = emptyMap()

    private var sceneValue: Boolean = false

    /** Whether the app's scene has entities; false unless the constructor that takes it set it. */
    public val sceneEntities: Boolean get() = sceneValue

    /** The names the app registered for its actions, by action ID; empty unless the constructor that takes them set them. */
    public val names: Map<String, String> get() = namesValue

    private val installed: Map<String, XrUiVersion> = kits.associate { k ->
        val m = KIT.matchEntire(k) ?: throw IllegalArgumentException("kits: \"$k\" is not <kit>/<major>.<minor>")
        m.groupValues[1] to XrUiVersion(m.groupValues[2].toInt(), m.groupValues[3].toInt())
    }

    /** Validates UTF-8 [bytes]: parse issues become `V-SCHEMA-*` findings. */
    public fun validate(bytes: ByteArray): ValidationReport = fromParse(XrUiDoc.parse(bytes), bytes)

    /** Validates JSON [text]: parse issues become `V-SCHEMA-*` findings. */
    public fun validate(text: String): ValidationReport = fromParse(XrUiDoc.parse(text), text.toByteArray(Charsets.UTF_8))

    /** Validates a parsed description. */
    public fun validate(doc: XrUiDoc): ValidationReport = Run(doc, emptyList()).report()

    private fun fromParse(r: XrUiParseResult, input: ByteArray): ValidationReport {
        val schema = r.issues.map { Finding(schemaRule(it.code), it.severity, it.path, "${it.code}: ${it.message}") }
        val doc = r.doc ?: return ValidationReport(sorted(schema), sha256("unparsed\n" + hex(sha(input)) + "\n" + config()))
        return Run(doc, schema).report()
    }

    private fun config(): String =
        limits.canonical() + "|audit=$audit|light=$lightFills|kits=" + installed.entries.sortedBy { it.key }.joinToString(",") { "${it.key}/${it.value}" } +
            // Only when true, so a validator that does not know about entities hashes as before.
            (if (sceneValue) "|scene=1" else "")

    private inner class Run(private val doc: XrUiDoc, schema: List<Finding>) {
        private val out = ArrayList<Finding>(schema)
        private val used = sortedMapOf<String, String>()
        private val installedNames: Set<String> = doc.kits.filter { k ->
            val v = installed[k.name]
            v != null && v.major == k.version.major && v.minor >= k.version.minor
        }.map { it.name }.toSet()
        private val est = Estimator(limits.fontScale, installedNames, kitSizes, XrUiActionNames.lookup(actions, namesValue))

        private fun installedKit(n: XrUiKitNode): Boolean = n.kit != null && n.kit in installedNames

        /** Every node that shows, with its path, parent and index among the parent's children. */
        private fun walkShown(n: XrUiNode, path: String, parent: XrUiNode?, index: Int, visit: (XrUiNode, String, XrUiNode?, Int) -> Unit) {
            val s = est.shown(n) ?: return
            val p = if (s === n) path else "$path.fallback"
            visit(s, p, parent, index)
            s.children.forEachIndexed { i, c -> walkShown(c, "$p.children[$i]", s, i, visit) }
        }

        fun report(): ValidationReport {
            references()
            rules()
            // The sizes a kit gave its nodes are an input of the verdict too (none without kitSizes: the hash is as before).
            if (kitSizes != null) walkShown(doc.root, "root", null, 0) { n, path, _, _ ->
                if (n is XrUiKitNode) kitSizes.sizeDp(n, limits.fontScale)?.let { used["kit-size:$path"] = "${it.width}x${it.height}" }
            }
            val text = "doc\n" + doc.toJson() + "\n" + config() + "\n" + used.entries.joinToString("\n") { "${it.key}=${it.value}" }
            return ValidationReport(sorted(out), sha256(text))
        }

        private fun add(rule: String, path: String, message: String) {
            val severity = when (limits.levelOf(rule)) {
                RuleLevel.ERROR -> XrUiSeverity.ERROR
                RuleLevel.WARNING -> XrUiSeverity.WARNING
                RuleLevel.OFF -> return
            }
            out += Finding(rule, severity, path, message)
        }

        private fun on(rule: String) = limits.levelOf(rule) != RuleLevel.OFF

        private fun registered(id: String): XrUiConfirm? {
            val c = actions[id]
            used["action:$id"] = c?.json ?: "-"
            return c
        }

        private fun named(id: String): String? {
            val n = namesValue[id]
            used["name:$id"] = n ?: "-"
            return n
        }

        private fun hasData(id: String): Boolean {
            val has = data(id)
            used["data:$id"] = if (has) "1" else "0"
            return has
        }

        // ---- References: every node, fallbacks included, since either may show.

        private fun references() {
            var consequential: String? = null
            walkAll(doc.root, "root") { n, path ->
                when (n) {
                    is XrUiButton -> {
                        val c = action(n.actionId, "$path.action")
                        if (c != null && n.confirm != null && n.confirm.ordinal < c.ordinal) {
                            add(XrUiRules.ACT_002, "$path.confirm",
                                "\"confirm\": \"${n.confirm.json}\" is weaker than the level \"${c.json}\" the app registered for " +
                                    "\"${n.actionId}\"; a description may only strengthen confirmation: remove \"confirm\" or use \"${c.json}\"")
                        }
                        if (c != null && c != XrUiConfirm.NONE && consequential == null) consequential = "$path.action"
                        if (c != null && XrUiActionNames.consequential(c, n.confirm) && named(n.actionId) == null) {
                            add(XrUiRules.ACT_004, "$path.action",
                                "action \"${n.actionId}\" needs a confirmation and the app registered no name for it, so the wearer " +
                                    "could not see what it does: use another action, or leave the button out")
                        }
                    }
                    is XrUiToggle -> {
                        val c = action(n.actionId, "$path.action")
                        if (c != null && c != XrUiConfirm.NONE && consequential == null) consequential = "$path.action"
                        n.dataId?.let { data(it, "$path.bind") }
                    }
                    is XrUiValue -> data(n.dataId, "$path.bind")
                    is XrUiText -> placeholders(n.text, "$path.text")
                    is XrUiStatus -> placeholders(n.text, "$path.text")
                    is XrUiHint -> placeholders(n.text, "$path.text")
                    is XrUiKitNode -> {
                        (n.properties["action"] as? String)?.let { id ->
                            val c = action(id, "$path.action")
                            if (c != null && c != XrUiConfirm.NONE && consequential == null) consequential = "$path.action"
                        }
                        (n.properties["bind"] as? String)?.let { data(it.removePrefix("data:"), "$path.bind") }
                        if (n.fallback == null && !installedKit(n)) {
                            out += Finding(XrUiRules.KIT_001, XrUiSeverity.ERROR, path,
                                "\"${n.type}\" needs the kit \"${n.kit}\", which is not installed, and has no \"fallback\": add a core node as its fallback")
                        }
                    }
                    else -> {}
                }
            }
            doc.voice.forEachIndexed { i, v ->
                val c = action(v.actionId, "voice[$i].action")
                if (c != null && c != XrUiConfirm.NONE && consequential == null) consequential = "voice[$i].action"
            }
            consequential?.let {
                if (!audit) {
                    add(XrUiRules.ACT_003, it,
                        "the view has a consequential action and no audit sink is configured: configure an AuditSink, or show the action only in the app's own templates")
                }
            }
        }

        private fun action(id: String, path: String): XrUiConfirm? {
            val c = registered(id)
            if (c == null) {
                out += Finding(XrUiRules.ACT_001, XrUiSeverity.ERROR, path,
                    "action \"$id\" is not registered: use one of the app's actions (${actions.keys.sorted().take(12).joinToString()})")
            }
            return c
        }

        private fun data(id: String, path: String) {
            if (!hasData(id)) {
                out += Finding(XrUiRules.DATA_001, XrUiSeverity.ERROR, path, "data \"$id\" is not in the app's data source")
            }
        }

        private fun placeholders(text: String, path: String) {
            val missing = PLACEHOLDER.findAll(text).map { it.groupValues[1] }.distinct().filter { !hasData(it) }.toList()
            if (missing.isNotEmpty()) {
                out += Finding(XrUiRules.DATA_001, XrUiSeverity.ERROR, path,
                    "placeholder data not in the app's data source: ${missing.joinToString { "\"$it\"" }}")
            }
        }

        // ---- Rules: what shows.

        private inner class Card(val path: String, val slotPath: String?, val slot: XrUiSlot, val size: XrUiSizeDp)

        private fun rules() {
            val cards = cards()
            val budgetH = limits.viewBudgetHDeg
            val budgetV = limits.viewBudgetVDeg

            if (cards.size > limits.maxCards) {
                add(XrUiRules.LAYOUT_004, "root",
                    "the view shows ${cards.size} cards and at most ${limits.maxCards} are allowed (${limits.rule.name}): merge or remove cards")
            }

            for (c in cards) {
                val w = XrUiMetrics.deg(c.size.width)
                val h = XrUiMetrics.deg(c.size.height)
                if (c.slot == XrUiSlot.WORLD && !limits.allowWorld) {
                    add(XrUiRules.LAYOUT_003, c.slotPath ?: c.path,
                        "the \"world\" slot is not allowed here (${limits.rule.name}): use \"${limits.defaultSlot.json}\"")
                }
                val f = limits.rule.largePanelFraction
                if (!limits.allowFullscreen && w > f * budgetH && h > f * budgetV) {
                    add(XrUiRules.LAYOUT_003, c.path,
                        "the card is a full-view panel (about ${XrUiMetrics.fmt(w)} x ${XrUiMetrics.fmt(h)} degrees, over ${pct(f)} of the " +
                            "${XrUiMetrics.fmt(budgetH)} x ${XrUiMetrics.fmt(budgetV)} degree budget), which is not allowed here: split it into small cards")
                }
                // A beside-anchor card goes in the below row when its entity is lost or it fits beside it on neither side.
                val inBand = c.slot == XrUiSlot.BELOW || c.slot == XrUiSlot.DOCK || c.slot == XrUiSlot.BESIDE_ANCHOR
                if (inBand && on(XrUiRules.LAYOUT_002)) {
                    val top = max(limits.belowBandDeg.start, limits.centralKeepOutDeg)
                    val room = limits.belowBandDeg.endInclusive - top
                    if (h > room) {
                        val beside = c.slot == XrUiSlot.BESIDE_ANCHOR
                        val band = if (beside) XrUiSlot.BELOW.json else c.slot.json
                        add(XrUiRules.LAYOUT_002, c.path,
                            "the card is about ${XrUiMetrics.fmt(h)} degrees tall and the \"$band\" band has ${XrUiMetrics.fmt(room)}: " +
                                (if (beside) "a \"beside-anchor\" card moves into that band when its entity is lost, so it must fit there too, and this one " else "it ") +
                                "would reach into the ${XrUiMetrics.fmt(limits.centralKeepOutDeg)} degree keep-out at the centre of view; shorten it")
                    }
                }
            }

            val inView = cards.filter { it.slot != XrUiSlot.HAND && it.slot != XrUiSlot.WORLD }
            if (inView.isNotEmpty()) {
                val spanH = XrUiMetrics.deg(inView.sumOf { it.size.width } + XrUiMetrics.CARDS_GAP * (inView.size - 1))
                val spanV = XrUiMetrics.deg(inView.maxOf { it.size.height })
                if (spanH > budgetH || spanV > budgetV) {
                    add(XrUiRules.LAYOUT_001, "root",
                        "the view spans about ${XrUiMetrics.fmt(spanH)} x ${XrUiMetrics.fmt(spanV)} degrees and the budget is " +
                            "${XrUiMetrics.fmt(budgetH)} x ${XrUiMetrics.fmt(budgetV)}: use fewer or narrower cards, shorter labels or fewer rows")
                }
            }

            if (sceneValue && doc.anchors.isEmpty() && cards.any { it.slot == XrUiSlot.BELOW || it.slot == XrUiSlot.DOCK }) {
                add(XrUiRules.ANCHOR_001, "root",
                    "the scene has entities but the view has no anchor: its row is placed from the heading and may cover them; " +
                        "anchor the view to the entity it is about")
            }

            walkShown(doc.root, "root", null, 0) { n, path, parent, index -> node(n, path, parent, index) }
            voice()

            if (limits.seeThrough && lightFills) {
                add(XrUiRules.SEE_001, "",
                    "the theme draws light fills and the display is optical see-through, where light is the ink: use an additive theme")
            }
        }

        private fun pct(f: Double) = "${(f * 100).toInt()}%"

        /** The cards that show, in order. */
        private fun cards(): List<Card> {
            val root = doc.root
            if (root is XrUiCard) return listOf(card(root, "root"))
            val list = ArrayList<Card>()
            root.children.forEachIndexed { i, child ->
                val path = "root.children[$i]"
                when {
                    child is XrUiCard -> list += card(child, path)
                    est.shown(child) === child -> {} // 3D content of an installed kit: not a card
                    child.fallback is XrUiCard -> list += card(child.fallback as XrUiCard, "$path.fallback")
                    child.fallback != null -> {
                        val s = est.size(child.fallback!!)
                        list += Card("$path.fallback", null, limits.defaultSlot, cardOf(s))
                    }
                }
            }
            return list
        }

        private fun card(c: XrUiCard, path: String) =
            Card(path, if (c.slot != null) "$path.slot" else null, c.slot ?: limits.defaultSlot, est.size(c))

        private fun cardOf(content: XrUiSizeDp) = XrUiSizeDp(
            max(XrUiMetrics.CARD_MIN_WIDTH, content.width + 2 * XrUiMetrics.CARD_PADDING),
            content.height + 2 * XrUiMetrics.CARD_PADDING,
        )

        private val phrases = ArrayList<Triple<String, String, String>>() // phrase, action, path

        private fun node(n: XrUiNode, path: String, parent: XrUiNode?, index: Int) {
            val minText = limits.minTextArcmin
            fun text(sp: Double, field: String) {
                val arcmin = XrUiMetrics.deg(sp * limits.fontScale) * 60
                if (arcmin < minText) {
                    add(XrUiRules.TEXT_001, "$path.$field",
                        "this text is about ${XrUiMetrics.fmt(arcmin)} arcminutes high and the smallest allowed is ${XrUiMetrics.fmt(minText)}; " +
                            "a description cannot set sizes, so the device and profile do not suit this role")
                }
            }
            when (n) {
                is XrUiText -> { text(est.roleSp(n.role), "text"); claim(n.text, "$path.text") }
                is XrUiStatus -> { text(XrUiMetrics.BODY_SP, "text"); claim(n.text, "$path.text") }
                is XrUiHint -> { text(XrUiMetrics.CAPTION_SP, "text"); claim(n.text, "$path.text") }
                is XrUiValue -> { text(XrUiMetrics.CAPTION_SP, "label"); claim(n.label, "$path.label") }
                is XrUiIcon -> n.label?.let { claim(it, "$path.label") }
                is XrUiButton, is XrUiToggle -> {
                    val label = if (n is XrUiButton) n.label else (n as XrUiToggle).label
                    val action = if (n is XrUiButton) n.actionId else (n as XrUiToggle).actionId
                    text(if (n is XrUiButton) XrUiMetrics.BUTTON_LABEL_SP else XrUiMetrics.BODY_SP, "label")
                    claim(label, "$path.label")
                    phrases += Triple(label, action, "$path.label")
                    val deg = XrUiMetrics.deg(est.targetDp(n))
                    if (deg < limits.minTargetDeg) {
                        add(XrUiRules.TGT_001, path,
                            "the target is about ${XrUiMetrics.fmt(deg)} degrees and the smallest allowed is ${XrUiMetrics.fmt(limits.minTargetDeg)}")
                    }
                }
                else -> {}
            }
            // Gap to the previous shown sibling, when both hold targets.
            if (parent != null && index > 0 && on(XrUiRules.TGT_002) && est.holdsTarget(n)) {
                val prev = previousShown(parent, index)
                if (prev != null && est.holdsTarget(prev)) {
                    val gapDp = if (parent is XrUiList) XrUiMetrics.LIST_GAP else XrUiMetrics.TARGET_GAP
                    val gap = XrUiMetrics.deg(gapDp)
                    if (gap < limits.minTargetGapDeg) {
                        add(XrUiRules.TGT_002, path,
                            "the gap to the previous target is about ${XrUiMetrics.fmt(gap)} degrees and the smallest allowed is " +
                                "${XrUiMetrics.fmt(limits.minTargetGapDeg)}: put the buttons in a row or a card instead of a list")
                    }
                }
            }
        }

        private fun previousShown(parent: XrUiNode, index: Int): XrUiNode? {
            for (i in index - 1 downTo 0) est.shown(parent.children[i])?.let { return it }
            return null
        }

        private fun voice() {
            doc.voice.forEachIndexed { i, v -> phrases += Triple(v.phrase, v.actionId, "voice[$i].phrase"); claim(v.phrase, "voice[$i].phrase") }
            if (!on(XrUiRules.VOICE_001)) return
            val folded = phrases.map { fold(it.first) }
            for (j in phrases.indices) {
                for (i in 0 until j) {
                    if (phrases[i].second == phrases[j].second) continue
                    val d = distance(folded[i], folded[j])
                    if (d == 0 || (d == 1 && tooClose(folded[i], folded[j]))) {
                        add(XrUiRules.VOICE_001, phrases[j].third,
                            "\"${phrases[j].first}\" ${if (d == 0) "is the same phrase as" else "is one letter from"} \"${phrases[i].first}\" " +
                                "(${phrases[i].third}), for another action; labels are voice phrases: make them clearly different")
                        break
                    }
                }
            }
        }

        private fun claim(s: String, path: String) {
            if (!on(XrUiRules.CLAIM_001)) return
            val hit = s.contains('±') || WORD.findAll(s).any { w -> val l = w.value.lowercase(java.util.Locale.ROOT); CLAIMS.any { l.startsWith(it) } }
            if (hit) {
                add(XrUiRules.CLAIM_001, path,
                    "the text sounds like a measurement or precision claim; overlays are approximate: say what is shown, not how exact it is")
            }
        }
    }

    internal companion object {
        private val KIT = Regex("([a-z][a-z0-9-]*)/(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)")
        private val PLACEHOLDER = Regex("\\{data:([^}]*)\\}")
        private val WORD = Regex("[A-Za-z]+")

        /** Word beginnings of V-CLAIM-001 (English only for now). */
        val CLAIMS: List<String> = listOf("accura", "precis", "measur", "align", "toleran", "calibrat")

        fun schemaRule(code: String): String = when {
            code == "schema.major" -> XrUiRules.SCHEMA_002
            code == "limit.text" -> XrUiRules.SCHEMA_004
            code.startsWith("limit.") -> XrUiRules.SCHEMA_003
            else -> XrUiRules.SCHEMA_001
        }

        fun sorted(f: List<Finding>): List<Finding> =
            f.sortedWith(compareBy<Finding>({ it.severity != XrUiSeverity.ERROR }, { it.path }, { it.rule }))

        /** Trimmed, runs of white space as one space, ASCII letters in lower case. */
        fun fold(s: String): String {
            val b = StringBuilder()
            var space = false
            for (ch in s.trim()) {
                if (ch == ' ' || ch == '\t' || ch == '\n') { space = true; continue }
                if (space) { b.append(' '); space = false }
                b.append(if (ch in 'A'..'Z') ch + 32 else ch)
            }
            return b.toString()
        }

        /**
         * Whether two folded phrases one edit apart are too close to tell apart by voice: the edit is inside a word of
         * at least 3 code points ("stop" and "shop", "record" and "records") or joins or splits words. A different
         * short word ("pump a" and "pump b", "valve 1" and "valve 2") is told apart.
         */
        fun tooClose(a: String, b: String): Boolean {
            val x = a.split(' ')
            val y = b.split(' ')
            if (x.size != y.size) return true
            val k = x.indices.firstOrNull { x[it] != y[it] } ?: return true
            return min(x[k].codePointCount(0, x[k].length), y[k].codePointCount(0, y[k].length)) >= 3
        }

        /** Levenshtein distance over code points. */
        fun distance(a: String, b: String): Int {
            val x = a.codePoints().toArray()
            val y = b.codePoints().toArray()
            var prev = IntArray(y.size + 1) { it }
            var cur = IntArray(y.size + 1)
            for (i in 1..x.size) {
                cur[0] = i
                for (j in 1..y.size) {
                    cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (x[i - 1] == y[j - 1]) 0 else 1)
                }
                val t = prev; prev = cur; cur = t
            }
            return prev[y.size]
        }

        fun sha(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)

        fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }

        fun sha256(s: String): String = hex(sha(s.toByteArray(Charsets.UTF_8)))

        /** Every node with its path, fallbacks included. */
        fun walkAll(n: XrUiNode, path: String, visit: (XrUiNode, String) -> Unit) {
            visit(n, path)
            n.children.forEachIndexed { i, c -> walkAll(c, "$path.children[$i]", visit) }
            n.fallback?.let { walkAll(it, "$path.fallback", visit) }
        }
    }
}
