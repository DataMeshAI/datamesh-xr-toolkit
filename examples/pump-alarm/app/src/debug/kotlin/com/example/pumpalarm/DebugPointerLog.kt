// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout

/**
 * Debug builds only: [view] in a frame that logs the system pointer's events on the app's own panel [name] (tag
 * `PumpPointer`): the pointer entering and leaving it, a hover position at most every 250 ms, and every press,
 * release and cancel, with whether the view took it. With the toolkit's card log on
 * (`adb shell setprop log.tag.XrToolkitPointer DEBUG`), `adb logcat -s PumpPointer XrToolkitPointer` shows which
 * panel each pinch went to.
 */
fun debugPointerLog(view: View, name: String): View = PointerLogFrame(view.context, name).also {
    it.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
}

@SuppressLint("ViewConstructor")
private class PointerLogFrame(context: Context, private val name: String) : FrameLayout(context) {
    private var lastHoverMs = 0L

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        val taken = super.dispatchTouchEvent(e)
        if (e.actionMasked != MotionEvent.ACTION_MOVE) log(e, taken)
        return taken
    }

    override fun dispatchHoverEvent(e: MotionEvent): Boolean {
        val taken = super.dispatchHoverEvent(e)
        if (e.actionMasked != MotionEvent.ACTION_HOVER_MOVE || e.eventTime - lastHoverMs >= 250L) {
            if (e.actionMasked == MotionEvent.ACTION_HOVER_MOVE) lastHoverMs = e.eventTime
            log(e, taken)
        }
        return taken
    }

    private fun log(e: MotionEvent, taken: Boolean) = Log.d(
        "PumpPointer",
        "$name ${MotionEvent.actionToString(e.actionMasked)} at ${e.x.toInt()},${e.y.toInt()} of ${width}x$height ${if (taken) "taken" else "not taken"}",
    )
}
