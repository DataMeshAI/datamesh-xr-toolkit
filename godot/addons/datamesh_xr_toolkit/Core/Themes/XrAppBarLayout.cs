// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Themes;

/// <summary>
/// The layout of an object's app bar, in dp: one row of square buttons on a plate, Adjust (or Done while adjusting)
/// first, then Remove when the object can be removed. The numbers are the Kotlin toolkit's; the bar's pose comes from
/// <see cref="Solvers.Manipulation.AppBarPlacement"/>. The labels are always the app's: the toolkit has no text of its
/// own.
/// </summary>
public static class XrAppBarLayout
{
    /// <summary>The side of each button, dp.</summary>
    public const float ButtonDp = 72f;

    /// <summary>The plate's padding around the buttons, dp.</summary>
    public const float PadDp = 8f;

    /// <summary>The gap between buttons, dp.</summary>
    public const float GapDp = 8f;

    /// <summary>How many buttons the bar shows: Adjust (or Done), plus Remove when <paramref name="removable"/>.</summary>
    public static int Count(bool removable) => removable ? 2 : 1;

    /// <summary>The plate's width for <paramref name="count"/> buttons, dp.</summary>
    public static float WidthDp(int count) => 2 * PadDp + count * ButtonDp + Math.Max(count - 1, 0) * GapDp;

    /// <summary>The plate's height, dp.</summary>
    public static float HeightDp => 2 * PadDp + ButtonDp;

    /// <summary>The buttons' rectangles in the plate (dp, top-left origin), left to right: Adjust or Done, then Remove.</summary>
    public static IReadOnlyList<RectDp> Rects(int count)
    {
        var rects = new RectDp[Math.Max(count, 0)];
        for (int i = 0; i < rects.Length; i++)
        {
            float left = PadDp + i * (ButtonDp + GapDp);
            rects[i] = new RectDp(left, PadDp, left + ButtonDp, PadDp + ButtonDp);
        }
        return rects;
    }
}
