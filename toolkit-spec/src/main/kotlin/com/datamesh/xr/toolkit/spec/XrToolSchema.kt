// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

/*
 * Agent tool schemas (docs/spec/agent-tools.md): what a program that generates views needs to know about one app on one
 * device (the nodes, the registered actions, the effective limits), as plain JSON Schema, and a validate_ui tool that
 * runs the validator. No LLM, SDK or vendor tool-call format: an app maps the plain definitions to whatever it uses.
 */

/**
 * One registered action, as a program that generates views sees it: plain data, so `toolkit-spec` needs no renderer.
 * An app builds these from its action registry.
 *
 * @property id the action ID (`[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}`).
 * @property consequence its registered consequence.
 * @property description what it does, in a sentence for the model; plain text, at most 200 characters.
 * @property name the wearer-facing name the app registered for it (`XrAction.name`), or null. A button for an action
 *   that needs a confirmation shows this name beside it and in its confirmation prompts, so the model can label the
 *   button to match it.
 */
public class XrToolAction(
    public val id: String,
    public val consequence: XrUiConfirm,
    public val description: String,
) {
    /** An action with the wearer-facing [name] the app registered for it: one line, at most 64 characters. */
    public constructor(id: String, consequence: XrUiConfirm, description: String, name: String) : this(id, consequence, description) {
        require(validActionName(name)) { "action \"$id\": the name must be one non-blank line of at most $MAX_ACTION_NAME characters" }
        nameValue = name
    }

    private var nameValue: String? = null

    /** The wearer-facing name the app registered, or null. */
    public val name: String? get() = nameValue

    init {
        require(ID.matches(id)) { "\"$id\" is not an action ID: [A-Za-z0-9][A-Za-z0-9._:/-]{0,127}" }
        require(description.isNotBlank() && description.codePointCount(0, description.length) <= XrUiFormat.MAX_TEXT) {
            "action \"$id\": the description must be non-blank and at most ${XrUiFormat.MAX_TEXT} characters"
        }
    }

    override fun toString(): String = "XrToolAction($id, $consequence)"

    private companion object {
        val ID = Regex("[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}")
    }
}

/** The longest wearer-facing action name, in code points. */
internal const val MAX_ACTION_NAME: Int = 64

/** Whether [name] is a valid wearer-facing action name: non-blank, at most [MAX_ACTION_NAME] code points, no control characters. */
internal fun validActionName(name: String): Boolean =
    name.isNotBlank() && name.codePointCount(0, name.length) <= MAX_ACTION_NAME && name.none { Character.isISOControl(it) }

/**
 * One node of a kit, for the catalog: the extension point by which a kit tells a program that generates views about its
 * nodes.
 *
 * @property type the node type, `<kit>.<node>` (for example `industrial.trend`), with the kit's name.
 * @property description what it shows, in a sentence for the model.
 * @property schema a JSON Schema object (draft 2020-12, as JSON text) for the node's own properties, for example
 *   `{"properties": {"window": {"type": "string"}}, "required": ["window"]}`. It is applied together with the format's
 *   rules for kit nodes (`type`, `bind`, `action`, `fallback`), so it need not repeat them. It must be self-contained
 *   (no `$ref`) and must not set `additionalProperties: false`, which would refuse those fields. `{}` allows any
 *   properties.
 */
public class XrToolKitNode @JvmOverloads constructor(
    public val type: String,
    public val description: String,
    public val schema: String = "{}",
) {
    private val parsed: Map<String, Any?>

    init {
        require(TYPE.matches(type)) { "\"$type\" is not a kit node type: <kit>.<node>" }
        require(description.isNotBlank()) { "$type: the description is blank" }
        val v = try {
            StrictJson.read(schema, XrUiFormat.MAX_NESTING).first
        } catch (e: JsonError) {
            throw IllegalArgumentException("$type: the schema is not JSON: ${e.message}")
        }
        require(v is Map<*, *>) { "$type: the schema must be a JSON object" }
        require("\"\$ref\"" !in schema) { "$type: the schema must be self-contained (no \$ref)" }
        @Suppress("UNCHECKED_CAST")
        parsed = v as Map<String, Any?>
    }

    internal fun schemaMap(): Map<String, Any?> = parsed

    override fun toString(): String = "XrToolKitNode($type)"

    private companion object {
        val TYPE = Regex("[a-z][a-z0-9-]{0,31}\\.[a-z][A-Za-z0-9]{0,31}")
    }
}

