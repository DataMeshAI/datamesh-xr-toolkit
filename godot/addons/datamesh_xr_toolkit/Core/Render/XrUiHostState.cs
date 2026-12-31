// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Linq;
using DataMesh.Xr.Commands;
using DataMesh.Xr.Spec;
using DataMesh.Xr.Voice;

namespace DataMesh.Xr.Render;

/// <summary>
/// The pre-display check (docs/render.md, "Checks"): issues for a description; any error refuses it, and so does a
/// check that throws (<c>render.check</c>). It runs off the main thread, so it may read only thread-safe state:
/// <see cref="XrUiHostState.Actions"/>, <see cref="XrUiHostState.Data"/> and <see cref="XrUiHostState.Limits"/> are.
/// </summary>
public delegate IReadOnlyList<XrUiIssue> XrUiCheck(XrUiDoc doc, XrUiHostState host);

/// <summary>Why a description was refused: none of it is shown and the current view stays.</summary>
public sealed class XrUiRejection
{
    internal XrUiRejection(string? viewId, IReadOnlyList<XrUiIssue> issues)
    {
        ViewId = viewId;
        Issues = issues;
    }

    /// <summary>The refused view's ID, or null when it did not parse.</summary>
    public string? ViewId { get; }

    /// <summary>Every issue: parse issues, the renderer's own and the check's.</summary>
    public IReadOnlyList<XrUiIssue> Issues { get; }

    /// <summary>The issues that refused it.</summary>
    public IReadOnlyList<XrUiIssue> Errors => Issues.Where(i => i.Severity == XrUiSeverity.Error).ToArray();

    /// <inheritdoc/>
    public override string ToString() => $"XrUiRejection({ViewId ?? "unparsed"}):\n" + string.Join("\n", Issues);
}

/// <summary>What the pre-display check found for a view, accepted or refused, with the time each stage took.</summary>
public sealed class XrUiPreDisplayReport
{
    internal XrUiPreDisplayReport(string viewId, ValidationReport validation, XrUiProbeReport? probe, long validateNanos, long probeNanos)
    {
        ViewId = viewId;
        Validation = validation;
        Probe = probe;
        ValidateNanos = validateNanos;
        ProbeNanos = probeNanos;
    }

    /// <summary>The view's ID.</summary>
    public string ViewId { get; }

    /// <summary>The validator's report.</summary>
    public ValidationReport Validation { get; }

    /// <summary>The geometry probe's report, or null when the validator refused the view (the probe then does not run).</summary>
    public XrUiProbeReport? Probe { get; }

    /// <summary>How long the validator took, nanoseconds.</summary>
    public long ValidateNanos { get; }

    /// <summary>How long the probe took, nanoseconds; 0 when it did not run.</summary>
    public long ProbeNanos { get; }

    /// <summary>Whether the view may be shown: no error from the validator or the probe.</summary>
    public bool Ok => Validation.Ok && Probe?.Ok != false;
}

/// <summary>
/// The default check of a host with layout limits: the <see cref="XrUiValidator"/> under the limits, with the
/// registry's actions and the data source's IDs, then, when it passes, the geometry probe (<see cref="XrUiProbe"/>:
/// the cards as placed against the field of view and the keep-out). Each finding becomes an issue whose code is its
/// rule ID; the probe's issues keep their <c>probe.*</c> codes.
/// </summary>
public sealed class XrUiPreDisplayCheck
{
    private readonly bool audit;
    private readonly bool lightFills;
    private readonly XrUiProbeConfig? probe;
    private readonly Action<XrUiPreDisplayReport>? onReport;

