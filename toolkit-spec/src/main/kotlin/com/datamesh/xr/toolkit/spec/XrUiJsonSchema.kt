// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

/*
 * The JSON Schema (draft 2020-12) of a UI description, built from the format's own enums and limits. With no actions
 * and no catalog it is the published schema, docs/spec/ui.schema.json (a test keeps the two equal); XrToolSchema
 * narrows it to the app's registered actions and the catalog's kit nodes.
 */
internal object XrUiJsonSchema {
    private const val ID = "[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}"
    private const val KIT_NAME = "[a-z][a-z0-9-]{0,31}"
    private const val VERSION = "(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})"
    private const val KIT_NODE_TYPE = "^$KIT_NAME\\.[a-z][A-Za-z0-9]{0,31}$"

    /** The core node types with their `$defs` names and descriptions, in the order of docs/spec/ui.md. */
    internal val CORE: List<Triple<String, String, String>> = listOf(
        Triple("card", "card", "A small card. Everything visible sits on a card. Cards do not nest; slot says where it goes (the rule profile's default slot without one), and beside-anchor needs an anchor"),
        Triple("row", "row", "Children side by side"),
        Triple("column", "column", "Children one above the other"),
        Triple("text", "textNode", "Plain text (never Markdown or HTML); role title, body (default) or caption. The text may hold {data:<id>} placeholders"),
        Triple("value", "value", "A label, a value bound to a data ID and an optional unit; the app's data source supplies the value and its status"),
        Triple("status", "status", "A status dot (normal, warning or alarm) and a line of text, which may hold placeholders"),
        Triple("icon", "iconNode", "An icon from the format's icon set; a label makes it readable by screen readers"),
        Triple("button", "button", "A button for a registered action. Its label is also its voice phrase. confirm may ask for a stronger confirmation than the registered one, never a weaker one. A button whose action needs a confirmation shows the action's registered name beside it and in its confirmation prompts: label it to match that name"),
        Triple("toggle", "toggle", "A switch for an on/off action. Its label is also its voice phrase; bind is the current state"),
        Triple("list", "list", "A scrolling, focusable list of text, value and button nodes"),
        Triple("hint", "hint", "A \"say X\" hint on one line; its text may hold placeholders"),
        Triple("divider", "divider", "A divider line"),
    )

    private fun o(vararg pairs: Pair<String, Any?>): LinkedHashMap<String, Any?> = linkedMapOf(*pairs)

    private fun ref(name: String) = o("\$ref" to "#/\$defs/$name")

    private fun node(type: String, description: String, vararg properties: Pair<String, Any?>, required: List<String>) = o(
        "description" to description,
        "type" to "object",
        "properties" to o("type" to o("const" to type), *properties),
        "required" to listOf("type") + required,
        "additionalProperties" to false,
    )

    private fun children(item: String) = o("type" to "array", "minItems" to 1, "items" to ref(item))

    private fun coreRefs(except: String? = null): List<Any?> =
        CORE.map { it.second }.filter { it != "card" && it != except }.map { ref(it) }

    private fun kitShape(description: String, fallbacks: List<Any?>) = o(
        "description" to description,
        "type" to "object",
        "properties" to o(
            "type" to o("type" to "string", "pattern" to KIT_NODE_TYPE),
            "bind" to ref("data"),
            "action" to ref("action"),
            "fallback" to o("oneOf" to fallbacks),
        ),
        "required" to listOf("type"),
        "additionalProperties" to ref("kitValue"),
    )

