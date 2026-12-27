// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;
using DataMesh.Xr.Geometry;

// Poke: a fingertip pressing buttons on a flat panel. Coordinates are the panel's LOCAL frame in metres: origin at the
// panel's centre, x right, y up, the panel's face is z = 0 and +z points out of the face toward the user. Get there
// with panelPose.InverseTransformPoint(indexTip) when the panel pose's +Z faces the user (a Godot node's +Z basis).
namespace DataMesh.Xr.Input;

/// <summary>A rectangle in a panel's local frame, metres, y up.</summary>
/// <param name="Left">The left edge.</param>
/// <param name="Bottom">The bottom edge.</param>
/// <param name="Right">The right edge.</param>
/// <param name="Top">The top edge.</param>
public readonly record struct RectM(float Left, float Bottom, float Right, float Top)
{
    /// <summary>Whether the point (<paramref name="x"/>, <paramref name="y"/>) lies inside or on the edge of this rectangle.</summary>
    public bool Contains(float x, float y) => x >= Left && x <= Right && y >= Bottom && y <= Top;

    /// <summary>The centre of the rectangle on the panel's face (z = 0).</summary>
    public Vec3 Center => new((Left + Right) / 2f, (Bottom + Top) / 2f, 0f);
}

/// <summary>One button for <see cref="PokeStateMachine"/>.</summary>
/// <param name="Rect">The button's face in the panel's local frame.</param>
/// <param name="Enabled">Whether it may be clicked.</param>
public readonly record struct PokeButton(RectM Rect, bool Enabled = true);

/// <summary>Tuning for <see cref="PokeStateMachine"/>, after MRTK3 PressableButton's defaults. Tune on your device.</summary>
/// <param name="NearDistanceM">A fingertip this close in front of a button's face makes it glow (NEAR).</param>
/// <param name="StartPushM">The face's rest position: the push starts once the tip passes it going in.</param>
/// <param name="PressTravelM">The full push depth; depth = (StartPushM - z) / PressTravelM, clamped to 0..1.</param>
/// <param name="PressThreshold">Depth at which the button latches PRESSED.</param>
/// <param name="ReleaseThreshold">A PRESSED button clicks when the depth falls back below this.</param>
/// <param name="DebounceMs">After a click, no new press latches for this long.</param>
public sealed record PokeConfig(
    float NearDistanceM = 0.05f,
    float StartPushM = 0f,
    float PressTravelM = 0.012f,
    float PressThreshold = 0.6f,
    float ReleaseThreshold = 0.3f,
    long DebounceMs = 250L);

/// <summary>The result of one <see cref="PokeStateMachine.Update"/>.</summary>
/// <param name="Visuals">What each button should draw, by index.</param>
/// <param name="Clicked">The index of the button clicked on this update, if any.</param>
public sealed record PokeResult(IReadOnlyList<PressVisual> Visuals, int? Clicked = null);

/// <summary>
/// The poke state machine for one panel (use one instance per panel). Each update takes the poking fingertip in the
/// panel's local frame, or null when there is none, and the panel's buttons.
/// <list type="bullet">
/// <item>NEAR while the tip is over a button's face and within <see cref="PokeConfig.NearDistanceM"/> in front;
/// proximity = 1 - z / near.</item>
/// <item>Front press only: the tip must be seen over the button in front of its face before it pushes in.</item>
/// <item>PRESSED latches at depth &gt;= <see cref="PokeConfig.PressThreshold"/>; the click fires on release, when the
/// depth falls below <see cref="PokeConfig.ReleaseThreshold"/>, once per press, only for an enabled button, and not
/// within <see cref="PokeConfig.DebounceMs"/> of the previous click.</item>
/// <item>Leaving the button's rectangle while pushed in, losing the fingertip, or a changed button list (compared
/// element by element) cancels the press: no click.</item>
/// </list>
/// A disabled button stays IDLE.
/// </summary>
public sealed class PokeStateMachine
{
    private readonly PokeConfig config;
    private PokeButton[] buttons = Array.Empty<PokeButton>();
    private int? active;
    private bool armed;
    private bool latched;
    private long? lastClickMs;

    /// <summary>A state machine with <paramref name="config"/> (default <see cref="PokeConfig"/>).</summary>
    public PokeStateMachine(PokeConfig? config = null) => this.config = config ?? new PokeConfig();

    /// <summary>Whether a button is latched PRESSED after the latest update.</summary>
    internal bool Latched => latched;

    /// <summary>Feeds the fingertip <paramref name="tip"/> (panel-local metres, or null), the panel's buttons and the time.</summary>
    public PokeResult Update(Vec3? tip, IReadOnlyList<PokeButton> buttons, long timeMs)
    {
        if (!buttons.SequenceEqual(this.buttons))
        {
            this.buttons = buttons.ToArray();
            Cancel();
        }
        var visuals = new PressVisual[buttons.Count];
        if (tip is not Vec3 p) { Cancel(); return new PokeResult(visuals); }
        int? hit = null;
        for (int i = 0; i < buttons.Count; i++)
        {
            if (buttons[i].Rect.Contains(p.X, p.Y)) { hit = i; break; }
        }
        if (hit != active) { Cancel(); active = hit; }
        if (hit is not int h || !buttons[h].Enabled) { armed = false; return new PokeResult(visuals); }

        float z = p.Z;
        if (z > config.StartPushM) armed = true;
        if (!armed) return new PokeResult(visuals);
        float depth = Math.Clamp((config.StartPushM - z) / config.PressTravelM, 0f, 1f);
        int? clicked = null;
        if (!latched && depth >= config.PressThreshold && !Debouncing(timeMs)) latched = true;
        else if (latched && depth < config.ReleaseThreshold) { latched = false; clicked = h; lastClickMs = timeMs; }

        if (latched) visuals[h] = new PressVisual(PressPhase.Pressed, 1f, depth);
        else if (z <= config.NearDistanceM)
            visuals[h] = new PressVisual(PressPhase.Near, Math.Clamp(1f - MathF.Max(z, 0f) / config.NearDistanceM, 0f, 1f), depth);
        return new PokeResult(visuals, clicked);
    }

    /// <summary>Drops any press in progress (no click), for example when the panel hides.</summary>
    public void Reset() => Cancel();

    private bool Debouncing(long timeMs) => lastClickMs is long last && timeMs - last < config.DebounceMs;

    private void Cancel()
    {
        active = null;
        armed = false;
        latched = false;
    }
}
