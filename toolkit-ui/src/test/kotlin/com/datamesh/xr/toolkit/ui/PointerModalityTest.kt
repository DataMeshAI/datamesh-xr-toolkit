// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.ui.input.pointer.PointerType
import com.datamesh.xr.toolkit.input.InputModality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Compose pointer types to modalities. */
class PointerModalityTest {
    @Test fun everyType() {
        assertEquals(InputModality.MOUSE, PointerType.Mouse.toInputModality())
        assertEquals(InputModality.SURFACE_TOUCH, PointerType.Touch.toInputModality())
        assertNull(PointerType.Stylus.toInputModality())
        assertNull(PointerType.Eraser.toInputModality())
        assertNull(PointerType.Unknown.toInputModality())
    }
}
