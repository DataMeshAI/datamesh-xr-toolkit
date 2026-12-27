// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

#nullable enable

// What a pressable button shows: idle, a fingertip near it (glow), or pressed (the face sinks). The states follow
// MRTK3's PressableButton; see NOTICE.
namespace DataMesh.Xr.Input;

/// <summary>The phase of a pressable button.</summary>
public enum PressPhase
{
    /// <summary>Nothing near the button.</summary>
    Idle,

    /// <summary>A fingertip hovers in front of the button's face.</summary>
    Near,

    /// <summary>The button is latched down.</summary>
    Pressed,
}

/// <summary>What a pressable button should draw. <c>default</c> is <see cref="Idle"/>.</summary>
/// <param name="Phase">Idle, near or pressed.</param>
/// <param name="Proximity">0..1, how close the fingertip is to the button's face (1 = touching), for the glow.</param>
/// <param name="Depth">0..1, how far the face is pushed in, as a fraction of the full press travel.</param>
public readonly record struct PressVisual(PressPhase Phase = PressPhase.Idle, float Proximity = 0f, float Depth = 0f)
{
    /// <summary>Idle, no glow, not pushed in.</summary>
    public static readonly PressVisual Idle = new();
}
