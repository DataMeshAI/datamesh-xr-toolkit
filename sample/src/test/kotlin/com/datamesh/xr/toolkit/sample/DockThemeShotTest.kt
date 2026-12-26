// Copyright 2026 DataMesh Inc.
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandBar
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.theme.AdditiveColors
import com.datamesh.xr.toolkit.theme.AdditiveShapes
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.ui.CommandDock
import com.datamesh.xr.toolkit.ui.DockLabel
import com.datamesh.xr.toolkit.ui.DockLook
import com.datamesh.xr.toolkit.ui.XrTargetSize
import com.datamesh.xr.toolkit.ui.glass
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The command dock follows the current theme, and under the Additive preset (the default) it is pixel for pixel the
 * dock it was when it always drew the Additive colours. The reference is a copy of that fixed-colour dock, rendered in
 * the same run on the same host, so the comparison needs no golden image. Writes `dock-<theme>.png` for each preset.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h400dp-hdpi")
class DockThemeShotTest {
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    /** Every style, plus a heard and a disabled button. */
    private fun commands() = listOf(
        XrCommand("Confirm", Icons.Rounded.Check, CommandStyle.FILLED) {},
        XrCommand("Edit", Icons.Rounded.Edit, CommandStyle.TONAL, heard = true) {},
        XrCommand("Search", Icons.Rounded.Search, CommandStyle.TONAL, enabled = false) {},
        XrCommand("Back", Icons.Rounded.Close, CommandStyle.TEXT) {},
        XrCommand("End", Icons.Rounded.Refresh, CommandStyle.DANGER) {},
    )

    @Test fun additiveIsUnchanged() {
        val before = render { Backdrop { FixedAdditiveDock(commands()) } }
        val default = render { Backdrop { CommandDock(commands(), CommandBar.CardWidth.dp) } }
        val additive = render { Backdrop { XrThemeProvider(XrThemes.Additive) { CommandDock(commands(), CommandBar.CardWidth.dp) } } }
        assertEquals("the default dock differs from the fixed Additive dock in pixels", 0, diff(before, default))
        assertEquals("the Additive dock differs from the fixed Additive dock in pixels", 0, diff(before, additive))
    }

    @Test fun followsTheTheme() {
        val additive = render { Backdrop { CommandDock(commands(), CommandBar.CardWidth.dp) } }
        for (t in XrThemes.all) {
            val shot = render(save = "dock-${t.name}.png") { Backdrop { XrThemeProvider(t) { CommandDock(commands(), CommandBar.CardWidth.dp) } } }
            if (t != XrThemes.Additive) assertTrue("${t.name}: the dock still draws the Additive look", diff(additive, shot) > 1_000)
        }
    }

    @Composable
    private fun Backdrop(content: @Composable () -> Unit) =
        Box(Modifier.background(Color(0xFF808080)).padding(16.dp)) { content() }

    private fun render(save: String? = null, content: @Composable () -> Unit): Bitmap {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { content() }
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        save?.let { name -> File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return bmp
    }

    private fun diff(a: Bitmap, b: Bitmap): Int {
        assertEquals(a.width, b.width); assertEquals(a.height, b.height)
        val pa = IntArray(a.width * a.height).also { a.getPixels(it, 0, a.width, 0, 0, a.width, a.height) }
        val pb = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        return pa.indices.count { pa[it] != pb[it] }
    }
}

/** The dock as it was before it followed the theme: fixed Additive colours and shapes (the reference). */
@Composable
private fun FixedAdditiveDock(commands: List<XrCommand>) {
    val cardWidth = CommandBar.CardWidth
    val width = CommandBar.buttonWidth(cardWidth).dp
    val height = CommandBar.buttonHeight(commands.map { it.label }, cardWidth).dp
    Row(
        Modifier.width(cardWidth.dp).glass(AdditiveColors.Dock, AdditiveShapes.Dock).padding(CommandBar.Padding.dp),
        horizontalArrangement = Arrangement.spacedBy(CommandBar.Gap.dp, Alignment.CenterHorizontally),
    ) {
        commands.forEach { c ->
            val look = DockLook.of(c.style)
            val a = if (c.enabled) 1f else DockLook.DISABLED
            val ring = DockLook.RING.dp
            val min = XrTargetSize.Minimum + ring * 2
            Box(Modifier.width(width.coerceAtLeast(min)).height(height.coerceAtLeast(min))
                .then(if (c.heard) Modifier.border(3.dp, AdditiveColors.Accent.copy(alpha = 0.35f), AdditiveShapes.ButtonRing) else Modifier)
                .padding(ring)) {
                Button(
                    onClick = c.onClick,
                    enabled = c.enabled,
                    shape = AdditiveShapes.Button,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (c.heard) AdditiveColors.Accent.copy(alpha = 0.26f) else look.fill, contentColor = look.content,
                        disabledContainerColor = look.fill.copy(alpha = look.fill.alpha * a), disabledContentColor = look.content.copy(alpha = a),
                    ),
                    border = if (c.heard) BorderStroke(2.dp, AdditiveColors.TextHi) else BorderStroke(look.edgeWidth.dp, look.edge.copy(alpha = look.edge.alpha * a)),
                    contentPadding = PaddingValues(horizontal = (CommandBar.LabelInset - DockLook.RING).coerceAtLeast(0f).dp, vertical = 0.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        c.icon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(24.dp)) }
                        Text(c.label, style = DockLabel, maxLines = 2, softWrap = true)
                    }
                }
            }
        }
    }
}
