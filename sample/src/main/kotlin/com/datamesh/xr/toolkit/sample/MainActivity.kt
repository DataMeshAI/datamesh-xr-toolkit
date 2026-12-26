// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.os.Bundle
import androidx.annotation.StringRes
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.theme.AdditiveColors

/** One screen of the sample: a tab [label] and its [content]. */
internal class SampleTab(@StringRes val label: Int, val content: @Composable (Modifier) -> Unit)

/** The sample's screens, one line each, in tab order. */
internal val SampleTabs: List<SampleTab> = listOf(
    SampleTab(R.string.tab_gallery) { ComponentGallery(it) },
    SampleTab(R.string.tab_hand_menu) { HandMenuDemo(it) },
    SampleTab(R.string.tab_voice) { VoiceDemo(it) },
    SampleTab(R.string.tab_controls) { ControlsDemo(it) },
    SampleTab(R.string.tab_placement) { PlacementDemo(it) },
    SampleTab(R.string.tab_far_pinch) { FarPinchDemo(it) },
    SampleTab(R.string.tab_themes) { ThemesDemo(it) },
)

/**
 * The sample: one tab per screen in [SampleTabs]. Start it on a given screen with the `tab` extra (its index), for
 * example `adb shell am start -S -n com.datamesh.xr.toolkit.sample/.MainActivity --ei tab 4` when recording.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = AdditiveColors.scheme) {
                Surface(Modifier.fillMaxSize(), color = Color.Black) {
                    var tab by rememberSaveable { mutableIntStateOf(intent.getIntExtra("tab", 0).coerceIn(SampleTabs.indices)) }
                    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
                        ScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp) {
                            SampleTabs.forEachIndexed { i, t ->
                                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(t.label)) })
                            }
                        }
                        SampleTabs[tab.coerceIn(SampleTabs.indices)].content(Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}
