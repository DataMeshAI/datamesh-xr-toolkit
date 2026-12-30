// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.industrial

import com.datamesh.xr.toolkit.render.XrUiHost
import com.datamesh.xr.toolkit.render.XrUiKitBinding
import com.datamesh.xr.toolkit.render.XrUiKitRenderer
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiIssue
import com.datamesh.xr.toolkit.spec.XrUiKitNode
import com.datamesh.xr.toolkit.spec.XrUiKitSizes
import com.datamesh.xr.toolkit.spec.XrUiVersion
import com.datamesh.xr.toolkit.voice.NoSpokenFeedback
import com.datamesh.xr.toolkit.voice.SpokenFeedback

/**
 * The industrial kit, `industrial/1.0` (docs/kit-industrial.md): five nodes for work on site, drawn by
 * toolkit-render's host in place of their fallbacks once installed.
 *
 * | Node | What it is |
 * |---|---|
 * | `industrial.trend` | A line chart readable on glasses: at most 2 lines, the current value and threshold lines only |
 * | `industrial.highlight` | A part of an entity (`entity:<x>/part:<y>`) highlighted, as 3D content |
 * | `industrial.cutaway` | The app's own cutaway model of an entity in place of the whole one (`mode: variant`), as 3D content |
 * | `industrial.voiceField` | A field filled by voice: read back, confirmed by its confirm word or button, and editable |
 * | `industrial.numberConfirm` | A number the wearer read by hand: read back, confirmed digit by digit, refused out of range |
 *
 * Nothing here measures anything: the trend shows only the data source's values, a highlight or a cutaway only shows
 * roughly where a part is, and a number confirmed here is labelled as a manual reading.
 *
 * ```kotlin
 * val kits = remember { listOf(IndustrialKit(trends = trendData, cutaways = cutaways, voice = tts)) }
 * val host = rememberXrUiHost(limits, actions, data, kits = kits)
 * ```
 *
 * @param trends where the trends' points come from, by data ID (the current value's text comes from the host's data).
 * @param cutaways the app's cutaway models, by entity; without them a view with a cutaway is refused.
 * @param words the kit's text, in English unless the app gives its own.
 * @param voice speaks read-backs (for example toolkit-voice's `SystemTextToSpeech`); none by default, and the read-back is
 *   always shown too.
 */
public class IndustrialKit @JvmOverloads constructor(
    private val trends: IndustrialTrendData = IndustrialTrendData.None,
    private val cutaways: IndustrialCutaways = IndustrialCutaways.None,
    public val words: IndustrialWords = IndustrialWords(),
    private val voice: SpokenFeedback = NoSpokenFeedback,
) : XrUiKitRenderer {
    override val name: String = NAME
    override val version: XrUiVersion = XrUiVersion(1, 0)
    override val sizes: XrUiKitSizes = IndustrialSizes(words)

    override fun handles(type: String): Boolean = type in TYPES

    override fun inScene(node: XrUiKitNode): Boolean = node.type == HIGHLIGHT || node.type == CUTAWAY

    override fun check(node: XrUiKitNode, path: String, doc: XrUiDoc, host: XrUiHost): List<XrUiIssue> =
        IndustrialChecks(node, path, doc, host, trends, cutaways).run()

    override fun bind(node: XrUiKitNode, doc: XrUiDoc, host: XrUiHost): XrUiKitBinding = when (node.type) {
        TREND -> TrendBinding(node, host, trends)
        HIGHLIGHT -> HighlightBinding(node, doc, host, words)
        CUTAWAY -> CutawayBinding(node, doc, host, words)
        VOICE_FIELD -> VoiceFieldBinding(node, host, words, voice)
        NUMBER_CONFIRM -> NumberConfirmBinding(node, host, words, voice)
        else -> throw IllegalArgumentException("\"${node.type}\" is not a node of $NAME/$version")
    }

    /** The kit's name and node types. */
    public companion object {
        /** The kit's name, as in a description's `kits`: `industrial`. */
        public const val NAME: String = "industrial"

        /** `industrial.trend`. */
        public const val TREND: String = "industrial.trend"

        /** `industrial.highlight`. */
        public const val HIGHLIGHT: String = "industrial.highlight"

        /** `industrial.cutaway`. */
        public const val CUTAWAY: String = "industrial.cutaway"

        /** `industrial.voiceField`. */
        public const val VOICE_FIELD: String = "industrial.voiceField"

        /** `industrial.numberConfirm`. */
        public const val NUMBER_CONFIRM: String = "industrial.numberConfirm"

        internal val TYPES = setOf(TREND, HIGHLIGHT, CUTAWAY, VOICE_FIELD, NUMBER_CONFIRM)
    }
}
