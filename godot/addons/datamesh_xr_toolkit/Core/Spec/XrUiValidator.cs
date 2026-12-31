// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;

namespace DataMesh.Xr.Spec;

/// <summary>One problem the validator found, written for an AI to fix the description.</summary>
public sealed class Finding : IEquatable<Finding>
{
    /// <summary>A finding.</summary>
    /// <param name="rule">The rule's ID (an <see cref="XrUiRules"/> ID).</param>
    /// <param name="severity">Error: the view is refused; warning: it is shown and the finding logged.</param>
    /// <param name="path">Where it is, as in docs/spec/ui.md; the empty string for the whole description.</param>
    /// <param name="message">What is wrong and what to change, in English.</param>
    public Finding(string rule, XrUiSeverity severity, string path, string message)
    {
        Rule = rule;
        Severity = severity;
        Path = path;
        Message = message;
    }

    /// <summary>The rule's ID (an <see cref="XrUiRules"/> ID), for example <c>V-LAYOUT-001</c>.</summary>
    public string Rule { get; }

    /// <summary><see cref="XrUiSeverity.Error"/>: the view is refused; <see cref="XrUiSeverity.Warning"/>: it is shown and the finding logged.</summary>
    public XrUiSeverity Severity { get; }

    /// <summary>Where it is, as in docs/spec/ui.md (<c>root.children[3].label</c>); the empty string for the whole description.</summary>
    public string Path { get; }

    /// <summary>What is wrong and what to change, in English. Not part of the specification: tests compare rule, severity and path.</summary>
    public string Message { get; }

    /// <inheritdoc/>
    public bool Equals(Finding? other) =>
        other != null && other.Rule == Rule && other.Severity == Severity && other.Path == Path && other.Message == Message;

    /// <inheritdoc/>
    public override bool Equals(object? obj) => obj is Finding other && Equals(other);

    /// <inheritdoc/>
    public override int GetHashCode() => HashCode.Combine(Rule, Severity, Path);

    /// <summary>For example <c>error V-ACT-001 at root.children[1].action: ...</c>.</summary>
    public override string ToString() =>
        $"{(Severity == XrUiSeverity.Error ? "error" : "warning")} {Rule} at {(Path.Length == 0 ? "the document" : Path)}: {Message}";
}

/// <summary>What <see cref="XrUiValidator.Validate(XrUiDoc)"/> found.</summary>
public sealed class ValidationReport
{
    internal ValidationReport(IReadOnlyList<Finding> findings, string hash)
    {
        Findings = findings;
        Hash = hash;
    }

    /// <summary>Every finding, sorted: errors first, then by path (comparing UTF-16 code units), then by rule.</summary>
    public IReadOnlyList<Finding> Findings { get; }

    /// <summary>
    /// A SHA-256 (lower-case hexadecimal) of the description, the limits and every registry answer the validation used:
    /// the same inputs always give the same hash, so a result can be cached.
    /// </summary>
    public string Hash { get; }

    /// <summary>True when no finding is an error: the view may be shown.</summary>
    public bool Ok => Findings.All(f => f.Severity != XrUiSeverity.Error);

    /// <summary>The errors among <see cref="Findings"/>.</summary>
    public IReadOnlyList<Finding> Errors => Findings.Where(f => f.Severity == XrUiSeverity.Error).ToArray();

    /// <summary>The warnings among <see cref="Findings"/>.</summary>
    public IReadOnlyList<Finding> Warnings => Findings.Where(f => f.Severity == XrUiSeverity.Warning).ToArray();

    /// <inheritdoc/>
    public override string ToString() => Findings.Count == 0 ? "ok" : string.Join("\n", Findings);
}

