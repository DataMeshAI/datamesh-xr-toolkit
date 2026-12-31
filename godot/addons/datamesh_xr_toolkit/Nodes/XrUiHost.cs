// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using DataMesh.Xr.Commands;
using DataMesh.Xr.Entity;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using DataMesh.Xr.Themes;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// Shows UI descriptions (docs/spec/ui.md) with the add-on's own nodes: the renderer of the Godot plugin, the
/// counterpart of toolkit-render's <c>XrUiHost</c>. <see cref="Submit(string)"/> parses and checks a description on the
/// thread pool and, when it passes, replaces the current view on the main thread; when it does not, none of it is
/// shown, the current view stays and <see cref="Rejected"/> says why. Each node type maps to a fixed set of nodes
/// (<see cref="XrPanel"/>, <see cref="XrButton3D"/>, <see cref="XrLabel"/>, <see cref="XrMessageBar"/>); a kit node shows
/// its fallback. Buttons run only actions the app registered, and an action that needs a confirmation runs only after
/// hold to confirm (a hand, or the confirm key on the focused control), after its phrase and a confirm word by voice,
/// or after a screen reader's arm and confirm actions. A long list scrolls with a hand ray and a pinch. Call
/// <see cref="Configure"/> first.
/// </summary>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrUiHost : Node3D
{
    /// <summary>Emitted on the main thread when a view is shown.</summary>
    [Signal] public delegate void ViewShownEventHandler(string viewId);

    /// <summary>Emitted on the main thread when a description is refused: its ID (empty when it did not parse) and its issues, one per line.</summary>
    [Signal] public delegate void RejectedEventHandler(string viewId, string issues);

    private const string PromptId = "confirm";

    private XrUiHostState? state;
    private long submitted;
    private Node3D? root;
    private XrMessageBar? promptBar;
    private readonly List<Action> refreshers = new();
    private readonly List<(XrUiButton Node, XrButton3D Button, Node3D Card)> buttons = new();
    private readonly List<(XrUiToggle Node, XrButton3D Button)> toggles = new();
    private readonly List<Node3D> cards = new();
    private long dataVersion = long.MinValue;
    private long armedAtMs;
    private string? shownPrompt;
    private XrVoiceCommands? voice;

    /// <summary>Raised with every refusal, with the issues as objects.</summary>
    public event Action<XrUiRejection>? OnRejected;

    /// <summary>The host's logic: the view on show, its commands, confirmations. Null before <see cref="Configure"/>.</summary>
    public XrUiHostState? State => state;

    /// <summary>The view on show, or null.</summary>
    public XrUiDoc? Doc => state?.View?.Doc;

    /// <summary>Where the current view's cards were placed (with layout limits), or null.</summary>
    public XrUiPlacement? Placement { get; private set; }

    /// <summary>The tuning of the slot poses.</summary>
    public XrUiPlacementConfig PlacementConfig { get; set; } = XrUiPlacementConfig.Default;

    /// <summary>
    /// Where an anchor's entity is (an <see cref="IEntityLocator"/>'s current fix), in this node's parent space, for
    /// <c>beside-anchor</c> cards and the row's line of sight.
    /// </summary>
    public Func<XrUiAnchor, EntityFix?>? EntityPose { get; set; }

    /// <summary>
    /// The head pose to place the next view from, in this node's parent space; null for the tracked head (the head
    /// tracker, through <see cref="XrHandSource"/>) at the moment the view is shown. Views are placed once, not every
    /// frame, so cards do not follow the head.
    /// </summary>
    public Transform3D? HeadOverride { get; set; }

    /// <summary>
    /// The voice node to drive: the host sets its <see cref="XrVoiceCommands.Commands"/> to <see cref="VoiceCommands"/>
    /// whenever the view changes, and passes its unmatched speech to <see cref="OnUnmatchedSpeech"/>.
    /// </summary>
    [Export]
    public XrVoiceCommands? Voice
    {
        get => voice;
        set
        {
            if (voice != null) voice.Unmatched -= OnUnmatched;
            voice = value;
            if (voice != null) voice.Unmatched += OnUnmatched;
            UpdateVoice();
        }
    }

    /// <summary>
    /// How long a new view's controls ignore presses, milliseconds; after it they still wait until no finger or pinch
    /// holds one of them down, so a hand that was pressing when the view changed never presses the new view.
    /// </summary>
    [Export] public long ArmDelayMs { get; set; } = 250;

    /// <summary>Whether the current view's controls are still waiting (see <see cref="ArmDelayMs"/>).</summary>
    public bool Arming { get; private set; }

    /// <summary>Play the buttons' synthesised cues.</summary>
    [Export] public bool Sounds { get; set; } = true;

    /// <summary>The app's words for confirming by voice; null (the default) leaves it off.</summary>
    public XrUiVoiceConfirm? VoiceConfirm
    {
        get => state?.VoiceConfirm;
        set
        {
            Need().VoiceConfirm = value;
            UpdateVoice();
        }
    }

    /// <summary>The view's buttons and switches that run without a confirmation, as commands (for a hand menu).</summary>
    public IReadOnlyList<XrCommand> Commands => state?.Commands ?? Array.Empty<XrCommand>();

    /// <summary>The commands for voice: <see cref="Commands"/>, the description's phrases and, with <see cref="VoiceConfirm"/>, the buttons whose phrase arms them.</summary>
    public IReadOnlyList<XrCommand> VoiceCommands => state?.VoiceCommands ?? Array.Empty<XrCommand>();

    /// <summary>The label of the button armed by voice or a screen reader, or null.</summary>
    public string? AwaitingConfirmation => state?.AwaitingConfirmation;

    /// <summary>The cards of the current view, in document order (a card that is not placed, for example a <c>hand</c> card, is hidden).</summary>
    public IReadOnlyList<Node3D> Cards => cards;

    /// <summary>The drawn button of each <c>button</c> node of the current view.</summary>
    public IReadOnlyList<(XrUiButton Node, XrButton3D Button, Node3D Card)> Buttons => buttons;

    /// <summary>The drawn control of each <c>toggle</c> node of the current view.</summary>
    public IReadOnlyList<(XrUiToggle Node, XrButton3D Button)> Toggles => toggles;

    /// <summary>
    /// Sets the app's actions and data and the layout limits. With <paramref name="limits"/>, cards go to their slots'
    /// poses (<see cref="XrUiPlacement"/>), the rule profile's default slot and least confirmation apply, and every
    /// description must pass <see cref="XrUiPreDisplayCheck"/> unless <paramref name="check"/> replaces it. Without
    /// limits, the cards stand one above the other in front of this node and there is no check unless one is given.
    /// Clears the view.
    /// </summary>
    /// <param name="actions">The app's actions.</param>
    /// <param name="data">The app's values.</param>
    /// <param name="limits">The effective layout limits, or null.</param>
    /// <param name="check">The pre-display check; null for the default.</param>
    /// <param name="audit">For the default check: whether the app records consequential actions in an audit store.</param>
    public void Configure(XrActionRegistry actions, IXrUiData data, LayoutLimits? limits = null, XrUiCheck? check = null, bool audit = false)
    {
        XrUiVoiceConfirm? words = state?.VoiceConfirm;
        state = new XrUiHostState(actions, data, limits, check ?? (limits != null ? new XrUiPreDisplayCheck(audit).Check : null),
            clockMs: () => XrHandSource.Clock()) { VoiceConfirm = words };
        submitted++;
        ResetTransition();
        Show(null);
    }

    /// <summary>Parses and checks <paramref name="json"/> off the main thread; returns whether it was shown.</summary>
    public Task<bool> Submit(string json) => SubmitWith(s => s.Prepare(json));

    /// <summary>Parses and checks UTF-8 <paramref name="bytes"/> off the main thread; returns whether they were shown.</summary>
    public Task<bool> Submit(byte[] bytes) => SubmitWith(s => s.Prepare(bytes));

    /// <summary>Removes the current view.</summary>
    public void Clear()
    {
        submitted++;
        ResetTransition();
        Show(null);
    }

    /// <summary>Speech that matched no command: a confirm word on its own runs the button armed by voice; anything else cancels.</summary>
    public bool OnUnmatchedSpeech(string text) => state?.OnUnmatchedSpeech(text) ?? false;

    /// <summary>Disarms the button armed by voice or a screen reader, if any.</summary>
    public void CancelConfirmation() => state?.CancelConfirmation();

    /// <inheritdoc />
    public override void _Ready()
    {
        promptBar = new XrMessageBar { Name = "Prompt", Visible = false };
        AddChild(promptBar);
    }

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        StepTransition();
        if (state?.View == null) return;
        UpdateFade();
        UpdateFocusAndScroll();
        if (Arming) Arm();
        long v = state.Data.Version;
        if (v != dataVersion)
        {
            dataVersion = v;
            foreach (Action r in refreshers) r();
        }
        UpdatePrompt();
    }

    private XrUiHostState Need() => state ?? throw new InvalidOperationException("XrUiHost: call Configure first");

    private async Task<bool> SubmitWith(Func<XrUiHostState, object> prepare)
    {
        XrUiHostState s = Need();
        long seq = ++submitted;
        // The continuation runs on the main thread (Godot's synchronization context).
        object result = await Task.Run(() => prepare(s));
        if (result is XrUiRejection r)
        {
            OnRejected?.Invoke(r);
            EmitSignal(SignalName.Rejected, r.ViewId ?? "", string.Join("\n", r.Issues));
            return false;
        }
        if (seq != submitted || s != state || !IsInsideTree()) return false;
        // Shown now, or once the hands let go of the current view (see Transition).
        return await Offer((XrUiView)result);
    }

    private void Show(XrUiView? view)
    {
        state?.Show(view);
        ResetFocusAndScroll();
        refreshers.Clear();
        buttons.Clear();
        toggles.Clear();
        cards.Clear();
        Placement = null;
        shownPrompt = null;
        promptBar?.Clear();
        if (root != null)
        {
            RemoveChild(root);
            root.QueueFree();
            root = null;
        }
        if (view != null && state != null) Build(view, state);
        UpdateFade();
        // A new view's controls wait for the hands (ArmDelayMs), and while its cards fade in (Transition).
        Arming = view != null;
        armedAtMs = XrHandSource.Clock() + ArmDelayMs;
        SetLocked(Arming);
        dataVersion = long.MinValue;
        UpdateVoice();
    }

    private void Arm()
    {
        if (XrHandSource.Clock() < armedAtMs) return;
        foreach (var b in buttons) if (b.Button.RawDown) return;
        foreach (var t in toggles) if (t.Button.RawDown) return;
        Arming = false;
        SetLocked(false);
    }

    private void SetLocked(bool locked)
    {
        foreach (var b in buttons) b.Button.Locked = locked || FadeLocked(b.Card);
        foreach (var t in toggles) t.Button.Locked = locked || FadeLocked(t.Button.GetParent()?.GetParent() as Node3D);
    }

    private void UpdateVoice()
    {
        if (voice != null) voice.Commands = VoiceCommands;
    }

    private void OnUnmatched(string transcript) => OnUnmatchedSpeech(transcript);

    private void Build(XrUiView view, XrUiHostState s)
    {
        root = new Node3D { Name = "View" };
        AddChild(root);
        LayoutLimits? limits = s.Limits;
        double fontScale = limits?.FontScale ?? 1.0;
        if (limits != null)
        {
            // The head, the entities and the cards are all in the parent's space: the view undoes this node's own
            // transform, so the cards are where the head and the entities say, wherever the host stands.
            Transform3D head = HeadOverride ?? (XrHandSource.Shared.Head is Pose3 h ? GetParentSpace().AffineInverse() * h.ToGodot() : Transform3D.Identity);
            root.Transform = Transform.AffineInverse();
            Placement = XrUiPlacement.Place(view.Doc, limits, head.ToXr(), EntityPose, PlacementConfig, s.DefaultSlot, s.Actions);
        }
        Placement = Settle(view, Placement);
        float column = 0f;
        for (int i = 0; i < view.Cards.Count; i++)
        {
            XrUiRenderCard card = view.Cards[i];
            List<XrUiBox> boxes = XrUiBoxes.Layout(card, fontScale, true, s.Actions.Levels, s.Actions.Names, out XrUiSizeDp size);
            Node3D node;
            if (Placement != null)
            {
                XrUiCardPose p = Placement.Cards[i];
                if (p.Pose is Pose3 pose)
                {
                    node = DrawCard(card, boxes, size, p.MetresPerDp, s, fontScale);
                    node.Transform = pose.ToGodot();
                }
                else
                {
                    // Not placed (a hand card, or a world card the limits refuse): nothing drawn, nothing to press.
                    node = new Node3D { Visible = false };
                }
            }
            else
            {
                // No limits: one above the other, 16 dp apart, 1 m ahead of this node (as XrUiHostContent draws them on a flat screen).
                node = DrawCard(card, boxes, size, CardMetresPerDp, s, fontScale);
                node.Position = new Vector3(0, -column - (float)size.Height * CardMetresPerDp / 2, -1f);
                column += (float)(size.Height + 16) * CardMetresPerDp;
            }
            node.Name = $"Card{i}";
            root.AddChild(node);
            cards.Add(node);
        }
    }

    private Transform3D GetParentSpace() => GetParent() is Node3D p ? p.GlobalTransform : Transform3D.Identity;

    /// <summary>The metres one dp covers at 1 m: the layout estimate's dp.</summary>
    private static readonly float CardMetresPerDp = (float)(Math.Tan(XrUiLayout.DegPerDp * Math.PI / 180));

    private Node3D DrawCard(XrUiRenderCard card, List<XrUiBox> boxes, XrUiSizeDp size, float m, XrUiHostState s, double fontScale)
    {
        XrColors c = XrStyle.Theme.Colors;
        float w = (float)size.Width * m, h = (float)size.Height * m;
        var node = new Node3D();
        var back = XrPanel.Create(new Vector2(w, h), 16 * m, c.Panel.ToGodot(), c.Edge.ToGodot());
        back.Name = "Back";
        back.BorderWidth = 1.5f * m;
        // Drawn first: everything on the card sorts after it, whatever its distance from the eye.
        back.Material.RenderPriority = -2;
        node.AddChild(back);
        var group = new XrButtonGroup { Name = "Controls", Bounds = new Rect2(-w / 2, -h / 2, w, h) };
        node.AddChild(group);
        BeginScroll(boxes, node, group, m, w, h);
        Vector3 At(XrUiBox b, float z = 0.001f) =>
            new((float)(b.X + b.Width / 2) * m - w / 2, h / 2 - (float)(b.Y + b.Height / 2) * m, z);
        float Sp(double sp) => (float)(sp * fontScale) * m;
        foreach (XrUiBox b in boxes)
        {
            int drawn = node.GetChildCount(), drawnControls = group.GetChildCount();
            switch (b.Node)
            {
                case XrUiText t:
                {
                    (double sp, XrColor color) = t.Role switch
                    {
                        XrUiTextRole.Title => (22.0, c.TextHi),
                        XrUiTextRole.Body => (17.0, c.Text),
                        _ => (14.0, c.Meta),
                    };
                    XrLabel label = Text(node, b, At(b), m, Sp(sp), color);
                    Bind(() => label.Content = XrUiPlaceholders.Fill(t.Text, s.Data));
                    break;
                }
                case XrUiValue v:
                {
                    XrLabel caption = Text(node, b with { Height = 20 * fontScale }, At(b with { Height = 20 * fontScale }), m, Sp(14), c.Meta);
                    caption.Content = v.Label;
                    var line = b with { Y = b.Y + 20 * fontScale + 2, Height = 28 * fontScale };
                    Node3D marker = new() { Name = "Marker" };
                    node.AddChild(marker);
                    marker.Position = new Vector3((float)(b.X + 6) * m - w / 2, h / 2 - (float)(line.Y + line.Height / 2) * m, 0.001f);
                    var valueBox = line with { X = b.X + 20, Width = b.Width - 20 };
                    XrLabel value = Text(node, valueBox, At(valueBox), m, Sp(22), c.TextHi);
                    Bind(() =>
                    {
                        XrUiDatum? d = s.Data.Get(v.DataId);
                        XrUiLevel level = d?.Level ?? XrUiLevel.Normal;
                        value.Content = d == null ? XrUiPlaceholders.Missing : v.Unit is string u ? d.Text + " " + u : d.Text;
                        XrColor k = LevelColor(c, level, c.TextHi);
                        value.Modulate = k.ToGodot();
                        Marker(marker, level, 12 * m, LevelColor(c, level, c.Pass));
                    });
                    break;
                }
                case XrUiStatus st:
                {
                    Node3D marker = new() { Name = "Marker" };
                    node.AddChild(marker);
                    marker.Position = new Vector3((float)(b.X + 6) * m - w / 2, h / 2 - (float)(b.Y + Math.Min(b.Height, 25 * fontScale) / 2) * m, 0.001f);
                    Marker(marker, st.Level, 12 * m, LevelColor(c, st.Level, c.Pass));
                    var textBox = b with { X = b.X + 22, Width = b.Width - 22 };
                    XrLabel label = Text(node, textBox, At(textBox), m, Sp(17), c.Text);
                    Bind(() => label.Content = XrUiPlaceholders.Fill(st.Text, s.Data));
                    break;
                }
                case XrUiIcon:
                {
                    // A marker: the add-on has no icon glyphs. With a label, the label is what assistive output reads.
                    var ring = XrPanel.Create(new Vector2((float)b.Width * m, (float)b.Height * m), (float)b.Width * m / 2, new Color(0, 0, 0, 0), c.Meta.ToGodot());
                    ring.BorderWidth = 2 * m;
                    ring.Position = At(b);
                    node.AddChild(ring);
                    break;
                }
                case XrUiButton bn:
                {
                    XrUiConfirm? need = s.ConfirmationOf(bn);
                    // A button that needs a confirmation shows its action's registered name beside its face, at the
                    // caption size in the body text colour: what the wearer confirms, whatever the label says.
                    XrUiBox faceBox = b;
                    if (s.NameOf(bn) is string actionName)
                    {
                        double nameW = XrUiBoxes.NameWidth(actionName, fontScale);
                        faceBox = b with { Width = b.Width - nameW };
                        var nameBox = b with { X = b.X + faceBox.Width + 8, Width = nameW - 8, Y = b.Y + (b.Height - 20 * fontScale) / 2, Height = 20 * fontScale };
                        XrLabel name = Text(node, nameBox, At(nameBox), m, Sp(14), c.Text);
                        name.Content = Ellipsize(actionName, name.TextHeightM, (float)nameBox.Width * m);
                    }
                    var button = new XrButton3D
                    {
                        Name = "Button" + buttons.Count,
                        Text = bn.Label,
                        Size = new Vector2((float)faceBox.Width * m, (float)faceBox.Height * m),
                        TextHeightM = Sp(17),
                        Hold = need is XrUiConfirm.Confirm or XrUiConfirm.Hold,
                        Enabled = need != null,
                        Sounds = Sounds,
                        Position = At(faceBox, 0.002f),
                    };
                    button.Pressed += () =>
                    {
                        if (button.Hold) s.Held(bn, button.ActivatedByKey ? XrConfirmInput.KeyHold : XrConfirmInput.PointerHold);
                        else s.Tap(bn);
                    };
                    group.AddChild(button);
                    button.Label.AutoTranslateMode = AutoTranslateModeEnum.Disabled;
                    buttons.Add((bn, button, node));
                    break;
                }
                case XrUiToggle tg:
                {
                    var button = new XrButton3D
                    {
                        Name = "Toggle" + toggles.Count,
                        Text = tg.Label,
                        Size = new Vector2((float)b.Width * m, (float)b.Height * m),
                        TextHeightM = Sp(17),
                        Enabled = s.Usable(tg),
                        Sounds = Sounds,
                        Position = At(b, 0.002f),
                    };
                    // The switch: a track at the control's right end that fills with the accent when on.
                    float tw = 44 * m, th = 24 * m;
                    var track = XrPanel.Create(new Vector2(tw, th), th / 2, new Color(0, 0, 0, 0), c.Edge.ToGodot());
                    track.Name = "Switch";
                    track.BorderWidth = 1.5f * m;
                    track.Position = new Vector3((float)b.Width * m / 2 - 12 * m - tw / 2, 0, 0.002f);
                    button.AddChild(track);
                    button.Pressed += () => { s.SetToggle(tg, !s.IsOn(tg)); RefreshToggle(tg, track, s); };
                    group.AddChild(button);
                    button.Label.AutoTranslateMode = AutoTranslateModeEnum.Disabled;
                    toggles.Add((tg, button));
                    Bind(() => RefreshToggle(tg, track, s));
                    break;
                }
                case XrUiHint hint:
                {
                    var pill = XrPanel.Create(new Vector2((float)b.Width * m, (float)b.Height * m), (float)b.Height * m / 2, new Color(0, 0, 0, 0), c.Accent.ToGodot());
                    pill.BorderWidth = 1.5f * m;
                    pill.Position = At(b);
                    node.AddChild(pill);
                    var inner = b with { X = b.X + 12, Y = b.Y + 6, Width = b.Width - 24, Height = b.Height - 12 };
                    XrLabel label = Text(node, inner, At(inner, 0.002f), m, Sp(14), c.Meta);
                    label.AutowrapMode = TextServer.AutowrapMode.Off;
                    float room = (float)inner.Width * m;
                    // One line, as Kotlin's hint: a longer text is cut with an ellipsis, never shrunk.
                    Bind(() => label.Content = Ellipsize(XrUiPlaceholders.Fill(hint.Text, s.Data), label.TextHeightM, room));
                    break;
                }
                case XrUiDivider:
                {
                    var line = XrPanel.Create(new Vector2((float)b.Width * m, Math.Max(1f, (float)b.Height) * m), 0, c.Hairline.ToGodot(), c.Hairline.ToGodot());
                    line.BorderWidth = 0;
                    line.Position = At(b);
                    node.AddChild(line);
                    break;
                }
            }
            AfterBox(b, node, group, drawn, drawnControls);
        }
        return node;
    }

    /// <summary><paramref name="text"/> cut with an ellipsis to fit <paramref name="widthM"/> on one line at <paramref name="heightM"/>.</summary>
    internal static string Ellipsize(string text, float heightM, float widthM)
    {
        if (XrLabel.MeasureM(text, heightM) <= widthM) return text;
        const string dots = "\u2026";
        int lo = 0, hi = text.Length;
        while (lo < hi)
        {
            int mid = (lo + hi + 1) / 2;
            if (XrLabel.MeasureM(text[..mid].TrimEnd() + dots, heightM) <= widthM) lo = mid;
            else hi = mid - 1;
        }
        return text[..lo].TrimEnd() + dots;
    }

    private void Bind(Action refresh)
    {
        refreshers.Add(refresh);
        refresh();
    }

    private static void RefreshToggle(XrUiToggle tg, XrPanel track, XrUiHostState s)
    {
        XrColors c = XrStyle.Theme.Colors;
        track.Fill = s.IsOn(tg) ? c.Accent.ToGodot() : new Color(0, 0, 0, 0);
    }

    /// <summary>A label in a box, wrapped to its width, from its top-left corner (a left- and top-aligned Label3D starts at its origin).</summary>
    private static XrLabel Text(Node3D card, XrUiBox b, Vector3 centre, float m, float textHeightM, XrColor color)
    {
        var label = XrLabel.Create(textHeightM, color.ToGodot());
        // A description's text is shown as it is: never looked up as a translation key.
        label.AutoTranslateMode = AutoTranslateModeEnum.Disabled;
        label.HorizontalAlignment = HorizontalAlignment.Left;
        label.VerticalAlignment = VerticalAlignment.Top;
        label.AutowrapMode = TextServer.AutowrapMode.WordSmart;
        label.Width = (float)b.Width * m / label.PixelSize;
        label.Position = new Vector3(centre.X - (float)b.Width * m / 2, centre.Y + (float)b.Height * m / 2, 0.001f);
        card.AddChild(label);
        return label;
    }

    private static XrColor LevelColor(XrColors c, XrUiLevel level, XrColor normal) => level switch
    {
        XrUiLevel.Alarm => c.Fail,
        XrUiLevel.Warning => c.Warn,
        _ => normal,
    };

    /// <summary>The level's marker, so colour is not the only cue: a circle, a triangle (warning) or a diamond (alarm).</summary>
    private static void Marker(Node3D at, XrUiLevel level, float size, XrColor color)
    {
        foreach (Node child in at.GetChildren())
        {
            at.RemoveChild(child);
            child.QueueFree();
        }
        Color k = color.ToGodot();
        switch (level)
        {
            case XrUiLevel.Warning:
            {
                // The mesh instance keeps the mesh and material: the wrappers are dropped at the end of the block.
                using var tri = new SurfaceTool();
                tri.Begin(Mesh.PrimitiveType.Triangles);
                tri.AddVertex(new Vector3(0, size / 2, 0));
                tri.AddVertex(new Vector3(size / 2, -size / 2, 0));
                tri.AddVertex(new Vector3(-size / 2, -size / 2, 0));
                using var mat = new StandardMaterial3D
                {
                    ShadingMode = BaseMaterial3D.ShadingModeEnum.Unshaded,
                    AlbedoColor = k,
                    NoDepthTest = true,
                    CullMode = BaseMaterial3D.CullModeEnum.Disabled,
                    Transparency = BaseMaterial3D.TransparencyEnum.Alpha,
                };
                using ArrayMesh mesh = tri.Commit();
                at.AddChild(new MeshInstance3D { Name = "Triangle", Mesh = mesh, MaterialOverride = mat });
                break;
            }
            case XrUiLevel.Alarm:
            {
                var diamond = XrPanel.Create(new Vector2(size * 0.75f, size * 0.75f), 0, k, k);
                diamond.Name = "Diamond";
                diamond.RotationDegrees = new Vector3(0, 0, 45);
                at.AddChild(diamond);
                break;
            }
            default:
            {
                var dot = XrPanel.Create(new Vector2(size, size), size / 2, k, k);
                dot.Name = "Circle";
                at.AddChild(dot);
                break;
            }
        }
    }

    private void UpdatePrompt()
    {
        if (state == null || promptBar == null) return;
        string? prompt = state.Prompt;
        if (prompt == shownPrompt) return;
        shownPrompt = prompt;
        if (prompt == null)
        {
            promptBar.Remove(PromptId);
            return;
        }
        // Under the card of the armed button, in its plane.
        foreach ((XrUiButton node, XrButton3D _, Node3D card) in buttons)
        {
            if (!ReferenceEquals(node, state.Armed)) continue;
            float h = card.GetNode<XrPanel>("Back").Size.Y;
            promptBar.Transform = root!.Transform * card.Transform * new Transform3D(Basis.Identity, new Vector3(0, -h / 2 - promptBar.Size.Y / 2 - 0.01f, 0));
            break;
        }
        promptBar.Post(PromptId, prompt, 10);
    }
}
