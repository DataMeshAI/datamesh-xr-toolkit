// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import java.util.Collections

/**
 * Reads a description: decoding and size, JSON syntax, then the model checks of docs/spec/ui.md ("Parsing"). The first
 * two stages stop at their first error; the model checks report every problem they find.
 */
internal object XrUiParser {
    private val ID = Regex("[A-Za-z0-9][A-Za-z0-9._:/-]{0,${XrUiFormat.MAX_ID - 1}}")
    private val SCHEMA = Regex("([^/]*)/(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})")
    private val KIT = Regex("([a-z][a-z0-9-]{0,31})/(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})")
    private val TYPE = Regex("([a-z][a-z0-9-]{0,31}\\.)?[a-z][A-Za-z0-9]{0,31}")
    private val PLACEHOLDER = Regex("\\{data:(${ID.pattern})\\}")

    val coreTypes: Set<String> =
        setOf("card", "row", "column", "text", "value", "status", "icon", "button", "toggle", "list", "hint", "divider")

    private val topKeys = setOf("schema", "kits", "id", "anchors", "root", "voice")
    private val anchorKeys = setOf("id", "entity", "highlight", "offscreen")
    private val voiceKeys = setOf("phrase", "action")
    private val nodeKeys = mapOf(
        "card" to setOf("type", "slot", "anchor", "children"),
        "row" to setOf("type", "children"),
        "column" to setOf("type", "children"),
        "text" to setOf("type", "role", "text"),
        "value" to setOf("type", "label", "bind", "unit"),
        "status" to setOf("type", "level", "text"),
        "icon" to setOf("type", "name", "label"),
        "button" to setOf("type", "label", "action", "confirm", "icon"),
        "toggle" to setOf("type", "label", "action", "bind"),
        "list" to setOf("type", "children"),
        "hint" to setOf("type", "text"),
        "divider" to setOf("type"),
    )

    /** Where a node sits, which decides the types it may have. */
    private enum class Place(val describe: String) {
        ROOT("the root"),
        ROOT_COLUMN("a child of the root column"),
        CONTENT("inside a card"),
        LIST("a list item"),
    }

    fun parse(bytes: ByteArray): XrUiParseResult {
        if (bytes.size > XrUiFormat.MAX_BYTES) return tooLarge(bytes.size)
        val text = try { StrictJson.decode(bytes) } catch (e: JsonError) { return single(e) }
        return parseChecked(text)
    }

    fun parse(text: String): XrUiParseResult {
        try { StrictJson.checkSurrogates(text) } catch (e: JsonError) { return single(e) }
        val size = utf8Size(text)
        if (size > XrUiFormat.MAX_BYTES) return tooLarge(size)
        return parseChecked(text)
    }

    private fun utf8Size(text: String): Int {
        var n = 0
        var k = 0
        while (k < text.length) {
            val c = text[k]
            n += when {
                c.code < 0x80 -> 1
                c.code < 0x800 -> 2
                Character.isHighSurrogate(c) -> { k++; 4 }
                else -> 3
            }
            k++
        }
        return n
    }

    private fun tooLarge(size: Int) = XrUiParseResult(
        null,
        listOf(XrUiIssue(XrUiSeverity.ERROR, "limit.size", "", "description is $size bytes, more than ${XrUiFormat.MAX_BYTES}", 0, 0)),
    )

    private fun single(e: JsonError) =
        XrUiParseResult(null, listOf(XrUiIssue(XrUiSeverity.ERROR, e.code, e.path, e.message, e.line, e.column)))

    private fun parseChecked(text: String): XrUiParseResult {
        val (value, offsets) = try { StrictJson.read(text, XrUiFormat.MAX_NESTING) } catch (e: JsonError) { return single(e) }
        return Checker(text, offsets).run(value)
    }

