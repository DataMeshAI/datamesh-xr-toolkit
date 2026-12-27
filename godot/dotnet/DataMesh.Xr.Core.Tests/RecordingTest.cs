// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

using System;
using System.Collections.Generic;
using System.Linq;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Recording;
using Xunit;

namespace DataMesh.Xr.Tests;

public class RecordingTest
{
    private const string Header = "{\"format\":\"datamesh-xr-hands\",\"version\":1,\"position\":\"mm\",\"rotation\":\"xyzw\"}";

    private static HandFrame FullHand(HandSide side, float x)
    {
        var joints = new Dictionary<HandJoint, Pose3>();
        foreach (HandJoint j in Enum.GetValues<HandJoint>())
        {
            if (j == HandJoint.LittleTip) continue; // one joint not reported
            joints[j] = new Pose3(new Vec3(x + (int)j * 0.00123456f, 1.45f, -0.35f), new Quat(0.11534f, -0.55091f, 0.82289f, 0.07716f));
        }
        return new HandFrame(side, true, joints);
    }

    [Fact]
    public void WritesTheDocumentedLayout()
    {
        var rec = new HandRecording(new[]
        {
            new HandsFrame(Head: new Pose3(new Vec3(0, 1.6f, 0)), TimeMs: 33),
            new HandsFrame(Left: new HandFrame(HandSide.Left, false, new Dictionary<HandJoint, Pose3>()), TimeMs: 66),
        });
        Assert.Equal(
            Header + "\n" +
            "{\"t\":33,\"head\":[0,1600,0,0,0,0,1],\"left\":null,\"right\":null}\n" +
            "{\"t\":66,\"head\":null,\"left\":{\"tracked\":false,\"joints\":[]},\"right\":null}\n",
            rec.ToText());
    }

    [Fact]
    public void RoundsHalfUpLikeJava()
    {
        // 0.25 mm -> 0.3 (half up, not half to even), -0.25 mm -> -0.2 (Java's Math.round is floor(x + 0.5)).
        string line(float xm) => HandRecordingFormat.FrameLine(new HandsFrame(Head: new Pose3(new Vec3(xm, 0, 0)), TimeMs: 0));
        Assert.Contains("[0.3,0,0,", line(0.00025f));
        Assert.Contains("[-0.2,0,0,", line(-0.00025f));
        Assert.Contains("[-0.5,0,0,", line(-0.0005f));
        Assert.Contains("[0,0,0,", line(-0.00004f));
        Assert.Contains("[12.5,0,0,", line(0.0125f));
    }

    [Fact]
    public void ReadAndWriteAgainGivesTheSameText()
    {
        var rec = new HandRecording(Enumerable.Range(0, 5).Select(k =>
            new HandsFrame(FullHand(HandSide.Left, -0.1f + k * 0.0031f), k == 2 ? null : FullHand(HandSide.Right, 0.1f),
                new Pose3(new Vec3(0, 1.6f, 0), Quat.AxisAngle(Vec3.Up, 0.1f * k)), k * 33L)).ToArray());
        string text = rec.ToText();
        HandRecording back = HandRecording.Parse(text);
        Assert.Equal(text, back.ToText());
        Assert.Equal(5, back.Frames.Count);
        Assert.Null(back.Frames[2].Right);
        Assert.Null(back.Frames[0].Left![HandJoint.LittleTip]);
        Assert.Equal(0.1f + 0.0012346f * 10, back.Frames[0].Right![HandJoint.IndexTip]!.Value.Position.X, 4);
    }

    [Fact]
    public void ParseSkipsBlankLinesAndUnknownKeys()
    {
        HandRecording rec = HandRecording.Parse(Header + "\n\n{\"t\":5,\"extra\":[1,{\"a\":2}],\"head\":null,\"left\":null,\"right\":null}\r\n");
        Assert.Single(rec.Frames);
        Assert.Equal(5, rec.Frames[0].TimeMs);
    }

    [Theory]
    [InlineData("", "no header line")]
    [InlineData("{\"format\":\"other\",\"version\":1}", "not a hand recording")]
    [InlineData("{\"format\":\"datamesh-xr-hands\",\"version\":2}", "newer")]
    [InlineData(Header + "\n{\"head\":null}", "line 2")]
    [InlineData(Header + "\n{\"t\":0,\"left\":{\"tracked\":true,\"joints\":[[1,2,3,0,0,0,1]]}}", "1 joints, not 26")]
    [InlineData(Header + "\n{\"t\":0,\"head\":[1,2,3]}", "3 numbers")]
    public void ParseRejectsBadInput(string text, string message)
    {
        var e = Assert.Throws<FormatException>(() => HandRecording.Parse(text));
        Assert.Contains(message, e.Message);
    }

    [Fact]
    public void RefusesTimeGoingBack() =>
        Assert.Throws<ArgumentException>(() => new HandRecording(new[] { new HandsFrame(TimeMs: 10), new HandsFrame(TimeMs: 5) }));

    private static HandRecording Timed(params long[] times) => new(times.Select(t => new HandsFrame(TimeMs: t)).ToArray());

    [Fact]
    public void FrameAtHoldsTheLastFrameAtOrBefore()
    {
        HandRecording rec = Timed(100, 133, 166);
        Assert.Equal(66, rec.DurationMs);
        Assert.Equal(99, rec.LoopPeriodMs);
        Assert.Equal(100, rec.FrameAt(-5).TimeMs);
        Assert.Equal(100, rec.FrameAt(32).TimeMs);
        Assert.Equal(133, rec.FrameAt(33).TimeMs);
        Assert.Equal(166, rec.FrameAt(1000).TimeMs);
        Assert.Equal(100, rec.FrameAt(99, loop: true).TimeMs);
        Assert.Equal(166, rec.FrameAt(-1, loop: true).TimeMs);
        Assert.Same(HandsFrame.Empty, Timed().FrameAt(10));
    }

    [Fact]
    public void RecordedHandSourceFollowsAVirtualClock()
    {
        long now = 1000;
        var source = new RecordedHandSource(Timed(0, 100, 200), () => now);
        Assert.Same(HandsFrame.Empty, source.Frame);
        Assert.Equal(0, source.PositionMs);
        Assert.Equal(1000, source.Tick().TimeMs);
        now = 1150;
        HandsFrame f = source.Tick();
        Assert.Equal(1150, f.TimeMs);
        Assert.Equal(150, source.PositionMs);
        Assert.False(source.Finished);
        now = 1200;
        source.Tick();
        Assert.True(source.Finished);
        source.Restart();
        Assert.Equal(0, source.PositionMs);
    }

    [Fact]
    public void RecordedHandSourceLoopsAndScalesSpeed()
    {
        long now = 0;
        HandRecording rec = new(new[]
        {
            new HandsFrame(Head: new Pose3(new Vec3(0, 0, 0)), TimeMs: 0),
            new HandsFrame(Head: new Pose3(new Vec3(1, 0, 0)), TimeMs: 100),
        });
        var source = new RecordedHandSource(rec, () => now, loop: true, speed: 2f);
        source.Tick();
        now = 50; // 100 ms into the recording
        Assert.Equal(1f, source.Tick().Head!.Value.Position.X);
        now = 100; // 200 ms: wrapped (period 200)
        Assert.Equal(0f, source.Tick().Head!.Value.Position.X);
        Assert.False(source.Finished);
        Assert.Throws<ArgumentException>(() => new RecordedHandSource(rec, () => 0, speed: 0f));
    }
}
