// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

/** The intent extra that asks a debug build for simulated hands: `adb shell am start ... --ez sim true`. */
const val SimExtra: String = "sim"

/** The only activity: shows [StarterApp], with simulated hands in a debug build launched with [SimExtra]. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val simulated = intent.getBooleanExtra(SimExtra, false)
        setContent { StarterApp(simulatedHands = simulated) }
    }
}
