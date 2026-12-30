// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.industrial

import com.datamesh.xr.toolkit.spec.XrToolKit
import com.datamesh.xr.toolkit.spec.XrToolKitNode

/**
 * The industrial kit's entry in the agent tools' node catalog (docs/spec/agent-tools.md, "Kits"): each node with a
 * sentence for the model and a JSON Schema of its own properties, the structure [IndustrialKit]'s check asks for.
 * The schemas check structure only; the kit's own check (anchors, data, the app's models, a held submit) still runs
 * before a view is shown.
 *
 * ```kotlin
 * val catalog = XrNodeCatalog.core.plus(IndustrialToolKit.kit)
 * ```
 */
public object IndustrialToolKit {
    private const val FIELD = """{"type": "string", "pattern": "^[A-Za-z][A-Za-z0-9._-]{0,63}$"}"""
    private const val ANCHOR = """{"type": "string", "minLength": 1}"""
    private const val TEXT = """{"type": "string", "minLength": 1, "maxLength": 200}"""

    /** `industrial/1.0` and its five nodes. */
    @JvmField
    public val kit: XrToolKit = XrToolKit(
        "${IndustrialKit.NAME}/1.0",
        listOf(
            XrToolKitNode(
                IndustrialKit.TREND,
                "A trend of one or two lines of the app's data over time, with the current value and one threshold line; " +
                    "goes in a card; shows only the data source's values",
                """{"properties": {"bind": {"type": "string", "pattern": "^data:"},
                    "window": {"type": "string", "pattern": "^PT([0-9]{1,4}H)?([0-9]{1,4}M)?([0-9]{1,6}S)?$"}},
                    "required": ["bind"]}""",
            ),
            XrToolKitNode(
                IndustrialKit.HIGHLIGHT,
                "A part of an entity highlighted (its anchor's entity is entity:<x>/part:<y>); 3D content in the root column; " +
                    "the overlay is approximate",
                """{"properties": {"anchor": $ANCHOR, "style": {"enum": ["outline", "glow"]},
                    "tone": {"enum": ["normal", "alert"]}, "label": $TEXT}, "required": ["anchor"]}""",
            ),
            XrToolKitNode(
                IndustrialKit.CUTAWAY,
                "The app's own cutaway model of the anchor's entity, with an optional focus part highlighted; 3D content in " +
                    "the root column; only mode variant",
                """{"properties": {"anchor": $ANCHOR, "focus": $ANCHOR, "mode": {"enum": ["variant"]}}, "required": ["anchor"]}""",
            ),
            XrToolKitNode(
                IndustrialKit.VOICE_FIELD,
                "A field the wearer fills by voice, read back and confirmed by Done; goes in a card; its value goes with the " +
                    "next action as a field",
                """{"properties": {"field": $FIELD, "label": $TEXT, "maxChars": {"type": "integer", "minimum": 1, "maximum": 200}},
                    "required": ["field", "label"]}""",
            ),
            XrToolKitNode(
                IndustrialKit.NUMBER_CONFIRM,
                "A number the wearer read by hand, read back and confirmed digit by digit, refused outside its range; goes in " +
                    "a card of a view whose submit button is held to confirm; a manual reading, not a measurement",
                """{"properties": {"field": $FIELD, "label": $TEXT, "unit": {"type": "string", "minLength": 1, "maxLength": 16},
                    "range": {"type": "array", "items": {"type": "number"}, "minItems": 2, "maxItems": 2}},
                    "required": ["field", "label", "range"]}""",
            ),
        ),
    )
}
