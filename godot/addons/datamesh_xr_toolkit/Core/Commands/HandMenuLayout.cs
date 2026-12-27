// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Commands;

/// <summary>
/// The hand menu's grid in dp, shared by its drawing and the poke hit test (fingertip against button rectangles in
/// the panel's local frame): the same numbers on both sides, so a poke lands on the button drawn there. Origin
/// top-left of the panel, x right, y down; the panel's centre is (width / 2, height / 2). Button size follows MRTK3's
/// 32 mm hand-menu buttons (about 96 dp at the Kotlin toolkit's hand-menu scale).
/// </summary>
public static class HandMenuLayout
{
    /// <summary>A square button's side, dp.</summary>
    public const float ButtonDp = 96f;

    /// <summary>The gap between buttons, dp.</summary>
    public const float GapDp = 8f;

    /// <summary>The backplate's padding, dp.</summary>
    public const float PaddingDp = 12f;

    /// <summary>The most buttons a hand menu shows.</summary>
    public const int MaxButtons = 8;

    private static readonly IReadOnlyList<RectDp>[] Cache = BuildCache();

    /// <summary>Columns for <paramref name="count"/> buttons: 2 up to 4, else 3.</summary>
    public static int Columns(int count) => count <= 4 ? 2 : 3;

    /// <summary>Rows for <paramref name="count"/> buttons.</summary>
    public static int Rows(int count) => count <= 0 ? 0 : (count + Columns(count) - 1) / Columns(count);

    /// <summary>The panel's width (dp) for <paramref name="count"/> buttons.</summary>
    public static float Width(int count) => 2 * PaddingDp + Columns(count) * ButtonDp + (Columns(count) - 1) * GapDp;

    /// <summary>The panel's height (dp) for <paramref name="count"/> buttons.</summary>
    public static float Height(int count) =>
        count <= 0 ? 2 * PaddingDp : 2 * PaddingDp + Rows(count) * ButtonDp + (Rows(count) - 1) * GapDp;

    /// <summary>Each button's rectangle, row by row (at most <see cref="MaxButtons"/>), read-only and shared.</summary>
    public static IReadOnlyList<RectDp> Buttons(int count) => Cache[Math.Clamp(count, 0, MaxButtons)];

    /// <summary>The index of the button under a point (dp, panel frame), or null.</summary>
    public static int? Hit(int count, float x, float y)
    {
        IReadOnlyList<RectDp> b = Buttons(count);
        for (int i = 0; i < b.Count; i++)
        {
            if (b[i].Contains(x, y)) return i;
        }
        return null;
    }

    private static IReadOnlyList<RectDp>[] BuildCache()
    {
        var cache = new IReadOnlyList<RectDp>[MaxButtons + 1];
        for (int n = 0; n <= MaxButtons; n++)
        {
            int cols = Columns(n);
            var rects = new RectDp[n];
            for (int i = 0; i < n; i++)
            {
                int c = i % cols, r = i / cols;
                float l = PaddingDp + c * (ButtonDp + GapDp), t = PaddingDp + r * (ButtonDp + GapDp);
                rects[i] = new RectDp(l, t, l + ButtonDp, t + ButtonDp);
            }
            cache[n] = Array.AsReadOnly(rects);
        }
        return cache;
    }
}
