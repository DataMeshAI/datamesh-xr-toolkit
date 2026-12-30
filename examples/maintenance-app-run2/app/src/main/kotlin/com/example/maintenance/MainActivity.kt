// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts

/**
 * The only activity: shows [MaintenanceApp]. On an Android XR headset it first asks for hand and head tracking, then
 * opens the [XrDevice] (session, Full Space, device hands) whatever the answer: refused, the app still runs on the
 * dock and voice.
 */
class MainActivity : ComponentActivity() {
    private val device by lazy { XrDevice(this) }

    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        device.open()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (device.xrCapable) {
            val missing = XrDevice.Permissions.ALL.filterNot { XrDevice.granted(this, it) }
            if (missing.isEmpty()) device.open() else askPermissions.launch(missing.toTypedArray())
        }
        setContent { MaintenanceApp(device) }
    }

    override fun onResume() {
        super.onResume()
        device.resume()
    }
}