    /**
     * The schema. [actions] null allows any action ID (the published schema); otherwise only those. [catalog] null
     * allows any kit node (the published schema); otherwise a kit node is one of the catalog's nodes, or of another kit
     * with a `fallback` (a kit node whose kit is not installed shows its fallback, and needs one: `V-KIT-001`).
     */
    fun build(actions: List<String>?, catalog: XrNodeCatalog?): LinkedHashMap<String, Any?> {
        val desc = CORE.associate { it.first to it.third }
        val kitTypes = catalog?.kits?.flatMap { k -> k.nodes.map { it.type } }.orEmpty()
        val defs = o(
            "id" to o("type" to "string", "pattern" to "^$ID$"),
            "data" to o("type" to "string", "pattern" to "^data:$ID$"),
            "action" to if (actions == null) {
                o("description" to "An action ID the app registered", "\$ref" to "#/\$defs/id")
            } else if (actions.isEmpty()) {
                o("description" to "No action is registered: a view cannot name one", "not" to o())
            } else {
                o("description" to "One of the actions the app registered (see the export's actions)", "enum" to actions)
            },
            "string" to o(
                "type" to "string", "minLength" to 1, "maxLength" to XrUiFormat.MAX_TEXT,
                "pattern" to "^[^\\u0000-\\u0009\\u000B-\\u001F\\u007F]*$",
            ),
            "label" to o("allOf" to listOf(ref("string"), o("pattern" to "^[^{]*$"), o("pattern" to "\\S"))),
            "text" to o(
                "allOf" to listOf(ref("string"), o("pattern" to "^([^{]|\\{data:$ID\\})*$"), o("pattern" to "\\S")),
            ),
            "iconName" to o("enum" to XrUiIcons.names),
            "anchor" to o(
                "type" to "object",
                "properties" to o(
                    "id" to ref("id"),
                    "entity" to o("type" to "string", "pattern" to "^entity:$ID$"),
                    "highlight" to o("enum" to XrUiHighlight.entries.map { it.json }),
                    "offscreen" to o("enum" to XrUiOffscreen.entries.map { it.json }),
                ),
                "required" to listOf("id", "entity"),
                "additionalProperties" to false,
            ),
            "card" to node(
                "card", desc.getValue("card"),
                "slot" to o("enum" to XrUiSlot.entries.map { it.json }),
                "anchor" to ref("id"),
                "children" to children("content"),
                required = listOf("children"),
            ).also {
                it["if"] = o("properties" to o("slot" to o("const" to XrUiSlot.BESIDE_ANCHOR.json)), "required" to listOf("slot"))
                it["then"] = o("required" to listOf("anchor"))
            },
            "rootColumn" to node("column", "The root column: its children are cards and kit nodes", "children" to children("rootChild"), required = listOf("children")),
            "rootChild" to o("oneOf" to listOf(ref("card"), ref(if (catalog == null) "rootKitNode" else "otherRootKitNode")) + kitTypes.map { ref("rootKit:$it") }),
            "content" to o("oneOf" to coreRefs() + ref(if (catalog == null) "kitNode" else "otherKitNode") + kitTypes.map { ref("kit:$it") }),
            "listItem" to o("oneOf" to listOf(ref("textNode"), ref("value"), ref("button"))),
            "row" to node("row", desc.getValue("row"), "children" to children("content"), required = listOf("children")),
            "column" to node("column", desc.getValue("column"), "children" to children("content"), required = listOf("children")),
            "textNode" to node("text", desc.getValue("text"), "role" to o("enum" to XrUiTextRole.entries.map { it.json }), "text" to ref("text"), required = listOf("text")),
            "value" to node("value", desc.getValue("value"), "label" to ref("label"), "bind" to ref("data"), "unit" to ref("label"), required = listOf("label", "bind")),
            "status" to node("status", desc.getValue("status"), "level" to o("enum" to XrUiLevel.entries.map { it.json }), "text" to ref("text"), required = listOf("level", "text")),
            "iconNode" to node("icon", desc.getValue("icon"), "name" to ref("iconName"), "label" to ref("label"), required = listOf("name")),
            "button" to node(
                "button", desc.getValue("button"),
                "label" to ref("label"), "action" to ref("action"),
                "confirm" to o("enum" to XrUiConfirm.entries.map { it.json }), "icon" to ref("iconName"),
                required = listOf("label", "action"),
            ),
            "toggle" to node("toggle", desc.getValue("toggle"), "label" to ref("label"), "action" to ref("action"), "bind" to ref("data"), required = listOf("label", "action")),
            "list" to node("list", desc.getValue("list"), "children" to children("listItem"), required = listOf("children")),
            "hint" to node("hint", desc.getValue("hint"), "text" to ref("text"), required = listOf("text")),
            "divider" to node("divider", desc.getValue("divider"), required = emptyList()),
            "kitNode" to kitShape(
                "A node of a kit (<kit>.<node>), whose kit is listed in kits. Its fallback is a core node, shown where the kit is not installed",
                coreRefs(),
            ),
            "rootKitNode" to kitShape("A kit node as a child of the root column; its fallback may be a card", coreRefs() + ref("card")),
            "kitValue" to o(
                "anyOf" to listOf(
                    o("type" to listOf("number", "boolean", "null")),
                    o("type" to "string", "maxLength" to XrUiFormat.MAX_TEXT),
                    o("type" to "array", "items" to ref("kitValue")),
                    o("type" to "object", "additionalProperties" to ref("kitValue")),
                ),
            ),
        )
        if (catalog != null) {
            val other = o("required" to listOf("fallback"))
            if (kitTypes.isNotEmpty()) other["properties"] = o("type" to o("not" to o("enum" to kitTypes)))
            defs["otherKitNode"] = o(
                "description" to "A node of a kit that is not in the catalog: it shows its fallback, so it must have one",
                "allOf" to listOf(ref("kitNode"), other),
            )
            defs["otherRootKitNode"] = o(
                "description" to "A root column child of a kit that is not in the catalog: it must have a fallback",
                "allOf" to listOf(ref("rootKitNode"), other),
            )
            for (kit in catalog.kits) for (n in kit.nodes) {
                val own = n.schemaMap()
                for ((prefix, shape) in listOf("kit:" to "kitNode", "rootKit:" to "rootKitNode")) {
                    defs[prefix + n.type] = o(
                        "description" to "${n.description} (kit ${kit.kit})",
                        "allOf" to listOf(ref(shape), o("properties" to o("type" to o("const" to n.type))), own),
                    )
                }
            }
        }
        val top = o(
            "type" to "object",
            "properties" to o(
                "schema" to o("const" to XrUiFormat.SCHEMA),
                "kits" to o("type" to "array", "items" to o("type" to "string", "pattern" to "^$KIT_NAME/$VERSION$")),
                "id" to ref("id"),
                "anchors" to o("type" to "array", "items" to ref("anchor")),
                "root" to o("oneOf" to listOf(ref("card"), ref("rootColumn"))),
                "voice" to o(
                    "type" to "array",
                    "items" to o(
                        "type" to "object",
                        "properties" to o("phrase" to ref("label"), "action" to ref("action")),
                        "required" to listOf("phrase", "action"),
                        "additionalProperties" to false,
                    ),
                ),
            ),
            "required" to listOf("schema", "id", "root"),
            "additionalProperties" to false,
        )
        val head = o(
            "\$schema" to "https://json-schema.org/draft/2020-12/schema",
            "\$id" to "https://datameshai.github.io/datamesh-xr-toolkit/spec/ui.schema.json",
            "title" to "DataMesh XR UI description, format ${XrUiFormat.SCHEMA}",
            "description" to "The structure of a UI description (docs/spec/ui.md). The parser checks more than this schema can: the limits on depth and node count, declared anchors and kits, and code points of text. A description of a newer minor version is checked by that version's schema.",
        )
        return if (actions == null && catalog == null) {
            o(*head.entries.map { it.key to it.value }.toTypedArray(), *top.entries.map { it.key to it.value }.toTypedArray(), "\$defs" to defs)
        } else {
            o("description" to head["description"], *top.entries.map { it.key to it.value }.toTypedArray(), "\$defs" to defs)
        }
    }
}

