// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

#nullable enable

using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Solvers;

/// <summary>
/// Where a near menu is: following the wearer (<see cref="FollowSolver"/>) or pinned in place. Pinning keeps the menu
/// at the pose it had; unpinning lets it follow again from there, so it only moves once it leaves the view cone or the
/// distance band. <see cref="MoveTo"/> (a drag) pins it where it was dropped.
/// <para>Pure state on a caller's clock: call <see cref="Update"/> once per frame.</para>
/// </summary>
public sealed class NearMenuPlacement
{
    /// <summary>A placement with the follow thresholds <paramref name="config"/>, starting <paramref name="pinned"/> or not.</summary>
    public NearMenuPlacement(FollowConfig? config = null, bool pinned = false)
    {
        Follow = new FollowSolver(config);
        Pinned = pinned;
    }

    /// <summary>The follow behaviour used while not pinned.</summary>
    public FollowSolver Follow { get; }

    /// <summary>Whether the menu is pinned in place.</summary>
    public bool Pinned { get; private set; }

    /// <summary>The menu's pose after the last <see cref="Update"/>, or null before the first.</summary>
    public Pose3? Pose => Follow.Pose;

    /// <summary>Pins the menu (<paramref name="value"/> true) or lets it follow (false) from where it is.</summary>
    public void SetPinned(bool value) => Pinned = value;

    /// <summary>Flips <see cref="Pinned"/>; returns the new value.</summary>
    public bool TogglePin()
    {
        Pinned = !Pinned;
        return Pinned;
    }

    /// <summary>Puts the menu at <paramref name="pose"/> (a drag ended there) and pins it.</summary>
    public void MoveTo(Pose3 pose, long nowMs)
    {
        Follow.Hold(pose, nowMs);
        Pinned = true;
    }

    /// <summary>Advances to <paramref name="nowMs"/> with the head at <paramref name="head"/>; returns the menu's pose. A pinned menu stays put.</summary>
    public Pose3 Update(Pose3 head, long nowMs)
    {
        if (Pinned && Follow.Pose is Pose3 current)
        {
            Follow.Hold(current, nowMs);
            return current;
        }
        return Follow.Update(head, nowMs);
    }
}
