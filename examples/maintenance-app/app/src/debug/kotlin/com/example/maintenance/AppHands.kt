// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.sim.SimCommand
import com.datamesh.xr.toolkit.sim.SimulatedHandSource
import com.datamesh.xr.toolkit.solvers.PanelFrame

/** The log tag of the debug receiver: each command is logged as done or failed. */
const val SimLogTag: String = "XrStarterSim"

/**
 * Debug builds: the device's hands ([rememberDeviceHands]), or simulated hands when [simulated] (the activity was
 * launched with `--ez sim true`), so the hand menu and the model work on the emulator and in tests. While the app is
 * shown with simulated hands, adb drives them with the toolkit's text commands, sent to the action
 * `<applicationId>.SIM_HAND`:
 *
 * ```
 * adb shell am start -S -n <applicationId>/.MainActivity --ez sim true
 * adb shell am broadcast -p <applicationId> -a <applicationId>.SIM_HAND --es cmd "palm_up:left"
 * ```
 *
 * `poke_button:<side>:<index>` presses button `index` of the shown hand menu ([menu] gives its pose and
 * [buttonCount] its layout). Release builds use the hands in `src/release`, which ignore [simulated].
 */
@Composable
fun rememberAppHands(
    xr: AppXr,
    simulated: Boolean,
    menu: () -> HandMenuEngine.HandMenuState,
    buttonCount: Int,
): AppHands =
    if (simulated) AppHands(rememberSimulatedHands(xr, menu, buttonCount), simulated = true)
    else AppHands(rememberDeviceHands(xr), simulated = false)

/**
 * Simulated hands on the main thread's clock, and the adb receiver that drives them while this is composed.
 *
 * Their head: on an XR device, in front of the main panel as the system first drew it, a little nearer than the eye
 * ([SceneLayout.simulatedHead]), so the palm, the hand menu beside it and the fingertips are in view. Not the device's
 * head pose: an emulator's is fixed and not where its camera is. Without a session (tests, a phone), the toolkit's
 * [HeadPose.DEFAULT].
 */
@Composable
private fun rememberSimulatedHands(xr: AppXr, menu: () -> HandMenuEngine.HandMenuState, buttonCount: Int): HandSource {
    val context = LocalContext.current
    // tutorial:k1-sim-hands begin
    val hands = remember(xr) {
        var logged = false
        SimulatedHandSource(headPose = {
            xr.home?.let { home ->
                SceneLayout.simulatedHead(home).also { if (!logged) { logged = true; Log.i(SimLogTag, "simulated head at ${it.position}") } }
            } ?: HeadPose.DEFAULT
        }, clock = SystemClock::uptimeMillis)
    }
    // tutorial:k1-sim-hands end
    val count by rememberUpdatedState(buttonCount)
    val currentMenu by rememberUpdatedState(menu)
    DisposableEffect(hands) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val text = intent.getStringExtra("cmd") ?: return
                val ok = runSimCommand(text, hands, currentMenu(), count)
                Log.i(SimLogTag, "$text: ${if (ok) "done" else "failed"}")
            }
        }
        val action = "${context.packageName}.SIM_HAND"
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return hands
}

/** Runs one text command on [hands]; false when it does not parse or cannot run (no menu shown for a poke). */
fun runSimCommand(
    text: String,
    hands: SimulatedHandSource,
    menu: HandMenuEngine.HandMenuState,
    buttonCount: Int,
): Boolean {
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
