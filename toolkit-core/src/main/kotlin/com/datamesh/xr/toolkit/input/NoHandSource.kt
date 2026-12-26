// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * No hand tracking (no XR session, or a layout that does not use hands): [HandAvailability.OFF] until started, then
 * [HandAvailability.UNSUPPORTED]; frames stay empty.
 */
public class NoHandSource : HandSource {
    private val _availability = MutableStateFlow(HandAvailability.OFF)
    override val frames: StateFlow<HandsFrame> = MutableStateFlow(HandsFrame.EMPTY).asStateFlow()
    override val availability: StateFlow<HandAvailability> = _availability.asStateFlow()
    override fun start(scope: CoroutineScope) { _availability.value = HandAvailability.UNSUPPORTED }
    override fun stop() { _availability.value = HandAvailability.OFF }
}
