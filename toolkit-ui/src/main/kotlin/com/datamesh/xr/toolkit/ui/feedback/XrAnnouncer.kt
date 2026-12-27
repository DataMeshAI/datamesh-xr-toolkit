// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.feedback

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Spoken announcements for TalkBack, for moments with nothing on screen to read: an object grabbed or let go, content
 * placed on a wall. Call [announce] with your text (in your app's language; the library has none) and show an
 * [XrAnnouncerHost] for this announcer in any panel. TalkBack reads each announcement politely, after what it is
 * saying, and only while it is on.
 *
 * Works through a live region, not `View.announceForAccessibility` (deprecated in API 36, Android 16). Saying the
 * same text twice in a row is announced twice: each announcement goes to the other of two live regions, and the
 * previous one is emptied.
 *
 * Call [announce] from the main thread (a click handler, an effect, a flow collected in composition).
 */
public class XrAnnouncer {
    private var latest by mutableStateOf("")
    private var count by mutableIntStateOf(0)

    /** Announces [text]; blank text is ignored. */
    public fun announce(text: String) {
        if (text.isBlank()) return
        latest = text
        count++
    }

    /** The text of live region [slot] (0 or 1): the latest announcement in the slot it went to, empty in the other. */
    internal fun slotText(slot: Int): String = if (count > 0 && count % 2 == slot) latest else ""
}

/** An [XrAnnouncer] kept across recompositions. */
@Composable
public fun rememberXrAnnouncer(): XrAnnouncer = remember { XrAnnouncer() }

/**
 * Where [announcer]'s announcements are read from: two invisible, polite live regions (1 dp each, drawing nothing).
 * Put it in any panel that stays shown while announcements are made, for example the app's main panel; one host per
 * announcer.
 *
 * @param announcer the announcer whose text this host carries.
 * @param modifier the host's modifier.
 */
@Composable
public fun XrAnnouncerHost(announcer: XrAnnouncer, modifier: Modifier = Modifier) {
    Box(modifier) {
        for (slot in 0..1) {
            val text = announcer.slotText(slot)
            Box(Modifier.size(1.dp).semantics {
                liveRegion = LiveRegionMode.Polite
                if (text.isNotEmpty()) contentDescription = text
            })
        }
    }
}
