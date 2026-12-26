// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.datamesh.xr.toolkit.theme.AdditiveColors

/** The sample: a component gallery, a simulated-hand hand-menu demo and a voice-command demo. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = AdditiveColors.scheme) {
                Surface(Modifier.fillMaxSize(), color = Color.Black) {
                    var tab by rememberSaveable { mutableIntStateOf(0) }
                    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
                        TabRow(selectedTabIndex = tab) {
                            listOf(R.string.tab_gallery, R.string.tab_hand_menu, R.string.tab_voice).forEachIndexed { i, label ->
                                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(label)) })
                            }
                        }
                        when (tab) {
                            0 -> ComponentGallery(Modifier.fillMaxSize())
                            1 -> HandMenuDemo(Modifier.fillMaxSize())
                            else -> VoiceDemo(Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }
}
