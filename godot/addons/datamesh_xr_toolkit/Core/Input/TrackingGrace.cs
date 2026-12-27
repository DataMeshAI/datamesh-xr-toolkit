// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

namespace DataMesh.Xr.Input;

/// <summary>
/// Rides out short tracking drop-outs: a hand that was tracked counts as still tracked for <see cref="GraceMs"/>
/// after its last tracked frame, so a brief loss does not end a pinch or a press. Time is the caller's millisecond
/// clock.
/// </summary>
public sealed class TrackingGrace
{
    private long? lastTrackedMs;

    /// <summary>A grace of <paramref name="graceMs"/> milliseconds.</summary>
    public TrackingGrace(long graceMs = 300L) => GraceMs = graceMs;

    /// <summary>How long after the last tracked frame the hand still counts as tracked, milliseconds.</summary>
    public long GraceMs { get; set; }

    /// <summary>Feeds whether the hand is tracked at <paramref name="timeMs"/>; returns whether to treat it as tracked.</summary>
    public bool Update(bool tracked, long timeMs)
    {
        if (tracked) { lastTrackedMs = timeMs; return true; }
        return lastTrackedMs is long last && timeMs - last <= GraceMs;
    }

    /// <summary>Forgets the last tracked time: an untracked hand counts as lost straight away.</summary>
    public void Reset() => lastTrackedMs = null;
}
