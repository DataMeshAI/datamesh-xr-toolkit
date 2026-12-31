// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;

namespace DataMesh.Xr.Arcade;

/// <summary>The three kinds of ball in the bag.</summary>
public enum BallKind
{
    /// <summary>Light, one point a ring.</summary>
    Red,

    /// <summary>The usual ball, one point a ring.</summary>
    Blue,

    /// <summary>Heavier, two points a ring.</summary>
    Gold,
}

/// <summary>
/// The rules of the target-toss game, plain C#: a round starts with two balls of each kind in the bag; a ball that lands
/// in a ring scores the ring's value (1 for the near ring, 2 and 3 farther out), doubled for gold; a new round empties the
/// field and refills the bag.
/// </summary>
public sealed class ArcadeRules
{
    /// <summary>Balls of each kind at the start of a round.</summary>
    public const int BallsPerKind = 2;

    private readonly int[] bag = new int[3];

    /// <summary>A round with a full bag.</summary>
    public ArcadeRules() => Refill();

    /// <summary>Raised after every change.</summary>
    public event Action? Changed;

    /// <summary>The score of this round.</summary>
    public int Score { get; private set; }

    /// <summary>The round, from 1.</summary>
    public int Round { get; private set; } = 1;

    /// <summary>The balls of <paramref name="kind"/> in the bag.</summary>
    public int InBag(BallKind kind) => bag[(int)kind];

    /// <summary>All balls in the bag.</summary>
    public int BagTotal => bag[0] + bag[1] + bag[2];

    /// <summary>Takes one ball of <paramref name="kind"/> out of the bag; false when there is none.</summary>
    public bool Take(BallKind kind)
    {
        if (bag[(int)kind] == 0) return false;
        bag[(int)kind]--;
        Changed?.Invoke();
        return true;
    }

    /// <summary>Puts one ball of <paramref name="kind"/> back into the bag.</summary>
    public void PutBack(BallKind kind)
    {
        bag[(int)kind]++;
        Changed?.Invoke();
    }

    /// <summary>The points of a <paramref name="kind"/> ball landing in ring <paramref name="ring"/> (1 to 3).</summary>
    public static int Points(BallKind kind, int ring) => ring * (kind == BallKind.Gold ? 2 : 1);

    /// <summary>A ball landed in ring <paramref name="ring"/>; returns the points.</summary>
    public int Landed(BallKind kind, int ring)
    {
        int p = Points(kind, ring);
        Score += p;
        Changed?.Invoke();
        return p;
    }

    /// <summary>Starts the next round: score 0, a full bag.</summary>
    public void NewRound()
    {
        Round++;
        Score = 0;
        Refill();
        Changed?.Invoke();
    }

    private void Refill()
    {
        for (int i = 0; i < bag.Length; i++) bag[i] = BallsPerKind;
    }
}