    /// <summary>A check.</summary>
    /// <param name="audit">Whether the app records consequential actions in an audit store (<c>IndustrialGlasses</c> refuses them without one). The validator also reads the names the app registered (<see cref="XrAction.Name"/>): <c>IndustrialGlasses</c> refuses a button for an action that needs a confirmation and has none (<c>V-ACT-004</c>).</param>
    /// <param name="lightFills">Whether the theme draws light fills (on an optical see-through display, <c>V-SEE-001</c>).</param>
    /// <param name="onReport">Receives each report, off the main thread.</param>
    /// <param name="probe">The geometry probe's settings (where the <c>below</c> row's top is, the entities, the scene); null for the defaults. The scene (<see cref="XrUiProbeConfig.Scene"/>) is read once per description: when it has a found fix, the validator is told the scene has entities (<c>V-ANCHOR-001</c>), and the probe checks the cards against them (<c>probe.cover</c>, a warning).</param>
    public XrUiPreDisplayCheck(bool audit = false, bool lightFills = false, Action<XrUiPreDisplayReport>? onReport = null, XrUiProbeConfig? probe = null)
    {
        this.audit = audit;
        this.lightFills = lightFills;
        this.probe = probe;
        this.onReport = onReport;
    }

    /// <summary>The last report, or null.</summary>
    public XrUiPreDisplayReport? Last { get; private set; }

    /// <summary>The check, as an <see cref="XrUiCheck"/>.</summary>
    public IReadOnlyList<XrUiIssue> Check(XrUiDoc doc, XrUiHostState host)
    {
        if (host.Limits is not LayoutLimits limits)
            return new[] { new XrUiIssue(XrUiSeverity.Error, "render.check", "", "the pre-display check needs layout limits: give the host LayoutLimits.Of(rule, device)", 0, 0) };
        IXrUiData data = host.Data;
        long t0 = Stopwatch.GetTimestamp();
        XrUiProbeScene? scene = probe?.Scene?.Invoke();
        bool sceneEntities = scene != null && scene.Entities.Values.Any(f => f.Found);
        ValidationReport validation = new XrUiValidator(limits, host.Actions.Levels, host.Actions.Names, data.Has, audit, Array.Empty<string>(), lightFills)
            { SceneEntities = sceneEntities }.Validate(doc);
        long t1 = Stopwatch.GetTimestamp();
        XrUiProbeReport? probeReport = validation.Ok ? new XrUiProbe(limits, probe).Probe(doc, host.DefaultSlot, host.Actions, scene) : null;
        long t2 = Stopwatch.GetTimestamp();
        double ns = 1e9 / Stopwatch.Frequency;
        var report = new XrUiPreDisplayReport(doc.Id, validation, probeReport, (long)((t1 - t0) * ns), probeReport != null ? (long)((t2 - t1) * ns) : 0L);
        Last = report;
        onReport?.Invoke(report);
        var issues = new List<XrUiIssue>(validation.Findings.Count + (probeReport?.Issues.Count ?? 0));
        foreach (Finding f in validation.Findings) issues.Add(new XrUiIssue(f.Severity, f.Rule, f.Path, f.Message, 0, 0));
        if (probeReport != null) issues.AddRange(probeReport.Issues);
        return issues;
    }
}

/// <summary>The app's words for confirming by voice: a button's phrase arms it, a confirm word said on its own runs it.</summary>
public sealed class XrUiVoiceConfirm
{
    private static readonly CommandMatcher Words = new();

    /// <summary>Voice confirmation.</summary>
    /// <param name="phrases">The confirm words, for example <c>Confirm</c>; compared ignoring case, punctuation and spacing.</param>
    /// <param name="prompt">The prompt shown while a button is armed, from its action's registered name (its label when the action has none).</param>
    /// <param name="timeoutMs">How long an armed button waits for the confirm word.</param>
    /// <exception cref="ArgumentException">No confirm word, or a timeout that is not positive.</exception>
    public XrUiVoiceConfirm(IReadOnlyList<string> phrases, Func<string, string> prompt, long timeoutMs = 5_000)
    {
        if (!phrases.Any(p => Words.Normalize(p).Length > 0)) throw new ArgumentException("a voice confirmation needs a confirm word");
        if (timeoutMs <= 0) throw new ArgumentException("timeoutMs must be positive");
        Phrases = phrases;
        Prompt = prompt;
        TimeoutMs = timeoutMs;
    }

    /// <summary>The confirm words.</summary>
    public IReadOnlyList<string> Phrases { get; }

    /// <summary>The prompt shown while a button is armed.</summary>
    public Func<string, string> Prompt { get; }

    /// <summary>How long an armed button waits, milliseconds.</summary>
    public long TimeoutMs { get; }