/**
 * A kit's entry in the catalog.
 *
 * @property kit the kit and its version, `<kit>/<major>.<minor>` (for example `industrial/1.0`), as a description's
 *   `kits` lists it and as [XrUiValidator.kits] takes it.
 * @property nodes its nodes; each type starts with the kit's name.
 */
public class XrToolKit(
    public val kit: String,
    public val nodes: List<XrToolKitNode>,
) {
    init {
        val m = KIT.matchEntire(kit) ?: throw IllegalArgumentException("\"$kit\" is not <kit>/<major>.<minor>")
        val name = m.groupValues[1]
        for (n in nodes) require(n.type.startsWith("$name.")) { "${n.type} is not a node of the kit $name" }
        require(nodes.map { it.type }.toSet().size == nodes.size) { "$kit: a node type is listed twice" }
    }

    override fun toString(): String = "XrToolKit($kit, ${nodes.size} nodes)"

    private companion object {
        val KIT = Regex("([a-z][a-z0-9-]{0,31})/(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})")
    }
}

/**
 * The nodes a program that generates views may use: the twelve core nodes, plus the nodes of the [kits] the app
 * installs. A kit node of another kit is still allowed with a `fallback`, which is what shows.
 *
 * ```kotlin
 * val catalog = XrNodeCatalog.core   // 0.12: no kit is installed yet
 * ```
 *
 * @property kits the installed kits that describe their nodes, in the order added.
 */
public class XrNodeCatalog private constructor(public val kits: List<XrToolKit>) {
    /** This catalog with [kit] added. Throws [IllegalArgumentException] if a kit of the same name is in it. */
    public fun plus(kit: XrToolKit): XrNodeCatalog {
        val name = kit.kit.substringBefore('/')
        require(kits.none { it.kit.substringBefore('/') == name }) { "the kit $name is already in the catalog" }
        return XrNodeCatalog(kits + kit)
    }

    /** The kits as [XrUiValidator.kits] takes them (`<kit>/<major>.<minor>`). */
    public val kitIds: List<String> get() = kits.map { it.kit }

    override fun toString(): String = "XrNodeCatalog(core${kits.joinToString("") { " + ${it.kit}" }})"

    public companion object {
        /** The core nodes only. */
        @JvmField
        public val core: XrNodeCatalog = XrNodeCatalog(emptyList())
    }
}

/**
 * Exports what a program that generates views needs as agent tool schemas, and runs its `validate_ui` calls.
 *
 * The export is one JSON document (docs/spec/agent-tools.md): the node catalog, the registered actions with the
 * confirmation each gets, the effective layout limits, and `tools`, plain tool definitions (`name`, `description`,
 * `inputSchema`, `outputSchema`: JSON Schema draft 2020-12) that an app maps to the tool format of whatever generates its
 * views. The one tool is `validate_ui`: the model writes a view, calls it, fixes what the findings say and calls it again.
 * The toolkit calls no model.
 *
 * No action is exported as a tool a model can call: a model can only put an action in a view, where a person invokes it
 * (and confirms it when it needs a confirmation).
 *
 * ```kotlin
 * val tools = XrToolSchema.export(
 *     actions = registry.ids.map { XrToolAction(it, registry.consequenceOf(it)!!, describe(it)) },
 *     catalog = XrNodeCatalog.core,
 *     limits = limits,
 * )
 * // on a validate_ui call from the model:
 * val result = XrToolSchema.validateUi(validator, toolCallArgumentsJson)
 * ```
 */
