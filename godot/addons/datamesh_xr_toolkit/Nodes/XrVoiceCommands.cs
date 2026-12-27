// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using DataMesh.Xr.Commands;
using DataMesh.Xr.Voice;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// Voice commands without the recogniser: matches transcripts against the <see cref="Commands"/>' phrases with
/// <see cref="Matcher"/> (<see cref="CommandMatcher"/>), runs the match and shows what was heard on an
/// <see cref="XrMessageBar"/>. Godot has no speech recognition of its own, so the transcripts come from you: call
/// <see cref="Submit"/> with each final result of the recogniser your app uses (a platform plugin, an on-device model
/// or a cloud service), or turn on <see cref="TextInput"/> to type them on the desktop and in the editor. Each
/// transcript reports <see cref="Input.InputModality.Voice"/> to <see cref="XrInputModality"/>.
/// </summary>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrVoiceCommands : Node
{
    /// <summary>Emitted when a transcript ran a command: the command's id and the transcript.</summary>
    [Signal] public delegate void HeardEventHandler(string commandId, string transcript);

    /// <summary>Emitted when a transcript named no enabled command.</summary>
    [Signal] public delegate void UnmatchedEventHandler(string transcript);

    /// <summary>The id of the bar message this node posts.</summary>
    public const string MessageId = "voice-heard";

    private bool textInput;
    private CanvasLayer? layer;
    private LineEdit? box;
    private long heardUntilMs = long.MinValue;

    /// <summary>The commands a transcript can run (read at each <see cref="Submit"/>, so it can change).</summary>
    public IReadOnlyList<XrCommand> Commands { get; set; } = Array.Empty<XrCommand>();

    /// <summary>How transcripts are matched to commands (aliases, locale).</summary>
    public CommandMatcher Matcher { get; set; } = new();

    /// <summary>How long the heard feedback stays, milliseconds.</summary>
    [Export] public long HeardMs { get; set; } = 1500;

    /// <summary>Where to show what was heard, or null for no bar (the signals still fire).</summary>
    [Export] public XrMessageBar? MessageBar { get; set; }

    /// <summary>The priority of the heard message on <see cref="MessageBar"/>.</summary>
    [Export] public int MessagePriority { get; set; } = 1;

    /// <summary>
    /// The heard text for a command that ran (your text, in your app's language, for example "Heard: Next"). Null (the
    /// default) shows the command's label.
    /// </summary>
    public Func<XrCommand, string>? HeardText { get; set; }

    /// <summary>The text to show for a transcript that matched nothing, or null (the default) to show nothing.</summary>
    public Func<string, string>? UnmatchedText { get; set; }

    /// <summary>
    /// Show a text box at the bottom of the window whose submitted text goes to <see cref="Submit"/>: a stand-in for a
    /// recogniser on the desktop and in the editor. While it has the focus, <see cref="XrHandSim"/> ignores the keyboard.
    /// </summary>
    [Export]
    public bool TextInput
    {
        get => textInput;
        set
        {
            textInput = value;
            if (IsInsideTree()) UpdateTextInput();
        }
    }

    /// <summary>The text box of <see cref="TextInput"/> (for a placeholder, a font or a position), or null when off.</summary>
    public LineEdit? TextBox => box;

    /// <summary>The label of the command that ran last, until <see cref="HeardMs"/> has passed; null otherwise.</summary>
    public string? HeardLabel { get; private set; }

    /// <summary>The id of the command that ran last, until <see cref="HeardMs"/> has passed; null otherwise.</summary>
    public string? HeardId { get; private set; }

    /// <inheritdoc />
    public override void _Ready() => UpdateTextInput();

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        if (heardUntilMs == long.MinValue || XrHandSource.Shared.TimeMs < heardUntilMs) return;
        heardUntilMs = long.MinValue;
        HeardId = null;
        HeardLabel = null;
        MessageBar?.Remove(MessageId);
    }

    /// <summary>
    /// Matches one final transcript against <see cref="Commands"/>; runs the match, shows it as heard and returns it, or
    /// returns null (and emits <see cref="Unmatched"/>) when it names no enabled command.
    /// </summary>
    public XrCommand? Submit(string transcript)
    {
        XrInputModality.ReportShared(Input.InputModality.Voice);
        XrCommand? c = Matcher.Match(transcript, Commands);
        if (c == null)
        {
            if (UnmatchedText?.Invoke(transcript) is { Length: > 0 } text)
            {
                HeardId = null;
                HeardLabel = null;
                MessageBar?.Post(MessageId, text, MessagePriority);
                heardUntilMs = XrHandSource.Shared.TimeMs + HeardMs;
            }
            EmitSignal(SignalName.Unmatched, transcript);
            return null;
        }
        HeardId = c.Id;
        HeardLabel = c.Label;
        heardUntilMs = XrHandSource.Shared.TimeMs + HeardMs;
        MessageBar?.Post(MessageId, HeardText?.Invoke(c) ?? c.Label, MessagePriority);
        c.Run();
        EmitSignal(SignalName.Heard, c.Id, transcript);
        return c;
    }

    private void UpdateTextInput()
    {
        if (textInput && layer == null)
        {
            layer = new CanvasLayer { Name = "VoiceTextInput" };
            // Click to focus only, so Tab (the simulator's hand switch) does not move the focus into the box.
            box = new LineEdit { Name = "Transcript", ClearButtonEnabled = true, FocusMode = Control.FocusModeEnum.Click };
            box.SetAnchorsPreset(Control.LayoutPreset.BottomWide);
            box.OffsetLeft = 16;
            box.OffsetRight = -16;
            box.OffsetTop = -52;
            box.OffsetBottom = -16;
            box.TextSubmitted += text =>
            {
                Submit(text);
                box.Clear();
                // Give the keyboard back to the simulated hands.
                box.ReleaseFocus();
            };
            layer.AddChild(box);
            AddChild(layer);
        }
        else if (!textInput && layer != null)
        {
            layer.QueueFree();
            layer = null;
            box = null;
        }
    }
}
