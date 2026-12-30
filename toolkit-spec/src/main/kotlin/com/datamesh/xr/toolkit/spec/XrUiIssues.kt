// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

/** How bad an [XrUiIssue] is. */
public enum class XrUiSeverity {
    /** The description is refused. */
    ERROR,

    /** The description is accepted; the problem is worth logging. */
    WARNING,
}

/**
 * One problem the parser found, written for a person or an AI to fix the description.
 *
 * @property severity whether the description is refused.
 * @property code the stable code of the problem, for example `limit.text` (the table in docs/spec/ui.md). Tests and
 * the conformance fixtures compare codes, never messages.
 * @property path where it is, as in docs/spec/ui.md: `root.children[3].label`, `anchors[0].entity`; the empty string
 * for the document as a whole.
 * @property message what is wrong, in English.
 * @property line the line where the value at [path] starts (1-based), or 0 when unknown.
 * @property column the column (1-based, in code points), or 0 when unknown.
 */
public class XrUiIssue(
    public val severity: XrUiSeverity,
    public val code: String,
    public val path: String,
    public val message: String,
    public val line: Int,
    public val column: Int,
) {
    override fun equals(other: Any?): Boolean =
        other is XrUiIssue && other.severity == severity && other.code == code && other.path == path &&
            other.message == message && other.line == line && other.column == column

    override fun hashCode(): Int = (severity.hashCode() * 31 + code.hashCode()) * 31 + path.hashCode()

    /** For example `error limit.text at root.children[0].text (3:20): text longer than 200 characters`. */
    override fun toString(): String {
        val where = if (path.isEmpty()) "the document" else path
        val at = if (line > 0) " ($line:$column)" else ""
        return "${severity.name.lowercase()} $code at $where$at: $message"
    }
}

/**
 * What [XrUiDoc.parse] found: the description when it has no errors, and every error and warning in a fixed order
 * (errors first, then by path, then by code).
 *
 * @property doc the description, or null when there is at least one error.
 * @property issues every problem found.
 */
public class XrUiParseResult internal constructor(public val doc: XrUiDoc?, public val issues: List<XrUiIssue>) {
    /** True when the description was accepted ([doc] is not null). Warnings do not count. */
    public val ok: Boolean get() = doc != null

    /** The errors among [issues]. */
    public val errors: List<XrUiIssue> get() = issues.filter { it.severity == XrUiSeverity.ERROR }

    /** The warnings among [issues]. */
    public val warnings: List<XrUiIssue> get() = issues.filter { it.severity == XrUiSeverity.WARNING }

    /** The description, or throws [XrUiException] with the errors. */
    public fun orThrow(): XrUiDoc = doc ?: throw XrUiException(errors)

    override fun toString(): String = if (issues.isEmpty()) "ok" else issues.joinToString("\n")
}

/**
 * Thrown by [XrUiParseResult.orThrow] and by [XrUi.doc] for a description with errors.
 *
 * @property issues the errors.
 */
public class XrUiException(public val issues: List<XrUiIssue>) :
    IllegalArgumentException(issues.joinToString("\n", prefix = "invalid UI description:\n"))

/** The fixed limits and names of the format `datamesh-xr-ui/1.0` (docs/spec/ui.md, "Limits"). */
public object XrUiFormat {
    /** The format's name, before the slash of `schema`. */
    public const val NAME: String = "datamesh-xr-ui"

    /** The major version this library reads. */
    public const val MAJOR: Int = 1

    /** The minor version this library knows. A newer minor version is read with warnings. */
    public const val MINOR: Int = 0

    /** The `schema` value this library writes. */
    public const val SCHEMA: String = "datamesh-xr-ui/1.0"

    /** The largest description, in bytes of UTF-8. */
    public const val MAX_BYTES: Int = 65_536

    /** The deepest node tree: the root is at depth 1, and a fallback is at the depth of the node it replaces. */
    public const val MAX_DEPTH: Int = 8

    /** The most nodes in a description, fallbacks included. */
    public const val MAX_NODES: Int = 64

    /** The longest string value anywhere in a description, in Unicode code points. */
    public const val MAX_TEXT: Int = 200

    /** The longest ID (view, anchor, entity, data or action), in characters. */
    public const val MAX_ID: Int = 128

    /** The deepest JSON nesting of objects and arrays, kit properties included. */
    public const val MAX_NESTING: Int = 32
}

/**
 * The closed icon set of `icon.name` and `button.icon`: generic names that renderers map to their own glyphs (on
 * Android, Material Symbols). A newer minor version of the format may add names; a reader that does not know a name in
 * such a description warns and shows no icon.
 */
public object XrUiIcons {
    /** Every icon name of format 1.0, in a fixed order. */
    public val names: List<String> = listOf(
        "add", "remove", "close", "check", "back", "forward", "up", "down", "refresh", "search",
        "settings", "info", "help", "warning", "error", "success", "home", "menu", "more", "play",
        "pause", "stop", "mic", "mic-off", "volume", "mute", "visible", "hidden", "lock", "unlock",
        "location", "flag", "time", "history", "list", "note", "send", "save", "edit", "delete",
    )

    private val set = names.toHashSet()

    /** True when [name] is in [names]. */
    public fun contains(name: String): Boolean = name in set
}
