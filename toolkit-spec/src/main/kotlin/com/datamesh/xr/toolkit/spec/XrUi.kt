// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

/**
 * Builds UI descriptions in Kotlin. JSON is the format; this is only a typed way to write the same JSON. [doc] writes
 * the canonical JSON and parses it again, so a built description passes exactly the checks a parsed one does, and
 * `XrUi.doc(...).toJson()` is what an app would send or store.
 *
 * IDs are passed without their prefixes: `data = "pump.temp"` is written `"bind": "data:pump.temp"`, and
 * `entity = "pump"` is written `"entity": "entity:pump"`.
 *
 * ```kotlin
 * val view = XrUi.doc(
 *     id = "pump.overview",
 *     anchors = listOf(XrUi.anchor("a1", entity = "pump-b", highlight = XrUiHighlight.OUTLINE)),
 *     root = XrUi.card(
 *         XrUi.status(XrUiLevel.ALARM, "Pump B temperature high"),
 *         XrUi.value("Outlet temperature", data = "pump-b.temp", unit = "°C"),
 *         XrUi.row(XrUi.button("Sensor location", action = "view.sensor")),
 *         slot = XrUiSlot.BELOW, anchor = "a1",
 *     ),
 * )
 * ```
 */
public object XrUi {
    /**
     * A description of format [XrUiFormat.SCHEMA]. Throws [XrUiException] when it breaks a rule of the format (a text
     * too long, a card inside a card, an undeclared anchor, ...).
     */
    @JvmStatic
    public fun doc(
        id: String,
        root: XrUiNode,
        kits: List<XrUiKit> = emptyList(),
        anchors: List<XrUiAnchor> = emptyList(),
        voice: List<XrUiVoiceAlias> = emptyList(),
    ): XrUiDoc {
        val draft = XrUiDoc(XrUiVersion(XrUiFormat.MAJOR, XrUiFormat.MINOR), kits, id, anchors, root, voice)
        return XrUiDoc.parse(draft.toJson()).orThrow()
    }

    /** A kit reference, written `"<name>/<major>.<minor>"`. */
    @JvmStatic
    public fun kit(name: String, major: Int, minor: Int): XrUiKit = XrUiKit(name, XrUiVersion(major, minor))

    /** An anchor to the entity [entity] (without `entity:`). */
    @JvmStatic
    public fun anchor(
        id: String,
        entity: String,
        highlight: XrUiHighlight = XrUiHighlight.NONE,
        offscreen: XrUiOffscreen = XrUiOffscreen.NONE,
    ): XrUiAnchor = XrUiAnchor(id, entity, highlight, offscreen)

    /** An extra voice [phrase] for [action]. */
    @JvmStatic
    public fun voice(phrase: String, action: String): XrUiVoiceAlias = XrUiVoiceAlias(phrase, action)

    /** A card; [slot] null for the profile's default slot, [anchor] an anchor ID or null. */
    @JvmStatic
    public fun card(vararg children: XrUiNode, slot: XrUiSlot? = null, anchor: String? = null): XrUiCard =
        XrUiCard(slot, anchor, children.toList())

    /** A row. */
    @JvmStatic
    public fun row(vararg children: XrUiNode): XrUiRow = XrUiRow(children.toList())

    /** A column. */
    @JvmStatic
    public fun column(vararg children: XrUiNode): XrUiColumn = XrUiColumn(children.toList())

    /** Text with a [role]. */
    @JvmStatic
    public fun text(text: String, role: XrUiTextRole = XrUiTextRole.BODY): XrUiText = XrUiText(role, text)

    /** A value bound to [data] (without `data:`). */
    @JvmStatic
    public fun value(label: String, data: String, unit: String? = null): XrUiValue = XrUiValue(label, data, unit)

    /** A status line. */
    @JvmStatic
    public fun status(level: XrUiLevel, text: String): XrUiStatus = XrUiStatus(level, text)

    /** An icon from [XrUiIcons.names]; [label] for screen readers, or null for decoration. */
    @JvmStatic
    public fun icon(name: String, label: String? = null): XrUiIcon = XrUiIcon(name, label)

    /** A button for [action]; [confirm] null for the action's registered level. */
    @JvmStatic
    public fun button(label: String, action: String, confirm: XrUiConfirm? = null, icon: String? = null): XrUiButton =
        XrUiButton(label, action, confirm, icon)

    /** A toggle for [action]; [data] (without `data:`) holds its state, or null when the app keeps it. */
    @JvmStatic
    public fun toggle(label: String, action: String, data: String? = null): XrUiToggle = XrUiToggle(label, action, data)

    /** A list of [items]: text, value or button nodes. */
    @JvmStatic
    public fun list(vararg items: XrUiNode): XrUiList = XrUiList(items.toList())

    /** A "say X" hint. */
    @JvmStatic
    public fun hint(text: String): XrUiHint = XrUiHint(text)

    /** A divider. */
    @JvmStatic
    public fun divider(): XrUiDivider = XrUiDivider()

    /**
     * A kit node of [type] (`<kit>.<node>`, the kit listed in the description's kits) with its [properties] (JSON
     * values: strings, numbers, booleans, null, lists and string-keyed maps) and a core node to show without the kit.
     */
    @JvmStatic
    public fun kitNode(type: String, properties: Map<String, Any?>, fallback: XrUiNode?): XrUiKitNode {
        for (k in properties.keys) require(k != "type" && k != "fallback") { "\"$k\" is not a kit property" }
        return XrUiKitNode(type, LinkedHashMap(properties), fallback)
    }
}