    private class Checker(private val text: String, private val offsets: Map<String, Int>) {
        private val issues = ArrayList<XrUiIssue>()
        private var newer = false
        private var nodes = 0
        private var kits: Set<String> = emptySet()
        private var anchorIds: Set<String> = emptySet()

        private fun issue(severity: XrUiSeverity, code: String, path: String, message: String, at: String = path) {
            val offset = offsets[at] ?: offsets[at.substringBeforeLast('.', "")]
            val (line, column) = if (offset == null) 0 to 0 else StrictJson.lineColumn(text, offset)
            issues += XrUiIssue(severity, code, path, message, line, column)
        }

        private fun error(code: String, path: String, message: String, at: String = path) =
            issue(XrUiSeverity.ERROR, code, path, message, at)

        /** An error for a known minor version, a warning for a newer one. */
        private fun unknownField(path: String, key: String) = issue(
            if (newer) XrUiSeverity.WARNING else XrUiSeverity.ERROR, "field.unknown", path,
            if (newer) "unknown field \"$key\" (ignored: the description is a newer minor version)" else "unknown field \"$key\"",
        )

        private fun child(path: String, key: String) = if (path.isEmpty()) key else "$path.$key"

        private fun typeName(v: Any?): String = when (v) {
            null -> "null"
            is String -> "a string"
            is Double -> "a number"
            is Boolean -> "a boolean"
            is List<*> -> "an array"
            else -> "an object"
        }

        fun run(value: Any?): XrUiParseResult {
            if (value !is Map<*, *>) {
                error("field.type", "", "the description must be a JSON object, not ${typeName(value)}")
                return result(null)
            }
            @Suppress("UNCHECKED_CAST")
            val top = value as Map<String, Any?>
            val version = schema(top) ?: return result(null)
            longStrings(top, "")
            for (key in top.keys) if (key !in topKeys) unknownField(key, key)
            val kitList = kits(top["kits"], "kits" in top)
            val id = id(top, "", "id", required = true)
            val anchors = anchors(top["anchors"], "anchors" in top)
            val voice = voice(top["voice"], "voice" in top)
            val root = if ("root" !in top) {
                error("field.missing", "root", "missing \"root\": a card, or a column of cards", "")
                null
            } else node(top["root"], "root", Place.ROOT, 1)
            if (nodes > XrUiFormat.MAX_NODES) {
                error("limit.nodes", "root", "$nodes nodes, more than ${XrUiFormat.MAX_NODES} (fallbacks count)")
            }
            val hasErrors = issues.any { it.severity == XrUiSeverity.ERROR }
            val doc = if (hasErrors || root == null || id == null || kitList == null || anchors == null || voice == null) null
            else XrUiDoc(version, kitList, id, anchors, root, voice)
            return result(doc)
        }

        private fun result(doc: XrUiDoc?): XrUiParseResult {
            check(doc != null || issues.any { it.severity == XrUiSeverity.ERROR }) { "refused without an error: $issues" }
            val sorted = issues.sortedWith(compareBy<XrUiIssue>({ it.severity.ordinal }, { it.path }, { it.code }))
            return XrUiParseResult(if (sorted.any { it.severity == XrUiSeverity.ERROR }) null else doc, Collections.unmodifiableList(sorted))
        }

        /** The declared version, or null after reporting the only issue. */
        private fun schema(top: Map<String, Any?>): XrUiVersion? {
            if ("schema" !in top) {
                error("field.missing", "schema", "missing \"schema\": write \"${XrUiFormat.SCHEMA}\"", "")
                return null
            }
            val s = top["schema"]
            if (s !is String) {
                error("field.type", "schema", "\"schema\" must be a string such as \"${XrUiFormat.SCHEMA}\", not ${typeName(s)}")
                return null
            }
            val m = SCHEMA.matchEntire(s)
            if (m == null || m.groupValues[1] != XrUiFormat.NAME) {
                error("schema.name", "schema", "\"$s\" is not the format ${XrUiFormat.NAME}/<major>.<minor>")
                return null
            }
            val v = XrUiVersion(m.groupValues[2].toInt(), m.groupValues[3].toInt())
            if (v.major != XrUiFormat.MAJOR) {
                error("schema.major", "schema", "major version ${v.major} is not supported: this reader reads ${XrUiFormat.MAJOR}.x")
                return null
            }
            if (v.minor > XrUiFormat.MINOR) {
                newer = true
                issue(XrUiSeverity.WARNING, "schema.minor", "schema", "version $v is newer than ${XrUiFormat.MAJOR}.${XrUiFormat.MINOR}: unknown fields are ignored")
            }
            return v
        }

