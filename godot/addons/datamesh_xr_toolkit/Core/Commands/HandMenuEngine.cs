// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Solvers;

namespace DataMesh.Xr.Commands;

/// <summary>
/// The hand menu's logic, pure so it is unit-tested: palm up (<see cref="PalmUpRecognizer"/>) shows the menu beside
/// that palm (<see cref="HandConstraintSolver"/>, smoothed), and the OTHER hand's index fingertip pokes its buttons
/// (<see cref="PokeStateMachine"/>). Call <see cref="Update"/> once per hand frame; draw the returned
/// <see cref="HandMenuState"/> and run the command at <see cref="HandMenuState.Clicked"/>.
/// <para>Optional far select (off by default): the OTHER hand's ray and pinch (<see cref="FarPointer"/>) select
/// buttons from a distance. Poke wins: while that hand's index tip is over the menu and within
/// <c>pokeWinsWithinM</c> of its face (in front of it or pushed in), far select is suspended and any far press is
/// cancelled.</para>
/// <para>System gestures: headsets use a palm toward the user (often plus a pinch) for their own menus. To keep out of
/// their way, limit the menu to one hand (<see cref="MenuSides"/>), hide it while its hand pinches
/// (<see cref="PinchSuppressM"/>) or lengthen the dwell (<see cref="PalmUpConfig.DwellMs"/>). Tune on each device.</para>
/// </summary>
public sealed class HandMenuEngine
{
    /// <summary>
    /// A suggested hand-menu size relative to a card's dp: 0.4 makes a 96 dp button about 33 mm at 0.868 mm/dp, close
    /// to MRTK3's 32 mm hand-menu buttons. Tune on your device.
    /// </summary>
    public const float HandMenuScale = 0.4f;

    /// <summary>How far outside the menu's edges a fingertip still counts as over it, for "poke wins", metres.</summary>
    private const float PokeWinsEdgeM = 0.01f;

    private static readonly HandMenuState[] Hidden = BuildHidden();

    private readonly PalmUpRecognizer palm;
    private readonly PokeStateMachine pokes;
    private readonly FarPointer? far;
    private readonly HandConstraintConfig constraint;
    private readonly long smoothingHalfLifeMs;
    private readonly float pokeWinsWithinM;
    private Pose3? pose;
    private long lastMs;
    private PokeButton[] buttons = Array.Empty<PokeButton>();
    private float buttonsMetresPerDp = float.NaN;
    private readonly FarTarget[] farTargets = new FarTarget[1];

    /// <summary>
    /// A hand menu engine. All thresholds are configurable, since they need tuning on the target device.
    /// </summary>
    /// <param name="palmUp">Palm-up thresholds.</param>
    /// <param name="poke">Poke thresholds.</param>
    /// <param name="constraint">Where the menu sits beside the palm.</param>
    /// <param name="smoothingHalfLifeMs">How quickly the menu follows the hand: after this long it has moved half of the way.</param>
    /// <param name="farSelect">The far-pointer tuning to enable far select with, or null (the default) for poke only.</param>
    /// <param name="pokeWinsWithinM">How close (metres) the poking fingertip, over the menu's face (or within 1 cm of its
    /// edges), must be to the face to suspend far select. Keep it above <see cref="PokeConfig.NearDistanceM"/>.</param>
    public HandMenuEngine(
        PalmUpConfig? palmUp = null,
        PokeConfig? poke = null,
        HandConstraintConfig? constraint = null,
        long smoothingHalfLifeMs = 60L,
        FarPointerConfig? farSelect = null,
        float pokeWinsWithinM = 0.07f)
    {
        palm = new PalmUpRecognizer(palmUp);
        pokes = new PokeStateMachine(poke);
        far = farSelect == null ? null : new FarPointer(farSelect);
        this.constraint = constraint ?? HandConstraintConfig.Default;
        this.smoothingHalfLifeMs = smoothingHalfLifeMs;
        this.pokeWinsWithinM = pokeWinsWithinM;
    }

    /// <summary>
    /// The hands that may raise the menu (both by default); see <see cref="PalmUpRecognizer.Sides"/>. Limiting the menu
    /// to one hand lowers the chance of clashing with the system's palm gesture on the other hand.
    /// </summary>
    public IReadOnlySet<HandSide> MenuSides
    {
        get => palm.Sides;
        set => palm.Sides = value;
    }

    /// <summary>
    /// Hides the menu while its hand pinches, and does not show it for a pinching hand, when above 0 (metres between
    /// thumb and index tips; off by default); see <see cref="PalmUpRecognizer.PinchSuppressM"/>.
    /// </summary>
    public float PinchSuppressM
    {
        get => palm.PinchSuppressM;
        set => palm.PinchSuppressM = value;
    }

