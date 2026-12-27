// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using DataMesh.Xr.Input;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// Which hands are busy pressing a button in this process frame. Buttons process first and claim the hand that holds
/// one of them down; a <see cref="XrPinchStick"/> on a claimed hand lets go, so a pinch made at a button never also
/// drives a stick. Your own pinch handlers can check it too.
/// </summary>
public static class XrHandClaims
{
    private static ulong leftFrame = ulong.MaxValue, rightFrame = ulong.MaxValue;

    /// <summary>Marks <paramref name="side"/> busy for the current process frame.</summary>
    public static void Claim(HandSide side)
    {
        if (side == HandSide.Left) leftFrame = Engine.GetProcessFrames();
        else rightFrame = Engine.GetProcessFrames();
    }

    /// <summary>Whether <paramref name="side"/> was claimed in the current process frame.</summary>
    public static bool IsClaimed(HandSide side) => (side == HandSide.Left ? leftFrame : rightFrame) == Engine.GetProcessFrames();
}
