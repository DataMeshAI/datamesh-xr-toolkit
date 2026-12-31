// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

/**
 * The validator's rule IDs (docs/spec/validation.md, "Rules"). The rule set is closed: a rule profile sets the level of
 * the configurable rules and the parameters they read, but cannot add a rule.
 */
public object XrUiRules {
    /** Not a description of the format: JSON, the `schema` name, or the model (fields, values, nodes, references). */
    public const val SCHEMA_001: String = "V-SCHEMA-001"

    /** Another major version of the format. */
    public const val SCHEMA_002: String = "V-SCHEMA-002"

    /** Over the size, depth or node limit. */
    public const val SCHEMA_003: String = "V-SCHEMA-003"

    /** A string over the text limit. */
    public const val SCHEMA_004: String = "V-SCHEMA-004"

    /** A kit node whose kit is not installed, without a fallback. */
    public const val KIT_001: String = "V-KIT-001"

    /** An action that is not registered. */
    public const val ACT_001: String = "V-ACT-001"

    /** A confirmation weaker than the action's registered level. */
    public const val ACT_002: String = "V-ACT-002"

    /** A consequential action while no audit sink is configured. */
    public const val ACT_003: String = "V-ACT-003"

    /**
     * A button whose action needs a confirmation and has no registered name: the wearer would confirm it by the
     * description's label alone.
     */
    public const val ACT_004: String = "V-ACT-004"

    /** A data ID the data source does not have. */
    public const val DATA_001: String = "V-DATA-001"

    /** Two voice phrases of one view that are the same or too close. */
    public const val VOICE_001: String = "V-VOICE-001"

    /** The view spans more than the view budget. */
    public const val LAYOUT_001: String = "V-LAYOUT-001"

    /** A card that would reach into the central keep-out. */
    public const val LAYOUT_002: String = "V-LAYOUT-002"

    /** A full-view panel, or the `world` slot, where the limits do not allow it. */
    public const val LAYOUT_003: String = "V-LAYOUT-003"

    /** More cards than the limits allow. */
    public const val LAYOUT_004: String = "V-LAYOUT-004"

    /** Text smaller than the smallest text. */
    public const val TEXT_001: String = "V-TEXT-001"

    /** A target smaller than the smallest target. */
    public const val TGT_001: String = "V-TGT-001"

    /** Two targets closer than the smallest gap. */
    public const val TGT_002: String = "V-TGT-002"

    /** Light fills on an optical see-through display. */
    public const val SEE_001: String = "V-SEE-001"

    /** Text that sounds like a measurement or precision claim (a heuristic reminder, never a safety guarantee). */
    public const val CLAIM_001: String = "V-CLAIM-001"

    /**
     * The scene has entities and the view has no anchor: its row is placed from the heading and may cover them (a
     * reminder to anchor the view to the entity it is about; never an error).
     */
    public const val ANCHOR_001: String = "V-ANCHOR-001"

    /** The rules that are always errors: structure, references and confirmation. A rule profile cannot change them. */
    public val fixed: List<String> = listOf(SCHEMA_001, SCHEMA_002, SCHEMA_003, SCHEMA_004, KIT_001, ACT_001, ACT_002, DATA_001)

    /** The rules a rule profile sets the level of, in a fixed order. */
    public val configurable: List<String> = listOf(
        ACT_003, VOICE_001, LAYOUT_001, LAYOUT_002, LAYOUT_003, LAYOUT_004, TEXT_001, TGT_001, TGT_002, SEE_001, CLAIM_001,
        ACT_004, ANCHOR_001,
    )

    /** Every rule, in a fixed order. */
    public val all: List<String> = fixed + configurable
}

/** How a rule profile treats a configurable rule. */
public enum class RuleLevel(
    /** The value in a rule profile's JSON. */
    public val json: String,
) {
    /** A finding refuses the view. */
    ERROR("error"),

    /** A finding is logged; the view is shown. */
    WARNING("warning"),

    /** The rule is not checked. */
    OFF("off"),
}

