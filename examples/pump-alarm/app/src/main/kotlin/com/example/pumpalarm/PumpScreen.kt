// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.render.XrUiHost
import com.datamesh.xr.toolkit.render.XrUiHostContent
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrMaterialTheme
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.XrSwitch

/** The card's width. */
const val CardWidthDp = 640

/**
 * What the main panel shows: the current view's cards ([host]), then a short status block: the app's last message,
 * the listen switch and the detected device (the "Device" line of the device checklist). It holds no state, so the
 * screenshot test draws it directly. The main panel is sized to it once, so no empty panel shows around the card.
 */
@Composable
fun PumpScreen(
    host: XrUiHost,
    device: String,
    message: String?,
    listening: Boolean,
    voiceAvailable: Boolean,
    onListen: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalXrTheme.current.colors
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        XrUiHostContent(host, Modifier.width(CardWidthDp.dp))
        if (message != null) {
            Text(message, style = XrType.Meta, color = colors.text, modifier = Modifier.width(CardWidthDp.dp).padding(horizontal = 8.dp))
        }
        // One line under the card: the listen switch and the detected device, so the panel stays low.
        Row(
            Modifier.width(CardWidthDp.dp).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (voiceAvailable) XrSwitch("Listen", listening, onListen)
            Text("Device: $device", style = XrType.Meta, color = colors.meta)
        }
    }
}

/**
 * This app's theme: Additive, for optical see-through glasses (black is transparent, light is the ink). Its fills are
 * dark, which the validator's see-through rule expects (`lightFills = false`).
 */
@Composable
fun PumpTheme(content: @Composable () -> Unit) {
    XrMaterialTheme(XrThemes.Additive, content)
}
