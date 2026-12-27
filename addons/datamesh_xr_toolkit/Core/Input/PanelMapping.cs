// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Input;

/// <summary>
/// Maps a panel's dp layout (origin top-left, x right, y DOWN) to its local frame in metres (origin at the centre, x
/// right, y UP). For a panel <see cref="WidthDp"/> x <see cref="HeightDp"/> shown at <see cref="MetresPerDp"/>:
/// <c>x_m = (x_dp - WidthDp / 2) * MetresPerDp</c>, <c>y_m = (HeightDp / 2 - y_dp) * MetresPerDp</c>.
/// </summary>
/// <param name="WidthDp">The panel's width in dp.</param>
/// <param name="HeightDp">The panel's height in dp.</param>
/// <param name="MetresPerDp">How many metres one dp covers at the panel's scale.</param>
public sealed record PanelMapping(float WidthDp, float HeightDp, float MetresPerDp)
{
    /// <summary>A dp point of the layout in the panel's local frame (on the face, z = 0).</summary>
    public Vec3 ToLocal(float xDp, float yDp) => new((xDp - WidthDp / 2) * MetresPerDp, (HeightDp / 2 - yDp) * MetresPerDp, 0f);

    /// <summary>A dp rectangle of the layout in the panel's local frame.</summary>
    public RectM ToLocal(RectDp r)
    {
        Vec3 tl = ToLocal(r.Left, r.Top), br = ToLocal(r.Right, r.Bottom);
        return new RectM(tl.X, br.Y, br.X, tl.Y);
    }

    /// <summary>Poke buttons from layout rectangles; <paramref name="enabled"/> is asked by index (all enabled when null).</summary>
    public PokeButton[] Buttons(IReadOnlyList<RectDp> rects, Func<int, bool>? enabled = null)
    {
        var buttons = new PokeButton[rects.Count];
        for (int i = 0; i < buttons.Length; i++) buttons[i] = new PokeButton(ToLocal(rects[i]), enabled?.Invoke(i) ?? true);
        return buttons;
    }
}
