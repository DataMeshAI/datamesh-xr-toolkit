// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using DataMesh.Xr.Input;

// One owner per hand across independent engines (the hand menu, a far pointer over app panels, an object
// manipulator), so one pinch never presses or grabs in two of them. The engines decide presses inside their update and
// cannot be asked first, so the arbiter decides before the frame and hides the hand from every engine but its owner
// (FrameFor), which every engine treats as the hand being lost: a press is cancelled, a grab let go. What an engine
// pressed or held is known only from its previous result, so the arbiter is one frame behind there. The same rules as
// the Kotlin toolkit's InputArbiter.
namespace DataMesh.Xr.Interaction;

/// <summary>
/// Gives each hand to at most one owner, across engines that would otherwise all react to it. Owners are any objects
/// you choose (usually the engines or nodes themselves), compared with <see cref="object.Equals(object)"/>.
/// </summary>
/// <remarks>
/// <para>Rules:</para>
/// <list type="bullet">
/// <item>A free hand goes to the first claim.</item>
/// <item>A claim by another owner takes the hand when it has a higher priority, or the same priority and a shorter
/// distance. So a hand menu (a higher priority) wins over an object behind it, and of two overlapping panels the nearer
/// one wins.</item>
/// <item>An owner that claims with <c>engaged</c> true keeps the hand against every claim until it releases it or
/// claims again with <c>engaged</c> false.</item>
/// </list>
/// <para>
/// Each frame, before the engines' updates: work out each engine's candidate hit from geometry on the whole frame (not
/// from the engine's own last result: an engine that does not own the hand sees no hand); handle the current
/// <see cref="Owner"/> first (claim with <c>engaged</c> while its last result pressed or held with the hand, or while
/// the hand pinches; release when it has neither a hit nor an engagement); then claim for every other engine with a
/// hit and release for those without; feed each engine <see cref="FrameFor"/> it.
/// </para>
/// <para>
/// The add-on's <c>XrHandClaims</c> is a different, simpler thing: a same-frame convention between the add-on's own
/// nodes (a button that is pressed makes a pinch stick let go). This arbiter is for apps: an owner with a priority and a
/// distance, across engines. Call it from one thread. It keeps its state in arrays and allocates only in
/// <see cref="FrameFor"/>, when a hand is taken away.
/// </para>
/// </remarks>
public sealed class InputArbiter
{
    private readonly object?[] owners = new object?[2];
    private readonly int[] priorities = new int[2];
    private readonly float[] distances = new float[2];
    private readonly bool[] engaged = new bool[2];

    /// <summary>Asks for the hand on <paramref name="side"/> for <paramref name="owner"/>. Returns whether <paramref name="owner"/> owns it afterwards.</summary>
    /// <param name="side">The hand.</param>
    /// <param name="owner">Who asks.</param>
    /// <param name="priority">Higher wins over lower, whatever the distance (for example the hand menu over app content).</param>
    /// <param name="distanceM">How far along the ray (or from the fingertip) the owner's hit is, metres; nearer wins at equal priority.</param>
    /// <param name="engaged">The owner is pressing or holding with the hand: it keeps the hand against every other claim.</param>
    public bool Claim(HandSide side, object owner, int priority, float distanceM, bool engaged = false)
    {
        ArgumentNullException.ThrowIfNull(owner);
        int i = (int)side;
        object? current = owners[i];
        bool wins = current == null || current.Equals(owner) ||
            (!this.engaged[i] && (priority > priorities[i] || (priority == priorities[i] && distanceM < distances[i])));
        if (!wins) return false;
        owners[i] = owner;
        priorities[i] = priority;
        distances[i] = distanceM;
        this.engaged[i] = engaged;
        return true;
    }

    /// <summary>Frees the hand on <paramref name="side"/> if <paramref name="owner"/> owns it; otherwise does nothing.</summary>
    public void Release(HandSide side, object owner)
    {
        int i = (int)side;
        if (owners[i] == null || !owners[i]!.Equals(owner)) return;
        owners[i] = null;
        engaged[i] = false;
    }

    /// <summary>The owner of the hand on <paramref name="side"/>, or null when it is free.</summary>
    public object? Owner(HandSide side) => owners[(int)side];

    /// <summary>
    /// <paramref name="frame"/> as <paramref name="owner"/> should see it: without the hands that another owner has.
    /// Free hands and the owner's own stay. The same instance when nothing is taken away.
    /// </summary>
    public HandsFrame FrameFor(object owner, HandsFrame frame)
    {
        object? l = owners[(int)HandSide.Left], r = owners[(int)HandSide.Right];
        bool dropLeft = frame.Left != null && l != null && !l.Equals(owner);
        bool dropRight = frame.Right != null && r != null && !r.Equals(owner);
        if (!dropLeft && !dropRight) return frame;
        return frame with { Left = dropLeft ? null : frame.Left, Right = dropRight ? null : frame.Right };
    }

    /// <summary>Frees both hands.</summary>
    public void Reset()
    {
        Array.Clear(owners);
        Array.Clear(engaged);
    }
}