/// <summary>
/// Checks a UI description against effective limits and the app's registries (docs/spec/validation.md), as the Kotlin
/// <c>XrUiValidator</c> does: the same rules, findings, paths and order. The check is deterministic and needs no
/// rendering or device, so the editor, CI and a headset reach the same verdict.
/// </summary>
/// <remarks>
/// It works in three stages: structure (the parser's checks, as <c>V-SCHEMA-*</c>; a description that fails them gets
/// no further), references (actions, data, kits) and rules (layout, text, targets, voice, display, wording). A finding
/// of a configurable rule takes the rule profile's level; a rule at <see cref="RuleLevel.Off"/> is not checked.
/// Nothing is ever fixed up: a description with an error is refused as a whole. The validator is not a sandbox: the
/// renderer checks references and limits again.
/// </remarks>
public sealed class XrUiValidator
{
    private static readonly Regex Kit = new(@"\A([a-z][a-z0-9-]*)/(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\z", RegexOptions.CultureInvariant);
    private static readonly Regex Placeholder = new(@"\{data:([^}]*)\}", RegexOptions.CultureInvariant);
    private static readonly Regex Word = new("[A-Za-z]+", RegexOptions.CultureInvariant);

    /// <summary>Word beginnings of V-CLAIM-001 (English only for now).</summary>
    internal static readonly string[] Claims = { "accura", "precis", "measur", "align", "toleran", "calibrat" };

    private readonly Dictionary<string, XrUiVersion> installed = new(StringComparer.Ordinal);

    /// <summary>A validator.</summary>
    /// <param name="limits">The effective limits (<see cref="LayoutLimits.Of"/>).</param>
    /// <param name="actions">The registered actions, each with its registered confirmation level.</param>
    /// <param name="data">Whether the app's data source has a data ID.</param>
    /// <param name="audit">Whether an audit sink is configured.</param>
    /// <param name="kits">
    /// The installed kits, as <c>&lt;kit&gt;/&lt;major&gt;.&lt;minor&gt;</c> (for example <c>industrial/1.0</c>). A kit node
    /// whose kit is installed at the same major version and at least its declared minor version shows as itself;
    /// otherwise its fallback shows.
    /// </param>
    /// <param name="lightFills">Whether the renderer's theme draws light fills (on an optical see-through display, <c>V-SEE-001</c>).</param>
    public XrUiValidator(LayoutLimits limits, IReadOnlyDictionary<string, XrUiConfirm> actions, Func<string, bool> data, bool audit = false,
        IEnumerable<string>? kits = null, bool lightFills = false)
        : this(limits, actions, new Dictionary<string, string>(StringComparer.Ordinal), data, audit, kits, lightFills)
    {
    }

    /// <summary>
    /// A validator that also knows the <paramref name="names"/> the app registered for its actions, by action ID. A
    /// button whose action needs a confirmation is sized with its name beside it, and is a <c>V-ACT-004</c> finding when
    /// its action has none.
    /// </summary>
    /// <param name="limits">The effective limits (<see cref="LayoutLimits.Of"/>).</param>
    /// <param name="actions">The registered actions, each with its registered confirmation level.</param>
    /// <param name="names">The wearer-facing names the app registered for its actions, by action ID (<c>XrAction.Name</c>).</param>
    /// <param name="data">Whether the app's data source has a data ID.</param>
    /// <param name="audit">Whether an audit sink is configured.</param>
    /// <param name="kits">The installed kits, as <c>&lt;kit&gt;/&lt;major&gt;.&lt;minor&gt;</c>.</param>
    /// <param name="lightFills">Whether the renderer's theme draws light fills.</param>
    public XrUiValidator(LayoutLimits limits, IReadOnlyDictionary<string, XrUiConfirm> actions, IReadOnlyDictionary<string, string> names,
        Func<string, bool> data, bool audit = false, IEnumerable<string>? kits = null, bool lightFills = false)
    {
        Names = new Dictionary<string, string>(names, StringComparer.Ordinal);
        Limits = limits;
        Actions = actions;
        Data = data;
        Audit = audit;
        Kits = (kits ?? Array.Empty<string>()).ToArray();
        LightFills = lightFills;
        foreach (string k in Kits)
        {
            Match m = Kit.Match(k);
            if (!m.Success || !int.TryParse(m.Groups[2].Value, NumberStyles.None, CultureInfo.InvariantCulture, out int major) ||
                !int.TryParse(m.Groups[3].Value, NumberStyles.None, CultureInfo.InvariantCulture, out int minor))
                throw new ArgumentException($"kits: \"{k}\" is not <kit>/<major>.<minor>");
            installed[m.Groups[1].Value] = new XrUiVersion(major, minor);
        }
    }

    /// <summary>The effective limits.</summary>
    public LayoutLimits Limits { get; }

