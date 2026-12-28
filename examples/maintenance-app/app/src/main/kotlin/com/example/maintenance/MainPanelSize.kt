// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.util.Log
import androidx.xr.runtime.math.FloatSize2d
import androidx.xr.runtime.math.Pose
import androidx.xr.runtime.math.Vector3
import androidx.xr.scenecore.scene
import com.datamesh.xr.toolkit.math.Vec3
import kotlinx.coroutines.delay

/**
 * The main panel's size, metres as SceneCore reports it, that shows [contentWidthDp] x [contentHeightDp] of content,
 * on a panel of [pixelsPerMetre] (SceneCore keeps the pixel density when a panel is resized, so the window grows
 * in px, and in dp at [density] px per dp). Never narrower than [MinAspect] times its height: a window that turns
 * square or portrait is a configuration change, which restarts the activity on the emulator and crashed the system
 * layout on an XREAL Aura (the toolkit's docs/android-xr-gotchas.md).
 */
fun mainPanelSizeFor(contentWidthDp: Float, contentHeightDp: Float, density: Float, pixelsPerMetre: Float): FloatSize2d {
    val h = contentHeightDp * density / pixelsPerMetre
    val w = (contentWidthDp * density / pixelsPerMetre).coerceAtLeast(h * MinAspect)
    return FloatSize2d(w, h)
}

/** A landscape window's least width for its height. */
const val MinAspect: Float = 1.15f

/** Whether the main panel was arranged in this process (not per activity: see [arrangeMainPanelOnce]). */
private var mainPanelArranged = false

/**
 * Sizes the main panel to [contentWidthDp] x [contentHeightDp] ([mainPanelSizeFor]), then moves it left so it and
 * the model beside it are centred on where the system first put it ([SceneLayout.panelShiftM]). Once per process
 * (if a resize restarts the activity, the next one would do it again, and so on), in Full Space only (in Home Space
 * the size does not take), and only once [AppXr.home] is known. Returns whether it changed the panel.
 */
suspend fun arrangeMainPanelOnce(xr: AppXr, contentWidthDp: Float, contentHeightDp: Float, density: Float): Boolean {
    val session = xr.session ?: return false
    val home = xr.home ?: return false
    if (!xr.fullSpace || contentWidthDp <= 0f || contentHeightDp <= 0f) return false
    if (mainPanelArranged) {
        Log.i(XrLogTag, "main panel already arranged in this process")
        return false
    }
    mainPanelArranged = true
    val panel = runCatching { session.scene.mainPanelEntity }.getOrNull() ?: return false
    runCatching {
        val pixelsPerMetre = panel.sizeInPixels.width / panel.size.width
        val size = mainPanelSizeFor(contentWidthDp, contentHeightDp, density, pixelsPerMetre)
        Log.i(XrLogTag, "main panel ${panel.size.width} x ${panel.size.height} m (${panel.sizeInPixels.width} x " +
            "${panel.sizeInPixels.height} px) -> ${size.width} x ${size.height} m for $contentWidthDp x $contentHeightDp dp")
        panel.size = size
    }.onFailure { Log.w(XrLogTag, "main panel not resized", it); return false }

    // The drawn size follows a moment later; then centre the panel and the model on home.
    var drawn = xr.mainPanel()
    for (i in 0 until 20) {
        if (drawn != null && kotlin.math.abs(drawn.widthM - home.widthM) > 0.01f) break
        delay(100)
        drawn = xr.mainPanel()
    }
    val width = drawn?.widthM ?: return true
    val shift = SceneLayout.panelShiftM(home, width, ModelSizeM)
    Log.i(XrLogTag, "main panel drawn ${width} x ${drawn.heightM} m; moving it ${shift} m along home's right")
    if (shift != 0f) runCatching {
        val right = SceneLayout.upright(home.pose).rotation.rotate(Vec3(1f, 0f, 0f))
        val p = panel.getPose()
        val t = p.translation
        panel.setPose(Pose(Vector3(t.x + right.x * shift, t.y + right.y * shift, t.z + right.z * shift), p.rotation))
    }.onFailure { Log.w(XrLogTag, "main panel not moved", it) }
    return true
}