        /** Every string value anywhere, kit properties included, is at most MAX_TEXT code points. */
        private fun longStrings(v: Any?, path: String) {
            when (v) {
                is String -> {
                    val n = v.codePointCount(0, v.length)
                    if (n > XrUiFormat.MAX_TEXT) error("limit.text", path, "string of $n characters, more than ${XrUiFormat.MAX_TEXT}: shorten it (text is never cut)")
                }
                is Map<*, *> -> for ((k, x) in v) longStrings(x, child(path, k as String))
                is List<*> -> v.forEachIndexed { n, x -> longStrings(x, "$path[$n]") }
            }
        }

        private fun kits(v: Any?, present: Boolean): List<XrUiKit>? {
            if (!present) return emptyList()
            if (v !is List<*>) { error("field.type", "kits", "\"kits\" must be an array of \"<kit>/<major>.<minor>\" strings"); return null }
            val out = ArrayList<XrUiKit>()
            val names = HashSet<String>()
            var ok = true
            v.forEachIndexed { n, k ->
                val path = "kits[$n]"
                if (k !is String) { error("field.type", path, "a kit is a string such as \"industrial/1.0\", not ${typeName(k)}"); ok = false; return@forEachIndexed }
                val m = KIT.matchEntire(k)
                if (m == null) { error("value.version", path, "\"$k\" is not \"<kit>/<major>.<minor>\" (kit names are lower case)"); ok = false; return@forEachIndexed }
                val name = m.groupValues[1]
                if (!names.add(name)) { error("value.duplicate", path, "kit \"$name\" is listed twice"); ok = false; return@forEachIndexed }
                out += XrUiKit(name, XrUiVersion(m.groupValues[2].toInt(), m.groupValues[3].toInt()))
            }
            kits = names
            return if (ok) out else null
        }

        /** A required or optional ID field of [obj]; null when absent or bad (bad is reported). */
        private fun id(obj: Map<String, Any?>, path: String, key: String, required: Boolean, prefix: String = ""): String? {
            val p = child(path, key)
            if (key !in obj) {
                if (required) error("field.missing", p, "missing \"$key\"", path)
                return null
            }
            return idValue(obj[key], p, prefix)
        }