    /// <summary>The registered actions, each with its registered confirmation level.</summary>
    public IReadOnlyDictionary<string, XrUiConfirm> Actions { get; }

    /// <summary>The names the app registered for its actions, by action ID; empty unless the constructor that takes them set them.</summary>
    public IReadOnlyDictionary<string, string> Names { get; }

    /// <summary>Whether the app's data source has a data ID.</summary>
    public Func<string, bool> Data { get; }

    /// <summary>Whether an audit sink is configured.</summary>
    public bool Audit { get; }

    /// <summary>The installed kits, as <c>&lt;kit&gt;/&lt;major&gt;.&lt;minor&gt;</c>.</summary>
    public IReadOnlyList<string> Kits { get; }

    /// <summary>Whether the renderer's theme draws light fills.</summary>
    public bool LightFills { get; }

    /// <summary>
    /// Whether the app's scene has entities a view may be about (its locator tracks at least one): a view with cards in
    /// view and no anchor is then a <c>V-ANCHOR-001</c> finding. False unless set.
    /// </summary>
    public bool SceneEntities { get; init; }

    /// <summary>Validates UTF-8 <paramref name="bytes"/>: parse issues become <c>V-SCHEMA-*</c> findings.</summary>
    public ValidationReport Validate(byte[] bytes) => FromParse(XrUiDoc.Parse(bytes), bytes);

    /// <summary>Validates JSON <paramref name="text"/>: parse issues become <c>V-SCHEMA-*</c> findings.</summary>
    public ValidationReport Validate(string text) => FromParse(XrUiDoc.Parse(text), JavaUtf8(text));

    /// <summary>Validates a parsed description.</summary>
    public ValidationReport Validate(XrUiDoc doc) => new Run(this, doc, Array.Empty<Finding>()).Report();

    /// <summary>UTF-8 as Java's <c>String.toByteArray</c> writes it: an unpaired surrogate becomes <c>?</c>.</summary>
    private static byte[] JavaUtf8(string text)
    {
        var b = new StringBuilder(text.Length);
        for (int k = 0; k < text.Length; k++)
        {
            char c = text[k];
            if (char.IsHighSurrogate(c) && k + 1 < text.Length && char.IsLowSurrogate(text[k + 1]))
            {
                b.Append(c).Append(text[++k]);
            }
            else b.Append(char.IsSurrogate(c) ? '?' : c);
        }
        return Encoding.UTF8.GetBytes(b.ToString());
    }

    private ValidationReport FromParse(XrUiParseResult r, byte[] input)
    {
        Finding[] schema = r.Issues.Select(i => new Finding(SchemaRule(i.Code), i.Severity, i.Path, i.Code + ": " + i.Message)).ToArray();
        if (r.Doc == null) return new ValidationReport(Sorted(schema), Sha256("unparsed\n" + Hex(SHA256.HashData(input)) + "\n" + Config()));
        return new Run(this, r.Doc, schema).Report();
    }

    private string Config() =>
        Limits.Canonical() + "|audit=" + (Audit ? "true" : "false") + "|light=" + (LightFills ? "true" : "false") + "|kits=" +
        string.Join(",", installed.OrderBy(e => e.Key, StringComparer.Ordinal).Select(e => e.Key + "/" + e.Value)) +
        // Only when true, so a validator that does not know about entities hashes as before.
        (SceneEntities ? "|scene=1" : "");

    internal static string SchemaRule(string code) =>
        code == "schema.major" ? XrUiRules.Schema002
        : code == "limit.text" ? XrUiRules.Schema004
        : code.StartsWith("limit.", StringComparison.Ordinal) ? XrUiRules.Schema003
        : XrUiRules.Schema001;

    internal static IReadOnlyList<Finding> Sorted(IEnumerable<Finding> f) => Array.AsReadOnly(
        f.OrderBy(x => x.Severity != XrUiSeverity.Error).ThenBy(x => x.Path, StringComparer.Ordinal).ThenBy(x => x.Rule, StringComparer.Ordinal).ToArray());

