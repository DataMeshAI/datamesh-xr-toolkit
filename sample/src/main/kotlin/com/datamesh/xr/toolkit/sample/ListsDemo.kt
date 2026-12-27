// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.interaction.Interactor
import com.datamesh.xr.toolkit.interaction.InteractorKind
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.XrList
import com.datamesh.xr.toolkit.ui.XrListItem
import com.datamesh.xr.toolkit.ui.XrToggleCollection
import com.datamesh.xr.toolkit.ui.XrToggleLayout
import com.datamesh.xr.toolkit.ui.XrToggleSelection
import com.datamesh.xr.toolkit.ui.rememberXrFlick
import com.datamesh.xr.toolkit.ui.xrFlickOverscroll
import kotlinx.coroutines.delay

private const val ListsStepMs = 16L
private const val ListsLoopMs = 9_000L

/** The simulated far ray of the right hand, as an interactor. */
private val Ray = Interactor(InteractorKind.FAR_RAY, HandSide.RIGHT)

/** The toggle collection's part of the script at loop time [t]: which item the ray hovers, and whether it presses. */
internal fun toggleScript(t: Long): Pair<Int?, Boolean> {
    val k = (t % 3_000L)
    val item = ((t / 3_000L) % 3).toInt()
    return when {
        k < 600 -> null to false
        k < 1_500 -> item to false
        k < 1_800 -> item to true
        k < 2_400 -> item to false
        else -> null to false
    }
}

/** The list's drag at loop time [t], as (pressed, y in dp along the list), or null while the hand is away. */
internal fun dragScript(t: Long): Pair<Boolean, Float>? = when (t) {
    // A quick upward flick: the list glides on toward its end.
    in 500L..760L -> true to (220f - (t - 500) * 0.6f)
    in 761L..800L -> false to 64f
    // A slow drag down that pauses before letting go: no glide.
    in 3_500L..4_400L -> true to (60f + (t - 3_500) * 0.12f)
    in 4_401L..4_800L -> true to 168f
    in 4_801L..4_840L -> false to 168f
    // A fast flick back down: the list glides to the top and overshoots a little.
    in 6_000L..6_220L -> true to (40f + (t - 6_000) * 0.9f)
    in 6_221L..6_260L -> false to 238f
    else -> null
}

/**
 * Toggle collections and a flick-scrolled list, playing a loop on its own: a simulated far ray hovers, presses and
 * selects each segment of an [XrToggleCollection] in turn (its per-item [InteractionState]s), and a simulated drag
 * flicks an [XrList] through [rememberXrFlick]: a quick flick glides on, a drag that pauses does not, a flick back to the
 * top springs back from the end. Touch works on everything; any touch stops auto-play.
 *
 * @param startAtMs start the script this far in (used for screenshots).
 * @param autoPlay whether to start in auto-play.
 */
@Composable
fun ListsDemo(modifier: Modifier = Modifier, startAtMs: Long = 0L, autoPlay: Boolean = true) {
    val periods = listOf(stringResource(R.string.lists_day), stringResource(R.string.lists_week), stringResource(R.string.lists_month))
    val levels = listOf(stringResource(R.string.lists_off), stringResource(R.string.lists_low), stringResource(R.string.lists_high))
    var period by remember { mutableStateOf<Int?>(((startAtMs / 3_000L + 2) % 3).toInt()) }
    var level by remember { mutableStateOf<Int?>(1) }
    var auto by remember { mutableStateOf(autoPlay) }
    var loopT by remember { mutableStateOf(startAtMs) }
    val list = rememberLazyListState()
    val flick = rememberXrFlick(list)
    val density = LocalDensity.current.density
    var dragAt by remember { mutableStateOf<Float?>(null) }

    val (hovered, pressing) = if (auto || startAtMs > 0) toggleScript(loopT) else null to false
    LaunchedEffect(Unit) {
        while (true) {
            delay(ListsStepMs)
            if (!auto) continue
            val next = (loopT + ListsStepMs) % ListsLoopMs
            if (next < loopT) flick.scroller.stop()
            val (_, wasPressing) = toggleScript(loopT)
            val (item, press) = toggleScript(next)
            // The release of a press selects, as a far pointer's click does.
            if (wasPressing && !press && item != null) period = XrToggleSelection.next(period, item, allowNone = false)
            val d = dragScript(next)
            if (d != null) flick.feed(d.first, d.second * density, next)
            dragAt = d?.takeIf { it.first }?.second
            loopT = next
        }
    }
    val states = periods.indices.map { i ->
        if (i != hovered) InteractionState.IDLE
        else InteractionState(hoveredBy = setOf(Ray), selectedBy = if (pressing) setOf(Ray) else emptySet(), pressed = pressing,
            selectedness = if (pressing) 1f else 0f, proximity = 1f)
    }
    val rows = (1..40).map { stringResource(R.string.lists_row, it) }

    Column(modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.lists_intro), style = XrType.Meta, color = XrThemes.Additive.colors.meta)
        OutlinedButton(onClick = { auto = !auto; if (!auto) flick.scroller.stop() }) {
            Text(stringResource(if (auto) R.string.lists_stop else R.string.lists_auto))
        }
        XrThemeProvider(XrThemes.Mrtk3Style) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                XrToggleCollection(periods, period, { auto = false; period = it }, Modifier.width(420.dp), states = states)
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    XrToggleCollection(levels, level, { auto = false; level = it }, layout = XrToggleLayout.RADIO, allowNone = true)
                    Box {
                        XrList(Modifier.width(300.dp).height(260.dp).xrFlickOverscroll(flick), list) {
                            items(rows) { XrListItem(it, {}, icon = Icons.Filled.Place) }
                        }
                        // The simulated fingertip while it drags.
                        dragAt?.let { y -> Box(Modifier.offset(150.dp - 9.dp, y.dp - 9.dp).size(18.dp).background(Color(0xCCE6FBFF), CircleShape)) }
                    }
                }
            }
        }
    }
}