        private fun idValue(v: Any?, path: String, prefix: String): String? {
            if (v !is String) { error("field.type", path, "expected a string ${if (prefix.isEmpty()) "ID" else "\"$prefix<id>\""}, not ${typeName(v)}"); return null }
            if (!v.startsWith(prefix) || !ID.matches(v.substring(prefix.length))) {
                val shape = if (prefix.isEmpty()) "an ID" else "\"$prefix<id>\""
                error("value.id", path, "\"$v\" is not $shape (letters, digits and . _ : / -, at most ${XrUiFormat.MAX_ID}, starting with a letter or digit)")
                return null
            }
            return v.substring(prefix.length)
        }

        private fun <E> enumValue(obj: Map<String, Any?>, path: String, key: String, values: Array<E>, json: (E) -> String): Pair<Boolean, E?> {
            if (key !in obj) return true to null
            val p = child(path, key)
            val v = obj[key]
            if (v !is String) { error("field.type", p, "\"$key\" must be one of ${values.joinToString { "\"${json(it)}\"" }}, not ${typeName(v)}"); return false to null }
            val e = values.firstOrNull { json(it) == v }
            if (e == null) { error("value.enum", p, "\"$v\" is not one of ${values.joinToString { "\"${json(it)}\"" }}"); return false to null }
            return true to e
        }

        /** A display string: [required] or optional; placeholders only where [placeholders]. Null when absent or bad. */
        private fun display(obj: Map<String, Any?>, path: String, key: String, required: Boolean, placeholders: Boolean): Pair<Boolean, String?> {
            val p = child(path, key)
            if (key !in obj) {
                if (required) { error("field.missing", p, "missing \"$key\"", path); return false to null }
                return true to null
            }
            val v = obj[key]
            if (v !is String) { error("field.type", p, "\"$key\" must be a string, not ${typeName(v)}"); return false to null }
            if (v.isBlank()) { error("value.empty", p, "\"$key\" is empty"); return false to null }
            var ok = true
            for (c in v) {
                if ((c.code < 0x20 && c != '\n') || c.code == 0x7F) {
                    error("value.control", p, "control character U+%04X (only line feeds are allowed)".format(c.code))
                    ok = false
                    break
                }
            }
            var k = v.indexOf('{')
            while (k >= 0) {
                val m = if (placeholders) PLACEHOLDER.matchAt(v, k) else null
                if (m == null) {
                    error(
                        "value.placeholder", p,
                        if (placeholders) "'{' starts no {data:<id>} placeholder (there are no other templates)"
                        else "\"$key\" holds no placeholders: only text may use {data:<id>}",
                    )
                    ok = false
                    break
                }
                k = v.indexOf('{', m.range.last + 1)
            }
            return ok to (if (ok) v else null)
        }

        private fun anchors(v: Any?, present: Boolean): List<XrUiAnchor>? {
            if (!present) { anchorIds = emptySet(); return emptyList() }
            if (v !is List<*>) { error("field.type", "anchors", "\"anchors\" must be an array of objects"); return null }
            val out = ArrayList<XrUiAnchor>()
            val ids = HashSet<String>()
            var ok = true
            v.forEachIndexed { n, a ->
                val path = "anchors[$n]"
                if (a !is Map<*, *>) { error("field.type", path, "an anchor is an object, not ${typeName(a)}"); ok = false; return@forEachIndexed }
                @Suppress("UNCHECKED_CAST")
                val obj = a as Map<String, Any?>
                for (key in obj.keys) if (key !in anchorKeys) unknownField(child(path, key), key)
                val id = id(obj, path, "id", required = true)
                if (id != null && !ids.add(id)) { error("value.duplicate", "$path.id", "anchor \"$id\" is declared twice"); ok = false }
                val entity = id(obj, path, "entity", required = true, prefix = "entity:")
                val (hOk, h) = enumValue(obj, path, "highlight", XrUiHighlight.values()) { it.json }
                val (oOk, o) = enumValue(obj, path, "offscreen", XrUiOffscreen.values()) { it.json }
                if (id == null || entity == null || !hOk || !oOk) ok = false
                else out += XrUiAnchor(id, entity, h ?: XrUiHighlight.NONE, o ?: XrUiOffscreen.NONE)
            }
            anchorIds = ids
            return if (ok) out else null
        }

        private fun voice(v: Any?, present: Boolean): List<XrUiVoiceAlias>? {
            if (!present) return emptyList()
            if (v !is List<*>) { error("field.type", "voice", "\"voice\" must be an array of {\"phrase\", \"action\"} objects"); return null }
            val out = ArrayList<XrUiVoiceAlias>()
            var ok = true
            v.forEachIndexed { n, a ->
                val path = "voice[$n]"
                if (a !is Map<*, *>) { error("field.type", path, "a voice alias is an object, not ${typeName(a)}"); ok = false; return@forEachIndexed }
                @Suppress("UNCHECKED_CAST")
                val obj = a as Map<String, Any?>
                for (key in obj.keys) if (key !in voiceKeys) unknownField(child(path, key), key)
                val (pOk, phrase) = display(obj, path, "phrase", required = true, placeholders = false)
                val action = id(obj, path, "action", required = true)
                if (!pOk || phrase == null || action == null) ok = false else out += XrUiVoiceAlias(phrase, action)
            }
            return if (ok) out else null
        }

        private fun children(obj: Map<String, Any?>, path: String, place: Place, depth: Int): List<XrUiNode>? {
            val p = "$path.children"
            if ("children" !in obj) { error("field.missing", p, "missing \"children\"", path); return null }
            val v = obj["children"]
            if (v !is List<*>) { error("field.type", p, "\"children\" must be an array of nodes, not ${typeName(v)}"); return null }
            if (v.isEmpty()) { error("value.empty", p, "\"children\" is empty"); return null }
            val out = ArrayList<XrUiNode>()
            var ok = true
            v.forEachIndexed { n, c ->
                val node = node(c, "$p[$n]", place, depth + 1)
                if (node == null) ok = false else out += node
            }
            return if (ok) Collections.unmodifiableList(out) else null
        }

        private fun allowed(type: String, place: Place): Boolean = when (place) {
            Place.ROOT -> type == "card" || type == "column"
            Place.ROOT_COLUMN -> type !in coreTypes || type == "card"
            Place.CONTENT -> type != "card"
            Place.LIST -> type == "text" || type == "value" || type == "button"
        }

        private fun placementHint(place: Place): String = when (place) {
            Place.ROOT -> "the root must be a card or a column"
            Place.ROOT_COLUMN -> "the root column holds cards and kit nodes"
            Place.CONTENT -> "cards do not nest"
            Place.LIST -> "list items are text, value or button nodes"
        }

        /**
         * Checks the node at [path]; null when it has an error. [fallbackOf] is the place of the kit node a fallback
         * replaces (null when this is not a fallback).
         */
        private fun node(v: Any?, path: String, place: Place, depth: Int, fallbackOf: Place? = null): XrUiNode? {
            if (depth > XrUiFormat.MAX_DEPTH) {
                error("limit.depth", path, "node at depth $depth, deeper than ${XrUiFormat.MAX_DEPTH}")
                return null
            }
            nodes++
            if (v !is Map<*, *>) { error("field.type", path, "a node is an object with a \"type\", not ${typeName(v)}"); return null }
            @Suppress("UNCHECKED_CAST")
            val obj = v as Map<String, Any?>
            if ("type" !in obj) { error("field.missing", "$path.type", "missing \"type\"", path); return null }
            val type = obj["type"]
            if (type !is String) { error("field.type", "$path.type", "\"type\" must be a string, not ${typeName(type)}"); return null }
            if (type !in coreTypes) return kitNode(obj, type, path, place, depth, fallbackOf)
            // A fallback inside the root column may be any core node: it is shown as a card in the default slot.
            val ok = if (fallbackOf == Place.ROOT_COLUMN) true else allowed(type, place)
            if (!ok) error("node.placement", "$path.type", "\"$type\" cannot be ${place.describe}: ${placementHint(place)}")
            for (key in obj.keys) if (key !in nodeKeys.getValue(type)) unknownField(child(path, key), key)
            val inner = when {
                type == "list" -> Place.LIST
                type == "column" && place == Place.ROOT && fallbackOf == null -> Place.ROOT_COLUMN
                else -> Place.CONTENT
            }
            val node = core(obj, type, path, inner, depth)
            return if (ok) node else null
        }

        private fun core(obj: Map<String, Any?>, type: String, path: String, inner: Place, depth: Int): XrUiNode? = when (type) {
            "card" -> {
                val (sOk, slot) = enumValue(obj, path, "slot", XrUiSlot.values()) { it.json }
                val anchor = if ("anchor" in obj) {
                    val a = idValue(obj["anchor"], "$path.anchor", "")
                    if (a != null && a !in anchorIds) error("ref.anchor", "$path.anchor", "anchor \"$a\" is not declared in \"anchors\"")
                    a
                } else null
                val anchorOk = "anchor" !in obj || (anchor != null && anchor in anchorIds)
                if (slot == XrUiSlot.BESIDE_ANCHOR && "anchor" !in obj) {
                    error("field.missing", "$path.anchor", "a card in the slot \"beside-anchor\" names an \"anchor\"", path)
                }
                val children = children(obj, path, inner, depth)
                if (sOk && anchorOk && !(slot == XrUiSlot.BESIDE_ANCHOR && anchor == null) && children != null) {
                    XrUiCard(slot, anchor, children)
                } else null
            }
            "row" -> children(obj, path, inner, depth)?.let { XrUiRow(it) }
            "column" -> children(obj, path, inner, depth)?.let { XrUiColumn(it) }
            "list" -> children(obj, path, inner, depth)?.let { XrUiList(it) }
            "text" -> {
                val (rOk, role) = enumValue(obj, path, "role", XrUiTextRole.values()) { it.json }
                val (tOk, text) = display(obj, path, "text", required = true, placeholders = true)
                if (rOk && tOk && text != null) XrUiText(role ?: XrUiTextRole.BODY, text) else null
            }
            "value" -> {
                val (lOk, label) = display(obj, path, "label", required = true, placeholders = false)
                val data = id(obj, path, "bind", required = true, prefix = "data:")
                val (uOk, unit) = display(obj, path, "unit", required = false, placeholders = false)
                if (lOk && label != null && data != null && uOk) XrUiValue(label, data, unit) else null
            }
            "status" -> {
                val (lOk, level) = enumValue(obj, path, "level", XrUiLevel.values()) { it.json }
                if ("level" !in obj) error("field.missing", "$path.level", "missing \"level\"", path)
                val (tOk, text) = display(obj, path, "text", required = true, placeholders = true)
                if (lOk && level != null && tOk && text != null) XrUiStatus(level, text) else null
            }
            "icon" -> {
                val name = icon(obj, path, "name", required = true)
                val (lOk, label) = display(obj, path, "label", required = false, placeholders = false)
                if (name.first && name.second != null && lOk) XrUiIcon(name.second!!, label) else null
            }
            "button" -> {
                val (lOk, label) = display(obj, path, "label", required = true, placeholders = false)
                val action = id(obj, path, "action", required = true)
                val (cOk, confirm) = enumValue(obj, path, "confirm", XrUiConfirm.values()) { it.json }
                val icon = icon(obj, path, "icon", required = false)
                if (lOk && label != null && action != null && cOk && icon.first) XrUiButton(label, action, confirm, icon.second) else null
            }
            "toggle" -> {
                val (lOk, label) = display(obj, path, "label", required = true, placeholders = false)
                val action = id(obj, path, "action", required = true)
                val data = if ("bind" in obj) idValue(obj["bind"], "$path.bind", "data:") else null
                if (lOk && label != null && action != null && ("bind" !in obj || data != null)) XrUiToggle(label, action, data) else null
            }
            "hint" -> {
                val (tOk, text) = display(obj, path, "text", required = true, placeholders = true)
                if (tOk && text != null) XrUiHint(text) else null
            }
            else -> XrUiDivider() // "divider": the only other core type
        }

        /** An icon name: (ok, name). An unknown name is an error, or a warning (kept, no glyph) in a newer minor version. */
        private fun icon(obj: Map<String, Any?>, path: String, key: String, required: Boolean): Pair<Boolean, String?> {
            val p = child(path, key)
            if (key !in obj) {
                if (required) { error("field.missing", p, "missing \"$key\"", path); return false to null }
                return true to null
            }
            val v = obj[key]
            if (v !is String) { error("field.type", p, "\"$key\" must be an icon name, not ${typeName(v)}"); return false to null }
            if (XrUiIcons.contains(v)) return true to v
            if (newer) {
                // Kept as written: a renderer shows no glyph for a name it does not know.
                issue(XrUiSeverity.WARNING, "value.enum", p, "unknown icon \"$v\" (not shown: the description is a newer minor version)")
                return true to v
            }
            error("value.enum", p, "unknown icon \"$v\": see the icon list in docs/spec/ui.md")
            return false to null
        }

        private fun kitNode(obj: Map<String, Any?>, type: String, path: String, place: Place, depth: Int, fallbackOf: Place?): XrUiNode? {
            var ok = true
            if (!TYPE.matches(type)) {
                error("node.unknown", "$path.type", "\"$type\" is neither a core node type nor a kit node type \"<kit>.<node>\"")
                return null
            }
            if (fallbackOf != null) {
                error("node.fallback", "$path.type", "a fallback must be a core node, not \"$type\"")
                ok = false
            } else if (place == Place.ROOT || place == Place.LIST) {
                error("node.placement", "$path.type", "\"$type\" cannot be ${place.describe}: ${placementHint(place)}")
                ok = false
            }
            val kit = type.substringBefore('.', "")
            if (kit.isNotEmpty() && kit !in kits) {
                error("kit.undeclared", "$path.type", "kit \"$kit\" is not listed in \"kits\"")
                ok = false
            }
            val hasFallback = "fallback" in obj
            if (kit.isEmpty()) {
                if (!hasFallback) {
                    error("node.unknown", "$path.type", "unknown node type \"$type\" without a \"fallback\"")
                    ok = false
                } else {
                    issue(XrUiSeverity.WARNING, "node.unknown", "$path.type", "unknown node type \"$type\": its fallback is shown")
                }
            }
            val props = LinkedHashMap<String, Any?>()
            for ((k, x) in obj) if (k != "type" && k != "fallback") props[k] = x
            if ("bind" in props && idValue(props["bind"], "$path.bind", "data:") == null) ok = false
            if ("action" in props && idValue(props["action"], "$path.action", "") == null) ok = false
            val fallback = if (hasFallback) node(obj["fallback"], "$path.fallback", place, depth, fallbackOf = place) else null
            if (hasFallback && fallback == null) ok = false
            return if (ok) XrUiKitNode(type, Collections.unmodifiableMap(props), fallback) else null
        }
    }
}

/** Collects the action and data IDs of a description, in document order. */
internal object XrUiRefs {
    private val PLACEHOLDER = Regex("\\{data:([^}]*)\\}")

