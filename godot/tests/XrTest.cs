// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Threading.Tasks;
using Godot;

namespace DataMesh.Xr.Demo.Tests;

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

    /// <summary>
    /// Runs <paramref name="use"/> on <paramref name="o"/>, a temporary the test made (an input event), then disposes its
    /// C# wrapper, so it is not left to the garbage collector (see <see cref="StartGcStress"/>).
    /// </summary>
    protected static TResult Use<T, TResult>(T o, Func<T, TResult> use) where T : GodotObject
    {
        using (o) return use(o);
    }

    /// <inheritdoc cref="Use{T, TResult}"/>
    protected static void Use<T>(T o, Action<T> use) where T : GodotObject
    {
        using (o) use(o);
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
        // The wrappers the engine made for input callbacks (an InputEvent passed to _Input) cannot be disposed by the
        // code that receives them: finalize the ones already garbage while the engine is up.
        GC.Collect();
        GC.WaitForPendingFinalizers();
        if (OS.GetEnvironment("XRTEST_GC_STRESS") == "1") StartGcStress();
        GetTree().Quit(failures == 0 && checks > 0 ? 0 : 1);
    }

    /// <summary>
    /// <c>XRTEST_GC_STRESS=1</c> (<c>tests/run.sh</c> sets it): from the end of the test until the process exits, a
    /// thread runs garbage collections and keeps the finalizer thread busy, as a loaded machine might. A C# wrapper
    /// that nothing disposed is then collected but not yet finalized when the engine shuts down, and the engine logs
    /// it as a "Leaked unsafe reference", which <c>run.sh</c> counts as a failure. Without the stress that happens
    /// rarely, and its finalizer can crash the process after the rendering server is gone (see XrPanel's
    /// <c>_Notification</c>).
    /// </summary>
    private static void StartGcStress()
    {
        new System.Threading.Thread(() =>
        {
            while (true)
            {
                _ = new SlowFinalizer();
                GC.Collect();
                System.Threading.Thread.Sleep(1);
            }
        }) { IsBackground = true, Name = "XRTEST GC stress" }.Start();
    }

    private sealed class SlowFinalizer
    {
        ~SlowFinalizer() => System.Threading.Thread.Sleep(20);
    }
}