    /// <summary>Trimmed, runs of white space as one space, ASCII letters in lower case.</summary>
    internal static string Fold(string s)
    {
        int start = 0, end = s.Length;
        while (start < end && StrictJson.IsKotlinWhitespace(s[start])) start++;
        while (end > start && StrictJson.IsKotlinWhitespace(s[end - 1])) end--;
        var b = new StringBuilder();
        bool space = false;
        for (int k = start; k < end; k++)
        {
            char ch = s[k];
            if (ch is ' ' or '\t' or '\n')
            {
                space = true;
                continue;
            }
            if (space)
            {
                b.Append(' ');
                space = false;
            }
            b.Append(ch is >= 'A' and <= 'Z' ? (char)(ch + 32) : ch);
        }
        return b.ToString();
    }

    /// <summary>
    /// Whether two folded phrases one edit apart are too close to tell apart by voice: the edit is inside a word of at
    /// least 3 code points ("stop" and "shop", "record" and "records") or joins or splits words. A different short word
    /// ("pump a" and "pump b", "valve 1" and "valve 2") is told apart.
    /// </summary>
    internal static bool TooClose(string a, string b)
    {
        string[] x = a.Split(' ');
        string[] y = b.Split(' ');
        if (x.Length != y.Length) return true;
        int k = -1;
        for (int i = 0; i < x.Length; i++)
        {
            if (x[i] != y[i])
            {
                k = i;
                break;
            }
        }
        if (k < 0) return true;
        return Math.Min(StrictJson.CodePointCount(x[k], 0, x[k].Length), StrictJson.CodePointCount(y[k], 0, y[k].Length)) >= 3;
    }

    private static int[] CodePoints(string s)
    {
        var o = new List<int>(s.Length);
        for (int k = 0; k < s.Length; k++)
        {
            if (char.IsHighSurrogate(s[k]) && k + 1 < s.Length && char.IsLowSurrogate(s[k + 1]))
            {
                o.Add(char.ConvertToUtf32(s[k], s[k + 1]));
                k++;
            }
            else o.Add(s[k]);
        }
        return o.ToArray();
    }

    /// <summary>Levenshtein distance over code points.</summary>
    internal static int Distance(string a, string b)
    {
        int[] x = CodePoints(a), y = CodePoints(b);
        int[] prev = Enumerable.Range(0, y.Length + 1).ToArray();
        int[] cur = new int[y.Length + 1];
        for (int i = 1; i <= x.Length; i++)
        {
            cur[0] = i;
            for (int j = 1; j <= y.Length; j++)
                cur[j] = Math.Min(Math.Min(prev[j] + 1, cur[j - 1] + 1), prev[j - 1] + (x[i - 1] == y[j - 1] ? 0 : 1));
            (prev, cur) = (cur, prev);
        }
        return prev[y.Length];
    }

    private static string Hex(byte[] b) => Convert.ToHexString(b).ToLowerInvariant();

    private static string Sha256(string s) => Hex(SHA256.HashData(Encoding.UTF8.GetBytes(s)));

    private static string Index(string path, int i) => path + "[" + i.ToString(CultureInfo.InvariantCulture) + "]";

    /// <summary>Every node with its path, fallbacks included.</summary>
    internal static void WalkAll(XrUiNode n, string path, Action<XrUiNode, string> visit)
    {
        visit(n, path);
        for (int i = 0; i < n.Children.Count; i++) WalkAll(n.Children[i], Index(path + ".children", i), visit);
        if (n.Fallback != null) WalkAll(n.Fallback, path + ".fallback", visit);
    }

    private sealed class Run
    {
        private readonly XrUiValidator v;
        private readonly XrUiDoc doc;
        private readonly LayoutLimits limits;
        private readonly List<Finding> output;
        private readonly SortedDictionary<string, string> used = new(StringComparer.Ordinal);
        private readonly HashSet<string> installedNames;
        private readonly Estimator est;
        private readonly List<(string Phrase, string Action, string Path)> phrases = new();

        public Run(XrUiValidator v, XrUiDoc doc, IReadOnlyList<Finding> schema)
        {
            this.v = v;
            this.doc = doc;
            limits = v.Limits;
            output = new List<Finding>(schema);
            installedNames = new HashSet<string>(doc.Kits.Where(k =>
                v.installed.TryGetValue(k.Name, out XrUiVersion? iv) && iv.Major == k.Version.Major && iv.Minor >= k.Version.Minor).Select(k => k.Name), StringComparer.Ordinal);
            est = new Estimator(limits.FontScale, installedNames, XrUiActionNames.Lookup(v.Actions, v.Names));
        }

