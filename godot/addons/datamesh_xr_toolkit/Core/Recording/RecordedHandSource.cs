// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using DataMesh.Xr.Input;

namespace DataMesh.Xr.Recording;

/// <summary>
/// Plays a <see cref="HandRecording"/> back as an <see cref="IHandSource"/>. Playback follows the caller's clock:
/// the first <see cref="Tick"/> (or <see cref="Restart"/>) marks the beginning, and every frame is the recording's
/// frame at the elapsed time (<see cref="HandRecording.FrameAt"/>) with its time replaced by the clock's time, so
/// time-based recognizers see a steady clock. The same clock readings always give the same frames. There is no
/// timer: call <see cref="Tick"/> once per frame (in Godot, from <c>_Process</c> with <c>Time.GetTicksMsec()</c>).
/// </summary>
public sealed class RecordedHandSource : IHandSource
{
    private readonly HandRecording recording;
    private readonly Func<long> clock;
    private readonly bool loop;
    private readonly float speed;
    private long? startMs;

    /// <summary>A player for <paramref name="recording"/>.</summary>
    /// <param name="recording">What to play.</param>
    /// <param name="clock">Milliseconds, monotonic (an app passes its frame clock; tests pass virtual time).</param>
    /// <param name="loop">Start over after the end (<see cref="HandRecording.LoopPeriodMs"/>); otherwise the last frame is held.</param>
    /// <param name="speed">Playback speed, 1 for real time (must be above 0).</param>
    public RecordedHandSource(HandRecording recording, Func<long> clock, bool loop = false, float speed = 1f)
    {
        if (!(speed > 0f) || !float.IsFinite(speed)) throw new ArgumentException("speed must be above 0", nameof(speed));
        this.recording = recording;
        this.clock = clock;
        this.loop = loop;
        this.speed = speed;
    }

    /// <summary>The frame emitted by the latest <see cref="Tick"/>; <see cref="HandsFrame.Empty"/> before the first.</summary>
    public HandsFrame Frame { get; private set; } = HandsFrame.Empty;

    /// <summary>Playback time in the recording, milliseconds since its first frame (0 before playback starts).</summary>
    public long PositionMs => Position(clock());

    /// <summary>Whether playback without loop has passed the recording's last frame. Always false with loop.</summary>
    public bool Finished => !loop && startMs != null && Position(clock()) >= recording.DurationMs;

    /// <summary>Starts playback from the beginning at the clock's current time and emits the first frame.</summary>
    public HandsFrame Restart()
    {
        startMs = clock();
        return Emit();
    }

    /// <summary>Emits and returns the frame for the clock's current time. Begins playback if it has not begun.</summary>
    public HandsFrame Tick()
    {
        startMs ??= clock();
        return Emit();
    }

    private long Position(long now) => startMs is long s ? (long)((now - s) * (double)speed) : 0L;

    private HandsFrame Emit()
    {
        long now = clock();
        Frame = recording.FrameAt(Position(now), loop) with { TimeMs = now };
        return Frame;
    }
}
