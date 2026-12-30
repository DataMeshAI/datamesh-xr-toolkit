// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

/**
 * A UI description: one view, as an AI or an app writes it in the format `datamesh-xr-ui/1.0` (docs/spec/ui.md).
 *
 * Get one from [parse] (JSON text or bytes) or build one with [XrUi.doc]. Every instance has passed the parser's
 * checks: the size limits, the closed node set and where each node may appear, the syntax of every ID, binding and
 * placeholder, and the anchors that cards name. Whether its actions and data exist, and whether it suits a device, is
 * for the validator to decide.
 *
 * Two descriptions are equal when their canonical JSON ([toJson]) is equal. Not for per-frame use.
 *
 * @property version the format version the description declares (`schema`); its major version is always 1.
 * @property kits the kits it uses (`kits`), in order.
 * @property id the view's ID (`id`).
 * @property anchors the entities it is anchored to (`anchors`), in order; empty when none.
 * @property root the node tree (`root`): an [XrUiCard] or an [XrUiColumn] of cards and kit nodes.
 * @property voice extra voice phrases for actions (`voice`), in order; empty when none.
 */
public class XrUiDoc internal constructor(
    public val version: XrUiVersion,
    public val kits: List<XrUiKit>,
    public val id: String,
    public val anchors: List<XrUiAnchor>,
    public val root: XrUiNode,
    public val voice: List<XrUiVoiceAlias>,
) {
    /** The canonical JSON of this description (docs/spec/ui.md, "Canonical form"): compact, fixed key order. */
    public fun toJson(): String = XrUiWriter.doc(this)

    /**
     * The action IDs the description uses, in document order without repeats: buttons, toggles, voice aliases and the
     * `action` property of kit nodes (fallbacks included).
     */
    public fun actionIds(): List<String> = XrUiRefs.actions(this)

    /**
     * The data IDs the description uses, in document order without repeats: `bind` fields, `{data:<id>}` placeholders
     * in text, and the `bind` property of kit nodes (fallbacks included).
     */
    public fun dataIds(): List<String> = XrUiRefs.data(this)

    override fun equals(other: Any?): Boolean = other is XrUiDoc && other.toJson() == toJson()

    override fun hashCode(): Int = toJson().hashCode()

    override fun toString(): String = toJson()

    public companion object {
        /** Parses a description from JSON [text]. Never throws for bad input: the result lists the problems. */
        @JvmStatic
        public fun parse(text: String): XrUiParseResult = XrUiParser.parse(text)

        /** Parses a description from UTF-8 [bytes], refusing malformed UTF-8. Never throws for bad input. */
        @JvmStatic
        public fun parse(bytes: ByteArray): XrUiParseResult = XrUiParser.parse(bytes)
    }
}

/**
 * A format or kit version, `major.minor`. A reader accepts a newer minor version of its major version (it ignores the
 * fields it does not know, with a warning) and refuses a different major version.
 *
 * @property major the major version.
 * @property minor the minor version.
 */
public class XrUiVersion(public val major: Int, public val minor: Int) {
    init {
        require(major >= 0 && minor >= 0) { "versions are not negative" }
    }

    override fun equals(other: Any?): Boolean = other is XrUiVersion && other.major == major && other.minor == minor

    override fun hashCode(): Int = major * 31 + minor

    /** `major.minor`, for example `1.0`. */
    override fun toString(): String = "$major.$minor"
}

/**
 * A kit the description uses, written `"<name>/<major>.<minor>"` in `kits`. Nodes of the kit have types
 * `<name>.<node>`.
 *
 * @property name the kit's name, for example `industrial`.
 * @property version the kit version the description was written for.
 */
public class XrUiKit internal constructor(public val name: String, public val version: XrUiVersion) {
    override fun equals(other: Any?): Boolean = other is XrUiKit && other.name == name && other.version == version

    override fun hashCode(): Int = name.hashCode() * 31 + version.hashCode()

    /** `name/major.minor`, as in the JSON. */
    override fun toString(): String = "$name/$version"
}

/**
 * An entity the view is anchored to: the app's locator turns [entityId] into a pose. Cards name an anchor by [id].
 *
 * @property id the anchor's ID within the description.
 * @property entityId the opaque entity ID, without the `entity:` prefix it has in the JSON.
 * @property highlight how the entity itself is marked.
 * @property offscreen what shows the way when the entity is out of view.
 */
public class XrUiAnchor internal constructor(
    public val id: String,
    public val entityId: String,
    public val highlight: XrUiHighlight,
    public val offscreen: XrUiOffscreen,
) {
    override fun equals(other: Any?): Boolean =
        other is XrUiAnchor && other.id == id && other.entityId == entityId && other.highlight == highlight &&
            other.offscreen == offscreen

    override fun hashCode(): Int = id.hashCode() * 31 + entityId.hashCode()

    override fun toString(): String = "XrUiAnchor($id, entity:$entityId)"
}

