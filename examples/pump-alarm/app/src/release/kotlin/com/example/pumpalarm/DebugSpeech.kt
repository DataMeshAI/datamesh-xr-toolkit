// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import androidx.compose.runtime.Composable
import com.datamesh.xr.toolkit.voice.SpeechEngine

/** Release builds: the engine as it is. Typing speech in with adb exists in debug builds only (src/debug). */
@Composable
fun rememberDebugSpeech(engine: SpeechEngine): SpeechEngine = engine