    internal bool Matches(string text)
    {
        string t = Words.Normalize(text);
        return t.Length > 0 && Phrases.Any(p => Words.Normalize(p) == t);
    }
}

/// <summary>
/// Screen-reader confirmation of the buttons that need one, for <see cref="XrUiHostState.AccessibilityConfirm"/>: the
/// button offers an action named <see cref="Arm"/>; choosing it arms the button, shows and announces
/// <see cref="Prompt"/> and replaces the action with <see cref="Confirm"/> and <see cref="Cancel"/>. Choosing
/// <see cref="Confirm"/> within <see cref="TimeoutMs"/> runs it. A plain activation (a click) never arms or runs it.
/// Your words, in your app's language.
/// </summary>
public sealed class XrUiAccessibilityConfirm
{
    /// <summary>Screen-reader confirmation.</summary>
    /// <param name="arm">The name of the first action, from the button's action's registered name, or its label when the action has none.</param>
    /// <param name="confirm">The name of the action that runs the armed button, from its action's registered name, or its label when the action has none.</param>
    /// <param name="cancel">The name of the action that disarms it.</param>
    /// <param name="prompt">The text shown under the armed button and announced, from its action's registered name, or its label when the action has none.</param>
    /// <param name="timeoutMs">How long the button stays armed, milliseconds. A starting point (10 s, to leave time to
    /// open the actions again); tune it with your users.</param>
    /// <exception cref="ArgumentException">A timeout that is not positive.</exception>
    public XrUiAccessibilityConfirm(Func<string, string> arm, Func<string, string> confirm, string cancel, Func<string, string> prompt, long timeoutMs = 10_000)
    {
        if (timeoutMs <= 0) throw new ArgumentException("timeoutMs must be positive");
        Arm = arm;
        Confirm = confirm;
        Cancel = cancel;
        Prompt = prompt;
        TimeoutMs = timeoutMs;
    }

    /// <summary>The name of the first action, from the button's action's registered name, or its label when the action has none.</summary>
    public Func<string, string> Arm { get; }

    /// <summary>The name of the action that runs the armed button, from its action's registered name, or its label when the action has none.</summary>
    public Func<string, string> Confirm { get; }

    /// <summary>The name of the action that disarms it.</summary>
    public string Cancel { get; }

    /// <summary>The prompt shown under the armed button and announced.</summary>
    public Func<string, string> Prompt { get; }

    /// <summary>How long an armed button waits, milliseconds.</summary>
    public long TimeoutMs { get; }
}

/// <summary>One action a screen reader offers on a button (<see cref="XrUiHostState.AccessibilityActions"/>).</summary>
/// <param name="Name">The action's name, in the app's words.</param>
/// <param name="Run">Runs it; returns whether it did anything.</param>
public sealed record XrUiAccessibilityAction(string Name, Func<bool> Run);

/// <summary>A view that passed every check, with its cards.</summary>
public sealed class XrUiView
{
    internal XrUiView(XrUiDoc doc, IReadOnlyList<XrUiRenderCard> cards)
    {
        Doc = doc;
        Cards = cards;
    }

    /// <summary>The description.</summary>
    public XrUiDoc Doc { get; }

    /// <summary>Its cards, in document order.</summary>
    public IReadOnlyList<XrUiRenderCard> Cards { get; }

    /// <summary>Whether <paramref name="node"/> (the same instance) is drawn in this view.</summary>
    public bool Has(XrUiNode node)
    {
        bool Visit(XrUiNode n) => ReferenceEquals(n, node) || (n is XrUiKitNode k ? k.Fallback is { } f && Visit(f) : n.Children.Any(Visit));
        return Cards.Any(c => c.Children.Any(Visit));
    }
}

/// <summary>
/// The logic of a renderer host without the engine (the Godot node <c>XrUiHost</c> draws it), as Kotlin's
/// <c>XrUiHost</c> has it: the checks before a view is shown, which actions run on what, and the commands for voice.
/// <see cref="Prepare(string)"/> is pure and thread-safe; everything else belongs to one thread (the main thread).
/// </summary>
public sealed class XrUiHostState
{
    private readonly Dictionary<string, bool> localToggles = new(StringComparer.Ordinal);
    private Pending? pending;
    private long tokens;

