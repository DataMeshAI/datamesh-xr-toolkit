// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using Xunit;

namespace DataMesh.Xr.Tests;

/// <summary>
/// The joint-indexed map behind <c>XrHandSource</c>'s frames reads like the dictionary it replaces. In the allocation
/// collection, for its allocation checks.
/// </summary>
[Collection(AllocationCollection.Name)]
public class HandJointMapTest
{
    private static Pose3 PoseOf(int i) => new(new Vec3(i * 0.01f, -i * 0.02f, i * 0.003f), new Quat(0f, 0f, 0f, 1f));

    [Fact]
    public void ReadsLikeADictionary()
    {
        var random = new Random(7);
        for (int run = 0; run < 50; run++)
        {
            var map = new HandJointMap();
            var dict = new Dictionary<HandJoint, Pose3>();
            for (int i = 0; i < HandJointMap.JointCount; i++)
            {
                if (random.NextDouble() < 0.5) continue;
                map.Set((HandJoint)i, PoseOf(i));
                dict[(HandJoint)i] = PoseOf(i);
            }
            Assert.Equal(dict.Count, map.Count);
            for (int i = 0; i < HandJointMap.JointCount; i++)
            {
                var j = (HandJoint)i;
                Assert.Equal(dict.ContainsKey(j), map.ContainsKey(j));
                Assert.Equal(dict.TryGetValue(j, out Pose3 a), map.TryGetValue(j, out Pose3 b));
                Assert.Equal(a, b);
                if (dict.ContainsKey(j)) Assert.Equal(dict[j], map[j]);
                else Assert.Throws<KeyNotFoundException>(() => map[j]);
            }
            HandJoint[] order = dict.Keys.OrderBy(k => (int)k).ToArray();
            Assert.Equal(order, map.Keys.ToArray());
            Assert.Equal(order.Select(k => dict[k]).ToArray(), map.Values.ToArray());
            Assert.Equal(order.Select(k => new KeyValuePair<HandJoint, Pose3>(k, dict[k])).ToArray(), map.ToArray());
        }
    }

    [Fact]
    public void SetReplacesAndOutOfRangeKeysAreAbsent()
    {
        var map = new HandJointMap();
        map.Set(HandJoint.IndexTip, PoseOf(1));
        map.Set(HandJoint.IndexTip, PoseOf(2));
        Assert.Equal(1, map.Count);
        Assert.Equal(PoseOf(2), map[HandJoint.IndexTip]);
        Assert.False(map.ContainsKey((HandJoint)26));
        Assert.False(map.TryGetValue((HandJoint)(-1), out _));
        Assert.Throws<ArgumentOutOfRangeException>(() => map.Set((HandJoint)26, PoseOf(0)));
        Assert.Equal(0, HandJointMap.Empty.Count);
        Assert.False(HandJointMap.Empty.ContainsKey(HandJoint.Palm));
        Assert.Throws<ArgumentOutOfRangeException>(() => HandJointMap.Empty.Set(HandJoint.Palm, PoseOf(0)));
    }

    [Fact]
    public void WorksAsTheJointsOfAHandFrame()
    {
        var map = new HandJointMap();
        map.Set(HandJoint.IndexTip, new Pose3(new Vec3(0f, 0.01f, -0.3f)));
        map.Set(HandJoint.ThumbTip, new Pose3(new Vec3(0f, -0.01f, -0.3f)));
        var hand = new HandFrame(HandSide.Left, true, map);
        Assert.True(HandFrame.IsTracked(hand));
        Assert.Equal(new Vec3(0f, 0f, -0.3f), HandFrame.PinchPoint(hand));
        Assert.Null(hand[HandJoint.Palm]);
    }

    [Fact]
    public void AllocatesLessThanADictionaryAndLooksUpWithoutAllocating()
    {
        static long Bytes(Action a)
        {
            a();
            long before = GC.GetAllocatedBytesForCurrentThread();
            for (int n = 0; n < 100; n++) a();
            return (GC.GetAllocatedBytesForCurrentThread() - before) / 100;
        }
        long map = Bytes(() =>
        {
            var m = new HandJointMap();
            for (int i = 0; i < HandJointMap.JointCount; i++) m.Set((HandJoint)i, PoseOf(i));
        });
        long dict = Bytes(() =>
        {
            var d = new Dictionary<HandJoint, Pose3>();
            for (int i = 0; i < HandJointMap.JointCount; i++) d[(HandJoint)i] = PoseOf(i);
        });
        Assert.True(map < dict / 2, $"map {map} B, dictionary {dict} B");
        var full = new HandJointMap();
        for (int i = 0; i < HandJointMap.JointCount; i++) full.Set((HandJoint)i, PoseOf(i));
        IReadOnlyDictionary<HandJoint, Pose3> view = full;
        Assert.Equal(0, AllocationPasses.MedianPass(100, n =>
        {
            for (int i = 0; i < HandJointMap.JointCount; i++) view.TryGetValue((HandJoint)i, out _);
        }));
    }
}
