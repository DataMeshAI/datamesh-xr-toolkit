// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;
using System.Text.RegularExpressions;
using System.Threading;
using DataMesh.Xr.Spec;

namespace DataMesh.Xr.Render;

/// <summary>One value for a view, already formatted by the app.</summary>
/// <param name="Text">What a <c>value</c> node or a placeholder shows.</param>
/// <param name="Level">The status level: a <c>value</c> node draws it in the theme's warning or failure colour, with a marker shape.</param>
/// <param name="On">An on/off value for a switch (<c>toggle</c>), or null.</param>
public sealed record XrUiDatum(string Text, XrUiLevel Level = XrUiLevel.Normal, bool? On = null)
{
    /// <summary>An on/off value for a switch; <paramref name="text"/> is what a placeholder for it shows.</summary>
    public static XrUiDatum Of(bool on, string text = "") => new(text, XrUiLevel.Normal, on);
}

/// <summary>
/// Where a view's values come from, by data ID. Values are only shown: the toolkit never interprets or runs one. Both
/// members may be called from any thread.
/// </summary>
public interface IXrUiData
{
    /// <summary>Whether the source has <paramref name="id"/> (it may have no value yet).</summary>
    bool Has(string id);

    /// <summary>The value of <paramref name="id"/> now, or null when there is none.</summary>
    XrUiDatum? Get(string id);

    /// <summary>A number that changes whenever a value changes, so a renderer can redraw only then.</summary>
    long Version { get; }
}

/// <summary>The simple <see cref="IXrUiData"/>: values set by the app, thread-safe.</summary>
public sealed class MutableXrUiData : IXrUiData
{
    private readonly object gate = new();
    private readonly Dictionary<string, XrUiDatum?> values = new(StringComparer.Ordinal);
    private long version;

    /// <summary>Raised after a value changes, on the thread that changed it.</summary>
    public event Action<string>? Changed;

    /// <inheritdoc/>
    public long Version => Interlocked.Read(ref version);

    /// <inheritdoc/>
    public bool Has(string id)
    {
        lock (gate) return values.ContainsKey(id);
    }

    /// <inheritdoc/>
    public XrUiDatum? Get(string id)
    {
        lock (gate) return values.TryGetValue(id, out XrUiDatum? v) ? v : null;
    }

    /// <summary>Sets <paramref name="id"/> to <paramref name="value"/> (null: known, without a value yet).</summary>
    public void Set(string id, XrUiDatum? value)
    {
        lock (gate)
        {
            if (values.TryGetValue(id, out XrUiDatum? old) && old == value) return;
            values[id] = value;
        }
        Interlocked.Increment(ref version);
        Changed?.Invoke(id);
    }

    /// <summary>Sets <paramref name="id"/> to <paramref name="text"/> at <paramref name="level"/>.</summary>
    public void Set(string id, string text, XrUiLevel level = XrUiLevel.Normal) => Set(id, new XrUiDatum(text, level));

    /// <summary>Forgets <paramref name="id"/>.</summary>
    public void Remove(string id)
    {
        lock (gate)
        {
            if (!values.Remove(id)) return;
        }
        Interlocked.Increment(ref version);
        Changed?.Invoke(id);
    }
}

/// <summary><c>{data:&lt;id&gt;}</c> placeholders in text (the parser has checked their syntax).</summary>
public static class XrUiPlaceholders
{
    /// <summary>What a missing value shows: a dash, never stale or made-up data.</summary>
    public const string Missing = "—";

    private static readonly Regex Placeholder = new(@"\{data:([^}]+)\}", RegexOptions.CultureInvariant);

    /// <summary>The data IDs in <paramref name="text"/>, in order, without repeats.</summary>
    public static IReadOnlyList<string> Ids(string text) => Placeholder.Matches(text).Select(m => m.Groups[1].Value).Distinct().ToArray();

    /// <summary><paramref name="text"/> with each placeholder replaced by its value's text, or <see cref="Missing"/>.</summary>
    public static string Fill(string text, IXrUiData data) =>
        text.IndexOf("{data:", StringComparison.Ordinal) < 0 ? text : Placeholder.Replace(text, m => data.Get(m.Groups[1].Value)?.Text ?? Missing);
}