public object XrToolSchema {
    /** The name of the export document's format, written as its `schema`. */
    public const val SCHEMA: String = "datamesh-xr-tools/1.0"

    /** The name of the validation tool. */
    public const val VALIDATE_UI: String = "validate_ui"

    /**
     * The export document as JSON (two-space indentation). [actions] are the app's registered actions, in the order to
     * list them; their IDs must be unique. [catalog] is the core nodes plus the installed kits. [limits] are the
     * effective limits the views will be checked against. The same inputs always give the same text.
     */
    @JvmStatic
    public fun export(actions: List<XrToolAction>, catalog: XrNodeCatalog, limits: LayoutLimits): String {
        val ids = actions.map { it.id }
        require(ids.toSet().size == ids.size) { "an action ID is listed twice" }
        val view = XrUiJsonSchema.build(ids, catalog)
        @Suppress("UNCHECKED_CAST")
        val defs = LinkedHashMap(view.remove("\$defs") as Map<String, Any?>)
        defs["view"] = view
        val input = linkedMapOf(
            "\$schema" to "https://json-schema.org/draft/2020-12/schema",
            "type" to "object",
            "properties" to linkedMapOf("view" to linkedMapOf("\$ref" to "#/\$defs/view")),
            "required" to listOf("view"),
            "additionalProperties" to false,
            "\$defs" to defs,
        )
        val doc = linkedMapOf(
            "schema" to SCHEMA,
            "format" to XrUiFormat.SCHEMA,
            "nodes" to nodes(catalog),
            "actions" to actions.map {
                linkedMapOf(
                    "id" to it.id,
                    "description" to it.description,
                    "registered" to it.consequence.json,
                    "confirmation" to limits.confirmationFor(it.consequence, null).json,
                ).also { m -> it.name?.let { n -> m["name"] = n } }
            },
            "kits" to catalog.kitIds,
            "limits" to limits(limits),
            "tools" to listOf(
                linkedMapOf(
                    "name" to VALIDATE_UI,
                    "description" to "Checks a UI description (one view, format ${XrUiFormat.SCHEMA}) against this app's " +
                        "actions, data, kits and the device's layout limits, and returns every finding. A view with an " +
                        "error is never shown: fix each finding (rule, path, message) and call again until ok is true. " +
                        "Nothing is shown or run by this call.",
                    "inputSchema" to input,
                    "outputSchema" to OUTPUT,
                ),
            ),
        )
        return PrettyJson.write(doc)
    }

    /**
     * Runs a `validate_ui` call: [arguments] is the call's JSON arguments, `{"view": <description>}` (the view may also be
     * given as a JSON string holding the description). Returns the result as JSON, in the shape of the tool's
     * `outputSchema` ([result]). Never throws for bad input: arguments that are not such an object give one
     * `V-SCHEMA-001` error at the empty path, with an empty hash.
     */
    @JvmStatic
    public fun validateUi(validator: XrUiValidator, arguments: String): String {
        val args = try {
            StrictJson.read(arguments, XrUiFormat.MAX_NESTING + 1).first
        } catch (e: JsonError) {
            return refused("the arguments are not strict JSON (${e.code}): ${e.message}")
        }
        if (args !is Map<*, *>) return refused("the arguments must be an object: {\"view\": <the UI description>}")
        val extra = args.keys.filter { it != "view" }
        if (extra.isNotEmpty()) return refused("unknown argument \"${extra.first()}\": the only argument is view")
        val view = args["view"] ?: return refused("missing argument view: {\"view\": <the UI description>}")
        val text = when (view) {
            is String -> view
            is Map<*, *> -> StringBuilder().also { StrictJson.write(it, view) }.toString()
            else -> return refused("view must be the UI description, an object")
        }
        return result(validator.validate(text))
    }

    /** [report] as a `validate_ui` result: `{"ok": ..., "hash": ..., "findings": [{"rule", "severity", "path", "message"}]}`. */
    @JvmStatic
    public fun result(report: ValidationReport): String = result(report.ok, report.hash, report.findings)

