// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.IO;
using System.Text;
using DataMesh.Xr.Input;

namespace DataMesh.Xr.Recording;

/// <summary>
/// Recorded hand input: frames in time order, stored as text (see <see cref="ToText"/> and docs/recording.md). Play
/// it with <see cref="RecordedHandSource"/>, or walk <see cref="Frames"/> directly in a unit test. Text keeps positions
/// to 0.1 mm and quaternion components to 4 decimals; writing a parsed recording again gives the same text.
/// </summary>
public sealed class HandRecording
{
    /// <summary>A recording of <paramref name="frames"/>; throws <see cref="ArgumentException"/> when a frame goes back in time.</summary>
    public HandRecording(IReadOnlyList<HandsFrame> frames)
    {
        for (int k = 1; k < frames.Count; k++)
        {
            if (frames[k].TimeMs < frames[k - 1].TimeMs) throw new ArgumentException($"frame {k} goes back in time");
        }
        Frames = frames;
    }

    /// <summary>The frames, <see cref="HandsFrame.TimeMs"/> never decreasing.</summary>
    public IReadOnlyList<HandsFrame> Frames { get; }

    /// <summary>The time from the first frame to the last, milliseconds (0 for fewer than two frames).</summary>
    public long DurationMs => Frames.Count < 2 ? 0L : Frames[^1].TimeMs - Frames[0].TimeMs;

    /// <summary>
    /// The length of one loop when played on repeat, milliseconds: <see cref="DurationMs"/> plus the last frame
    /// interval (at least 1).
    /// </summary>
    public long LoopPeriodMs => Frames.Count < 2 ? 0L : DurationMs + Math.Max(Frames[^1].TimeMs - Frames[^2].TimeMs, 1L);

    /// <summary>
    /// The frame shown <paramref name="elapsedMs"/> after the first one: the last frame recorded at or before that
    /// time (no interpolation). Before the start it is the first frame, after the end the last one, or with
    /// <paramref name="loop"/> the time wraps around by <see cref="LoopPeriodMs"/>. An empty recording gives
    /// <see cref="HandsFrame.Empty"/>. The frame keeps its recorded time.
    /// </summary>
    public HandsFrame FrameAt(long elapsedMs, bool loop = false)
    {
        if (Frames.Count == 0) return HandsFrame.Empty;
        long period = LoopPeriodMs;
        long t = loop && period > 0 ? ((elapsedMs % period) + period) % period : elapsedMs;
        long target = Frames[0].TimeMs + t;
        if (Frames[0].TimeMs > target) return Frames[0];
        int lo = 0, hi = Frames.Count - 1;
        while (lo < hi)
        {
            int mid = (lo + hi + 1) >>> 1;
            if (Frames[mid].TimeMs <= target) lo = mid; else hi = mid - 1;
        }
        return Frames[lo];
    }

    /// <summary>This recording as text: a header line, then one JSON line per frame, each ending in <c>\n</c>.</summary>
    public string ToText()
    {
        var b = new StringBuilder();
        using var w = new StringWriter(b);
        Write(w);
        return b.ToString();
    }

    /// <summary>Writes <see cref="ToText"/>'s text to <paramref name="output"/>, line by line.</summary>
    public void Write(TextWriter output)
    {
        output.Write(HandRecordingFormat.Header());
        output.Write('\n');
        foreach (HandsFrame f in Frames)
        {
            output.Write(HandRecordingFormat.FrameLine(f));
            output.Write('\n');
        }
    }

    /// <summary>
    /// The recording in <paramref name="text"/>. Blank lines are skipped and unknown keys ignored. Throws
    /// <see cref="FormatException"/>, naming the line, when the header is missing or newer than
    /// <see cref="HandRecordingFormat.FormatVersion"/>, or a frame does not parse.
    /// </summary>
    public static HandRecording Parse(string text) => Read(new StringReader(text));

    /// <summary>Reads a recording from <paramref name="reader"/> (see <see cref="Parse"/>); does not close it.</summary>
    public static HandRecording Read(TextReader reader)
    {
        var frames = new List<HandsFrame>();
        bool header = false;
        int index = 0;
        string? raw;
        while ((raw = reader.ReadLine()) != null)
        {
            index++;
            string line = raw.Trim();
            if (line.Length == 0) continue;
            try
            {
                if (!header) { HandRecordingFormat.CheckHeader(line); header = true; }
                else frames.Add(HandRecordingFormat.ParseFrame(line));
            }
            catch (FormatException e)
            {
                throw new FormatException($"line {index}: {e.Message}", e);
            }
        }
        if (!header) throw new FormatException("not a hand recording: no header line");
        return new HandRecording(frames);
    }
}
