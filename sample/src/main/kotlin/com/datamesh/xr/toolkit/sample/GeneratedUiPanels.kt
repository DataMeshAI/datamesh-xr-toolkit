// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.input.ArCoreHandSource
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.render.MutableXrUiData
import com.datamesh.xr.toolkit.render.XrAction
import com.datamesh.xr.toolkit.render.XrActionRegistry
import com.datamesh.xr.toolkit.render.XrUiDatum
import com.datamesh.xr.toolkit.render.XrUiHeadLatch
import com.datamesh.xr.toolkit.render.XrUiPreDisplayCheck
import com.datamesh.xr.toolkit.render.XrUiProbeConfig
import com.datamesh.xr.toolkit.render.XrUiSpatialPanels
import com.datamesh.xr.toolkit.render.rememberXrUiHost
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiLevel

/** The pump views bundled in `assets/ui` (copies of conformance/ui, synthetic data). */
internal val PumpViews: List<String> = listOf("pump-overview", "pump-details", "pump-sensor", "pump-record", "pump-note")

/**
 * The pump views of the UI description format shown by toolkit-render in Device mode, each card on its own panel at the
 * pose its slot gets from the layout limits (`IndustrialGlasses` and the detected device). Started with the `uiView`
 * extra (`pump-overview`, `pump-details`, `pump-sensor`, `pump-record` or `pump-note`), for example `adb shell am start -n com.datamesh.xr.toolkit.sample/.MainActivity --es uiView pump-sensor`;
 * the views' buttons switch between them.
 *
 * The cards are placed once from the first head pose in Full Space. [eyeEstimate] (the `uiEyeEstimate` extra) is for
 * the emulator only, whose head pose is fixed and not where its camera is: it places from an eye in front of the main
 * panel instead (docs/android-xr-gotchas.md). The sample has no pump: a box on the floor 5 m ahead on the heading
 * stands in for the anchored entity, for the panels and the pre-display probe.
 */
@Composable
internal fun GeneratedUiPanels(device: DeviceXr, initial: String, eyeEstimate: Boolean) {
    val session = device.session ?: return
    var shown by remember(initial) { mutableStateOf(initial) }
    val limits = remember(device.detected) {
        LayoutLimits.of(RuleProfiles.IndustrialGlasses, device.detected?.profile ?: BuiltInDeviceProfiles.GenericAndroidXr).orThrow()
    }
    val actions = remember {
        XrActionRegistry()
            .register(XrAction("view.sensor", XrUiConfirm.NONE) { shown = "pump-sensor" })
            .register(XrAction("view.details", XrUiConfirm.NONE) { shown = "pump-details" })
            .register(XrAction("view.note", XrUiConfirm.NONE) { shown = "pump-note" })
            .register(XrAction("view.record", XrUiConfirm.NONE) { shown = "pump-record" })
            .register(XrAction("view.overview", XrUiConfirm.NONE) { shown = "pump-overview" })
            // The sample's audit store is the log: every consequential action is written there. Its name, beside the
            // held button and in every confirmation prompt, is the app's, not the view's label.
            .register(XrAction("record.submit", XrUiConfirm.HOLD, "Submit record") { Log.i(ArCoreHandSource.TAG, "audit: $it"); shown = "pump-overview" })
    }
    val data = remember {
        MutableXrUiData().apply {
            set("pump-b.temp", XrUiDatum("86.4", XrUiLevel.ALARM))
            set("pump-b.temp.series", XrUiDatum("rising"))
        }
    }
    // The probe places the view from its own head pose with the stand-in pump where the panels will have it, so it
    // checks the cards where XrUiSpatialPanels puts them: the row about the line of sight to the pump.
    val check = remember { XrUiPreDisplayCheck(audit = true, probe = XrUiProbeConfig(entityPose = { pump(HeadPose.DEFAULT) })) }
    val host = rememberXrUiHost(limits, actions, data, check = check, onRejected = { Log.w(ArCoreHandSource.TAG, "view refused: $it") })
    val context = device.activity
    LaunchedEffect(host, shown) {
        val json = runCatching { context.assets.open("ui/$shown.json").use { it.readBytes() } }.getOrNull()
        if (json != null) host.submit(json) else Log.w(ArCoreHandSource.TAG, "no view \"$shown\"")
    }
    val latch = remember { XrUiHeadLatch() }
    // On a device, the head of several tracked frames in a row (a stale pose from before Full Space is not taken).
    val head = if (eyeEstimate) latch.offer(device.mainPanel()?.let { main ->
        val eye = SidePanels.eye(main, null)
        Pose3(eye, Quat.lookRotation(main.pose.position - eye))
    }, device.fullSpace) else latch.offer(device.frame, device.headTracked, device.fullSpace)
    val placement = XrUiSpatialPanels(host, session, head, entityPose = { pump(head) })
    LaunchedEffect(placement) { placement?.let { Log.i(ArCoreHandSource.TAG, "ui placement: $it".replace('\n', ' ')) } }
}

/**
 * The stand-in pump: on the floor 5 m ahead of [head] on its heading, its centre 0.4 m up (1.2 m below a 1.6 m eye),
 * 0.6 m across and 0.8 m tall, as in the pump example.
 */
private fun pump(head: Pose3?): EntityFix? {
    head ?: return null
    val f = head.forward
    val ahead = Vec3(f.x, 0f, f.z).normalized().takeIf { it != Vec3.ZERO } ?: return null
    return EntityFix(Pose3(head.position + ahead * 5f + Vec3(0f, -1.2f, 0f)), Vec3(0.6f, 0.8f, 0.6f), FixConfidence.APPROXIMATE, 0L)
}
