// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.feedback

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.xrGlass
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * A small chip confirming a voice command, for example "Heard: Confirm" (your text, in your app's language). It appears
 * when [text] becomes non-null (or [key] changes while it is), holds and fades out on [timing], keeping the last text
 * while it fades even if [text] goes back to null. Feed it the heard label of your voice glue, for example
 * `VoiceCommands.heard` from toolkit-voice, formatted by you.
 *
 * TalkBack announces the text when the chip appears (a polite live region).
 *
 * @param text the chip's text, or null when nothing was heard.
 * @param modifier the chip's modifier.
 * @param timing fade in, hold and fade out.
 * @param key changes to show the chip again for the same text (for example a counter per command run).
 */
@Composable
public fun XrHeardChip(text: String?, modifier: Modifier = Modifier, timing: HeardChipTiming = HeardChipTiming(), key: Any? = text) {
    var shown by remember { mutableStateOf<String?>(null) }
    var alpha by remember { mutableFloatStateOf(0f) }
    // The fade runs in the composable's scope, not in the effect, so text going back to null does not cut it short.
    val scope = rememberCoroutineScope()
    var fade by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(key) {
        val t = text ?: return@LaunchedEffect
        fade?.cancel()
        fade = scope.launch {
            shown = t
            val start = withFrameMillis { it }
            var elapsed = 0L
            while (timing.isVisible(elapsed)) {
                alpha = timing.alphaAt(elapsed)
                elapsed = withFrameMillis { it } - start
            }
            alpha = 0f
            shown = null
        }
    }
    val label = shown ?: return
    val theme = LocalXrTheme.current
    Row(
        modifier.alpha(alpha).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .xrGlass(theme.colors.backplate, RoundedCornerShape(50), theme.colors, theme.shapes.edgeWidth)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(8.dp).background(theme.colors.pass, CircleShape))
        Text(label, style = XrType.Meta, color = theme.colors.textHi)
    }
}