/**
 * A rule profile: the policy a view is validated against (docs/spec/validation.md, "Rule profiles"). Plain data; the
 * built-in ones are in [RuleProfiles], and an app may define its own as JSON ([fromJson]) that `extends` another and
 * overrides parameters and levels. [LayoutLimits.of] intersects it with a [DeviceProfile].
 *
 * Angles are degrees unless the name says arcminutes; distances are metres.
 *
 * @property id the profile's name without the version, for example `IndustrialGlasses`.
 * @property version the profile's version.
 * @property extends the [name] of the profile this one was derived from, or null.
 * @property viewBudgetHDeg the widest one view may span (an upper limit).
 * @property viewBudgetVDeg the tallest one view may span (an upper limit).
 * @property maxCards the most cards one view may show (an upper limit).
 * @property minTargetDeg the smallest target (a lower limit).
 * @property minTargetGapDeg the smallest gap between two targets (a lower limit).
 * @property minTextArcmin the smallest text, em height (a lower limit).
 * @property minStrokeArcmin the thinnest stroke (a lower limit).
 * @property panelDistanceM the distances panels may be at (a range).
 * @property nearReachM the farthest comfortable reach (an upper limit).
 * @property centralKeepOutDeg the radius of the keep-out around the centre of view that cards must not cover.
 * @property belowBandDeg the band of the `below` slot, degrees below the centre of view.
 * @property largePanelFraction a card wider than this fraction of the horizontal budget and taller than this fraction
 * of the vertical budget is a full-view panel.
 * @property defaultSlot where a card without a slot goes.
 * @property allowFullscreen whether full-view panels are allowed (a switch).
 * @property allowOpaque whether opaque backgrounds are allowed (a switch).
 * @property allowWorld whether the `world` slot (UI in the scene) is allowed (a switch).
 * @property consequentialConfirm the least confirmation a consequential action (registered as anything but
 * [XrUiConfirm.NONE]) gets: the renderer raises it to this level.
 */
public class RuleProfile internal constructor(
    public val id: String,
    public val version: Int,
    public val extends: String?,
    public val viewBudgetHDeg: Double,
    public val viewBudgetVDeg: Double,
    public val maxCards: Int,
    public val minTargetDeg: Double,
    public val minTargetGapDeg: Double,
    public val minTextArcmin: Double,
    public val minStrokeArcmin: Double,
    public val panelDistanceM: ClosedFloatingPointRange<Double>,
    public val nearReachM: Double,
    public val centralKeepOutDeg: Double,
    public val belowBandDeg: ClosedFloatingPointRange<Double>,
    public val largePanelFraction: Double,
    public val defaultSlot: XrUiSlot,
    public val allowFullscreen: Boolean,
    public val allowOpaque: Boolean,
    public val allowWorld: Boolean,
    public val consequentialConfirm: XrUiConfirm,
    private val levels: Map<String, RuleLevel>,
) {
    /** `id@version`, for example `IndustrialGlasses@1`. */
    public val name: String get() = "$id@$version"

    /** The level of [rule] (an [XrUiRules] ID): [RuleLevel.ERROR] for the fixed rules. */
    public fun levelOf(rule: String): RuleLevel {
        require(rule in XrUiRules.all) { "unknown rule $rule" }
        return levels[rule] ?: RuleLevel.ERROR
    }

    /** This profile as JSON, every parameter and level written out (docs/spec/validation.md, "Rule profiles"). */
    public fun toJson(): String = RuleProfileJson.write(this)

    override fun equals(other: Any?): Boolean = other is RuleProfile && other.toJson() == toJson()

    override fun hashCode(): Int = toJson().hashCode()

    override fun toString(): String = name

    public companion object {
        /**
         * Reads a rule profile from JSON. `extends` names a profile in [bases] (by default the built-in ones), whose
         * values the profile starts from; without `extends` every parameter is required. Throws
         * [IllegalArgumentException] with a message for invalid JSON, unknown keys or rules, values out of range, a
         * fixed rule, `V-CLAIM-001` as an error, or the name of a built-in profile.
         */
        @JvmStatic
        @JvmOverloads
        public fun fromJson(text: String, bases: Collection<RuleProfile> = RuleProfiles.all): RuleProfile =
            RuleProfileJson.read(text, bases)
    }
}

