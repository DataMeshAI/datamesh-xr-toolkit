// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;

namespace DataMesh.Xr.Spec;

/// <summary>
/// One row of the <see cref="DeviceModelTable"/>: a device whose manufacturer and model contain these strings (ignoring
/// case) uses the built-in profile <see cref="ProfileId"/>.
/// </summary>
public sealed class DeviceModelEntry
{
    internal DeviceModelEntry(string profileId, string? manufacturerContains, string? modelContains, Source source, string reference)
    {
        if (manufacturerContains == null && modelContains == null) throw new ArgumentException("an entry matches on something");
        ProfileId = profileId;
        ManufacturerContains = manufacturerContains;
        ModelContains = modelContains;
        Source = source;
        Ref = reference;
    }

    /// <summary>The <see cref="DeviceProfile.Id"/> of the profile it maps to.</summary>
    public string ProfileId { get; }

    /// <summary>A substring of the manufacturer, or null for any manufacturer.</summary>
    public string? ManufacturerContains { get; }

    /// <summary>A substring of the model, or null for any model.</summary>
    public string? ModelContains { get; }

    /// <summary>Where the strings come from: <see cref="Spec.Source.Assumed"/> until someone records what a device really reports.</summary>
    public Source Source { get; }

    /// <summary>What the strings rest on, in English.</summary>
    public string Ref { get; }

    /// <summary>Whether a device reporting <paramref name="manufacturer"/> and <paramref name="model"/> matches this entry.</summary>
    public bool Matches(string? manufacturer, string? model) => Contains(manufacturer, ManufacturerContains) && Contains(model, ModelContains);

    private static bool Contains(string? value, string? part) =>
        part == null || (value != null && value.ToLowerInvariant().Contains(part.ToLowerInvariant(), StringComparison.Ordinal));

    /// <inheritdoc/>
    public override string ToString() => $"DeviceModelEntry({ProfileId}: manufacturer~{ManufacturerContains ?? "*"}, model~{ModelContains ?? "*"}, {Source})";
}

/// <summary>
/// The built-in table from a device's manufacturer and model to a built-in <see cref="DeviceProfile"/>, the same rows as
/// the Kotlin <c>DeviceModelTable</c>. The Godot plugin matches it against the OpenXR runtime and system names and the
/// device model (<c>XrDeviceProfiles</c>). The strings real devices report have not been recorded yet, so every entry
/// is <see cref="Source.Assumed"/>.
/// </summary>
public static class DeviceModelTable
{
    /// <summary>The rows, first match wins.</summary>
    public static IReadOnlyList<DeviceModelEntry> Entries { get; } = Array.AsReadOnly(new[]
    {
        new DeviceModelEntry(BuiltInDeviceProfiles.XrealAuraId, "xreal", null, Source.Assumed,
            "XREAL makes the Aura; the manufacturer and model strings an Aura reports are not recorded yet"),
        new DeviceModelEntry(BuiltInDeviceProfiles.GalaxyXrId, "samsung", null, Source.Assumed,
            "Samsung makes the Galaxy XR and only an Android XR device gets this far; the strings it reports are not recorded yet"),
    });

    /// <summary>The first entry matching <paramref name="manufacturer"/> and <paramref name="model"/>, or null.</summary>
    public static DeviceModelEntry? Match(string? manufacturer, string? model) => Entries.FirstOrDefault(e => e.Matches(manufacturer, model));
}