    fun actions(doc: XrUiDoc): List<String> {
        val out = LinkedHashSet<String>()
        walk(doc.root) { n ->
            when (n) {
                is XrUiButton -> out += n.actionId
                is XrUiToggle -> out += n.actionId
                is XrUiKitNode -> (n.properties["action"] as? String)?.let { out += it }
                else -> {}
            }
        }
        for (v in doc.voice) out += v.actionId
        return out.toList()
    }

    fun data(doc: XrUiDoc): List<String> {
        val out = LinkedHashSet<String>()
        fun text(s: String) { for (m in PLACEHOLDER.findAll(s)) out += m.groupValues[1] }
        walk(doc.root) { n ->
            when (n) {
                is XrUiText -> text(n.text)
                is XrUiStatus -> text(n.text)
                is XrUiHint -> text(n.text)
                is XrUiValue -> out += n.dataId
                is XrUiToggle -> n.dataId?.let { out += it }
                is XrUiKitNode -> (n.properties["bind"] as? String)?.let { out += it.removePrefix("data:") }
                else -> {}
            }
        }
        return out.toList()
    }

    private fun walk(n: XrUiNode, visit: (XrUiNode) -> Unit) {
        visit(n)
        for (c in n.children) walk(c, visit)
        n.fallback?.let { walk(it, visit) }
    }
}

/** Writes the canonical form (docs/spec/ui.md, "Canonical form"). */
internal object XrUiWriter {
    fun doc(d: XrUiDoc): String {
        val o = StringBuilder()
        o.append("{\"schema\":")
        StrictJson.writeString(o, "${XrUiFormat.NAME}/${d.version}")
        if (d.kits.isNotEmpty()) {
            o.append(",\"kits\":[")
            d.kits.forEachIndexed { n, k -> if (n > 0) o.append(','); StrictJson.writeString(o, k.toString()) }
            o.append(']')
        }
        o.append(",\"id\":")
        StrictJson.writeString(o, d.id)
        if (d.anchors.isNotEmpty()) {
            o.append(",\"anchors\":[")
            d.anchors.forEachIndexed { n, a ->
                if (n > 0) o.append(',')
                o.append("{\"id\":")
                StrictJson.writeString(o, a.id)
                o.append(",\"entity\":")
                StrictJson.writeString(o, "entity:${a.entityId}")
                if (a.highlight != XrUiHighlight.NONE) field(o, "highlight", a.highlight.json)
                if (a.offscreen != XrUiOffscreen.NONE) field(o, "offscreen", a.offscreen.json)
                o.append('}')
            }
            o.append(']')
        }
        o.append(",\"root\":")
        node(o, d.root)
        if (d.voice.isNotEmpty()) {
            o.append(",\"voice\":[")
            d.voice.forEachIndexed { n, v ->
                if (n > 0) o.append(',')
                o.append("{\"phrase\":")
                StrictJson.writeString(o, v.phrase)
                field(o, "action", v.actionId)
                o.append('}')
            }
            o.append(']')
        }
        return o.append('}').toString()
    }

