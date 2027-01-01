// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.xrstarter

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.datamesh.xr.toolkit.voice.PushToTalkStatus
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics

/**
 * The screen: a card with the [commands] in a dock under it, and the hand menu beside it while [menu] is shown. It
 * holds no state, so the screenshot test can draw it directly.
 *
 * On a headset, draw the hand menu in its own spatial panel at `menu.pose` instead (see the toolkit's sample app).
 */
@Composable
fun MainScreen(
    commands: List<XrCommand>,
    menu: HandMenuEngine.HandMenuState,
    status: String?,
    talking: PushToTalkStatus,
    voiceAvailable: Boolean,
    talk: TalkButton,
    modifier: Modifier = Modifier,
) {
    val colors = LocalXrTheme.current.colors
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(24.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            XrSlate(Modifier.width(CommandBar.CardWidth.dp), title = stringResource(R.string.app_name)) {
                Text(status ?: stringResource(R.string.status_idle), style = XrType.Body, color = colors.textHi)
                // tutorial:k2-switch begin
                if (voiceAvailable) HoldToTalkButton(stringResource(R.string.hold_to_talk), talking, talk)
                // tutorial:k2-switch end
            }
            CommandDock(commands, CommandBar.CardWidth.dp)
        }
        // tutorial:k1-draw begin
        if (menu.shown) HandMenu(commands, menu.visuals)
        // tutorial:k1-draw end
    }
}

/**
 * "Hold to talk": the recognizer listens while it is held and stops a moment after it is let go ([AppTalk]). Pressed
 * with the system's pointer (a pinch held) or a touch; TalkBack's double tap (its click action) listens for one
 * utterance. At least 48 dp high; it shows [PushToTalkStatus.LISTENING] with the accent outline.
 */
@Composable
fun HoldToTalkButton(label: String, status: PushToTalkStatus, talk: TalkButton) {
    val colors = LocalXrTheme.current.colors
    val active = status != PushToTalkStatus.IDLE
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 132.dp)
            .background(if (active) colors.pressedFill else colors.tonalFill, RoundedCornerShape(24.dp))
            .border(if (active) 2.dp else 1.dp, if (active) colors.accent else colors.edge, RoundedCornerShape(24.dp))
            .pointerInput(talk) {
                detectTapGestures(onPress = {
                    talk.onPress()
                    tryAwaitRelease()
                    talk.onRelease()
                })
            }
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick(label = "Talk once") { talk.onTap(); true }
            }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (active) stringResource(R.string.listening) else label, style = XrType.Meta, color = if (active) colors.textHi else colors.text, maxLines = 1)
    }
}