    private sealed record Pending(XrUiButton Button, string ViewId, XrConfirmInput Input, string Prompt, long ArmedAtMs, long TimeoutMs, long Token);

    /// <summary>A host state.</summary>
    /// <param name="actions">The app's actions.</param>
    /// <param name="data">The app's values.</param>
    /// <param name="limits">The effective layout limits (<see cref="LayoutLimits.Of"/>), or null for none.</param>
    /// <param name="check">The pre-display check; null for <see cref="XrUiPreDisplayCheck"/> when there are limits, none otherwise.</param>
    /// <param name="defaultSlot">The slot of cards without one; null for the rule profile's, or <c>below</c> without limits.</param>
    /// <param name="clockMs">The millisecond clock of confirmation timeouts; null for a monotonic clock.</param>
    public XrUiHostState(XrActionRegistry actions, IXrUiData data, LayoutLimits? limits = null, XrUiCheck? check = null,
        XrUiSlot? defaultSlot = null, Func<long>? clockMs = null)
    {
        Actions = actions;
        Data = data;
        Limits = limits;
        Check = check ?? (limits != null ? new XrUiPreDisplayCheck().Check : null);
        DefaultSlot = defaultSlot ?? limits?.DefaultSlot ?? XrUiSlot.Below;
        ClockMs = clockMs ?? (() => Stopwatch.GetTimestamp() * 1000 / Stopwatch.Frequency);
    }

    /// <summary>The app's actions.</summary>
    public XrActionRegistry Actions { get; }

    /// <summary>The app's values.</summary>
    public IXrUiData Data { get; }

    /// <summary>The layout limits, or null.</summary>
    public LayoutLimits? Limits { get; }

    /// <summary>The pre-display check, or null for none.</summary>
    public XrUiCheck? Check { get; }

    /// <summary>The slot of cards without one.</summary>
    public XrUiSlot DefaultSlot { get; }

    /// <summary>The clock of confirmation timeouts, milliseconds.</summary>
    public Func<long> ClockMs { get; set; }

    /// <summary>The view on show, or null.</summary>
    public XrUiView? View { get; private set; }

    /// <summary>The app's words for confirming by voice; null leaves voice confirmation off.</summary>
    public XrUiVoiceConfirm? VoiceConfirm { get; set; }

    /// <summary>The app's words for confirming with a screen reader; null leaves it off.</summary>
    public XrUiAccessibilityConfirm? AccessibilityConfirm { get; set; }

    /// <summary>
    /// What the button armed by voice or a screen reader and waiting for its second step does: its action's registered
    /// name (<see cref="XrAction.Name"/>), or its label when the action has none; null when no button is armed.
    /// </summary>
    public string? AwaitingConfirmation => Live()?.Button is XrUiButton b ? ConfirmName(b) : null;

    /// <summary>The prompt of the armed button, or null.</summary>
    public string? Prompt => Live()?.Prompt;

    /// <summary>The armed button, or null.</summary>
    public XrUiButton? Armed => Live()?.Button;

    /// <summary>How the armed button was armed (<see cref="XrConfirmInput.Voice"/> or <see cref="XrConfirmInput.Accessibility"/>), or null.</summary>
    public XrConfirmInput? ArmedBy => Live()?.Input;

    /// <summary>
    /// The token of the current arming, or null: give it to <see cref="ConfirmPending"/>, so a second step offered for
    /// one arming never runs a later one.
    /// </summary>
    public long? ArmedToken => Live()?.Token;

    /// <summary>Parses and checks <paramref name="json"/>: an <see cref="XrUiView"/>, or the <see cref="XrUiRejection"/> that says why not. Thread-safe.</summary>
    public object Prepare(string json) => Prepare(XrUiDoc.Parse(json));

    /// <summary>Parses and checks UTF-8 <paramref name="bytes"/>. Thread-safe.</summary>
    public object Prepare(byte[] bytes) => Prepare(XrUiDoc.Parse(bytes));

