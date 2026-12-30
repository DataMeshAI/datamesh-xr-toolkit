// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.sim.SimCommand
import com.datamesh.xr.toolkit.sim.SimHandConfig
import com.datamesh.xr.toolkit.sim.SimulatedHandSource
import com.datamesh.xr.toolkit.solvers.PanelFrame
import com.datamesh.xr.toolkit.solvers.manipulation.OrientedBox

/** The log tag of the debug receiver: each command is logged as done, failed or ignored. */
const val SimLogTag: String = "XrStarterSim"

/** The launch extra that asks a debug build for simulated hands: `adb shell am start ... --ez sim true`. */
const val SimExtra: String = "sim"

/**
 * Debug builds: the device's hands ([deviceHands]) when there are any, as in a release build, so the debug build
 * works on a headset. Launched with `--ez sim true`, or where there are no device hands (a phone, Robolectric),
 * simulated hands instead, so the hand menu and the vice can be tried on the emulator and in tests.
 *
 * Simulated hands are posed from [simHead]: on Android XR, an eye estimated from the main panel (the emulator's own
 * head pose is not where its camera is), so the hands, the hand menu at the palm and the vice stay in view. While the
 * app is shown, adb drives them with the toolkit's text commands and this app's own, sent to the action
 * `<applicationId>.SIM_HAND` ([runSimCommand]):
 *
 * ```
 * adb shell am broadcast -p <applicationId> -a <applicationId>.SIM_HAND --es cmd "palm_up:left"
 * ```
 *
 * With the device's hands in use, commands are logged as ignored. Release builds use the hands in `src/release`.
 */
@Composable
fun rememberAppHands(
    menu: () -> HandMenuEngine.HandMenuState,
    buttonCount: Int,
    deviceHands: HandSource? = null,
    simHead: () -> Pose3? = { null },
    vice: () -> OrientedBox? = { null },
): AppHands {
    val context = LocalContext.current
    val askedForSim = remember { (context as? Activity)?.intent?.getBooleanExtra(SimExtra, false) == true }
    val currentHead by rememberUpdatedState(simHead)
    // tutorial:k1-sim-hands begin
    val hands = remember {
        SimulatedHandSource(headPose = { currentHead() ?: HeadPose.DEFAULT }, AppSimHandConfig, SystemClock::uptimeMillis)
    }
    // tutorial:k1-sim-hands end
    val simulated = useSimulatedHands(askedForSim, deviceHands != null)
    val count by rememberUpdatedState(buttonCount)
    val currentMenu by rememberUpdatedState(menu)
    val currentVice by rememberUpdatedState(vice)
    val active by rememberUpdatedState(simulated)
    DisposableEffect(hands) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val text = intent.getStringExtra("cmd") ?: return
                if (!active) {
                    Log.i(SimLogTag, "$text: ignored, the device's hands are in use (launch with --ez $SimExtra true)")
                    return
                }
                val ok = runSimCommand(text, hands, currentMenu(), count, currentVice())
                Log.i(SimLogTag, "$text: ${if (ok) "done" else "failed"}")
            }
        }
        val action = "${context.packageName}.SIM_HAND"
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return if (simulated || deviceHands == null) AppHands(hands, simulated = true) else AppHands(deviceHands, simulated = false)
}

/**
 * Where the simulated hands rest, in the head frame: the toolkit's defaults moved nearer the middle of the view, so
 * the raised palm (and the hand menu beside it), the pointing hand and a hand aiming at the vice (reaching further
 * along its ray) stay in view on the emulator. Tests use it too.
 */
val AppSimHandConfig: SimHandConfig = SimHandConfig().copy(
    palmAhead = 0.38f, palmBelow = 0.1f, palmSide = 0.07f,
    pointerAt = Vec3(0.05f, -0.08f, -0.32f),
    aimReachM = 0.5f,
)

/** Simulated hands when asked for with [SimExtra], or when the device has no hands to use. */
fun useSimulatedHands(askedForSim: Boolean, deviceHandsAvailable: Boolean): Boolean = askedForSim || !deviceHandsAvailable

/**
 * Runs one text command on [hands]; false when it does not parse or cannot run (no menu shown for a poke, no vice to
 * reach). Besides the toolkit's grammar it takes:
 *
 * - `poke_button:<side>:<index>[:<ms>]`: presses button `index` of the shown hand menu ([menu] gives its pose and
 *   [buttonCount] its layout).
 * - `vice_aim:<side>`: points the hand's ray at the centre of the [vice]. Then `pinch:<side>` grabs it, `nudge` moves
 *   it and `release:<side>` lets go. Aim and pinch both hands, then `nudge` them apart or together, to scale it.
 *
 * A simulated pinch re-poses the hand, so it grabs along the ray rather than at the fingertip: these are far grabs.
 */
fun runSimCommand(
    text: String,
    hands: SimulatedHandSource,
    menu: HandMenuEngine.HandMenuState,
    buttonCount: Int,
    vice: OrientedBox? = null,
): Boolean {
    viceAimSide(text)?.let { side ->
        val box = vice ?: return false
        hands.aimAt(side, box.centre)
        return true
    }
    // tutorial:k4-poke-button begin
    val command = SimCommand.parse(text) ?: return false
    if (command !is SimCommand.PokeButton) return command.apply(hands)
    val pose = menu.pose ?: return false
    if (!menu.shown) return false
    val button = HandMenuLayout.buttons(buttonCount).getOrNull(command.index) ?: return false
    val centre = PanelFrame.toWorld(button.centerX, button.centerY, pose, menu.widthDp, menu.heightDp, MenuMetresPerDp)
    val normal = pose.rotation.rotate(Vec3(0f, 0f, 1f))
    val ms = command.durationMs
    if (ms != null) hands.press(command.side, centre, normal, durationMs = ms)
    else hands.press(command.side, centre, normal)
    return true
    // tutorial:k4-poke-button end
}

/** The side of a `vice_aim:<side>` command, or null when [text] is not one. */
private fun viceAimSide(text: String): HandSide? {
    val parts = text.trim().lowercase().split(':')
    if (parts.size != 2 || parts[0] != "vice_aim") return null
    return when (parts[1]) {
        "left" -> HandSide.LEFT
        "right" -> HandSide.RIGHT
        else -> null
    }
}
