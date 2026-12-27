// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.os.SystemClock
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.MenuMode
import com.datamesh.xr.toolkit.commands.PresenterPolicy
import com.datamesh.xr.toolkit.input.HandAvailability
import com.datamesh.xr.toolkit.input.InputModality
import com.datamesh.xr.toolkit.input.InputModalityTracker
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.toInputModality
import com.datamesh.xr.toolkit.ui.xrGlass

/** The length of the self-playing script, milliseconds. */
private const val ModalityLoopMs = 10_000L

/**
 * What the script reports [t] ms into the loop, or null: a hand poking, then a mouse, one voice command, a controller
 * and the D-pad, each reported every frame (the voice command once).
 */
internal fun modalityScript(t: Long, frameMs: Long): InputModality? = when {
    t < 2_500 -> InputModality.HAND_POKE
    t < 5_000 -> InputModality.MOUSE
    t in 5_200 until 5_200 + frameMs -> InputModality.VOICE
    t in 5_500 until 8_000 -> InputModality.CONTROLLER
    t >= 8_000 -> InputModality.FOCUS
    else -> null
}

/**
 * [InputModalityTracker] driven by a script (and, with the script stopped, by this page's own touch, mouse and key
 * input): the active modality, the last one reported, and what [PresenterPolicy.decide] with `modality` picks for a
 * hand-menu screen.
 *
 * @param onActive called with the active modality whenever it changes (the screenshot test follows it).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModalityDemo(modifier: Modifier = Modifier, onActive: (InputModality?) -> Unit = {}) {
    var now by remember { mutableLongStateOf(0L) }
    val tracker = remember { InputModalityTracker { now } }
    val active by tracker.active.collectAsState()
    var reported by remember { mutableStateOf<InputModality?>(null) }
    var auto by remember { mutableStateOf(true) }
    val latestOnActive by rememberUpdatedState(onActive)
    fun report(m: InputModality?, ms: Long) {
        if (m == null) return
        now = ms
        reported = m
        tracker.report(m)
    }

    LaunchedEffect(active) { latestOnActive(active) }
    LaunchedEffect(auto) {
        if (!auto) return@LaunchedEffect
        var start = -1L
        var last = -1L
        while (true) {
            withFrameMillis { ms ->
                if (start < 0) start = ms
                val frame = if (last < 0) 16L else (ms - last).coerceAtLeast(1L)
                last = ms
                report(modalityScript((ms - start) % ModalityLoopMs, frame), ms)
            }
        }
    }

    val presenter = PresenterPolicy.decide(MenuMode.HAND, HandAvailability.RUNNING, handSeen = true, sinceModeMs = 0L,
        dockRequested = false, focusOnly = false, modality = active).presenter
    Column(
        modifier.fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        if (!auto) e.changes.firstOrNull()?.let { report(it.type.toInputModality(), it.uptimeMillis) }
                    }
                }
            }
            .onKeyEvent { e ->
                if (!auto && e.type == KeyEventType.KeyDown) report(InputModality.FOCUS, SystemClock.uptimeMillis())
                false
            }
            .focusable()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.modality_intro), style = XrType.Meta, color = XrThemes.Additive.colors.meta)
        OutlinedButton(onClick = { auto = !auto }) {
            Text(stringResource(if (auto) R.string.modality_auto_on else R.string.modality_auto_off))
        }
        XrThemeProvider(XrThemes.Mrtk3Style) {
            val theme = LocalXrTheme.current
            Column(Modifier.xrGlass(theme.colors.panel, theme.shapes.panel, theme.colors).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.modality_active, active?.name ?: stringResource(R.string.modality_none)),
                    style = XrType.Title, color = theme.colors.textHi)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in InputModality.entries) {
                        val on = m == active
                        Text(m.name, style = XrType.Meta, color = if (on) theme.colors.accent else theme.colors.meta,
                            modifier = Modifier.xrGlass(if (on) theme.colors.accent.copy(alpha = 0.2f) else theme.colors.backplate, theme.shapes.button,
                                theme.colors).padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
                Text(stringResource(R.string.modality_reported, reported?.name ?: "-"), style = XrType.Body, color = theme.colors.text)
                Text(stringResource(R.string.modality_presenter, presenter.name), style = XrType.Body, color = theme.colors.text)
            }
        }
    }
}
