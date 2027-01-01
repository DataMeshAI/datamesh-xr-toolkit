// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout

/**
 * A log of the system pointer's events on the card panels, for finding out on a device where a pinch went. Off unless
 * the tag is enabled before the panels are made: `adb shell setprop log.tag.XrToolkitPointer DEBUG`, then restart the
 * app. Each panel then logs the pointer entering and leaving it (hover), a hover position at most every 250 ms, and
 * every press, release and cancel, with the position in the panel's pixels, its size and whether the view took it.
 * A pinch that no panel logs went to another panel (the app's own) or to none.
 */
internal object XrPointerLog {
    const val TAG: String = "XrToolkitPointer"

    /** Whether the log is on (read when a panel is made). */
    fun enabled(): Boolean = runCatching { Log.isLoggable(TAG, Log.DEBUG) }.getOrDefault(false)

    /** [view] in a frame that logs the pointer events it receives as [name], or [view] itself while the log is off. */
    fun wrap(view: View, name: String): View = if (!enabled()) view else LoggingFrame(view.context, name).also {
        it.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** One line for [e] received by [name] ([w] x [h] pixels), [taken] by the view or not. */
    fun line(name: String, e: MotionEvent, w: Int, h: Int, taken: Boolean): String =
        "$name ${MotionEvent.actionToString(e.actionMasked)} at ${e.x.toInt()},${e.y.toInt()} of ${w}x$h " +
            "${if (taken) "taken" else "not taken"} source=0x${Integer.toHexString(e.source)}"

    @SuppressLint("ViewConstructor")
    private class LoggingFrame(context: Context, private val name: String) : FrameLayout(context) {
        private var lastHoverMs = 0L

        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            val taken = super.dispatchTouchEvent(e)
            if (e.actionMasked != MotionEvent.ACTION_MOVE) Log.d(TAG, line(name, e, width, height, taken))
            return taken
        }

        override fun dispatchHoverEvent(e: MotionEvent): Boolean {
            val taken = super.dispatchHoverEvent(e)
            log(e, taken)
            return taken
        }

        private fun log(e: MotionEvent, taken: Boolean) {
            val a = e.actionMasked
            if (a == MotionEvent.ACTION_HOVER_MOVE) {
                if (e.eventTime - lastHoverMs < 250L) return
                lastHoverMs = e.eventTime
            }
            Log.d(TAG, line(name, e, width, height, taken))
        }
    }
}
