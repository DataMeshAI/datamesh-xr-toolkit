// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import com.datamesh.xr.toolkit.input.HandSource

/**
 * The hands the app runs on, from `rememberAppHands` (debug or release source set). [simulated] is true for the debug
 * build's simulated hands: the app then draws markers at their fingertips, and the vice is grabbed with the toolkit's
 * own ray rather than the system's cursor.
 */
data class AppHands(val source: HandSource, val simulated: Boolean)
