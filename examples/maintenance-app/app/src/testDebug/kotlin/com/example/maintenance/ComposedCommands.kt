// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.datamesh.xr.toolkit.commands.XrCommand
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/**
 * The app's [appCommands] for [procedure], composed once with the app's string resources (call from a Robolectric
 * test). Running a command passes its change to [update], as in the app.
 */
fun composeAppCommands(procedure: Procedure, update: ((Procedure) -> Procedure) -> Unit): List<XrCommand> {
    var commands: List<XrCommand> = emptyList()
    val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
    controller.get().setContent { commands = appCommands(procedure, update) }
    shadowOf(Looper.getMainLooper()).idle()
    controller.pause().stop().destroy()
    return commands
}
