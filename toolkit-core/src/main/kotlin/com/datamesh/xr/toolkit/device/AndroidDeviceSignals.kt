// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.device

import android.app.Activity
import android.os.Build
import androidx.xr.arcore.RenderViewpoint
import androidx.xr.runtime.DisplayBlendMode
import androidx.xr.runtime.EyeTrackingMode
import androidx.xr.runtime.HandTrackingMode
import androidx.xr.runtime.Session
import androidx.xr.runtime.XrDevice
import androidx.xr.scenecore.scene

/**
 * Reads [DeviceSignals] on Android: `Build`, the spatial system feature, and, on an Android XR device, the Jetpack XR
 * runtime's `XrDevice` (preferred blend mode, hand and eye tracking support), ARCore's mono `RenderViewpoint` (field
 * of view, needs [session]) and SceneCore's spatial capabilities (needs [session]).
 *
 * Never throws: whatever fails is skipped and named in [DeviceSignals.notes]. On a device that is not Android XR it
 * touches no XR API. What these calls return on a real device has not been checked yet; the field of view in
 * particular may read as Jetpack XR's default until the viewpoint's first update, and is then ignored.
 *
 * @param activity the activity, for the package manager and `XrDevice.getCurrentDevice`.
 * @param session the Jetpack XR session, or null before there is one (then no field of view or capabilities).
 */
public class AndroidDeviceSignals(private val activity: Activity, private val session: Session?) : DeviceSignalSource {
    override fun read(): DeviceSignals {
        val b = DeviceSignals.Builder()
        b.manufacturer = Build.MANUFACTURER
        b.model = Build.MODEL
        b.hasSpatialFeature = runCatching { activity.packageManager.hasSystemFeature(DeviceProfiles.SPATIAL_FEATURE) }
            .onFailure { b.notes += "package manager: ${it.javaClass.simpleName}" }
            .getOrDefault(false)
        if (!b.hasSpatialFeature) return b.build()

        val device = runCatching { XrDevice.getCurrentDevice(activity) }
            .onFailure { b.notes += "XrDevice.getCurrentDevice: ${it.javaClass.simpleName}" }
            .getOrNull()
        if (device != null) {
            b.blendMode = runCatching {
                when (val mode = device.getPreferredDisplayBlendMode()) {
                    DisplayBlendMode.ADDITIVE -> "ADDITIVE"
                    DisplayBlendMode.ALPHA_BLEND -> "ALPHA_BLEND"
                    DisplayBlendMode.NO_DISPLAY -> "NO_DISPLAY"
                    else -> mode.toString()
                }
            }.onFailure { b.notes += "preferred blend mode: ${it.javaClass.simpleName}" }.getOrNull()
            b.handTrackingSupported = runCatching { device.isHandTrackingModeSupported(HandTrackingMode.BOTH) }
                .onFailure { b.notes += "hand tracking support: ${it.javaClass.simpleName}" }.getOrNull()
            b.eyeTrackingSupported = runCatching { device.isEyeTrackingModeSupported(EyeTrackingMode.FINE_TRACKING) }
                .onFailure { b.notes += "eye tracking support: ${it.javaClass.simpleName}" }.getOrNull()
        }

        val session = session
        if (session == null) {
            b.notes += "no session: field of view and spatial capabilities not read"
            return b.build()
        }
        b.fieldOfView = runCatching {
            val f = RenderViewpoint.mono(session).state.value.fieldOfView
            RuntimeFieldOfView(f.angleLeft, f.angleRight, f.angleUp, f.angleDown)
        }.onFailure { b.notes += "render viewpoint: ${it.javaClass.simpleName}" }.getOrNull()
        b.spatialCapabilities = runCatching { session.scene.spatialCapabilities.mapTo(HashSet()) { it.toString() } }
            .onFailure { b.notes += "spatial capabilities: ${it.javaClass.simpleName}" }
            .getOrDefault(emptySet())
        return b.build()
    }
}

/**
 * Detects the device the app runs on ([DeviceProfiles.resolve] with [AndroidDeviceSignals]). Call it on the main
 * thread; pass the [session] once it exists, so the runtime's field of view can be read. Right after the session
 * starts the field of view may still be the runtime's default and is then ignored: detect again once frames arrive
 * (the sample does so at the first head pose).
 */
public fun DeviceProfiles.detect(activity: Activity, session: Session?): DetectedDevice =
    detect(AndroidDeviceSignals(activity, session))
