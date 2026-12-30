// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.spec.XrUiIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class XrUiGlyphsTest {
    @Test fun everyIconNameHasAGlyph() {
        val missing = XrUiIcons.names.filter { XrUiGlyphs.of(it) == null }
        assertEquals("icon names without a glyph", emptyList<String>(), missing)
        val glyphs = XrUiIcons.names.map { XrUiGlyphs.of(it) }
        assertEquals("one glyph per name", XrUiIcons.names.size, glyphs.toSet().size)
    }

    @Test fun anUnknownNameHasNone() = assertNull(XrUiGlyphs.of("rocket"))
}
