// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType

/**
 * A slate (a card; the MRTK3 slate pattern): the theme's panel with an optional [title] bar over a hairline, then
 * [content] in a column (24 dp padding, 12 dp between rows). TalkBack reads the title as a heading.
 */
@Composable
public fun XrSlate(modifier: Modifier = Modifier, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val theme = LocalXrTheme.current
    Column(modifier.xrGlass(theme.colors.panel, theme.shapes.panel, theme.colors, theme.shapes.edgeWidth)) {
        if (title != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(8.dp).background(theme.colors.accent, CircleShape))
                Text(title, style = XrType.Meta, color = theme.colors.meta, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() })
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(theme.colors.hairline))
        }
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

/**
 * A tooltip (the MRTK3 tooltip pattern): [text] on a small plate; with [connectorDp] > 0, a line of that length hangs
 * from its bottom centre to a dot, pointing at the thing it labels. TalkBack reads it as one item, [text]; the
 * connector is decorative.
 */
@Composable
public fun XrTooltip(text: String, modifier: Modifier = Modifier, connectorDp: Dp = 0.dp) {
    val theme = LocalXrTheme.current
    Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.xrGlass(theme.colors.backplate, RoundedCornerShape(10.dp), theme.colors, theme.shapes.edgeWidth).padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text(text, style = XrType.Meta, color = theme.colors.textHi, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (connectorDp > 0.dp) {
            Box(Modifier.width(1.5.dp).height(connectorDp).background(theme.colors.meta.copy(alpha = 0.8f)))
            Box(Modifier.size(6.dp).background(theme.colors.meta, CircleShape))
        }
    }
}

/**
 * [count] pages as dots: the current one, [page], larger and in the accent colour. The dots are drawn only; for
 * TalkBack pass [stateDescription], the words for the position in your app's language (for example "Page 2 of 5"),
 * as the toolkit ships no strings.
 */
@Composable
public fun XrPageDots(page: Int, count: Int, modifier: Modifier = Modifier, stateDescription: String? = null) {
    val theme = LocalXrTheme.current
    val a11y = if (stateDescription == null) Modifier else Modifier.semantics(mergeDescendants = true) { this.stateDescription = stateDescription }
    Row(modifier.then(a11y), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { i ->
            Box(Modifier.size(if (i == page) 8.dp else 6.dp).background(if (i == page) theme.colors.accent else theme.colors.faint, CircleShape))
        }
    }
}
