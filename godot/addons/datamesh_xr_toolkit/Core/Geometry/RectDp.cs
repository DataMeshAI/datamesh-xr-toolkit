// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

namespace DataMesh.Xr.Geometry;

/// <summary>A rectangle in dp, layout style: origin top-left, x right, y down.</summary>
/// <param name="Left">The left edge.</param>
/// <param name="Top">The top edge.</param>
/// <param name="Right">The right edge.</param>
/// <param name="Bottom">The bottom edge.</param>
public readonly record struct RectDp(float Left, float Top, float Right, float Bottom)
{
    /// <summary>The width, <c>Right - Left</c>.</summary>
    public float Width => Right - Left;

    /// <summary>The height, <c>Bottom - Top</c>.</summary>
    public float Height => Bottom - Top;

    /// <summary>The horizontal centre.</summary>
    public float CenterX => (Left + Right) / 2;

    /// <summary>The vertical centre.</summary>
    public float CenterY => (Top + Bottom) / 2;

    /// <summary>Whether the point (<paramref name="x"/>, <paramref name="y"/>) lies inside or on the edge of this rectangle.</summary>
    public bool Contains(float x, float y) => x >= Left && x <= Right && y >= Top && y <= Bottom;
}