/**
 * Writes JSON with two-space indentation, as Python's `json.dumps(value, indent=2)` does (non-ASCII escaped as
 * `\uXXXX`), so generated files diff cleanly. Maps keep their key order; whole numbers are written without a point.
 */
internal object PrettyJson {
    fun write(value: Any?): String = StringBuilder().also { write(it, value, 0) }.append('\n').toString()

    private fun write(out: StringBuilder, v: Any?, indent: Int) {
        when (v) {
            null -> out.append("null")
            is Boolean -> out.append(v)
            is Int -> out.append(v)
            is Long -> out.append(v)
            is Number -> {
                val d = v.toDouble()
                require(!d.isNaN() && !d.isInfinite()) { "JSON has no NaN or infinity" }
                if (d == Math.rint(d) && Math.abs(d) < 9.007199254740992E15) out.append(d.toLong()) else out.append(d.toString())
            }
            is String -> string(out, v)
            is Map<*, *> -> if (v.isEmpty()) out.append("{}") else {
                out.append("{\n")
                var first = true
                for ((k, x) in v) {
                    if (!first) out.append(",\n")
                    first = false
                    pad(out, indent + 2)
                    string(out, k as String)
                    out.append(": ")
                    write(out, x, indent + 2)
                }
                out.append('\n')
                pad(out, indent)
                out.append('}')
            }
            is List<*> -> if (v.isEmpty()) out.append("[]") else {
                out.append("[\n")
                v.forEachIndexed { n, x ->
                    if (n > 0) out.append(",\n")
                    pad(out, indent + 2)
                    write(out, x, indent + 2)
                }
                out.append('\n')
                pad(out, indent)
                out.append(']')
            }
            else -> throw IllegalArgumentException("not a JSON value: ${v::class.java.name}")
        }
    }

    private fun pad(out: StringBuilder, n: Int) {
        repeat(n) { out.append(' ') }
    }

    private fun string(out: StringBuilder, s: String) {
        out.append('"')
        for (c in s) {
            when {
                c == '"' -> out.append("\\\"")
                c == '\\' -> out.append("\\\\")
                c == '\n' -> out.append("\\n")
                c == '\r' -> out.append("\\r")
                c == '\t' -> out.append("\\t")
                c.code < 0x20 || c.code >= 0x7F -> out.append("\\u%04x".format(c.code))
                else -> out.append(c)
            }
        }
        out.append('"')
    }
}
