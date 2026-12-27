// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;

// Commands: a screen's commands are defined once and shown by whatever presents them (a row of buttons, later a hand
// menu or voice). The app maps its own command type onto XrCommand.
namespace DataMesh.Xr.Commands;

/// <summary>How a command button is drawn.</summary>
public enum CommandStyle
{
    /// <summary>The screen's main action.</summary>
    Filled,

    /// <summary>Any other action.</summary>
    Tonal,

    /// <summary>De-emphasised actions: close, back, more.</summary>
    Text,

    /// <summary>Destructive actions.</summary>
    Danger,
}

/// <summary>One command as a presenter shows it. Icons are left to the presenter (the Godot layer).</summary>
/// <param name="Id">A stable identifier, independent of the language of <see cref="Label"/>.</param>
/// <param name="Label">The visible label; unique among the commands shown together.</param>
/// <param name="OnClick">Runs the command; see <see cref="Run"/>.</param>
/// <param name="Phrases">Spoken phrases for the command; null or empty means the label alone.</param>
/// <param name="Style">How the button is drawn.</param>
/// <param name="Enabled">Whether the command can be run.</param>
public sealed record XrCommand(
    string Id,
    string Label,
    Action? OnClick = null,
    IReadOnlyList<string>? Phrases = null,
    CommandStyle Style = CommandStyle.Tonal,
    bool Enabled = true)
{
    /// <summary>The phrases that run this command: <see cref="Phrases"/>, or the label when there are none.</summary>
    public IReadOnlyList<string> EffectivePhrases => Phrases is { Count: > 0 } p ? p : new[] { Label };

    /// <summary>Runs <see cref="OnClick"/> when the command is enabled; returns whether it ran.</summary>
    public bool Run()
    {
        if (!Enabled || OnClick == null) return false;
        OnClick();
        return true;
    }
}
