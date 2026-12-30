// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.device

/**
 * A field of view as the runtime reports it: the angles of the four edges, **radians**, as in Jetpack XR's
 * `androidx.xr.runtime.math.FieldOfView`. The sign of each angle is not documented, so [horizontalDeg] and
 * [verticalDeg] add the edges' magnitudes and work with either convention.
 *
 * @property angleLeft the left edge, radians.
 * @property angleRight the right edge, radians.
 * @property angleUp the top edge, radians.
 * @property angleDown the bottom edge, radians.
 */
public class RuntimeFieldOfView(
    public val angleLeft: Float,
    public val angleRight: Float,
    public val angleUp: Float,
    public val angleDown: Float,
) {
    /** The horizontal field of view, degrees. */
    public val horizontalDeg: Float get() = Math.toDegrees((Math.abs(angleLeft) + Math.abs(angleRight)).toDouble()).toFloat()

    /** The vertical field of view, degrees. */
    public val verticalDeg: Float get() = Math.toDegrees((Math.abs(angleUp) + Math.abs(angleDown)).toDouble()).toFloat()

    /**
     * Whether this looks like a real reading: every angle finite, both spans between 1 and 179 degrees, and not
     * Jetpack XR's default `FieldOfView()` (pi/3 on every edge), which a viewpoint reports before its first update.
     */
    public val isPlausible: Boolean
        get() {
            val all = floatArrayOf(angleLeft, angleRight, angleUp, angleDown)
            if (all.any { !it.isFinite() }) return false
            if (all.all { Math.abs(Math.abs(it) - DEFAULT_ANGLE) < 1e-4f }) return false
            return horizontalDeg in 1f..179f && verticalDeg in 1f..179f
        }

    override fun equals(other: Any?): Boolean = other is RuntimeFieldOfView && other.angleLeft == angleLeft &&
        other.angleRight == angleRight && other.angleUp == angleUp && other.angleDown == angleDown

    override fun hashCode(): Int = listOf(angleLeft, angleRight, angleUp, angleDown).hashCode()

    override fun toString(): String = "RuntimeFieldOfView(left=$angleLeft, right=$angleRight, up=$angleUp, down=$angleDown)"

    private companion object {
        const val DEFAULT_ANGLE = (Math.PI / 3).toFloat()
    }
}

/**
 * What [DeviceProfiles.resolve] decides from: the facts one device reports. On Android, [AndroidDeviceSignals] reads
 * them; tests build them with [Builder].
 *
 * @property manufacturer `Build.MANUFACTURER`, or null.
 * @property model `Build.MODEL`, or null.
 * @property hasSpatialFeature whether the device has the system feature `android.software.xr.api.spatial` (Android XR).
 * @property blendMode the display blend mode the Jetpack XR runtime prefers, by name (`ADDITIVE`, `ALPHA_BLEND`,
 *   `NO_DISPLAY`), or null when it was not read.
 * @property fieldOfView the field of view of the runtime's mono render viewpoint, or null when it was not read.
 * @property spatialCapabilities SceneCore's spatial capabilities by name (`SPATIAL_UI`, `PASSTHROUGH_CONTROL`, ...).
 *   Recorded as evidence only: what they say about the display is not verified.
 * @property handTrackingSupported whether the runtime reports hand tracking as supported, or null when not read.
 * @property eyeTrackingSupported whether the runtime reports fine eye tracking as supported, or null when not read.
 * @property notes what could not be read, and why (exception class names), in English.
 */
public class DeviceSignals private constructor(
    public val manufacturer: String?,
    public val model: String?,
    public val hasSpatialFeature: Boolean,
    public val blendMode: String?,
    public val fieldOfView: RuntimeFieldOfView?,
    public val spatialCapabilities: Set<String>,
    public val handTrackingSupported: Boolean?,
    public val eyeTrackingSupported: Boolean?,
    public val notes: List<String>,
) {
    override fun toString(): String =
        "DeviceSignals(manufacturer=$manufacturer, model=$model, hasSpatialFeature=$hasSpatialFeature, " +
            "blendMode=$blendMode, fieldOfView=$fieldOfView, spatialCapabilities=$spatialCapabilities, " +
            "handTrackingSupported=$handTrackingSupported, eyeTrackingSupported=$eyeTrackingSupported, notes=$notes)"

    /** Builds [DeviceSignals]. Everything starts unknown, and the spatial feature absent. */
    public class Builder {
        /** See [DeviceSignals.manufacturer]. */
        public var manufacturer: String? = null

        /** See [DeviceSignals.model]. */
        public var model: String? = null

        /** See [DeviceSignals.hasSpatialFeature]. */
        public var hasSpatialFeature: Boolean = false

        /** See [DeviceSignals.blendMode]. */
        public var blendMode: String? = null

        /** See [DeviceSignals.fieldOfView]. */
        public var fieldOfView: RuntimeFieldOfView? = null

        /** See [DeviceSignals.spatialCapabilities]. */
        public var spatialCapabilities: Set<String> = emptySet()

        /** See [DeviceSignals.handTrackingSupported]. */
        public var handTrackingSupported: Boolean? = null

        /** See [DeviceSignals.eyeTrackingSupported]. */
        public var eyeTrackingSupported: Boolean? = null

        /** See [DeviceSignals.notes]. */
        public val notes: MutableList<String> = mutableListOf()

        /** The signals. */
        public fun build(): DeviceSignals = DeviceSignals(
            manufacturer, model, hasSpatialFeature, blendMode, fieldOfView, spatialCapabilities.toSet(),
            handTrackingSupported, eyeTrackingSupported, notes.toList(),
        )
    }
}

/** Where [DeviceProfiles.detect] gets its [DeviceSignals]: [AndroidDeviceSignals] on a device, a fake in tests. */
public fun interface DeviceSignalSource {
    /** Reads the signals now. Must not throw: put what failed in [DeviceSignals.notes]. */
    public fun read(): DeviceSignals
}