        private bool InstalledKit(XrUiKitNode n) => n.Kit != null && installedNames.Contains(n.Kit);

        private static string F(double d) => XrUiMetrics.Fmt(d);

        /// <summary>Every node that shows, with its path, parent and index among the parent's children.</summary>
        private void WalkShown(XrUiNode n, string path, XrUiNode? parent, int index, Action<XrUiNode, string, XrUiNode?, int> visit)
        {
            XrUiNode? s = est.Shown(n);
            if (s == null) return;
            string p = ReferenceEquals(s, n) ? path : path + ".fallback";
            visit(s, p, parent, index);
            for (int i = 0; i < s.Children.Count; i++) WalkShown(s.Children[i], Index(p + ".children", i), s, i, visit);
        }

        public ValidationReport Report()
        {
            References();
            Rules();
            string text = "doc\n" + doc.ToJson() + "\n" + v.Config() + "\n" + string.Join("\n", used.Select(e => e.Key + "=" + e.Value));
            return new ValidationReport(Sorted(output), Sha256(text));
        }

        private void Add(string rule, string path, string message)
        {
            XrUiSeverity severity;
            switch (limits.LevelOf(rule))
            {
                case RuleLevel.Error: severity = XrUiSeverity.Error; break;
                case RuleLevel.Warning: severity = XrUiSeverity.Warning; break;
                default: return;
            }
            output.Add(new Finding(rule, severity, path, message));
        }

        private bool On(string rule) => limits.LevelOf(rule) != RuleLevel.Off;

        private XrUiConfirm? Registered(string id)
        {
            XrUiConfirm? c = v.Actions.TryGetValue(id, out XrUiConfirm r) ? r : null;
            used["action:" + id] = c?.ToJson() ?? "-";
            return c;
        }

        private string? Named(string id)
        {
            string? n = v.Names.TryGetValue(id, out string? r) ? r : null;
            used["name:" + id] = n ?? "-";
            return n;
        }

        private bool HasData(string id)
        {
            bool has = v.Data(id);
            used["data:" + id] = has ? "1" : "0";
            return has;
        }

        // ---- References: every node, fallbacks included, since either may show.

        private void References()
        {
            string? consequential = null;
            void Consequential(XrUiConfirm? c, string path)
            {
                if (c != null && c != XrUiConfirm.None && consequential == null) consequential = path;
            }
            WalkAll(doc.Root, "root", (n, path) =>
            {
                switch (n)
                {
                    case XrUiButton b:
                    {
                        XrUiConfirm? c = Action(b.ActionId, path + ".action");
                        if (c != null && b.Confirm != null && b.Confirm.Value < c.Value)
                        {
                            Add(XrUiRules.Act002, path + ".confirm",
                                $"\"confirm\": \"{b.Confirm.Value.ToJson()}\" is weaker than the level \"{c.Value.ToJson()}\" the app registered for " +
                                $"\"{b.ActionId}\"; a description may only strengthen confirmation: remove \"confirm\" or use \"{c.Value.ToJson()}\"");
                        }
                        Consequential(c, path + ".action");
                        if (c != null && XrUiActionNames.Consequential(c.Value, b.Confirm) && Named(b.ActionId) == null)
                        {
                            Add(XrUiRules.Act004, path + ".action",
                                $"action \"{b.ActionId}\" needs a confirmation and the app registered no name for it, so the wearer " +
                                "could not see what it does: use another action, or leave the button out");
                        }
                        break;
                    }
                    case XrUiToggle t:
                    {
                        XrUiConfirm? c = Action(t.ActionId, path + ".action");
                        Consequential(c, path + ".action");
                        if (t.DataId != null) DataRef(t.DataId, path + ".bind");
                        break;
                    }
                    case XrUiValue val: DataRef(val.DataId, path + ".bind"); break;
                    case XrUiText t: Placeholders(t.Text, path + ".text"); break;
                    case XrUiStatus s: Placeholders(s.Text, path + ".text"); break;
                    case XrUiHint h: Placeholders(h.Text, path + ".text"); break;
                    case XrUiKitNode k:
                    {
                        if (k.Properties.TryGetValue("action", out object? a) && a is string id)
                        {
                            XrUiConfirm? c = Action(id, path + ".action");
                            Consequential(c, path + ".action");
                        }
                        if (k.Properties.TryGetValue("bind", out object? bd) && bd is string bind)
                            DataRef(bind.StartsWith("data:", StringComparison.Ordinal) ? bind.Substring(5) : bind, path + ".bind");
                        if (k.Fallback == null && !InstalledKit(k))
                        {
                            output.Add(new Finding(XrUiRules.Kit001, XrUiSeverity.Error, path,
                                $"\"{k.Type}\" needs the kit \"{k.Kit ?? "null"}\", which is not installed, and has no \"fallback\": add a core node as its fallback"));
                        }
                        break;
                    }
                }
            });
            for (int i = 0; i < doc.Voice.Count; i++)
            {
                string path = Index("voice", i) + ".action";
                XrUiConfirm? c = Action(doc.Voice[i].ActionId, path);
                Consequential(c, path);
            }
            if (consequential != null && !v.Audit)
            {
                Add(XrUiRules.Act003, consequential,
                    "the view has a consequential action and no audit sink is configured: configure an AuditSink, or show the action only in the app's own templates");
            }
        }