    /// <summary>What to draw after an <see cref="Update"/>.</summary>
    /// <param name="Shown">Whether the menu is up.</param>
    /// <param name="Side">The hand holding the menu.</param>
    /// <param name="Pose">The menu panel's centre in tracking space, +Z facing the eye.</param>
    /// <param name="WidthDp">The panel's width (<see cref="HandMenuLayout.Width"/>).</param>
    /// <param name="HeightDp">The panel's height (<see cref="HandMenuLayout.Height"/>).</param>
    /// <param name="Visuals">Each button's press visual, by index.</param>
    /// <param name="Clicked">The index of the button clicked on this update, if any.</param>
    /// <param name="FarRay">The far-select ray of the other hand while far select is on and active, else null.</param>
    /// <param name="FarHit">Where <paramref name="FarRay"/> meets the menu, else null.</param>
    public sealed record HandMenuState(
        bool Shown,
        HandSide? Side,
        Pose3? Pose,
        float WidthDp,
        float HeightDp,
        IReadOnlyList<PressVisual> Visuals,
        int? Clicked = null,
        Ray3? FarRay = null,
        FarHit? FarHit = null);

    /// <summary>
    /// Feeds one hand <paramref name="frame"/> for a menu of <paramref name="buttonCount"/> buttons
    /// (<paramref name="enabled"/> asked by index), drawn at <paramref name="metresPerDp"/> (the menu's real scale; see
    /// <see cref="HandMenuScale"/>).
    /// </summary>
    public HandMenuState Update(HandsFrame frame, int buttonCount, Func<int, bool> enabled, float metresPerDp)
    {
        int n = Math.Clamp(buttonCount, 0, HandMenuLayout.MaxButtons);
        PalmUpState up = palm.Update(frame);
        if (!up.Shown || up.Side is not HandSide side || up.Palm is not Pose3 palmPose || frame.Head is not Pose3 head || n == 0)
        {
            pose = null; pokes.Reset(); far?.Reset();
            return Hidden[n];
        }
        float w = HandMenuLayout.Width(n), h = HandMenuLayout.Height(n);
        Pose3 target = HandConstraintSolver.Solve(palmPose, side, head.Position, w * metresPerDp, h * metresPerDp, constraint);
        long dt = Math.Clamp(frame.TimeMs - lastMs, 0L, 200L);
        lastMs = frame.TimeMs;
        Pose3 p = HandConstraintSolver.Smooth(pose, target, dt, smoothingHalfLifeMs);
        pose = p;
        HandFrame? other = side == HandSide.Left ? frame.Right : frame.Left;
        Vec3? tip = other != null && other.Tracked && other[HandJoint.IndexTip] is Pose3 t ? p.InverseTransformPoint(t.Position) : null;
        PokeButton[] b = Buttons(n, enabled, metresPerDp);
        PokeResult result = pokes.Update(tip, b, frame.TimeMs);
        if (far == null) return new HandMenuState(true, side, p, w, h, result.Visuals, result.Clicked);
        float halfW = w * metresPerDp / 2, halfH = h * metresPerDp / 2, edge = PokeWinsEdgeM;
        bool pokeWins = tip is Vec3 tv && MathF.Abs(tv.Z) < pokeWinsWithinM &&
            tv.X >= -halfW - edge && tv.X <= halfW + edge && tv.Y >= -halfH - edge && tv.Y <= halfH + edge;
        if (pokeWins)
        {
            // Keep the pinch state current, but with no targets nothing can be pressed (and a press in progress ends).
            far.Update(other, frame.Head, Array.Empty<FarTarget>(), frame.TimeMs);
            return new HandMenuState(true, side, p, w, h, result.Visuals, result.Clicked);
        }
        farTargets[0] = new FarTarget(p, b, new RectM(-halfW, -halfH, halfW, halfH));
        FarPointerResult r = far.Update(other, frame.Head, farTargets, frame.TimeMs);
        return new HandMenuState(true, side, p, w, h, r.Targets[0].Visuals, r.Targets[0].Clicked, r.Ray, r.Hit);
    }

    /// <summary>Hides the menu and forgets any dwell or press in progress.</summary>
    public void Reset() { palm.Reset(); pokes.Reset(); far?.Reset(); pose = null; }

    /// <summary>The layout's buttons in the panel's frame, rebuilt only when the count, scale or an enabled flag changes.</summary>
    private PokeButton[] Buttons(int n, Func<int, bool> enabled, float metresPerDp)
    {
        bool same = buttons.Length == n && buttonsMetresPerDp == metresPerDp;
        for (int i = 0; same && i < n; i++) same = buttons[i].Enabled == enabled(i);
        if (same) return buttons;
        buttons = new PanelMapping(HandMenuLayout.Width(n), HandMenuLayout.Height(n), metresPerDp).Buttons(HandMenuLayout.Buttons(n), enabled);
        buttonsMetresPerDp = metresPerDp;
        return buttons;
    }

    private static HandMenuState[] BuildHidden()
    {
        var hidden = new HandMenuState[HandMenuLayout.MaxButtons + 1];
        for (int n = 0; n < hidden.Length; n++) hidden[n] = new HandMenuState(false, null, null, 0f, 0f, Array.AsReadOnly(new PressVisual[n]));
        return hidden;
    }
}