/** The built-in rule profiles. They are never relaxed: a looser policy is a custom profile with its own name. */
public object RuleProfiles {
    /**
     * `IndustrialGlasses@1`: work on optical see-through glasses. No full-view panels, opaque backgrounds or `world`
     * slot; a 10 degree keep-out at the centre of view; cards go `below` (10 to 30 degrees below the centre); at most 2
     * cards; consequential actions are held to confirm and need an audit sink and a registered name. Every rule is an
     * error except `V-CLAIM-001` and `V-ANCHOR-001`, warnings.
     */
    @JvmField
    public val IndustrialGlasses: RuleProfile = RuleProfile(
        id = "IndustrialGlasses", version = 1, extends = null,
        viewBudgetHDeg = 60.0, viewBudgetVDeg = 35.0, maxCards = 2,
        minTargetDeg = 2.0, minTargetGapDeg = 0.5, minTextArcmin = 30.0, minStrokeArcmin = 2.0,
        panelDistanceM = 0.6..2.5, nearReachM = 0.65,
        centralKeepOutDeg = 10.0, belowBandDeg = 10.0..30.0, largePanelFraction = 0.5,
        defaultSlot = XrUiSlot.BELOW,
        allowFullscreen = false, allowOpaque = false, allowWorld = false,
        consequentialConfirm = XrUiConfirm.HOLD,
        levels = XrUiRules.configurable.associateWith { RuleLevel.ERROR } + mapOf(
            XrUiRules.CLAIM_001 to RuleLevel.WARNING,
            XrUiRules.ANCHOR_001 to RuleLevel.WARNING,
        ),
    )

    /**
     * `ImmersiveVR@1`: headsets and immersive apps. Full-view panels, opaque backgrounds and the `world` slot are
     * allowed (on an optical see-through device the intersection turns full-view panels and opaque backgrounds off); at
     * most 6 cards; consequential actions are at least confirmed; an audit sink and a registered name are optional
     * (`V-ACT-003` and `V-ACT-004` warnings). The
     * keep-out rule `V-LAYOUT-002` is off and the target gap rule `V-TGT-002` a warning.
     */
    @JvmField
    public val ImmersiveVR: RuleProfile = RuleProfile(
        id = "ImmersiveVR", version = 1, extends = null,
        viewBudgetHDeg = 100.0, viewBudgetVDeg = 80.0, maxCards = 6,
        minTargetDeg = 1.5, minTargetGapDeg = 0.25, minTextArcmin = 24.0, minStrokeArcmin = 1.5,
        panelDistanceM = 0.5..3.0, nearReachM = 0.7,
        centralKeepOutDeg = 10.0, belowBandDeg = 10.0..30.0, largePanelFraction = 0.5,
        defaultSlot = XrUiSlot.BELOW,
        allowFullscreen = true, allowOpaque = true, allowWorld = true,
        consequentialConfirm = XrUiConfirm.CONFIRM,
        levels = XrUiRules.configurable.associateWith { RuleLevel.ERROR } + mapOf(
            XrUiRules.ACT_003 to RuleLevel.WARNING,
            XrUiRules.ACT_004 to RuleLevel.WARNING,
            XrUiRules.LAYOUT_002 to RuleLevel.OFF,
            XrUiRules.TGT_002 to RuleLevel.WARNING,
            XrUiRules.CLAIM_001 to RuleLevel.WARNING,
            XrUiRules.ANCHOR_001 to RuleLevel.WARNING,
        ),
    )

    /**
     * `MixedRealityGame@1`: games that mix the scene with the room (video passthrough). UI in the scene (the `world`
     * slot) and opaque backgrounds are allowed, full-view panels are not, and cards in the view keep out of the 10
     * degree keep-out at the centre of view (`V-LAYOUT-002` an error), so the player can see the way; at most 4 cards;
     * consequential actions are at least confirmed; an audit sink is optional (`V-ACT-003` a warning). Its comfort
     * values are those of [ImmersiveVR].
     */
    @JvmField
    public val MixedRealityGame: RuleProfile = mixedRealityGame()

    /** Every built-in profile. */
    @JvmField
    public val all: List<RuleProfile> = listOf(IndustrialGlasses, ImmersiveVR, MixedRealityGame)

    /** The built-in profile named [name] (`id@version`), or null. */
    @JvmStatic
    public fun byName(name: String): RuleProfile? = all.firstOrNull { it.name == name }
}

/** The JSON form of rule profiles, `datamesh-xr-rules/1.0`. */
internal object RuleProfileJson {
    const val SCHEMA = "datamesh-xr-rules/1.0"
    private val ID = Regex("[A-Za-z][A-Za-z0-9]{0,63}")
    private val KEYS = listOf(
        "schema", "id", "version", "extends", "viewBudgetHDeg", "viewBudgetVDeg", "maxCards", "minTargetDeg",
        "minTargetGapDeg", "minTextArcmin", "minStrokeArcmin", "panelDistanceM", "nearReachM", "centralKeepOutDeg",
        "belowBandDeg", "largePanelFraction", "defaultSlot", "allowFullscreen", "allowOpaque", "allowWorld",
        "consequentialConfirm", "rules",
    )