        private XrUiConfirm? Action(string id, string path)
        {
            XrUiConfirm? c = Registered(id);
            if (c == null)
            {
                string known = string.Join(", ", v.Actions.Keys.OrderBy(k => k, StringComparer.Ordinal).Take(12));
                output.Add(new Finding(XrUiRules.Act001, XrUiSeverity.Error, path, $"action \"{id}\" is not registered: use one of the app's actions ({known})"));
            }
            return c;
        }

        private void DataRef(string id, string path)
        {
            if (!HasData(id)) output.Add(new Finding(XrUiRules.Data001, XrUiSeverity.Error, path, $"data \"{id}\" is not in the app's data source"));
        }

        private void Placeholders(string text, string path)
        {
            var missing = new List<string>();
            foreach (string id in Placeholder.Matches(text).Select(m => m.Groups[1].Value).Distinct())
                if (!HasData(id)) missing.Add(id);
            if (missing.Count > 0)
            {
                output.Add(new Finding(XrUiRules.Data001, XrUiSeverity.Error, path,
                    "placeholder data not in the app's data source: " + string.Join(", ", missing.Select(m => "\"" + m + "\""))));
            }
        }

        // ---- Rules: what shows.

        private sealed record Card(string Path, string? SlotPath, XrUiSlot Slot, XrUiSizeDp Size);

