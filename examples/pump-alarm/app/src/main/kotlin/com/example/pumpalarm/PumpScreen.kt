// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.spec.DeviceProfile
import com.datamesh.xr.toolkit.spec.DisplayKind
import com.datamesh.xr.toolkit.theme.XrTheme
import com.datamesh.xr.toolkit.render.XrUiHost
import com.datamesh.xr.toolkit.render.XrUiHostContent
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrMaterialTheme
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.voice.PushToTalkStatus
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics

/** The card's width. */
const val CardWidthDp = 640

/**
 * What the main panel shows until the cards have panels of their own (off Android XR, and in Full Space until the head
 * pose is known): the current view's cards ([host]), then a short status block: the app's last message, "Hold to
 * talk", the button for device check D5 ([SwapLaterButton]) and the detected device (the "Device" line of the device
 * checklist). It holds no state, so the screenshot test draws it directly.
 */
@Composable
fun PumpScreen(
    host: XrUiHost,
    device: String,
    message: String?,
    talking: PushToTalkStatus,
    voiceAvailable: Boolean,
    talk: TalkButton,
    modifier: Modifier = Modifier,
    onSwapLater: () -> Unit = {},
) {
    val colors = LocalXrTheme.current.colors
    run {
        Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            XrUiHostContent(host, Modifier.width(CardWidthDp.dp))
            if (message != null) {
                Text(message, style = XrType.Meta, color = colors.text, modifier = Modifier.width(CardWidthDp.dp).padding(horizontal = 8.dp))
            }
            // One line under the card: "Hold to talk", the swap button and the detected device, so the panel stays low.
            Row(
                Modifier.width(CardWidthDp.dp).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (voiceAvailable) HoldToTalkButton(talking, talk)
                SwapLaterButton(onSwapLater)
                Text("Device: $device", style = XrType.Meta, color = colors.meta)
            }
        }
    }
}

/**
 * The status strip, [StripWidthDp] x [StripHeightDp]: "Hold to talk" ([HoldToTalkButton]), the button for device check D5
 * ([SwapLaterButton]), and the detected device or the app's last message. In Full Space it is a small panel of its own
 * beside the cards ([StatusStripPanel]).
 */
@Composable
fun StatusStrip(
    device: String,
    message: String?,
    talking: PushToTalkStatus,
    voiceAvailable: Boolean,
    talk: TalkButton,
    onSwapLater: () -> Unit = {},
) {
    val colors = LocalXrTheme.current.colors
    Column(
        Modifier.width(StripWidthDp.dp).background(colors.panel, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (voiceAvailable) HoldToTalkButton(talking, talk)
            SwapLaterButton(onSwapLater)
        }
        // While the recogniser listens (the button held, or four fingers forward, palm up): a "Listening…" chip. Otherwise the
        // app's message (a refused submit, a view swap) in the body text colour, on up to two lines, so the wearer
        // reads why a hold did nothing; the device line, when there is no message, stays dim.
        if (talking != PushToTalkStatus.IDLE) {
            Text(ListeningChipText, style = XrType.Meta, color = colors.textHi, maxLines = 1,
                modifier = Modifier.background(colors.accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 2.dp))
        } else if (message != null) {
            Text(message, style = XrType.Meta, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        } else {
            Text("Device: $device", style = XrType.Meta, color = colors.meta, maxLines = 1)
        }
    }
}

/**
 * "Hold to talk": the recogniser listens while it is held and stops a moment after it is let go ([PumpTalk]). Pressed
 * with the system's pointer (a pinch held) or a touch; TalkBack's double tap (its click action) listens for one
 * utterance instead. At least 48 dp high, the same as the other buttons; it says "Listening" while it listens and
 * "Wait" while the app reads something back.
 */
@Composable
fun HoldToTalkButton(status: PushToTalkStatus, talk: TalkButton) {
    val colors = LocalXrTheme.current.colors
    val label = when (status) {
        PushToTalkStatus.LISTENING, PushToTalkStatus.FINISHING -> "Listening"
        PushToTalkStatus.WAITING -> "Wait"
        PushToTalkStatus.IDLE -> HoldToTalkLabel
    }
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
                contentDescription = HoldToTalkLabel
                onClick(label = "Talk once") { talk.onTap(); true }
            }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = XrType.Meta, color = if (active) colors.textHi else colors.text, maxLines = 1)
    }
}

const val HoldToTalkLabel = "Hold to talk"

/** The chip on the status strip while the recogniser listens. */
const val ListeningChipText = "Listening…"

/**
 * "Swap view in 2 s (test)", for device check D5: two seconds after it is pressed the app swaps to another view
 * ([PumpViews.swapTarget]), so the wearer can be pinching on a button when the new view comes, and check that letting
 * go fires nothing on it. A test control of the app, not part of any generated view.
 */
@Composable
fun SwapLaterButton(onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(SwapLaterLabel, style = XrType.Meta)
    }
}

const val SwapLaterLabel = "Swap view in 2 s (test)"

const val StripWidthDp = 440
const val StripHeightDp = 112

/** The app's themes, by display. */
object PumpThemes {
    /**
     * Additive on optical see-through glasses (black is transparent, light is the ink); Passthrough, with its nearly
     * opaque dark plates, on video see-through and opaque displays. Both draw dark fills, which the validator's
     * see-through rule expects (`lightFills = false`).
     */
    fun forDevice(profile: DeviceProfile): XrTheme = when (profile.display.kind.value) {
        DisplayKind.OPTICAL_SEE_THROUGH -> XrThemes.Additive
        else -> XrThemes.Passthrough
    }
}

/** This app's theme, [theme], for the toolkit's components and Material 3 alike. */
@Composable
fun PumpTheme(theme: XrTheme = XrThemes.Additive, content: @Composable () -> Unit) {
    XrMaterialTheme(theme, content)
}
