// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Debug builds only (this source set is not in a release build): device checks driven with adb.
 *
 * ```bash
 * adb shell am broadcast -a com.example.pumpalarm.SWAP_LATER                                # "Swap view in 2 s (test)" (D5)
 * adb shell am broadcast -a com.example.pumpalarm.RULE_PROFILE --es profile ImmersiveVR     # or IndustrialGlasses (D9)
 * adb shell am broadcast -a com.example.pumpalarm.RULE_PROFILE                              # switch to the other one
 * ```
 */
@Composable
fun DebugHooks(onSwapLater: () -> Unit, onRuleProfile: (String?) -> Unit) {
    val context = LocalContext.current
    val swap by rememberUpdatedState(onSwapLater)
    val rule by rememberUpdatedState(onRuleProfile)
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                Log.i(PumpDevice.LogTag, "debug hook: ${intent.action} ${intent.getStringExtra("profile") ?: ""}")
                when (intent.action) {
                    SwapLaterAction -> swap()
                    RuleProfileAction -> rule(intent.getStringExtra("profile"))
                }
            }
        }
        val filter = IntentFilter().apply { addAction(SwapLaterAction); addAction(RuleProfileAction) }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
}

private const val SwapLaterAction = "com.example.pumpalarm.SWAP_LATER"
private const val RuleProfileAction = "com.example.pumpalarm.RULE_PROFILE"
