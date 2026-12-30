// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.industrial

import com.datamesh.xr.toolkit.render.XrUiHost
import com.datamesh.xr.toolkit.spec.XrUiButton
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiIssue
import com.datamesh.xr.toolkit.spec.XrUiKitNode
import com.datamesh.xr.toolkit.spec.XrUiNode
import com.datamesh.xr.toolkit.spec.XrUiSeverity

/**
 * The kit's check of one node (docs/kit-industrial.md, "Checks"): its properties, what it refers to, and the data and
 * models the app has. Runs off the main thread before the view is shown; an error refuses the view.
 */
internal class IndustrialChecks(
    private val node: XrUiKitNode,
    private val path: String,
    private val doc: XrUiDoc,
    private val host: XrUiHost,
    private val trends: IndustrialTrendData,
    private val cutaways: IndustrialCutaways,
) {
    private val out = ArrayList<XrUiIssue>()
    private val p = node.properties

    fun run(): List<XrUiIssue> {
        when (node.type) {
            IndustrialKit.TREND -> trend()
            IndustrialKit.HIGHLIGHT -> highlight()
            IndustrialKit.CUTAWAY -> cutaway()
            IndustrialKit.VOICE_FIELD -> voiceField()
            IndustrialKit.NUMBER_CONFIRM -> numberConfirm()
        }
        return out
    }

    private fun error(code: String, at: String, message: String) {
        out += XrUiIssue(XrUiSeverity.ERROR, code, if (at.isEmpty()) path else "$path.$at", message, 0, 0)
    }

    private fun warning(code: String, at: String, message: String) {
        out += XrUiIssue(XrUiSeverity.WARNING, code, if (at.isEmpty()) path else "$path.$at", message, 0, 0)
    }

    /** A string property; reports it when missing (if [required]) or not a string. */
    private fun string(key: String, required: Boolean): String? {
        val v = p[key]
        if (v == null) {
            if (required) error("industrial.property", key, "\"${node.type}\" needs \"$key\"")
            return null
        }
        if (v !is String || v.isBlank()) {
            error("industrial.property", key, "\"$key\" must be a non-empty string")
            return null
        }
        return v
    }

    private fun oneOf(key: String, values: Set<String>) {
        val v = string(key, required = false) ?: return
        if (v !in values) error("industrial.property", key, "\"$key\" is one of ${values.joinToString { "\"$it\"" }}, not \"$v\"")
    }

    private fun anchor(key: String, required: Boolean): String? {
        val id = string(key, required) ?: return null
        val a = entityOf(doc, id)
        if (a == null) {
            error("industrial.anchor", key, "no anchor \"$id\": add it to \"anchors\"")
            return null
        }
        return a.entityId
    }

    private fun trend() {
        val bind = p["bind"] as? String
        if (bind == null) {
            error("industrial.property", "bind", "\"industrial.trend\" needs \"bind\": \"data:<id>\" of the trend's data")
        } else if (!trends.has(bind.removePrefix("data:"))) {
            error("industrial.data", "bind", "the app's trend data has no \"${bind.removePrefix("data:")}\"")
        }
        val window = string("window", required = false)
        if (window != null && isoDurationMs(window) == null) {
            error("industrial.property", "window", "\"window\" is a duration of hours, minutes or seconds such as \"PT30M\", not \"$window\"")
        }
    }

    private fun highlight() {
        val entity = anchor("anchor", required = true)
        if (entity != null && !PART.matches(entity)) {
            error("industrial.part", "anchor", "a highlight is of a part of an entity: the anchor's entity is \"entity:<x>/part:<y>\", not \"entity:$entity\"")
        }
        oneOf("style", setOf("outline", "glow"))
        oneOf("tone", setOf("normal", "alert"))
        string("label", required = false)
    }

    private fun cutaway() {
        val entity = anchor("anchor", required = true)
        anchor("focus", required = false)
        when (val mode = p["mode"] ?: "variant") {
            "variant" -> if (entity != null && !cutaways.has(entity)) {
                error("industrial.cutaway", "anchor", "the app has no cutaway model of \"$entity\": without one, leave the cutaway out")
            }
            "xray" -> error("industrial.property", "mode",
                "\"mode\": \"xray\" is not supported: whether the platform can draw a model's shell see-through is not verified. Use \"variant\"")
            else -> error("industrial.property", "mode", "\"mode\" is \"variant\", not \"$mode\"")
        }
    }

    private fun field() {
        val f = string("field", required = true)
        if (f != null && !FIELD.matches(f)) error("industrial.property", "field", "\"field\" is a name such as \"gaugeReading\": letters, digits, \".\", \"_\" or \"-\"")
        string("label", required = true)
    }

    private fun voiceField() {
        field()
        val max = p["maxChars"]
        if (max != null && (max !is Double || max != Math.rint(max) || max < 1 || max > VoiceFieldBinding.MAX_TEXT)) {
            error("industrial.property", "maxChars", "\"maxChars\" is a whole number from 1 to ${VoiceFieldBinding.MAX_TEXT}")
        }
    }

    private fun numberConfirm() {
        field()
        string("unit", required = false)
        val r = p["range"]
        if (r == null) {
            error("industrial.property", "range", "\"industrial.numberConfirm\" needs \"range\": [min, max]; a number outside it is refused")
        } else if (r !is List<*> || r.size != 2 || r.any { it !is Double } || (r[0] as Double) >= (r[1] as Double)) {
            error("industrial.property", "range", "\"range\" is [min, max], two numbers with min below max")
        }
        // The reading goes out with the view's submit button, which should be held to confirm.
        val held = buttons(doc.root).any { b ->
            val c = host.actions.consequenceOf(b.actionId) ?: return@any false
            val need = host.limits?.confirmationFor(c, b.confirm) ?: c
            need == XrUiConfirm.HOLD
        }
        if (!held) {
            error("industrial.submit", "", "no button of this view is held to confirm: the reading goes out with the view's submit, " +
                "which must be held; register its action as HOLD")
        }
    }

    private fun buttons(n: XrUiNode): List<XrUiButton> = when (n) {
        is XrUiButton -> listOf(n)
        is XrUiKitNode -> emptyList()
        else -> n.children.flatMap(::buttons)
    }

    private companion object {
        val PART = Regex("[^/]+/part:.+")
        val FIELD = Regex("[A-Za-z][A-Za-z0-9._-]{0,63}")
    }
}