    fun write(p: RuleProfile): String {
        val m = LinkedHashMap<String, Any?>()
        m["schema"] = SCHEMA
        m["id"] = p.id
        m["version"] = p.version.toDouble()
        if (p.extends != null) m["extends"] = p.extends
        m["viewBudgetHDeg"] = p.viewBudgetHDeg
        m["viewBudgetVDeg"] = p.viewBudgetVDeg
        m["maxCards"] = p.maxCards.toDouble()
        m["minTargetDeg"] = p.minTargetDeg
        m["minTargetGapDeg"] = p.minTargetGapDeg
        m["minTextArcmin"] = p.minTextArcmin
        m["minStrokeArcmin"] = p.minStrokeArcmin
        m["panelDistanceM"] = listOf(p.panelDistanceM.start, p.panelDistanceM.endInclusive)
        m["nearReachM"] = p.nearReachM
        m["centralKeepOutDeg"] = p.centralKeepOutDeg
        m["belowBandDeg"] = listOf(p.belowBandDeg.start, p.belowBandDeg.endInclusive)
        m["largePanelFraction"] = p.largePanelFraction
        m["defaultSlot"] = p.defaultSlot.json
        m["allowFullscreen"] = p.allowFullscreen
        m["allowOpaque"] = p.allowOpaque
        m["allowWorld"] = p.allowWorld
        m["consequentialConfirm"] = p.consequentialConfirm.json
        m["rules"] = XrUiRules.configurable.associateWith { p.levelOf(it).json }
        return StringBuilder().also { StrictJson.write(it, m) }.toString()
    }

    fun read(text: String, bases: Collection<RuleProfile>): RuleProfile {
        val json = try {
            StrictJson.read(text, 8).first
        } catch (e: JsonError) {
            throw IllegalArgumentException("rule profile: ${e.message} at ${e.line}:${e.column}")
        }
        val o = json as? Map<*, *> ?: bad("not a JSON object")
        for (k in o.keys) if (k !in KEYS) bad("unknown key \"$k\"")
        if (o["schema"] != SCHEMA) bad("\"schema\" must be \"$SCHEMA\"")
        val id = o["id"] as? String ?: bad("\"id\" must be a string")
        if (!ID.matches(id)) bad("\"id\" must be a letter, then letters and digits (at most 64)")
        if (RuleProfiles.all.any { it.id == id }) bad("\"$id\" is a built-in profile; a custom profile needs its own name")
        val version = int(o, "version") ?: bad("\"version\" is required")
        if (version < 1) bad("\"version\" must be 1 or more")
        val extendsName = o["extends"]?.let { it as? String ?: bad("\"extends\" must be a string") }
        val base = extendsName?.let { n -> bases.firstOrNull { it.name == n } ?: bad("\"extends\": no profile named \"$n\"") }

        fun <T> need(key: String, read: (Map<*, *>, String) -> T?, fromBase: (RuleProfile) -> T): T =
            read(o, key) ?: base?.let(fromBase) ?: bad("\"$key\" is required without \"extends\"")

        val levels = HashMap<String, RuleLevel>()
        for (r in XrUiRules.configurable) base?.let { levels[r] = it.levelOf(r) }
        val rules = o["rules"]?.let { it as? Map<*, *> ?: bad("\"rules\" must be an object") } ?: emptyMap<String, Any?>()
        for ((k, v) in rules) {
            val rule = k as String
            if (rule in XrUiRules.fixed) bad("\"rules\": $rule is always an error and cannot be changed")
            if (rule !in XrUiRules.configurable) bad("\"rules\": unknown rule \"$rule\"; the rule set is closed")
            val level = RuleLevel.entries.firstOrNull { it.json == v } ?: bad("\"rules\".$rule must be error, warning or off")
            if (rule == XrUiRules.CLAIM_001 && level == RuleLevel.ERROR) bad("\"rules\": ${XrUiRules.CLAIM_001} is a heuristic: warning or off")
            if (rule == XrUiRules.ANCHOR_001 && level == RuleLevel.ERROR) bad("\"rules\": ${XrUiRules.ANCHOR_001} is a reminder: warning or off")
            levels[rule] = level
        }
        // V-ACT-004 came after the profile format: a profile without "extends" that leaves it out gets an error.
        if (XrUiRules.ACT_004 !in levels) levels[XrUiRules.ACT_004] = RuleLevel.ERROR
        // So did V-ANCHOR-001, which is never an error: a warning.
        if (XrUiRules.ANCHOR_001 !in levels) levels[XrUiRules.ANCHOR_001] = RuleLevel.WARNING
        for (r in XrUiRules.configurable) if (r !in levels) bad("\"rules\".$r is required without \"extends\"")

        val p = RuleProfile(
            id = id, version = version, extends = extendsName,
            viewBudgetHDeg = need("viewBudgetHDeg", ::positive) { it.viewBudgetHDeg },
            viewBudgetVDeg = need("viewBudgetVDeg", ::positive) { it.viewBudgetVDeg },
            maxCards = need("maxCards", ::int) { it.maxCards },
            minTargetDeg = need("minTargetDeg", ::positive) { it.minTargetDeg },
            minTargetGapDeg = need("minTargetGapDeg", ::notNegative) { it.minTargetGapDeg },
            minTextArcmin = need("minTextArcmin", ::positive) { it.minTextArcmin },
            minStrokeArcmin = need("minStrokeArcmin", ::positive) { it.minStrokeArcmin },
            panelDistanceM = need("panelDistanceM", ::range) { it.panelDistanceM },
            nearReachM = need("nearReachM", ::positive) { it.nearReachM },
            centralKeepOutDeg = need("centralKeepOutDeg", ::notNegative) { it.centralKeepOutDeg },
            belowBandDeg = need("belowBandDeg", ::range) { it.belowBandDeg },
            largePanelFraction = need("largePanelFraction", ::positive) { it.largePanelFraction },
            defaultSlot = need("defaultSlot", { m, k -> enumValue(m, k, XrUiSlot.entries) { it.json } }) { it.defaultSlot },
            allowFullscreen = need("allowFullscreen", ::bool) { it.allowFullscreen },
            allowOpaque = need("allowOpaque", ::bool) { it.allowOpaque },
            allowWorld = need("allowWorld", ::bool) { it.allowWorld },
            consequentialConfirm = need("consequentialConfirm", { m, k -> enumValue(m, k, XrUiConfirm.entries) { it.json } }) {
                it.consequentialConfirm
            },
            levels = levels,
        )
        if (p.maxCards < 1) bad("\"maxCards\" must be 1 or more")
        if (p.largePanelFraction > 1.0) bad("\"largePanelFraction\" must be at most 1")
        if (p.consequentialConfirm == XrUiConfirm.NONE) bad("\"consequentialConfirm\" must be confirm or hold")
        if (p.defaultSlot == XrUiSlot.BESIDE_ANCHOR) bad("\"defaultSlot\" cannot be beside-anchor: a card there names its anchor")
        return p
    }

