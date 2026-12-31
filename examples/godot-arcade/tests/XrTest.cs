// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Threading.Tasks;
using Godot;

namespace DataMesh.Xr.Arcade.Tests;

/// <summary>
/// Base of the headless tests: runs <see cref="Run"/>, prints one <c>XRTEST</c> line and quits with 0 (pass) or 1.
/// An exception, or running past <see cref="MaxFrames"/>, counts as a failure, so a broken test never exits 0.
/// Run one with <c>godot --headless --path godot res://tests/&lt;name&gt;.tscn</c>; <c>tests/run.sh</c> runs them all.
/// </summary>
public abstract partial class XrTest : Node3D
{
    private int checks, failures, frames;
    private bool done;

    /// <summary>The watchdog: frames after which the test fails.</summary>
    protected virtual int MaxFrames => 3000;

    /// <summary>The test body.</summary>
    protected abstract Task Run();

    /// <inheritdoc />
    public override async void _Ready()
    {
        try
        {
            await Run();
        }
        catch (Exception e)
        {
            GD.PrintErr(e.ToString());
            failures++;
        }
        Finish();
    }

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        if (done || ++frames <= MaxFrames) return;
        GD.PrintErr($"{GetType().Name}: still running after {MaxFrames} frames");
        failures++;
        Finish();
    }

    /// <summary>Records one check; prints it when it fails.</summary>
    protected void Check(string label, bool ok, object? detail = null)
    {
        checks++;
        if (ok) return;
        failures++;
        GD.PrintErr($"FAIL {label}{(detail == null ? "" : $": {detail}")}");
    }

    /// <summary>Waits <paramref name="count"/> process frames.</summary>
    protected async Task Frames(int count = 1)
    {
        for (int i = 0; i < count; i++) await ToSignal(GetTree(), SceneTree.SignalName.ProcessFrame);
    }

    private void Finish()
    {
        if (done) return;
        done = true;
        GD.Print($"XRTEST {GetType().Name} {(failures == 0 ? "PASS" : "FAIL")} checks={checks} failures={failures}");
        GetTree().Quit(failures == 0 && checks > 0 ? 0 : 1);
    }
}