    private fun field(o: StringBuilder, key: String, value: String?) {
        if (value == null) return
        o.append(",\"").append(key).append("\":")
        StrictJson.writeString(o, value)
    }

    fun node(o: StringBuilder, n: XrUiNode) {
        o.append("{\"type\":")
        StrictJson.writeString(o, n.type)
        when (n) {
            is XrUiCard -> { field(o, "slot", n.slot?.json); field(o, "anchor", n.anchorId) }
            is XrUiText -> { if (n.role != XrUiTextRole.BODY) field(o, "role", n.role.json); field(o, "text", n.text) }
            is XrUiValue -> { field(o, "label", n.label); field(o, "bind", "data:${n.dataId}"); field(o, "unit", n.unit) }
            is XrUiStatus -> { field(o, "level", n.level.json); field(o, "text", n.text) }
            is XrUiIcon -> { field(o, "name", n.name); field(o, "label", n.label) }
            is XrUiButton -> { field(o, "label", n.label); field(o, "action", n.actionId); field(o, "confirm", n.confirm?.json); field(o, "icon", n.icon) }
            is XrUiToggle -> { field(o, "label", n.label); field(o, "action", n.actionId); field(o, "bind", n.dataId?.let { "data:$it" }) }
            is XrUiHint -> field(o, "text", n.text)
            is XrUiKitNode -> for (k in n.properties.keys.sorted()) {
                o.append(',')
                StrictJson.writeString(o, k)
                o.append(':')
                StrictJson.write(o, canonical(n.properties[k]))
            }
            else -> {}
        }
        if (n is XrUiCard || n is XrUiRow || n is XrUiColumn || n is XrUiList) {
            o.append(",\"children\":[")
            n.children.forEachIndexed { k, c -> if (k > 0) o.append(','); node(o, c) }
            o.append(']')
        }
        n.fallback?.let { o.append(",\"fallback\":"); node(o, it) }
        o.append('}')
    }

    /** Kit property values with object keys sorted, so the canonical form does not depend on the input's key order. */
    private fun canonical(v: Any?): Any? = when (v) {
        is Map<*, *> -> v.keys.map { it as String }.sorted().associateWith { canonical(v[it]) }
        is List<*> -> v.map { canonical(it) }
        else -> v
    }
}