    /// <summary>Checks a parsed description. Thread-safe.</summary>
    public object Prepare(XrUiParseResult parsed)
    {
        if (parsed.Doc is not XrUiDoc doc) return new XrUiRejection(null, parsed.Issues);
        var issues = new List<XrUiIssue>();
        List<XrUiRenderCard> cards = XrUiCards.Of(doc, DefaultSlot, issues);
        if (issues.Count == 0 && Check is XrUiCheck check)
        {
            try
            {
                issues.AddRange(check(doc, this));
            }
            catch (Exception e)
            {
                issues.Add(new XrUiIssue(XrUiSeverity.Error, "render.check", "", "the pre-display check failed: " + e, 0, 0));
            }
        }
        if (issues.Any(i => i.Severity == XrUiSeverity.Error))
        {
            XrUiIssue[] all = issues.Concat(parsed.Issues).OrderBy(i => i.Severity == XrUiSeverity.Error ? 0 : 1)
                .ThenBy(i => i.Path, StringComparer.Ordinal).ThenBy(i => i.Code, StringComparer.Ordinal).ToArray();
            return new XrUiRejection(doc.Id, all);
        }
        return new XrUiView(doc, cards);
    }

    /// <summary>Shows <paramref name="view"/> (a result of <see cref="Prepare(string)"/>): cancels any armed confirmation.</summary>
    public void Show(XrUiView? view)
    {
        CancelConfirmation();
        View = view;
    }

    /// <summary>The confirmation <paramref name="button"/> needs: the stronger of its registered consequence and its <c>confirm</c> (at least the rule profile's); null when its action is not registered.</summary>
    public XrUiConfirm? ConfirmationOf(XrUiButton button) =>
        Actions.ConsequenceOf(button.ActionId) is XrUiConfirm c
            ? Limits?.ConfirmationFor(c, button.Confirm) ?? XrActionRegistry.Strongest(c, button.Confirm)
            : null;

    /// <summary>
    /// The registered name <paramref name="button"/> shows beside it, or null: its action's name when the action is
    /// registered, needs a confirmation and has a name. The layout estimate sizes the button with it.
    /// </summary>
    public string? NameOf(XrUiButton button) =>
        ConfirmationOf(button) is XrUiConfirm c && c != XrUiConfirm.None ? Actions.NameOf(button.ActionId) : null;

    /// <summary>The name every confirmation prompt of <paramref name="button"/> uses: its registered name, never the description's label, unless it has none.</summary>
    public string ConfirmName(XrUiButton button) => NameOf(button) ?? button.Label;

    /// <summary>A press on <paramref name="button"/>: runs it only when it needs no confirmation. Internal: the host's controls call it.</summary>
    internal bool Tap(XrUiButton button)
    {
        CancelConfirmation();
        return ConfirmationOf(button) == XrUiConfirm.None && Actions.Invoke(button.ActionId, View?.Doc.Id, null, XrUiConfirm.None);
    }

    /// <summary>A completed hold on <paramref name="button"/> of the shown view: runs it, confirmed. Internal: only the host's controls complete a hold.</summary>
    internal bool Held(XrUiButton button, XrConfirmInput input = XrConfirmInput.PointerHold)
    {
        CancelConfirmation();
        if (View?.Has(button) != true) return false;
        return ConfirmationOf(button) != null && Actions.Invoke(button.ActionId, View?.Doc.Id, null, XrUiConfirm.Hold, input);
    }

    /// <summary>Arms <paramref name="button"/> by voice: its confirm word then runs it. False when voice confirmation is off or it needs none.</summary>
    public bool Arm(XrUiButton button) => Arm(button, XrConfirmInput.Voice);

