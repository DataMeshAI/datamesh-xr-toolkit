// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using DataMesh.Xr.Input;

namespace DataMesh.Xr.Render;

/// <summary>Tuning for <see cref="XrUiScroll"/>. Starting points to tune on a device.</summary>
/// <param name="SlopDp">How far a pinch must move along the list before it scrolls, dp (a touch slop). Until then
/// it is a press of whatever it is on; past it, it scrolls and presses nothing until the pinch is released.</param>
public sealed record XrUiScrollConfig(double SlopDp = 8.0);

/// <summary>
/// Scrolling one <c>list</c> node with a pointer and a pinch (a hand ray), as the Compose renderer's scrolling column
/// does with a drag: the content follows the pointer. Pure, with no clock; one pointer at a time.
/// <list type="bullet">
/// <item>A pinch that starts while the pointer is over the list takes the list for that hand. A pinch already held at
/// the first update, or when the pointer arrives, does nothing until it is released.</item>
/// <item>Until the pointer has moved <see cref="XrUiScrollConfig.SlopDp"/> along the list, nothing scrolls. Past it,
/// <see cref="Dragging"/> is true until the pinch ends, and the offset follows the pointer, clamped to the content.</item>
/// <item>A lost pointer keeps the offset; the other hand is ignored while one hand has the list.</item>
/// </list>
/// Positions are dp down from the top of the list's box.
/// </summary>
public sealed class XrUiScroll
{
    private readonly XrUiScrollConfig config;
    private readonly bool[] wasPinching = { true, true };
    private HandSide? owner;
    private double anchorY, anchorOffset;

    /// <summary>A scroll over content <paramref name="contentDp"/> tall in a box <paramref name="viewportDp"/> tall.</summary>
    public XrUiScroll(double viewportDp, double contentDp, XrUiScrollConfig? config = null)
    {
        this.config = config ?? new XrUiScrollConfig();
        ViewportDp = viewportDp;
        ContentDp = Math.Max(contentDp, viewportDp);
    }

    /// <summary>The list's visible height, dp.</summary>
    public double ViewportDp { get; }

    /// <summary>The height of all its items, dp (at least <see cref="ViewportDp"/>).</summary>
    public double ContentDp { get; }

    /// <summary>The largest offset: the content's bottom at the box's bottom, dp.</summary>
    public double MaxOffsetDp => ContentDp - ViewportDp;

    /// <summary>Whether there is anything to scroll.</summary>
    public bool Scrollable => MaxOffsetDp > 1e-6;

    /// <summary>How far the content is scrolled up, dp: 0 shows the first item at the top.</summary>
    public double OffsetDp { get; private set; }

    /// <summary>The hand that has the list (its pinch started over it), or null.</summary>
    public HandSide? Owner => owner;

    /// <summary>Whether the owning pinch moved past the slop: the list scrolls and its controls must not be pressed.</summary>
    public bool Dragging { get; private set; }

    /// <summary>
    /// Feeds one hand: where its pointer is along the list (<paramref name="pointerYDp"/>, null when unknown), whether
    /// it pinches, and whether the pointer is over the list's box. Returns whether the offset changed.
    /// </summary>
    public bool Update(HandSide side, double? pointerYDp, bool pinching, bool overList)
    {
        int i = (int)side;
        bool started = pinching && !wasPinching[i];
        wasPinching[i] = pinching;
        if (owner is HandSide o && o != side) return false;
        if (owner == null)
        {
            if (!started || !overList || pointerYDp is not double y0 || !Scrollable) return false;
            owner = side;
            anchorY = y0;
            anchorOffset = OffsetDp;
            return false;
        }
        if (!pinching)
        {
            owner = null;
            Dragging = false;
            return false;
        }
        if (pointerYDp is not double y) return false;
        if (!Dragging && Math.Abs(y - anchorY) < config.SlopDp) return false;
        if (!Dragging)
        {
            // Past the slop: the scroll starts from here, so the content does not jump by the slop.
            Dragging = true;
            anchorY = y;
        }
        return Set(anchorOffset - (y - anchorY));
    }

    /// <summary>Scrolls so the span from <paramref name="topDp"/> to <paramref name="bottomDp"/> is in the box (for focus moving to an item); returns whether the offset changed.</summary>
    public bool EnsureVisible(double topDp, double bottomDp)
    {
        if (topDp < OffsetDp) return Set(topDp);
        if (bottomDp > OffsetDp + ViewportDp) return Set(Math.Min(topDp, bottomDp - ViewportDp));
        return false;
    }

    /// <summary>Whether the span from <paramref name="topDp"/> to <paramref name="bottomDp"/> is wholly in the box at the current offset.</summary>
    public bool Shows(double topDp, double bottomDp) => topDp >= OffsetDp - 1e-6 && bottomDp <= OffsetDp + ViewportDp + 1e-6;

    /// <summary>Sets the offset, clamped to the content; returns whether it changed.</summary>
    public bool Set(double offsetDp)
    {
        double clamped = Math.Clamp(offsetDp, 0, MaxOffsetDp);
        if (clamped == OffsetDp) return false;
        OffsetDp = clamped;
        return true;
    }

    /// <summary>Drops the hand that has the list; a pinch held across the reset must be released first.</summary>
    public void Reset()
    {
        owner = null;
        Dragging = false;
        wasPinching[0] = wasPinching[1] = true;
    }
}