        private void Rules()
        {
            List<Card> cards = Cards();
            double budgetH = limits.ViewBudgetHDeg;
            double budgetV = limits.ViewBudgetVDeg;

            if (cards.Count > limits.MaxCards)
            {
                Add(XrUiRules.Layout004, "root",
                    $"the view shows {cards.Count} cards and at most {limits.MaxCards} are allowed ({limits.Rule.Name}): merge or remove cards");
            }

            foreach (Card c in cards)
            {
                double w = XrUiMetrics.Deg(c.Size.Width);
                double h = XrUiMetrics.Deg(c.Size.Height);
                if (c.Slot == XrUiSlot.World && !limits.AllowWorld)
                    Add(XrUiRules.Layout003, c.SlotPath ?? c.Path, $"the \"world\" slot is not allowed here ({limits.Rule.Name}): use \"{limits.DefaultSlot.ToJson()}\"");
                double f = limits.Rule.LargePanelFraction;
                if (!limits.AllowFullscreen && w > f * budgetH && h > f * budgetV)
                {
                    Add(XrUiRules.Layout003, c.Path,
                        $"the card is a full-view panel (about {F(w)} x {F(h)} degrees, over {(int)(f * 100)}% of the " +
                        $"{F(budgetH)} x {F(budgetV)} degree budget), which is not allowed here: split it into small cards");
                }
                // A beside-anchor card goes in the below row when its entity is lost or it fits beside it on neither side.
                bool inBand = c.Slot == XrUiSlot.Below || c.Slot == XrUiSlot.Dock || c.Slot == XrUiSlot.BesideAnchor;
                if (inBand && On(XrUiRules.Layout002))
                {
                    double top = Math.Max(limits.BelowBandDeg.Start, limits.CentralKeepOutDeg);
                    double room = limits.BelowBandDeg.EndInclusive - top;
                    if (h > room)
                    {
                        bool beside = c.Slot == XrUiSlot.BesideAnchor;
                        string band = beside ? XrUiSlot.Below.ToJson() : c.Slot.ToJson();
                        Add(XrUiRules.Layout002, c.Path,
                            $"the card is about {F(h)} degrees tall and the \"{band}\" band has {F(room)}: " +
                            (beside ? "a \"beside-anchor\" card moves into that band when its entity is lost, so it must fit there too, and this one " : "it ") +
                            $"would reach into the {F(limits.CentralKeepOutDeg)} degree keep-out at the centre of view; shorten it");
                    }
                }
            }

            List<Card> inView = cards.Where(c => c.Slot != XrUiSlot.Hand && c.Slot != XrUiSlot.World).ToList();
            if (inView.Count > 0)
            {
                double sumW = 0;
                foreach (Card c in inView) sumW += c.Size.Width;
                double spanH = XrUiMetrics.Deg(sumW + XrUiMetrics.CardsGap * (inView.Count - 1));
                double spanV = XrUiMetrics.Deg(inView.Max(c => c.Size.Height));
                if (spanH > budgetH || spanV > budgetV)
                {
                    Add(XrUiRules.Layout001, "root",
                        $"the view spans about {F(spanH)} x {F(spanV)} degrees and the budget is " +
                        $"{F(budgetH)} x {F(budgetV)}: use fewer or narrower cards, shorter labels or fewer rows");
                }
            }

            if (v.SceneEntities && doc.Anchors.Count == 0 && cards.Any(c => c.Slot == XrUiSlot.Below || c.Slot == XrUiSlot.Dock))
            {
                Add(XrUiRules.Anchor001, "root",
                    "the scene has entities but the view has no anchor: its row is placed from the heading and may cover them; " +
                    "anchor the view to the entity it is about");
            }

            WalkShown(doc.Root, "root", null, 0, Node);
            Voice();

            if (limits.SeeThrough && v.LightFills)
            {
                Add(XrUiRules.See001, "",
                    "the theme draws light fills and the display is optical see-through, where light is the ink: use an additive theme");
            }
        }

        /// <summary>The cards that show, in order.</summary>
        private List<Card> Cards()
        {
            XrUiNode root = doc.Root;
            if (root is XrUiCard rc) return new List<Card> { CardOf(rc, "root") };
            var list = new List<Card>();
            for (int i = 0; i < root.Children.Count; i++)
            {
                XrUiNode child = root.Children[i];
                string path = Index("root.children", i);
                if (child is XrUiCard c) list.Add(CardOf(c, path));
                else if (ReferenceEquals(est.Shown(child), child)) { } // 3D content of an installed kit: not a card
                else if (child.Fallback is XrUiCard fc) list.Add(CardOf(fc, path + ".fallback"));
                else if (child.Fallback != null)
                {
                    XrUiSizeDp s = est.Size(child.Fallback);
                    list.Add(new Card(path + ".fallback", null, limits.DefaultSlot, new XrUiSizeDp(
                        Math.Max(XrUiMetrics.CardMinWidth, s.Width + 2 * XrUiMetrics.CardPadding), s.Height + 2 * XrUiMetrics.CardPadding)));
                }
            }
            return list;
        }

        private Card CardOf(XrUiCard c, string path) => new(path, c.Slot != null ? path + ".slot" : null, c.Slot ?? limits.DefaultSlot, est.Size(c));

