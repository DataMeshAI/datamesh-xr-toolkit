// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Input;

/// <summary>
/// The joints of one hand, stored by joint index: a pose array and a presence mask instead of a hash table. Lookups
/// are an array read, and building one allocates one fixed array instead of a dictionary's buckets and entries. Fill
/// it with <see cref="Set"/> before handing it out; consumers see it as an
/// <see cref="IReadOnlyDictionary{TKey,TValue}"/>, enumerated in joint order.
/// </summary>
internal sealed class HandJointMap : IReadOnlyDictionary<HandJoint, Pose3>
{
    /// <summary>The number of joints (OpenXR's 26).</summary>
    public const int JointCount = 26;

    /// <summary>A map with no joints, shared (never call <see cref="Set"/> on it).</summary>
    public static readonly HandJointMap Empty = new(0);

    private readonly Pose3[] poses;
    private uint present;

    /// <summary>An empty map, ready for <see cref="Set"/>.</summary>
    public HandJointMap() : this(JointCount)
    {
    }

    private HandJointMap(int capacity) => poses = new Pose3[capacity];

    /// <summary>Stores <paramref name="pose"/> for <paramref name="joint"/>.</summary>
    public void Set(HandJoint joint, Pose3 pose)
    {
        int i = (int)joint;
        if ((uint)i >= poses.Length) throw new ArgumentOutOfRangeException(nameof(joint));
        poses[i] = pose;
        present |= 1u << i;
    }

    /// <inheritdoc />
    public int Count => System.Numerics.BitOperations.PopCount(present);

    /// <inheritdoc />
    public Pose3 this[HandJoint key] => TryGetValue(key, out Pose3 p) ? p : throw new KeyNotFoundException(key.ToString());

    /// <inheritdoc />
    public bool ContainsKey(HandJoint key)
    {
        int i = (int)key;
        return (uint)i < JointCount && (present & (1u << i)) != 0;
    }

    /// <inheritdoc />
    public bool TryGetValue(HandJoint key, out Pose3 value)
    {
        if (ContainsKey(key))
        {
            value = poses[(int)key];
            return true;
        }
        value = default;
        return false;
    }

    /// <inheritdoc />
    public IEnumerable<HandJoint> Keys
    {
        get
        {
            for (int i = 0; i < JointCount; i++)
                if ((present & (1u << i)) != 0) yield return (HandJoint)i;
        }
    }

    /// <inheritdoc />
    public IEnumerable<Pose3> Values
    {
        get
        {
            for (int i = 0; i < JointCount; i++)
                if ((present & (1u << i)) != 0) yield return poses[i];
        }
    }

    /// <inheritdoc />
    public IEnumerator<KeyValuePair<HandJoint, Pose3>> GetEnumerator()
    {
        for (int i = 0; i < JointCount; i++)
            if ((present & (1u << i)) != 0) yield return new KeyValuePair<HandJoint, Pose3>((HandJoint)i, poses[i]);
    }

    IEnumerator IEnumerable.GetEnumerator() => GetEnumerator();
}