/**
 * An extra voice phrase for an action, besides the labels of the buttons and toggles that use it.
 *
 * @property phrase what the wearer says.
 * @property actionId the action it invokes.
 */
public class XrUiVoiceAlias internal constructor(public val phrase: String, public val actionId: String) {
    override fun equals(other: Any?): Boolean = other is XrUiVoiceAlias && other.phrase == phrase && other.actionId == actionId

    override fun hashCode(): Int = phrase.hashCode() * 31 + actionId.hashCode()

    override fun toString(): String = "XrUiVoiceAlias(\"$phrase\" -> $actionId)"
}

/** How an anchored entity itself is marked (`anchors[].highlight`). The default is [NONE]. */
public enum class XrUiHighlight(
    /** The value in the JSON. */
    public val json: String,
) {
    /** Not marked. */
    NONE("none"),

    /** An outline around the entity. */
    OUTLINE("outline"),

    /** A glow on the entity. */
    GLOW("glow"),
}

/** What shows the way to an anchored entity out of view (`anchors[].offscreen`). The default is [NONE]. */
public enum class XrUiOffscreen(
    /** The value in the JSON. */
    public val json: String,
) {
    /** Nothing. */
    NONE("none"),

    /** An arrow at the edge of the view. */
    ARROW("arrow"),
}

/**
 * Where a card goes (`card.slot`). The renderer works out the pose from the effective layout limits: a description
 * never holds coordinates, distances or angles. A card without a slot goes to the rule profile's default slot.
 */
public enum class XrUiSlot(
    /** The value in the JSON. */
    public val json: String,
) {
    /** A band below the centre of view. */
    BELOW("below"),

    /** Beside the card's anchored entity (the card must name an `anchor`). */
    BESIDE_ANCHOR("beside-anchor"),

    /** The hand menu. */
    HAND("hand"),

    /** The fixed command bar. */
    DOCK("dock"),

    /** In the scene, where the rule profile allows it. */
    WORLD("world"),
}

/** The role of a [XrUiText]: the theme and the profile set the size, a description cannot. The default is [BODY]. */
public enum class XrUiTextRole(
    /** The value in the JSON. */
    public val json: String,
) {
    /** A card's title. */
    TITLE("title"),

    /** Body text. */
    BODY("body"),

    /** A small note. */
    CAPTION("caption"),
}

/** A status level ([XrUiStatus.level]). */
public enum class XrUiLevel(
    /** The value in the JSON. */
    public val json: String,
) {
    /** Normal. */
    NORMAL("normal"),

    /** Needs attention. */
    WARNING("warning"),

    /** An alarm. */
    ALARM("alarm"),
}

/**
 * The confirmation a button asks for (`button.confirm`). The app registers each action with its own level; a
 * description may ask for a stronger one, never a weaker one (the validator checks this).
 */
public enum class XrUiConfirm(
    /** The value in the JSON. */
    public val json: String,
) {
    /** No confirmation. */
    NONE("none"),

    /** A confirmation step (a dialog or a spoken "yes"). */
    CONFIRM("confirm"),

    /** Hold to confirm. */
    HOLD("hold"),
}

/**
 * A node of the tree. The core node set is closed: [XrUiCard], [XrUiRow], [XrUiColumn], [XrUiText], [XrUiValue],
 * [XrUiStatus], [XrUiIcon], [XrUiButton], [XrUiToggle], [XrUiList], [XrUiHint] and [XrUiDivider]. Any other type is an
 * [XrUiKitNode]: a node of a kit, or a core node of a newer format version, which carries a [fallback] for renderers that
 * do not know it.
 *
 * Equal when the canonical JSON is equal.
 */
public abstract class XrUiNode internal constructor() {
    /** The node's `type`. */
    public abstract val type: String

    /** The child nodes, in order; empty for leaves. */
    public open val children: List<XrUiNode> get() = emptyList()

    /** A core node to show instead, for a renderer that does not know [type]; null when none. */
    public open val fallback: XrUiNode? get() = null

    /** The canonical JSON of this node. */
    public fun toJson(): String = StringBuilder().also { XrUiWriter.node(it, this) }.toString()

    override fun equals(other: Any?): Boolean = other is XrUiNode && other.toJson() == toJson()

    override fun hashCode(): Int = toJson().hashCode()

    override fun toString(): String = toJson()
}

/**
 * A small card: everything visible sits on a card.
 *
 * @property slot where the card goes; null for the rule profile's default slot.
 * @property anchorId the anchor (an [XrUiAnchor.id]) the card belongs to; required for [XrUiSlot.BESIDE_ANCHOR].
 */
