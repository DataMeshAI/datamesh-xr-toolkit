// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandBar
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.CommandDock
import com.datamesh.xr.toolkit.ui.HandMenu
import com.datamesh.xr.toolkit.ui.XrSlate
import com.datamesh.xr.toolkit.ui.XrSwitch

/** What the card says about hand input. */
enum class HandsStatus { SIMULATED, ON, STARTING, NO_PERMISSION, NONE }

/** The space round the card and the dock, dp. */
private const val PagePaddingDp = 24f

/**
 * The screen: a card with the shown step of [procedure], the [commands] in a dock under it, and, when [menuInline],
 * the hand menu beside it while [menu] is shown. It holds no state, so the screenshot test can draw it directly.
 *
 * On a headset ([menuInline] false) the app draws the hand menu in a panel of its own at `menu.pose`.
 * [onContentSize] gets the size the card and the dock need with their padding (dp, menu left out), which the app
 * sizes the main panel to.
 */
@Composable
fun MainScreen(
    commands: List<XrCommand>,
    menu: HandMenuEngine.HandMenuState,
    procedure: Procedure,
    model: ModelStatus,
    hands: HandsStatus,
    listening: Boolean,
    voiceAvailable: Boolean,
    onListen: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    menuInline: Boolean = true,
    onContentSize: (widthDp: Float, heightDp: Float) -> Unit = { _, _ -> },
) {
    val colors = LocalXrTheme.current.colors
    val steps = stringArrayResource(R.array.procedure_steps)
    val density = LocalDensity.current.density
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(PagePaddingDp.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            // Measured at its own height even in a window too small for it, so the panel can be sized to it.
            Modifier.wrapContentHeight(Alignment.Top, unbounded = true).onSizeChanged {
                onContentSize(it.width / density + 2 * PagePaddingDp, it.height / density + 2 * PagePaddingDp)
            },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            XrSlate(Modifier.width(CommandBar.CardWidth.dp), title = stringResource(R.string.app_name)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        stringResource(R.string.step_of, procedure.index + 1, procedure.stepCount),
                        style = XrType.Meta, color = colors.meta,
                    )
                    when {
                        procedure.finished -> Text(stringResource(R.string.all_done), style = XrType.Meta, color = colors.pass)
                        procedure.currentDone -> Text(stringResource(R.string.step_done), style = XrType.Meta, color = colors.pass)
                    }
                }
                // Three lines for every step, so the card keeps one size (the main panel is sized to it once).
                Text(steps.getOrElse(procedure.index) { "" }, style = XrType.Body, color = colors.textHi, minLines = 3)
                Text(stringResource(model.label), style = XrType.Meta, color = colors.meta)
                Text(stringResource(hands.label), style = XrType.Meta, color = colors.meta)
                // tutorial:k2-switch begin
                if (voiceAvailable) XrSwitch(stringResource(R.string.listen), listening, onListen)
                // tutorial:k2-switch end
            }
            CommandDock(commands, CommandBar.CardWidth.dp)
        }
        // tutorial:k1-draw begin
        if (menuInline && menu.shown) HandMenu(commands, menu.visuals)
        // tutorial:k1-draw end
    }
}

private val ModelStatus.label: Int
    get() = when (this) {
        ModelStatus.UNSUPPORTED -> R.string.model_unsupported
        ModelStatus.LOADING -> R.string.model_loading
        ModelStatus.SHOWN -> R.string.model_shown
        ModelStatus.FAILED -> R.string.model_failed
    }

private val HandsStatus.label: Int
    get() = when (this) {
        HandsStatus.SIMULATED -> R.string.hands_simulated
        HandsStatus.ON -> R.string.hands_on
        HandsStatus.STARTING -> R.string.hands_starting
        HandsStatus.NO_PERMISSION -> R.string.hands_no_permission
        HandsStatus.NONE -> R.string.hands_none
    }
