// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.device

import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.DeviceModelTable
import com.datamesh.xr.toolkit.spec.DeviceProfile
import com.datamesh.xr.toolkit.spec.DisplayKind
import com.datamesh.xr.toolkit.spec.Source
import com.datamesh.xr.toolkit.spec.Sourced
import java.util.Locale

/** How [DeviceProfiles] chose a [DetectedDevice.profile]. */
public enum class DeviceMatch {
    /** [DeviceProfiles.override] was set. */
    OVERRIDE,

    /** The [DeviceModelTable] knew the device; runtime readings, if any, replaced its display kind and field of view. */
    MODEL_TABLE,

    /** The table did not know it, but the runtime reported the display: `GenericAndroidXr` with the runtime's values. */
    RUNTIME,

    /** Nothing matched and the runtime reported nothing usable: `GenericAndroidXr` as it is. */
    FALLBACK,

    /** Not an Android XR device (no spatial API): no profile, and the app should not create an XR session. */
    NOT_ANDROID_XR,
}

/**
 * What [DeviceProfiles] detected.
 *
 * @property profile the profile to use, or null when the device is not Android XR ([DeviceMatch.NOT_ANDROID_XR]).
 * @property matchedBy how it was chosen.
 * @property evidence what the choice rests on, one English line each, for a diagnostics readout or a log.
 */
public class DetectedDevice internal constructor(
    public val profile: DeviceProfile?,
    public val matchedBy: DeviceMatch,
    public val evidence: List<String>,
) {
    /** One line for a status readout, for example `xreal-aura (MODEL_TABLE)`. */
    public fun summary(): String = "${profile?.id ?: "none"} ($matchedBy)"

    override fun toString(): String = "DetectedDevice(${summary()}, evidence=$evidence)"
}

/**
 * Picks the [DeviceProfile] for the device the app runs on (docs/spec/device-profiles.md, "Detection").
 *
 * The order:
 * 1. [override], when set.
 * 2. No Android XR spatial API: [DeviceMatch.NOT_ANDROID_XR], no profile.
 * 3. The [DeviceModelTable] by manufacturer and model, else `GenericAndroidXr`. The table gives the comfort
 *    starting values and gotchas.
 * 4. What the runtime reports replaces the profile's display kind (from the preferred blend mode) and horizontal and
 *    vertical field of view, marked [Source.MEASURED_RUNTIME]. A blend mode of `NO_DISPLAY`, or a field of view that
 *    is not plausible, is ignored.
 * 5. Spatial capabilities and tracking support go into [DetectedDevice.evidence] only.
 *
 * On Android call `DeviceProfiles.detect(activity, session)`. What the runtime returns on a real device has not been
 * checked yet, so log [DetectedDevice.evidence] and set [override] when a device is detected wrongly.
 */
public object DeviceProfiles {
    /** When non-null, every detection returns this profile ([DeviceMatch.OVERRIDE]). For tests, demos and devices the table gets wrong. */
    @Volatile
    @JvmStatic
    public var override: DeviceProfile? = null

    /** Detects with [source]'s signals and the current [override]. */
    @JvmStatic
    public fun detect(source: DeviceSignalSource): DetectedDevice = resolve(source.read(), override)

    /** The pure decision: [signals] and an optional [override] to a [DetectedDevice]. */
    @JvmStatic
    @JvmOverloads
    public fun resolve(signals: DeviceSignals, override: DeviceProfile? = null): DetectedDevice {
        val evidence = mutableListOf("manufacturer ${signals.manufacturer ?: "?"}, model ${signals.model ?: "?"}")
        if (override != null) {
            evidence += "override set: ${override.id}"
            return DetectedDevice(override, DeviceMatch.OVERRIDE, evidence + signals.notes)
        }
        if (!signals.hasSpatialFeature) {
            evidence += "no system feature $SPATIAL_FEATURE"
            return DetectedDevice(null, DeviceMatch.NOT_ANDROID_XR, evidence + signals.notes)
        }
        evidence += "system feature $SPATIAL_FEATURE"

        val entry = DeviceModelTable.match(signals.manufacturer, signals.model)
        val base = entry?.let { BuiltInDeviceProfiles.byId(it.profileId) } ?: BuiltInDeviceProfiles.GenericAndroidXr
        evidence += if (entry != null) "model table: ${entry.profileId} (${entry.source}: ${entry.ref})" else "model table: no match"

        val kind = when (signals.blendMode?.uppercase(Locale.ROOT)) {
            "ADDITIVE" -> DisplayKind.OPTICAL_SEE_THROUGH
            "ALPHA_BLEND" -> DisplayKind.VIDEO_PASSTHROUGH
            else -> null
        }
        evidence += "runtime blend mode: ${signals.blendMode ?: "not read"}" + if (signals.blendMode != null && kind == null) " (ignored)" else ""
        val fov = signals.fieldOfView?.takeIf { it.isPlausible }
        signals.fieldOfView?.let { f ->
            evidence += "runtime field of view: %.1f x %.1f degrees%s".format(
                Locale.ROOT, f.horizontalDeg, f.verticalDeg, if (fov == null) " (ignored: not plausible)" else "",
            )
        } ?: run { evidence += "runtime field of view: not read" }

        val baseKind = base.display.kind.value
        if (kind != null && kind != baseKind) {
            evidence += "the runtime's display ($kind) differs from ${base.id} ($baseKind): using the runtime's"
        }
        val profile = if (kind != null || fov != null) withRuntime(base, kind, signals.blendMode, fov) else base

        if (signals.spatialCapabilities.isNotEmpty()) {
            evidence += "spatial capabilities: " + signals.spatialCapabilities.sorted().joinToString(", ")
        }
        signals.handTrackingSupported?.let { evidence += "hand tracking supported: $it" }
        signals.eyeTrackingSupported?.let { evidence += "eye tracking supported: $it" }
        evidence += signals.notes

        val match = when {
            entry != null -> DeviceMatch.MODEL_TABLE
            kind != null || fov != null -> DeviceMatch.RUNTIME
            else -> DeviceMatch.FALLBACK
        }
        return DetectedDevice(profile, match, evidence)
    }

    private fun withRuntime(base: DeviceProfile, kind: DisplayKind?, blendMode: String?, fov: RuntimeFieldOfView?): DeviceProfile {
        val b = base.toBuilder()
        if (kind != null) {
            val ref = "XrDevice.getPreferredDisplayBlendMode() = $blendMode"
            b.displayKind(Sourced(kind, Source.MEASURED_RUNTIME, ref))
            b.additiveBlack(Sourced(kind == DisplayKind.OPTICAL_SEE_THROUGH, Source.MEASURED_RUNTIME, ref))
        }
        if (fov != null) {
            val ref = "RenderViewpoint.mono(session).state.fieldOfView"
            b.fovHDeg(Sourced(fov.horizontalDeg.toDouble(), Source.MEASURED_RUNTIME, ref))
            b.fovVDeg(Sourced(fov.verticalDeg.toDouble(), Source.MEASURED_RUNTIME, ref))
        }
        return b.build()
    }

    /** The system feature of the Android XR spatial API. */
    public const val SPATIAL_FEATURE: String = "android.software.xr.api.spatial"
}
