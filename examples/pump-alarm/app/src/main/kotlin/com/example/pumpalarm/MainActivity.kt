// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts

/**
 * The only activity: shows [PumpAlarmApp]. On Android XR it first asks for hand and head tracking, then opens the
 * [PumpDevice] (session, Full Space, device tracking) whatever the answer: refused, the card still shows, and the
 * pumps wait for a head pose.
 *
 * `--ez eye_from_panel true` places the pumps from the main panel instead of the head: for the emulator only.
 * `--es view <name>` starts on another view (`pump-details`, `pump-sensor`, `pump-record`, `pump-note`).
 */
class MainActivity : ComponentActivity() {
    private val device by lazy { PumpDevice(this) }

    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        device.open()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (device.xrCapable) {
            val missing = PumpDevice.Permissions.ALL.filterNot { PumpDevice.granted(this, it) }
            if (missing.isEmpty()) device.open() else askPermissions.launch(missing.toTypedArray())
        }
        val eyeFromPanel = intent.getBooleanExtra("eye_from_panel", false)
        // `--es view pump-details` starts on another view of the example, for screenshots.
        val start = intent.getStringExtra("view")?.let { "views/$it.json" }?.takeIf { it in PumpViews.all } ?: PumpViews.Overview
        setContent { PumpAlarmApp(if (device.xrCapable) device else null, eyeFromPanel, startView = start) }
    }

    override fun onResume() {
        super.onResume()
        device.resume()
    }
}
