// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;

namespace DataMesh.Xr.Interaction;

/// <summary>Tuning for <see cref="HoldToConfirm"/>.</summary>
/// <param name="HoldMs">How long a press must be held before it fires, milliseconds. 0 fires on the first pressed frame.</param>
public sealed record HoldConfig(long HoldMs = 600L);

/// <summary>The result of one <see cref="HoldToConfirm.Update"/>.</summary>
/// <param name="Progress">0..1, how much of the hold is done (show it as a ring, or as <see cref="InteractionState.Selectedness"/>).</param>
/// <param name="Fired">True on exactly one update per press: the one where the hold completes.</param>
public readonly record struct HoldState(float Progress, bool Fired);

/// <summary>
/// Hold to confirm, for actions that must not happen by accident: a press fires only after it has been held for
/// <see cref="HoldConfig.HoldMs"/>. The first pressed update has progress 0; after firing, the progress stays 1 until
/// the press ends. Time is the caller's millisecond clock.
/// </summary>
public sealed class HoldToConfirm
{
    private long? start;
    private bool done;

    /// <summary>A hold with <paramref name="config"/> (default <see cref="HoldConfig"/>).</summary>
    public HoldToConfirm(HoldConfig? config = null) => Config = config ?? new HoldConfig();

    /// <summary>The thresholds; may be changed between updates.</summary>
    public HoldConfig Config { get; set; }

    /// <summary>Feeds whether the control is pressed at <paramref name="timeMs"/>.</summary>
    public HoldState Update(bool pressed, long timeMs)
    {
        if (!pressed) { start = null; done = false; return new HoldState(0f, false); }
        start ??= timeMs;
        long elapsed = timeMs - start.Value;
        long holdMs = Config.HoldMs;
        float progress = done || holdMs <= 0 ? 1f : Math.Clamp((float)elapsed / holdMs, 0f, 1f);
        bool fired = !done && elapsed >= holdMs;
        if (fired) done = true;
        return new HoldState(progress, fired);
    }

    /// <summary>Forgets the current press: the next pressed update starts a new hold.</summary>
    public void Reset()
    {
        start = null;
        done = false;
    }
}
