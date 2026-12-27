// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Input;

/// <summary>
/// Tuning for pressing a button by pinching at it (<see cref="PokeOrPinchButtons"/>). <c>new NearPinchConfig()</c>
/// uses the default <see cref="PinchConfig"/>; the positional constructor takes it first.
/// </summary>
/// <param name="Pinch">The pinch thresholds.</param>
/// <param name="AimMarginM">A button counts as aimed at while the fingertip or pinch point is within its rectangle grown by this on every side, metres.</param>
/// <param name="AimDepthM">... and at most this far in front of or behind the panel's face, metres.</param>
/// <param name="AimGraceMs">A pinch that starts this soon after a button was last aimed at still presses it (the hand drifts as it pinches), milliseconds.</param>
public sealed record NearPinchConfig(PinchConfig Pinch, float AimMarginM = 0.02f, float AimDepthM = 0.06f, long AimGraceMs = 200L)
{
    /// <summary>All defaults, with the default <see cref="PinchConfig"/>.</summary>
    public NearPinchConfig() : this(new PinchConfig()) { }
}

/// <summary>The result of one <see cref="PokeOrPinchButtons.Update"/>.</summary>
/// <param name="Visuals">What each button should draw, by index.</param>
/// <param name="Clicked">The index of the button clicked on this update (by poke or by pinch), if any.</param>
/// <param name="Pressed">The index of the button held down right now (by pinch or by poke), if any.</param>
/// <param name="Aimed">The index of the enabled button the hand aims at right now, if any.</param>
public sealed record PokeOrPinchResult(IReadOnlyList<PressVisual> Visuals, int? Clicked = null, int? Pressed = null, int? Aimed = null);

/// <summary>
/// The buttons of one panel, pressed either with a fingertip poke (exactly <see cref="PokeStateMachine"/>) or with a
/// pinch made at a button: a pinch that starts while the fingertip or pinch point is at an enabled button (or shortly
/// after it was) presses that button, and the click fires when the pinch ends. While pinching, the poke sees no
/// fingertip. Losing the hand cancels a pinch press (no click); a changed button list cancels both kinds of press. Use
/// one instance per hand and panel. Time is the caller's millisecond clock.
/// </summary>
public sealed class PokeOrPinchButtons
{
    private readonly NearPinchConfig nearPinch;
    private readonly PokeStateMachine poke;
    private readonly PinchRecognizer pinch;
    private PokeButton[] buttons = Array.Empty<PokeButton>();
    private int? pinchPressed;
    private int? lastAim;
    private long lastAimT;

    /// <summary>Buttons with the poke thresholds <paramref name="poke"/> and the near-pinch settings <paramref name="nearPinch"/> (defaults when null).</summary>
    public PokeOrPinchButtons(PokeConfig? poke = null, NearPinchConfig? nearPinch = null)
    {
        this.nearPinch = nearPinch ?? new NearPinchConfig();
        this.poke = new PokeStateMachine(poke);
        pinch = new PinchRecognizer(this.nearPinch.Pinch);
    }

    /// <summary>
    /// Feeds <paramref name="hand"/>'s latest frame, the pose of the panel (its local frame as in
    /// <see cref="PokeStateMachine"/>: +Z out of the face toward the user), its buttons and the time.
    /// </summary>
    public PokeOrPinchResult Update(HandFrame? hand, Pose3 panel, IReadOnlyList<PokeButton> buttons, long timeMs)
    {
        if (!buttons.SequenceEqual(this.buttons))
        {
            this.buttons = buttons.ToArray();
            pinchPressed = null;
        }
        int? clicked = null;
        int? aimed = null;
        PokeResult pokeResult;
        if (!HandFrame.IsTracked(hand))
        {
            // The pinch recognizer is not fed: it keeps its last state.
            pinchPressed = null;
            pokeResult = poke.Update(null, buttons, timeMs);
        }
        else
        {
            Vec3 tip = panel.InverseTransformPoint(HandFrame.Tip(hand)!.Value);
            Vec3 point = panel.InverseTransformPoint(HandFrame.PinchPoint(hand)!.Value);
            bool pokeLatched = poke.Latched;
            bool wasPinching = pinch.Pinching;
            bool pinching = pinch.Update(hand);
            aimed = Aim(buttons, tip, point);
            if (!pinching && aimed != null) { lastAim = aimed; lastAimT = timeMs; }
            if (pinching && !wasPinching && pinchPressed == null && !pokeLatched)
            {
                pinchPressed = aimed
                    ?? (lastAim is int last && timeMs - lastAimT <= nearPinch.AimGraceMs && last < buttons.Count && buttons[last].Enabled
                        ? last
                        : null);
            }
            if (!pinching && pinchPressed is int released)
            {
                clicked = buttons[released].Enabled ? released : null;
                pinchPressed = null;
            }
            pokeResult = poke.Update(pinching || pinchPressed != null ? null : tip, buttons, timeMs);
        }

        var visuals = pokeResult.Visuals.ToArray();
        if (pinchPressed is int held) visuals[held] = new PressVisual(PressPhase.Pressed, 1f, 0f);
        int? pressed = pinchPressed;
        if (pressed == null)
        {
            for (int i = 0; i < pokeResult.Visuals.Count; i++)
            {
                if (pokeResult.Visuals[i].Phase == PressPhase.Pressed) { pressed = i; break; }
            }
        }
        return new PokeOrPinchResult(visuals, pokeResult.Clicked ?? clicked, pressed, aimed);
    }

    /// <summary>Drops any press in progress (no click) and the aim memory, for example when the panel hides.</summary>
    public void Reset()
    {
        poke.Reset();
        pinchPressed = null;
        lastAim = null;
    }

    /// <summary>
    /// The enabled button closest (centre on the face, z = 0) to the tip or the pinch point, among those where that
    /// point lies within the rectangle grown by the margin and within the aim depth; ties go to the lower index.
    /// </summary>
    private int? Aim(IReadOnlyList<PokeButton> buttons, Vec3 tip, Vec3 point)
    {
        int? best = null;
        float bestDistance = float.MaxValue;
        float m = nearPinch.AimMarginM;
        for (int i = 0; i < buttons.Count; i++)
        {
            PokeButton b = buttons[i];
            if (!b.Enabled) continue;
            var grown = new RectM(b.Rect.Left - m, b.Rect.Bottom - m, b.Rect.Right + m, b.Rect.Top + m);
            Vec3 centre = b.Rect.Center;
            foreach (Vec3 p in new[] { tip, point })
            {
                if (!grown.Contains(p.X, p.Y) || MathF.Abs(p.Z) > nearPinch.AimDepthM) continue;
                float distance = p.DistanceTo(centre);
                if (distance < bestDistance) { bestDistance = distance; best = i; }
            }
        }
        return best;
    }
}
