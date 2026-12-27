// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.MenuMode
import com.datamesh.xr.toolkit.commands.PresenterPolicy
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.HandAvailability
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.XrFocusList
import com.datamesh.xr.toolkit.ui.XrFocusRow
import com.datamesh.xr.toolkit.ui.xrGlass

/** The length of the self-playing key script, milliseconds. */
private const val FocusLoopMs = 14_000L

/**
 * The scripted keys: (ms into the loop, key code). From the list's first command: down, down, confirm (runs the third),
 * down (skips the disabled fourth), then up three times back to the first; up again (past the list's start: the screen
 * moves focus to the row above, on its first command), right, right, confirm (runs the row's third), right (past the
 * row's end: nothing beyond, so focus stays), and down (back to the list, on the command it kept).
 */
private val FocusScript = listOf(
    1_000L to KeyEvent.KEYCODE_DPAD_DOWN,
    2_000L to KeyEvent.KEYCODE_DPAD_DOWN,
    3_000L to KeyEvent.KEYCODE_DPAD_CENTER,
    4_000L to KeyEvent.KEYCODE_DPAD_DOWN,
    5_000L to KeyEvent.KEYCODE_DPAD_UP,
    6_000L to KeyEvent.KEYCODE_DPAD_UP,
    7_000L to KeyEvent.KEYCODE_DPAD_UP,
    8_000L to KeyEvent.KEYCODE_DPAD_UP,
    9_000L to KeyEvent.KEYCODE_DPAD_RIGHT,
    10_000L to KeyEvent.KEYCODE_DPAD_RIGHT,
    11_000L to KeyEvent.KEYCODE_DPAD_CENTER,
    12_000L to KeyEvent.KEYCODE_DPAD_RIGHT,
    13_000L to KeyEvent.KEYCODE_DPAD_DOWN,
)

/**
 * The focus-list presenter ([XrFocusList]) as a monocular display would use it: [PresenterPolicy.decide] with
 * `focusOnly` picks it, and a scripted D-pad moves focus and runs a command, as real keys would (the script sends key
 * events to the window). Above it, a row of step commands ([XrFocusRow] with `requestFocus = false`, so the list keeps
 * the first focus): up from the list's first command moves to it. Stop the script to drive it with a keyboard, D-pad
 * or touchpad.
 *
 * @param onRun called with the label of each command that runs (the screenshot test counts them).
 */
@Composable
fun FocusListDemo(modifier: Modifier = Modifier, onRun: (String) -> Unit = {}) {
    var ran by remember { mutableStateOf<String?>(null) }
    var auto by remember { mutableStateOf(true) }
    val view = LocalView.current
    fun c(label: String, icon: ImageVector, style: CommandStyle, enabled: Boolean = true) =
        XrCommand(label, icon, style, enabled) { ran = label; onRun(label) }
    val commands = listOf(
        c(stringResource(R.string.cmd_confirm), Icons.Rounded.Check, CommandStyle.FILLED),
        c(stringResource(R.string.cmd_next), Icons.Rounded.Refresh, CommandStyle.TONAL),
        c(stringResource(R.string.cmd_edit), Icons.Rounded.Edit, CommandStyle.TONAL),
        c(stringResource(R.string.cmd_disabled), Icons.Rounded.Warning, CommandStyle.TONAL, enabled = false),
        c(stringResource(R.string.cmd_back), Icons.Rounded.Close, CommandStyle.TEXT),
    )
    val stepCommands = listOf(
        c(stringResource(R.string.focus_row_previous), Icons.AutoMirrored.Rounded.KeyboardArrowLeft, CommandStyle.TONAL),
        c(stringResource(R.string.focus_row_repeat), Icons.Rounded.Refresh, CommandStyle.TONAL),
        c(stringResource(R.string.focus_row_next), Icons.AutoMirrored.Rounded.KeyboardArrowRight, CommandStyle.TONAL),
    )
    val presenter = PresenterPolicy.decide(MenuMode.DEFAULT, HandAvailability.UNSUPPORTED, handSeen = false, sinceModeMs = 0L,
        dockRequested = false, focusOnly = true).presenter

    LaunchedEffect(auto) {
        if (!auto) return@LaunchedEffect
        var start = -1L
        var last = -1L
        while (true) {
            withFrameMillis { ms ->
                if (start < 0) start = ms
                val t = (ms - start) % FocusLoopMs
                // Each key once per loop, when the loop time passes it.
                val prev = if (t < last) -1L else last
                for ((at, code) in FocusScript) {
                    if (prev < at && t >= at) {
                        view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                        view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
                    }
                }
                last = t
            }
        }
    }

    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.focus_list_intro), style = XrType.Meta, color = XrThemes.Additive.colors.meta)
        OutlinedButton(onClick = { auto = !auto }) {
            Text(stringResource(if (auto) R.string.focus_list_auto_on else R.string.focus_list_auto_off))
        }
        Text(stringResource(R.string.focus_list_presenter, presenter.name), style = XrType.Body, color = XrThemes.Additive.colors.text)
        Text(ran?.let { stringResource(R.string.focus_list_ran, it) } ?: "", style = XrType.Body, color = XrThemes.Additive.colors.textHi)
        XrThemeProvider(XrThemes.DisplayGlasses) {
            val theme = LocalXrTheme.current
            Text(stringResource(R.string.focus_row_intro), style = XrType.Meta, color = XrThemes.Additive.colors.meta)
            XrFocusRow(stepCommands, Modifier.width(440.dp).xrGlass(theme.colors.panel, theme.shapes.panel, theme.colors).padding(12.dp),
                requestFocus = false)
            XrFocusList(commands, Modifier.width(320.dp).xrGlass(theme.colors.panel, theme.shapes.panel, theme.colors).padding(12.dp))
        }
    }
}
