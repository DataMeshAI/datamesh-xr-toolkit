// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using System.Runtime.CompilerServices;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>A node that can take part in an <see cref="InputArbiter"/> (its <c>Arbiter</c> property).</summary>
internal interface IXrArbitrated
{
    /// <summary>The arbiter it takes part in, or null for none.</summary>
    InputArbiter? Arbiter { get; }

    /// <summary>
    /// Claims or releases its hands for this frame: the candidate from <paramref name="hands"/> (every hand, before any
    /// is taken away) and the engagement from its own previous result.
    /// </summary>
    void ArbiterTurn(InputArbiter arbiter, HandsFrame hands);
}

/// <summary>
/// Runs the arbiter's turns once per process frame, before the first node that uses it updates, in the order the
/// core's <see cref="InputArbiter"/> asks for: the current owners first, then everyone else. So every node in the
/// frame sees the same owners, whatever their process order.
/// </summary>
internal static class XrArbitration
{
    private static readonly List<IXrArbitrated> Members = new();
    private sealed class Stamp { public ulong Frame = ulong.MaxValue; }

    private static readonly ConditionalWeakTable<InputArbiter, Stamp> Settled = new();

    public static void Join(IXrArbitrated node)
    {
        if (!Members.Contains(node)) Members.Add(node);
    }

    public static void Leave(IXrArbitrated node, InputArbiter? arbiter)
    {
        Members.Remove(node);
        arbiter?.Release(HandSide.Left, node);
        arbiter?.Release(HandSide.Right, node);
    }

    /// <summary><paramref name="hands"/> as <paramref name="node"/> should see them: all of them without an arbiter.</summary>
    public static HandsFrame FrameFor(IXrArbitrated node, HandsFrame hands)
    {
        if (node.Arbiter is not { } arbiter) return hands;
        ulong frame = Engine.GetProcessFrames();
        Stamp stamp = Settled.GetValue(arbiter, _ => new Stamp());
        if (stamp.Frame != frame)
        {
            stamp.Frame = frame;
            object? left = arbiter.Owner(HandSide.Left), right = arbiter.Owner(HandSide.Right);
            for (int i = 0; i < Members.Count; i++)
            {
                IXrArbitrated m = Members[i];
                if (m.Arbiter == arbiter && (m == left || m == right)) m.ArbiterTurn(arbiter, hands);
            }
            for (int i = 0; i < Members.Count; i++)
            {
                IXrArbitrated m = Members[i];
                if (m.Arbiter == arbiter && m != left && m != right) m.ArbiterTurn(arbiter, hands);
            }
        }
        return arbiter.FrameFor(node, hands);
    }
}
