// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import java.util.Locale

/**
 * One row of the [DeviceModelTable]: a device whose `Build.MANUFACTURER` and `Build.MODEL` contain these strings
 * (ignoring case) uses the built-in profile [profileId].
 *
 * @property profileId the [DeviceProfile.id] of the profile it maps to.
 * @property manufacturerContains a substring of the manufacturer, or null for any manufacturer.
 * @property modelContains a substring of the model, or null for any model.
 * @property source where the strings come from. [Source.ASSUMED] until someone records what a device really reports.
 * @property ref what the strings rest on, in English.
 */
public class DeviceModelEntry internal constructor(
    public val profileId: String,
    public val manufacturerContains: String?,
    public val modelContains: String?,
    public val source: Source,
    public val ref: String,
) {
    init {
        require(manufacturerContains != null || modelContains != null) { "an entry matches on something" }
    }

    /** Whether a device reporting [manufacturer] and [model] matches this entry. */
    public fun matches(manufacturer: String?, model: String?): Boolean =
        contains(manufacturer, manufacturerContains) && contains(model, modelContains)

    override fun toString(): String =
        "DeviceModelEntry($profileId: manufacturer~${manufacturerContains ?: "*"}, model~${modelContains ?: "*"}, $source)"

    private fun contains(value: String?, part: String?): Boolean =
        part == null || (value != null && value.lowercase(Locale.ROOT).contains(part.lowercase(Locale.ROOT)))
}

/**
 * The built-in table from Android's `Build.MANUFACTURER` and `Build.MODEL` to a built-in [DeviceProfile], for the
 * Kotlin libraries (Jetpack XR). The Godot plugin matches on the OpenXR runtime and system names instead.
 *
 * Detection (`DeviceProfiles.detect` in toolkit-core) uses the table for what the runtime does not report: the
 * comfort starting values and the known gotchas. The display kind and field of view come from the runtime when it
 * reports them. **The strings an XREAL Aura and a Galaxy XR really report have not been recorded yet**, so every
 * entry is [Source.ASSUMED]; set `DeviceProfiles.override` when the table gets a device wrong.
 */
public object DeviceModelTable {
    /** The rows, first match wins. */
    @JvmField
    public val entries: List<DeviceModelEntry> = listOf(
        DeviceModelEntry(
            BuiltInDeviceProfiles.XREAL_AURA_ID, manufacturerContains = "xreal", modelContains = null, Source.ASSUMED,
            "XREAL makes the Aura; the manufacturer and model strings an Aura reports are not recorded yet",
        ),
        DeviceModelEntry(
            BuiltInDeviceProfiles.GALAXY_XR_ID, manufacturerContains = "samsung", modelContains = null, Source.ASSUMED,
            "Samsung makes the Galaxy XR and only an Android XR device gets this far; the strings it reports are not " +
                "recorded yet",
        ),
    )

    /** The first entry matching [manufacturer] and [model], or null. */
    @JvmStatic
    public fun match(manufacturer: String?, model: String?): DeviceModelEntry? =
        entries.firstOrNull { it.matches(manufacturer, model) }
}