    private fun refused(message: String): String =
        result(false, "", listOf(Finding(XrUiRules.SCHEMA_001, XrUiSeverity.ERROR, "", message)))

    private fun result(ok: Boolean, hash: String, findings: List<Finding>): String = PrettyJson.write(
        linkedMapOf(
            "ok" to ok,
            "hash" to hash,
            "findings" to findings.map {
                linkedMapOf("rule" to it.rule, "severity" to it.severity.name.lowercase(), "path" to it.path, "message" to it.message)
            },
        ),
    )

    private fun nodes(catalog: XrNodeCatalog): List<Map<String, Any?>> =
        XrUiJsonSchema.CORE.map { linkedMapOf("type" to it.first, "description" to it.third) } +
            catalog.kits.flatMap { k -> k.nodes.map { linkedMapOf("type" to it.type, "kit" to k.kit, "description" to it.description) } }

    private fun range(r: ClosedFloatingPointRange<Double>) = listOf(r.start, r.endInclusive)

    private fun limits(l: LayoutLimits): Map<String, Any?> = linkedMapOf(
        "rule" to l.rule.name,
        "device" to l.device?.id,
        "maxCards" to l.maxCards,
        "defaultSlot" to l.defaultSlot.json,
        "slots" to XrUiSlot.entries.filter { it != XrUiSlot.WORLD || l.allowWorld }.map { it.json },
        "allowFullscreen" to l.allowFullscreen,
        "allowOpaque" to l.allowOpaque,
        "allowWorld" to l.allowWorld,
        "viewBudgetHDeg" to l.viewBudgetHDeg,
        "viewBudgetVDeg" to l.viewBudgetVDeg,
        "centralKeepOutDeg" to l.centralKeepOutDeg,
        "belowBandDeg" to range(l.belowBandDeg),
        "minTextArcmin" to l.minTextArcmin,
        "minTargetDeg" to l.minTargetDeg,
        "minTargetGapDeg" to l.minTargetGapDeg,
        "fontScale" to l.fontScale,
        "consequentialConfirm" to l.consequentialConfirm.json,
        "unverified" to l.unverified,
        "rules" to XrUiRules.all.associateWith { l.levelOf(it).json }.toSortedMap(),
        "format" to linkedMapOf(
            "maxBytes" to XrUiFormat.MAX_BYTES,
            "maxDepth" to XrUiFormat.MAX_DEPTH,
            "maxNodes" to XrUiFormat.MAX_NODES,
            "maxText" to XrUiFormat.MAX_TEXT,
            "maxId" to XrUiFormat.MAX_ID,
        ),
    )

    private val OUTPUT: Map<String, Any?> = linkedMapOf(
        "\$schema" to "https://json-schema.org/draft/2020-12/schema",
        "type" to "object",
        "properties" to linkedMapOf(
            "ok" to linkedMapOf("type" to "boolean", "description" to "True when no finding is an error: the view may be shown"),
            "hash" to linkedMapOf("type" to "string", "description" to "SHA-256 of the inputs, for caching a verdict; empty when the arguments were not a view"),
            "findings" to linkedMapOf(
                "type" to "array",
                "description" to "Errors first, then by path, then by rule",
                "items" to linkedMapOf(
                    "type" to "object",
                    "properties" to linkedMapOf(
                        "rule" to linkedMapOf("type" to "string", "description" to "The rule ID, for example V-LAYOUT-001"),
                        "severity" to linkedMapOf("enum" to listOf("error", "warning"), "description" to "error: the view is refused; warning: it is shown"),
                        "path" to linkedMapOf("type" to "string", "description" to "Where, for example root.children[3].label; empty for the whole view"),
                        "message" to linkedMapOf("type" to "string", "description" to "What is wrong and what to change"),
                    ),
                    "required" to listOf("rule", "severity", "path", "message"),
                    "additionalProperties" to false,
                ),
            ),
        ),
        "required" to listOf("ok", "hash", "findings"),
        "additionalProperties" to false,
    )
}