        private void Node(XrUiNode n, string path, XrUiNode? parent, int index)
        {
            double minText = limits.MinTextArcmin;
            void TextSize(double sp, string field)
            {
                double arcmin = XrUiMetrics.Deg(sp * limits.FontScale) * 60;
                if (arcmin < minText)
                {
                    Add(XrUiRules.Text001, path + "." + field,
                        $"this text is about {F(arcmin)} arcminutes high and the smallest allowed is {F(minText)}; " +
                        "a description cannot set sizes, so the device and profile do not suit this role");
                }
            }
            switch (n)
            {
                case XrUiText t:
                    TextSize(Estimator.RoleSp(t.Role), "text");
                    Claim(t.Text, path + ".text");
                    break;
                case XrUiStatus s:
                    TextSize(XrUiMetrics.BodySp, "text");
                    Claim(s.Text, path + ".text");
                    break;
                case XrUiHint h:
                    TextSize(XrUiMetrics.CaptionSp, "text");
                    Claim(h.Text, path + ".text");
                    break;
                case XrUiValue val:
                    TextSize(XrUiMetrics.CaptionSp, "label");
                    Claim(val.Label, path + ".label");
                    break;
                case XrUiIcon icon:
                    if (icon.Label != null) Claim(icon.Label, path + ".label");
                    break;
                case XrUiButton or XrUiToggle:
                {
                    string label = n is XrUiButton b ? b.Label : ((XrUiToggle)n).Label;
                    string action = n is XrUiButton b2 ? b2.ActionId : ((XrUiToggle)n).ActionId;
                    TextSize(n is XrUiButton ? XrUiMetrics.ButtonLabelSp : XrUiMetrics.BodySp, "label");
                    Claim(label, path + ".label");
                    phrases.Add((label, action, path + ".label"));
                    double deg = XrUiMetrics.Deg(est.TargetDp(n));
                    if (deg < limits.MinTargetDeg)
                        Add(XrUiRules.Tgt001, path, $"the target is about {F(deg)} degrees and the smallest allowed is {F(limits.MinTargetDeg)}");
                    break;
                }
            }
            // Gap to the previous shown sibling, when both hold targets.
            if (parent != null && index > 0 && On(XrUiRules.Tgt002) && est.HoldsTarget(n))
            {
                XrUiNode? prev = PreviousShown(parent, index);
                if (prev != null && est.HoldsTarget(prev))
                {
                    double gap = XrUiMetrics.Deg(parent is XrUiList ? XrUiMetrics.ListGap : XrUiMetrics.TargetGap);
                    if (gap < limits.MinTargetGapDeg)
                    {
                        Add(XrUiRules.Tgt002, path,
                            $"the gap to the previous target is about {F(gap)} degrees and the smallest allowed is " +
                            $"{F(limits.MinTargetGapDeg)}: put the buttons in a row or a card instead of a list");
                    }
                }
            }
        }

        private XrUiNode? PreviousShown(XrUiNode parent, int index)
        {
            for (int i = index - 1; i >= 0; i--)
                if (est.Shown(parent.Children[i]) is { } s) return s;
            return null;
        }

        private void Voice()
        {
            for (int i = 0; i < doc.Voice.Count; i++)
            {
                XrUiVoiceAlias a = doc.Voice[i];
                phrases.Add((a.Phrase, a.ActionId, Index("voice", i) + ".phrase"));
                Claim(a.Phrase, Index("voice", i) + ".phrase");
            }
            if (!On(XrUiRules.Voice001)) return;
            string[] folded = phrases.Select(p => Fold(p.Phrase)).ToArray();
            for (int j = 0; j < phrases.Count; j++)
            {
                for (int i = 0; i < j; i++)
                {
                    if (phrases[i].Action == phrases[j].Action) continue;
                    int d = Distance(folded[i], folded[j]);
                    if (d == 0 || (d == 1 && TooClose(folded[i], folded[j])))
                    {
                        Add(XrUiRules.Voice001, phrases[j].Path,
                            $"\"{phrases[j].Phrase}\" {(d == 0 ? "is the same phrase as" : "is one letter from")} \"{phrases[i].Phrase}\" " +
                            $"({phrases[i].Path}), for another action; labels are voice phrases: make them clearly different");
                        break;
                    }
                }
            }
        }

        private void Claim(string s, string path)
        {
            if (!On(XrUiRules.Claim001)) return;
            bool hit = s.Contains('±') || Word.Matches(s).Any(w =>
            {
                string l = w.Value.ToLowerInvariant();
                return Claims.Any(c => l.StartsWith(c, StringComparison.Ordinal));
            });
            if (hit)
            {
                Add(XrUiRules.Claim001, path,
                    "the text sounds like a measurement or precision claim; overlays are approximate: say what is shown, not how exact it is");
            }
        }
    }
}