    /// <summary>
    /// Arms <paramref name="button"/> of the current view for its second step by <paramref name="input"/>
    /// (<see cref="XrConfirmInput.Voice"/> or <see cref="XrConfirmInput.Accessibility"/>), when it needs a
    /// confirmation and the app gave the words for that input. Replaces any armed button; returns whether it armed.
    /// </summary>
    public bool Arm(XrUiButton button, XrConfirmInput input)
    {
        if (View is not XrUiView v) return false;
        XrUiConfirm? c = ConfirmationOf(button);
        if (c is null or XrUiConfirm.None || !v.Has(button)) return false;
        (string Prompt, long TimeoutMs)? words = input switch
        {
            // The prompts name the registered action, never the label alone, which the description writes.
            XrConfirmInput.Voice => VoiceConfirm is { } voice ? (voice.Prompt(ConfirmName(button)), voice.TimeoutMs) : null,
            XrConfirmInput.Accessibility => AccessibilityConfirm is { } a ? (a.Prompt(ConfirmName(button)), a.TimeoutMs) : null,
            _ => null,
        };
        if (words is not { } w) return false;
        CancelConfirmation();
        pending = new Pending(button, v.Doc.Id, input, w.Prompt, ClockMs(), w.TimeoutMs, ++tokens);
        return true;
    }

    /// <summary>
    /// The second step by <paramref name="input"/> for the button armed as <paramref name="token"/>
    /// (<see cref="ArmedToken"/>): runs it if it is still armed by that input, still in the view it was armed in and
    /// within its timeout. Disarms it either way; a wrong input or token changes nothing.
    /// </summary>
    internal bool ConfirmPending(XrConfirmInput input, long token)
    {
        if (pending is not Pending p || p.Input != input || p.Token != token) return false;
        return RunPending(token);
    }

    /// <summary>
    /// The actions a screen reader offers on <paramref name="button"/> now, with <see cref="AccessibilityConfirm"/>
    /// set: <c>arm</c> for a button that needs a confirmation, then <c>confirm</c> and <c>cancel</c> while the screen
    /// reader has it armed (the confirm action is tied to that arming). Empty without the words, for a button that needs
    /// no confirmation or is not registered, and for a button not in the view on show.
    /// </summary>
    internal IReadOnlyList<XrUiAccessibilityAction> AccessibilityActions(XrUiButton button)
    {
        if (AccessibilityConfirm is not XrUiAccessibilityConfirm words || View is not XrUiView v || !v.Has(button)) return Array.Empty<XrUiAccessibilityAction>();
        if (ConfirmationOf(button) is null or XrUiConfirm.None) return Array.Empty<XrUiAccessibilityAction>();
        if (Live() is Pending p && ReferenceEquals(p.Button, button) && p.Input == XrConfirmInput.Accessibility)
        {
            long token = p.Token;
            return new[]
            {
                new XrUiAccessibilityAction(words.Confirm(ConfirmName(button)), () => ConfirmPending(XrConfirmInput.Accessibility, token)),
                // A cancel offered for one arming never disarms a later one.
                new XrUiAccessibilityAction(words.Cancel, () =>
                {
                    if (pending?.Token != token) return false;
                    CancelConfirmation();
                    return true;
                }),
            };
        }
        return new[] { new XrUiAccessibilityAction(words.Arm(ConfirmName(button)), () => Arm(button, XrConfirmInput.Accessibility)) };
    }

    /// <summary>
    /// Speech that matched no command: with a button armed by voice, a confirm word on its own runs it and anything
    /// else cancels. A button armed by a screen reader is left alone.
    /// </summary>
    public bool OnUnmatchedSpeech(string text)
    {
        if (Live() is not Pending p || p.Input != XrConfirmInput.Voice) return false;
        if (VoiceConfirm?.Matches(text) == true) return ConfirmPending(XrConfirmInput.Voice, p.Token);
        CancelConfirmation();
        return false;
    }

    /// <summary>Disarms the armed button, if any.</summary>
    public void CancelConfirmation() => pending = null;

    private Pending? Live()
    {
        if (pending is Pending p && ClockMs() - p.ArmedAtMs >= p.TimeoutMs) pending = null;
        return pending;
    }

    private bool RunPending(long token)
    {
        if (pending is not Pending p || p.Token != token) return false;
        CancelConfirmation();
        if (View is not XrUiView v || v.Doc.Id != p.ViewId || !v.Has(p.Button)) return false;
        if (ClockMs() - p.ArmedAtMs >= p.TimeoutMs) return false;
        if (ConfirmationOf(p.Button) is null or XrUiConfirm.None) return false;
        return Actions.Invoke(p.Button.ActionId, v.Doc.Id, null, XrUiConfirm.Hold, p.Input);
    }