    private fun bad(message: String): Nothing = throw IllegalArgumentException("rule profile: $message")

    private fun number(o: Map<*, *>, key: String): Double? {
        val v = o[key] ?: return null
        return v as? Double ?: bad("\"$key\" must be a number")
    }

    private fun positive(o: Map<*, *>, key: String): Double? =
        number(o, key)?.also { if (!(it > 0.0)) bad("\"$key\" must be positive") }

    private fun notNegative(o: Map<*, *>, key: String): Double? =
        number(o, key)?.also { if (it < 0.0) bad("\"$key\" must not be negative") }

    private fun int(o: Map<*, *>, key: String): Int? {
        val d = number(o, key) ?: return null
        if (d != Math.floor(d) || d > 1_000_000) bad("\"$key\" must be a whole number")
        return d.toInt()
    }

    private fun bool(o: Map<*, *>, key: String): Boolean? {
        val v = o[key] ?: return null
        return v as? Boolean ?: bad("\"$key\" must be true or false")
    }

    private fun range(o: Map<*, *>, key: String): ClosedFloatingPointRange<Double>? {
        val v = o[key] ?: return null
        val l = v as? List<*> ?: bad("\"$key\" must be [min, max]")
        val a = l.getOrNull(0) as? Double
        val b = l.getOrNull(1) as? Double
        if (l.size != 2 || a == null || b == null || a < 0.0 || a > b) bad("\"$key\" must be [min, max] with 0 <= min <= max")
        return a..b
    }

    private fun <E> enumValue(o: Map<*, *>, key: String, values: List<E>, json: (E) -> String): E? {
        val v = o[key] ?: return null
        return values.firstOrNull { json(it) == v } ?: bad("\"$key\": not one of ${values.joinToString { json(it) }}")
    }
}
