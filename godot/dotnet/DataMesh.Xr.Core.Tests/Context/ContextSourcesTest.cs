// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Context;
using Xunit;

namespace DataMesh.Xr.Tests.Context;

/// <summary>Mirrors the Kotlin ContextSourcesTest: PartGuess and the fixed context sources.</summary>
public class ContextSourcesTest
{
    [Fact]
    public void AGuessNeedsAPartAndAScoreFromZeroToOne()
    {
        Assert.Throws<ArgumentException>(() => new PartGuess("", 0.5f, 0));
        Assert.Throws<ArgumentException>(() => new PartGuess("part:a", -0.1f, 0));
        Assert.Throws<ArgumentException>(() => new PartGuess("part:a", 1.1f, 0));
        Assert.Throws<ArgumentException>(() => new PartGuess("part:a", float.NaN, 0));
        Assert.Equal(0f, new PartGuess("part:a", 0f, 0).Confidence);
        Assert.Equal(1f, new PartGuess("part:a", 1f, 0).Confidence);
    }

    [Fact]
    public void GuessesCompareByValue()
    {
        Assert.Equal(new PartGuess("part:a", 0.8f, 3), new PartGuess("part:a", 0.8f, 3));
        Assert.True(new PartGuess("part:a", 0.8f, 3) == new PartGuess("part:a", 0.8f, 3));
        Assert.Equal(new PartGuess("part:a", 0.8f, 3).GetHashCode(), new PartGuess("part:a", 0.8f, 3).GetHashCode());
        Assert.NotEqual(new PartGuess("part:a", 0.8f, 3), new PartGuess("part:b", 0.8f, 3));
        Assert.NotEqual(new PartGuess("part:a", 0.8f, 3), new PartGuess("part:a", 0.7f, 3));
        Assert.True(new PartGuess("part:a", 0.8f, 3) != new PartGuess("part:a", 0.8f, 4));
    }

    [Fact]
    public void SourcesStartEmptyOrWithTheGivenValue()
    {
        Assert.Null(new FixedGazeTargetSource().Target);
        Assert.Null(new FixedRecognisedPartSource().Part);
        Assert.Null(new FixedTaskStepSource().Step);
        Assert.Equal("fixed", new FixedGazeTargetSource().Kind);
        Assert.Equal("head", new FixedGazeTargetSource(kind: "head").Kind);
        Assert.Equal("entity:a", new FixedGazeTargetSource("entity:a").Target);
        Assert.Equal(new PartGuess("part:a", 0.5f, 1), new FixedRecognisedPartSource(new PartGuess("part:a", 0.5f, 1)).Part);
        Assert.Equal("step:1", new FixedTaskStepSource("step:1").Step);
    }

    [Fact]
    public void ListenersSeeEveryChangeAndNoRepeats()
    {
        var gaze = new FixedGazeTargetSource();
        var parts = new FixedRecognisedPartSource();
        var steps = new FixedTaskStepSource("step:1");
        var seenGaze = new List<string?>();
        var seenParts = new List<PartGuess?>();
        var seenSteps = new List<string?>();
        gaze.TargetChanged += seenGaze.Add;
        parts.PartChanged += seenParts.Add;
        steps.StepChanged += seenSteps.Add;
        gaze.Set("entity:a");
        gaze.Set("entity:a"); // unchanged: no event
        gaze.Set(null);
        parts.Set(new PartGuess("part:a", 0.4f, 1));
        parts.Set(new PartGuess("part:a", 0.4f, 1)); // equal: no event
        parts.Set(new PartGuess("part:a", 0.9f, 2));
        steps.Set("step:1"); // unchanged: no event
        steps.Set("step:2");
        steps.Set(null);
        Assert.Equal(new string?[] { "entity:a", null }, seenGaze);
        Assert.Equal(new PartGuess?[] { new("part:a", 0.4f, 1), new("part:a", 0.9f, 2) }, seenParts);
        Assert.Equal(new string?[] { "step:2", null }, seenSteps);
        Assert.Null(gaze.Target);
        Assert.Equal(new PartGuess("part:a", 0.9f, 2), parts.Part);
        Assert.Null(steps.Step);
    }
}
