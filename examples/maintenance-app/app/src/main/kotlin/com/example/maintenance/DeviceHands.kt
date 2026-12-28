// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.datamesh.xr.toolkit.input.ArCoreHandSource
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.input.NoHandSource

/** The runtime permission for the device's hand tracking. */
const val HandTrackingPermission: String = "android.permission.HAND_TRACKING"

/** The app's hands, and whether they are simulated (debug builds launched with `--ez sim true`). */
class AppHands(val source: HandSource, val simulated: Boolean)

/**
 * The device's hands: an [ArCoreHandSource] on the [xr] session, made once the wearer has answered the
 * hand-tracking permission (asked for once, when the session is there). Without a session (a phone, the screenshot
 * tests) or before the answer, a [NoHandSource]: the commands still run from the dock and by voice. If the
 * permission is denied, the source reports `NO_PERMISSION` and the card says so.
 */
@Composable
fun rememberDeviceHands(xr: AppXr): HandSource {
    val context = LocalContext.current
    val session = xr.session
    var answered by remember { mutableStateOf(context.granted(HandTrackingPermission)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { answered = true }
    LaunchedEffect(session) { if (session != null && !answered) ask.launch(HandTrackingPermission) }
    return remember(session, answered) {
        if (session == null || !answered) NoHandSource()
        else ArCoreHandSource(session, hasPermission = { context.granted(HandTrackingPermission) })
    }
}

internal fun Context.granted(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