public class XrUiCard internal constructor(
    public val slot: XrUiSlot?,
    public val anchorId: String?,
    override val children: List<XrUiNode>,
) : XrUiNode() {
    override val type: String get() = "card"
}

/** Children side by side. */
public class XrUiRow internal constructor(override val children: List<XrUiNode>) : XrUiNode() {
    override val type: String get() = "row"
}

/**
 * Children one above the other. As the root, a column holds cards and kit nodes (for example 3D content); each child
 * that is not a card is shown as a card in the default slot.
 */
public class XrUiColumn internal constructor(override val children: List<XrUiNode>) : XrUiNode() {
    override val type: String get() = "column"
}

/**
 * Plain text, never Markdown or HTML. It may hold `{data:<id>}` placeholders.
 *
 * @property role the text's role.
 * @property text the text.
 */
public class XrUiText internal constructor(public val role: XrUiTextRole, public val text: String) : XrUiNode() {
    override val type: String get() = "text"
}

/**
 * A label with a bound value and an optional unit. The value, and its status level, come from the app's data source.
 *
 * @property label the label.
 * @property dataId the bound data ID, without the `data:` prefix it has in the JSON (`bind`).
 * @property unit the unit, for example `°C`; null when none.
 */
public class XrUiValue internal constructor(
    public val label: String,
    public val dataId: String,
    public val unit: String?,
) : XrUiNode() {
    override val type: String get() = "value"
}

/**
 * A status dot with a line of text (an alarm, connected, ...). The text may hold `{data:<id>}` placeholders.
 *
 * @property level the status level.
 * @property text the text.
 */
public class XrUiStatus internal constructor(public val level: XrUiLevel, public val text: String) : XrUiNode() {
    override val type: String get() = "status"
}

/**
 * An icon from the closed set [XrUiIcons.names].
 *
 * @property name the icon's name: one of [XrUiIcons.names], or, in a description of a newer minor version, a name this
 * library does not know (a renderer shows no glyph for it).
 * @property label what a screen reader says; null when the icon is decoration.
 */
public class XrUiIcon internal constructor(public val name: String, public val label: String?) : XrUiNode() {
    override val type: String get() = "icon"
}

/**
 * A button for a registered action. Its label is also its voice phrase.
 *
 * @property label the label and voice phrase.
 * @property actionId the action it invokes.
 * @property confirm the confirmation it asks for; null for the action's registered level.
 * @property icon an icon name from [XrUiIcons.names]; null for none.
 */
public class XrUiButton internal constructor(
    public val label: String,
    public val actionId: String,
    public val confirm: XrUiConfirm?,
    public val icon: String?,
) : XrUiNode() {
    override val type: String get() = "button"
}

/**
 * A switch for a registered on/off action. Its label is also its voice phrase.
 *
 * @property label the label and voice phrase.
 * @property actionId the action it invokes with the new state.
 * @property dataId the data ID of the current state (`bind`, without `data:`); null when the app keeps it.
 */
public class XrUiToggle internal constructor(
    public val label: String,
    public val actionId: String,
    public val dataId: String?,
) : XrUiNode() {
    override val type: String get() = "toggle"
}

/** A scrolling, focusable list. Its items ([children]) are [XrUiText], [XrUiValue] or [XrUiButton] nodes. */
public class XrUiList internal constructor(override val children: List<XrUiNode>) : XrUiNode() {
    override val type: String get() = "list"
}

/**
 * A "say X" hint.
 *
 * @property text the hint.
 */
public class XrUiHint internal constructor(public val text: String) : XrUiNode() {
    override val type: String get() = "hint"
}

/** A divider line. */
public class XrUiDivider internal constructor() : XrUiNode() {
    override val type: String get() = "divider"
}

/**
 * A node the core format does not define: a kit's node (type `<kit>.<node>`, the kit listed in `kits`) or a core node of
 * a newer format version. Its properties are kept as they are, for the kit's renderer; a renderer without the kit shows
 * the [fallback].
 *
 * The properties `bind` and `action`, when present, mean what they mean on core nodes: a `data:<id>` binding and an
 * action ID. They are checked and counted in [XrUiDoc.dataIds] and [XrUiDoc.actionIds].
 *
 * @property properties every property except `type` and `fallback`, in key order. Values are [String], [Double],
 * [Boolean], null, [List] or [Map] (string keys), as in the JSON.
 */
public class XrUiKitNode internal constructor(
    override val type: String,
    public val properties: Map<String, Any?>,
    override val fallback: XrUiNode?,
) : XrUiNode() {
    /** The kit's name (the part of [type] before the dot), or null for a core node of a newer version. */
    public val kit: String? get() = type.substringBefore('.', "").ifEmpty { null }
}
