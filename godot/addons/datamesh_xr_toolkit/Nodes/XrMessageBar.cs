// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using System.Linq;
using DataMesh.Xr.Themes;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// A hint bar that shows one message at a time: the most important one posted, at most two lines (longer text is
/// scaled down to fit). Hidden when there is nothing to say. Place it near the controls it talks about.
/// </summary>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrMessageBar : Node3D
{
    private readonly List<(string Id, string Text, int Priority, long Order)> messages = new();
    // The timed messages' ends, on XrHandSource.Clock.
    private readonly Dictionary<string, long> ends = new();
    private long order;
    private XrPanel? back;
    private XrLabel? label;

    /// <summary>Bar size, metres.</summary>
    [Export] public Vector2 Size { get; set; } = new(0.36f, 0.042f);

    /// <summary>Text height, metres.</summary>
    [Export] public float TextHeightM { get; set; } = 0.0125f;

    /// <summary>The id of the message on show, or empty.</summary>
    public string CurrentId { get; private set; } = "";

    /// <summary>The text on show (a translation key or finished text), or empty.</summary>
    public string CurrentText { get; private set; } = "";

    /// <summary>The label that draws the text (for fonts or colours).</summary>
    public XrLabel Label => label ?? throw new InvalidOperationException("Not ready");

    /// <summary>The backing panel.</summary>
    public XrPanel Panel => back ?? throw new InvalidOperationException("Not ready");

    /// <inheritdoc />
    public override void _Ready()
    {
        XrColors c = XrStyle.Theme.Colors;
        back = XrPanel.Create(Size, 0.01f, c.Panel.ToGodot(), c.Warn.ToGodot());
        back.BorderWidth = 0.001f;
        AddChild(back);
        label = XrLabel.Create(TextHeightM, c.TextHi.ToGodot());
        label.Position = new Vector3(0, 0, 0.001f);
        label.AutowrapMode = TextServer.AutowrapMode.WordSmart;
        AddChild(label);
        Refresh();
    }

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        // Follow the theme (an override, or the blend mode once the XR session starts).
        Expire();
        if (back == null || label == null) return;
        XrColors c = XrStyle.Theme.Colors;
        back.Fill = c.Panel.ToGodot();
        back.Border = c.Warn.ToGodot();
        label.Modulate = c.TextHi.ToGodot();
    }

    /// <summary>
    /// Posts or replaces the message <paramref name="id"/>. The bar shows the message with the highest
    /// <paramref name="priority"/>; among equals, the latest posted.
    /// </summary>
    public void Post(string id, string text, int priority = 0)
    {
        ends.Remove(id);
        messages.RemoveAll(m => m.Id == id);
        if (text != "") messages.Add((id, text, priority, ++order));
        Refresh();
    }

    /// <summary>
    /// Posts or replaces the message <paramref name="id"/> for <paramref name="durationMs"/> milliseconds, then removes
    /// it (on <see cref="XrHandSource.Clock"/>), so the next most important message shows again. Posting the same id
    /// again starts the time over; posting it without a duration keeps it until removed. A duration of 0 or less
    /// removes it.
    /// </summary>
    public void Post(string id, string text, int priority, long durationMs)
    {
        Post(id, durationMs > 0 ? text : "", priority);
        if (durationMs > 0 && text != "") ends[id] = XrHandSource.Clock() + durationMs;
    }

    /// <summary>Removes the message <paramref name="id"/>, if posted.</summary>
    public void Remove(string id)
    {
        ends.Remove(id);
        messages.RemoveAll(m => m.Id == id);
        Refresh();
    }

    /// <summary>Removes every message.</summary>
    public void Clear()
    {
        ends.Clear();
        messages.Clear();
        Refresh();
    }

    /// <summary>Removes the timed messages whose time is up.</summary>
    private void Expire()
    {
        if (ends.Count == 0) return;
        long now = XrHandSource.Clock();
        bool any = false;
        // Every frame while a timed message is up: no allocation until one is due.
        foreach (KeyValuePair<string, long> e in ends) any |= now >= e.Value;
        if (!any) return;
        foreach (string id in ends.Where(e => now >= e.Value).Select(e => e.Key).ToArray())
        {
            ends.Remove(id);
            messages.RemoveAll(m => m.Id == id);
        }
        Refresh();
    }

    private void Refresh()
    {
        (string Id, string Text, int Priority, long Order)? best = null;
        foreach (var m in messages)
            if (best == null || m.Priority > best.Value.Priority || (m.Priority == best.Value.Priority && m.Order > best.Value.Order)) best = m;
        CurrentId = best?.Id ?? "";
        CurrentText = best?.Text ?? "";
        Visible = best != null;
        if (label == null || best == null) return;
        float inner = Size.X - 0.02f;
        // Two lines at most: when the text would need more, scale it so it fits two lines of the inner width.
        float scale = Math.Min(1, 2 * inner * 0.92f / Math.Max(XrLabel.MeasureM(Tr(CurrentText), TextHeightM), 1e-4f));
        label.TextHeightM = TextHeightM * scale;
        label.Width = inner / label.PixelSize;
        label.Content = CurrentText;
        label.Width = inner / label.PixelSize;
    }
}