    /// <summary>Whether <paramref name="toggle"/> can be used: its action is registered and needs no confirmation.</summary>
    public bool Usable(XrUiToggle toggle) => Actions.ConsequenceOf(toggle.ActionId) == XrUiConfirm.None;

    /// <summary>A switch's state: its bound value's <c>On</c>, or the host's own state without a binding.</summary>
    public bool IsOn(XrUiToggle toggle) =>
        toggle.DataId is string id ? Data.Get(id)?.On ?? false : localToggles.TryGetValue(toggle.ActionId, out bool on) && on;

    /// <summary>Sets a switch: runs its action with the new state.</summary>
    internal bool SetToggle(XrUiToggle toggle, bool on)
    {
        CancelConfirmation();
        if (!Usable(toggle)) return false;
        if (toggle.DataId == null) localToggles[toggle.ActionId] = on;
        return Actions.Invoke(toggle.ActionId, View?.Doc.Id, on, XrUiConfirm.None);
    }

    /// <summary>
    /// The current view's buttons and switches that run without a confirmation, as commands (for a hand menu or a
    /// list): an action that needs a confirmation never runs from one press, so it is left out.
    /// </summary>
    public IReadOnlyList<XrCommand> Commands => BuildCommands(false);

    /// <summary>
    /// <see cref="Commands"/> plus the description's <c>voice</c> phrases, for <c>XrVoiceCommands</c>. With
    /// <see cref="VoiceConfirm"/> set, the buttons that need a confirmation are listed too: their phrase only arms them.
    /// </summary>
    public IReadOnlyList<XrCommand> VoiceCommands => BuildCommands(true);

    private List<XrCommand> BuildCommands(bool withAliases)
    {
        var output = new List<XrCommand>();
        if (View is not XrUiView v) return output;
        var labels = new HashSet<string>(StringComparer.Ordinal);
        var toggles = new Dictionary<string, XrUiToggle>(StringComparer.Ordinal);
        var armable = new Dictionary<string, XrUiButton>(StringComparer.Ordinal);
        bool byVoice = withAliases && VoiceConfirm != null;
        void Add(string id, string label, Action run)
        {
            if (labels.Add(label)) output.Add(new XrCommand(id, label, run));
        }
        void Visit(XrUiNode node)
        {
            switch (node)
            {
                case XrUiButton b:
                    XrUiConfirm? c = ConfirmationOf(b);
                    if (c == XrUiConfirm.None) Add(b.ActionId, b.Label, () => Tap(b));
                    else if (c != null && byVoice)
                    {
                        armable.TryAdd(b.ActionId, b);
                        Add(b.ActionId, b.Label, () => Arm(b));
                    }
                    break;
                case XrUiToggle t:
                    if (!Usable(t)) break;
                    toggles.TryAdd(t.ActionId, t);
                    Add(t.ActionId, t.Label, () => SetToggle(t, !IsOn(t)));
                    break;
                case XrUiKitNode k:
                    if (k.Fallback is { } f) Visit(f);
                    break;
                default:
                    foreach (XrUiNode child in node.Children) Visit(child);
                    break;
            }
        }
        foreach (XrUiRenderCard card in v.Cards)
            foreach (XrUiNode child in card.Children) Visit(child);
        if (withAliases)
        {
            foreach (XrUiVoiceAlias alias in v.Doc.Voice)
            {
                if (toggles.TryGetValue(alias.ActionId, out XrUiToggle? t)) Add(alias.ActionId, alias.Phrase, () => SetToggle(t, !IsOn(t)));
                else if (Actions.ConsequenceOf(alias.ActionId) == XrUiConfirm.None)
                {
                    string id = alias.ActionId;
                    Add(id, alias.Phrase, () => { CancelConfirmation(); Actions.Invoke(id, v.Doc.Id, null, XrUiConfirm.None); });
                }
                else if (armable.TryGetValue(alias.ActionId, out XrUiButton? b)) Add(alias.ActionId, alias.Phrase, () => Arm(b));
            }
        }
        return output;
    }
}
