// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.Linq;
using System.Text;

namespace DataMesh.Xr.Spec;

/// <summary>
/// The validator's rule IDs (docs/spec/validation.md, "Rules"). The rule set is closed: a rule profile sets the level
/// of the configurable rules and the parameters they read, but cannot add a rule.
/// </summary>
public static class XrUiRules
{
    /// <summary>Not a description of the format: JSON, the <c>schema</c> name, or the model (fields, values, nodes, references).</summary>
    public const string Schema001 = "V-SCHEMA-001";

    /// <summary>Another major version of the format.</summary>
    public const string Schema002 = "V-SCHEMA-002";

    /// <summary>Over the size, depth or node limit.</summary>
    public const string Schema003 = "V-SCHEMA-003";

    /// <summary>A string over the text limit.</summary>
    public const string Schema004 = "V-SCHEMA-004";

    /// <summary>A kit node whose kit is not installed, without a fallback.</summary>
    public const string Kit001 = "V-KIT-001";

    /// <summary>An action that is not registered.</summary>
    public const string Act001 = "V-ACT-001";

    /// <summary>A confirmation weaker than the action's registered level.</summary>
    public const string Act002 = "V-ACT-002";

    /// <summary>A consequential action while no audit sink is configured.</summary>
    public const string Act003 = "V-ACT-003";

    /// <summary>
    /// A button whose action needs a confirmation and has no registered name: the wearer would confirm it by the
    /// description's label alone.
    /// </summary>
    public const string Act004 = "V-ACT-004";

    /// <summary>A data ID the data source does not have.</summary>
    public const string Data001 = "V-DATA-001";

    /// <summary>Two voice phrases of one view that are the same or too close.</summary>
    public const string Voice001 = "V-VOICE-001";

    /// <summary>The view spans more than the view budget.</summary>
    public const string Layout001 = "V-LAYOUT-001";

    /// <summary>A card that would reach into the central keep-out.</summary>
    public const string Layout002 = "V-LAYOUT-002";

    /// <summary>A full-view panel, or the <c>world</c> slot, where the limits do not allow it.</summary>
    public const string Layout003 = "V-LAYOUT-003";

    /// <summary>More cards than the limits allow.</summary>
    public const string Layout004 = "V-LAYOUT-004";

    /// <summary>Text smaller than the smallest text.</summary>
    public const string Text001 = "V-TEXT-001";

    /// <summary>A target smaller than the smallest target.</summary>
    public const string Tgt001 = "V-TGT-001";

    /// <summary>Two targets closer than the smallest gap.</summary>
    public const string Tgt002 = "V-TGT-002";

    /// <summary>Light fills on an optical see-through display.</summary>
    public const string See001 = "V-SEE-001";

    /// <summary>Text that sounds like a measurement or precision claim (a heuristic reminder, never a safety guarantee).</summary>
    public const string Claim001 = "V-CLAIM-001";

    /// <summary>
    /// The scene has entities and the view has no anchor: its row is placed from the heading and may cover them (a
    /// reminder to anchor the view to the entity it is about; never an error).
    /// </summary>
    public const string Anchor001 = "V-ANCHOR-001";

    /// <summary>The rules that are always errors: structure, references and confirmation. A rule profile cannot change them.</summary>
    public static IReadOnlyList<string> Fixed { get; } =
        Array.AsReadOnly(new[] { Schema001, Schema002, Schema003, Schema004, Kit001, Act001, Act002, Data001 });

    /// <summary>The rules a rule profile sets the level of, in a fixed order.</summary>
    public static IReadOnlyList<string> Configurable { get; } =
        Array.AsReadOnly(new[] { Act003, Voice001, Layout001, Layout002, Layout003, Layout004, Text001, Tgt001, Tgt002, See001, Claim001, Act004, Anchor001 });

    /// <summary>Every rule, in a fixed order.</summary>
    public static IReadOnlyList<string> All { get; } = Array.AsReadOnly(Fixed.Concat(Configurable).ToArray());
}

/// <summary>How a rule profile treats a configurable rule.</summary>
public enum RuleLevel
{
    /// <summary>A finding refuses the view (<c>error</c>).</summary>
    Error,

    /// <summary>A finding is logged; the view is shown (<c>warning</c>).</summary>
    Warning,

    /// <summary>The rule is not checked (<c>off</c>).</summary>
    Off,
}

/// <summary>The JSON values of <see cref="RuleLevel"/>.</summary>
public static class RuleLevels
{
    internal static readonly string[] Json = { "error", "warning", "off" };

    /// <summary>The value in a rule profile's JSON, for example <c>warning</c>.</summary>
    public static string ToJson(this RuleLevel level) => Json[(int)level];
}

/// <summary>
/// A rule profile: the policy a view is validated against (docs/spec/validation.md, "Rule profiles"). Plain data; the
/// built-in ones are in <see cref="RuleProfiles"/>, and an app may define its own as JSON (<see cref="FromJson"/>)
/// that <c>extends</c> another and overrides parameters and levels. <see cref="LayoutLimits.Of"/> intersects it with a
/// <see cref="DeviceProfile"/>. Angles are degrees unless the name says arcminutes; distances are metres.
/// </summary>
public sealed class RuleProfile : IEquatable<RuleProfile>
{
    private readonly IReadOnlyDictionary<string, RuleLevel> levels;

    internal RuleProfile(string id, int version, string? extends, double viewBudgetHDeg, double viewBudgetVDeg, int maxCards,
        double minTargetDeg, double minTargetGapDeg, double minTextArcmin, double minStrokeArcmin, DoubleRange panelDistanceM,
        double nearReachM, double centralKeepOutDeg, DoubleRange belowBandDeg, double largePanelFraction, XrUiSlot defaultSlot,
        bool allowFullscreen, bool allowOpaque, bool allowWorld, XrUiConfirm consequentialConfirm, IReadOnlyDictionary<string, RuleLevel> levels)
    {
        Id = id;
        Version = version;
        Extends = extends;
        ViewBudgetHDeg = viewBudgetHDeg;
        ViewBudgetVDeg = viewBudgetVDeg;
        MaxCards = maxCards;
        MinTargetDeg = minTargetDeg;
        MinTargetGapDeg = minTargetGapDeg;
        MinTextArcmin = minTextArcmin;
        MinStrokeArcmin = minStrokeArcmin;
        PanelDistanceM = panelDistanceM;
        NearReachM = nearReachM;
        CentralKeepOutDeg = centralKeepOutDeg;
        BelowBandDeg = belowBandDeg;
        LargePanelFraction = largePanelFraction;
        DefaultSlot = defaultSlot;
        AllowFullscreen = allowFullscreen;
        AllowOpaque = allowOpaque;
        AllowWorld = allowWorld;
        ConsequentialConfirm = consequentialConfirm;
        this.levels = levels;
    }

    /// <summary>The profile's name without the version, for example <c>IndustrialGlasses</c>.</summary>
    public string Id { get; }

    /// <summary>The profile's version.</summary>
    public int Version { get; }

    /// <summary>The <see cref="Name"/> of the profile this one was derived from, or null.</summary>
    public string? Extends { get; }

    /// <summary>The widest one view may span (an upper limit).</summary>
    public double ViewBudgetHDeg { get; }

    /// <summary>The tallest one view may span (an upper limit).</summary>
    public double ViewBudgetVDeg { get; }

    /// <summary>The most cards one view may show (an upper limit).</summary>
    public int MaxCards { get; }

    /// <summary>The smallest target (a lower limit).</summary>
    public double MinTargetDeg { get; }

    /// <summary>The smallest gap between two targets (a lower limit).</summary>
    public double MinTargetGapDeg { get; }

    /// <summary>The smallest text, em height (a lower limit).</summary>
    public double MinTextArcmin { get; }

    /// <summary>The thinnest stroke (a lower limit).</summary>
    public double MinStrokeArcmin { get; }

    /// <summary>The distances panels may be at (a range).</summary>
    public DoubleRange PanelDistanceM { get; }

    /// <summary>The farthest comfortable reach (an upper limit).</summary>
    public double NearReachM { get; }

    /// <summary>The radius of the keep-out around the centre of view that cards must not cover.</summary>
    public double CentralKeepOutDeg { get; }

    /// <summary>The band of the <c>below</c> slot, degrees below the centre of view.</summary>
    public DoubleRange BelowBandDeg { get; }

    /// <summary>
    /// A card wider than this fraction of the horizontal budget and taller than this fraction of the vertical budget is
    /// a full-view panel.
    /// </summary>
    public double LargePanelFraction { get; }

    /// <summary>Where a card without a slot goes.</summary>
    public XrUiSlot DefaultSlot { get; }

    /// <summary>Whether full-view panels are allowed (a switch).</summary>
    public bool AllowFullscreen { get; }

    /// <summary>Whether opaque backgrounds are allowed (a switch).</summary>
    public bool AllowOpaque { get; }

    /// <summary>Whether the <c>world</c> slot (UI in the scene) is allowed (a switch).</summary>
    public bool AllowWorld { get; }

    /// <summary>
    /// The least confirmation a consequential action (registered as anything but <see cref="XrUiConfirm.None"/>) gets:
    /// the renderer raises it to this level.
    /// </summary>
    public XrUiConfirm ConsequentialConfirm { get; }

    /// <summary><c>id@version</c>, for example <c>IndustrialGlasses@1</c>.</summary>
    public string Name => $"{Id}@{Version}";

    /// <summary>The level of <paramref name="rule"/> (an <see cref="XrUiRules"/> ID): <see cref="RuleLevel.Error"/> for the fixed rules.</summary>
    public RuleLevel LevelOf(string rule)
    {
        if (!XrUiRules.All.Contains(rule)) throw new ArgumentException($"unknown rule {rule}");
        return levels.TryGetValue(rule, out RuleLevel l) ? l : RuleLevel.Error;
    }

    /// <summary>This profile as JSON, every parameter and level written out (docs/spec/validation.md, "Rule profiles").</summary>
    public string ToJson() => RuleProfileJson.Write(this);

    /// <summary>
    /// Reads a rule profile from JSON. <c>extends</c> names a profile in <paramref name="bases"/> (by default the
    /// built-in ones), whose values the profile starts from; without <c>extends</c> every parameter is required. Throws
    /// <see cref="ArgumentException"/> with a message for invalid JSON, unknown keys or rules, values out of range, a
    /// fixed rule, <c>V-CLAIM-001</c> as an error, or the name of a built-in profile.
    /// </summary>
    public static RuleProfile FromJson(string text, IEnumerable<RuleProfile>? bases = null) => RuleProfileJson.Read(text, bases ?? RuleProfiles.All);

    /// <inheritdoc/>
    public bool Equals(RuleProfile? other) => other != null && other.ToJson() == ToJson();

    /// <inheritdoc/>
    public override bool Equals(object? obj) => obj is RuleProfile other && Equals(other);

    /// <inheritdoc/>
    public override int GetHashCode() => StringComparer.Ordinal.GetHashCode(ToJson());

    /// <inheritdoc/>
    public override string ToString() => Name;
}

/// <summary>The built-in rule profiles. They are never relaxed: a looser policy is a custom profile with its own name.</summary>
public static class RuleProfiles
{
    private static IReadOnlyDictionary<string, RuleLevel> Levels(params (string Rule, RuleLevel Level)[] overrides)
    {
        var d = new Dictionary<string, RuleLevel>(StringComparer.Ordinal);
        foreach (string r in XrUiRules.Configurable) d[r] = RuleLevel.Error;
        foreach ((string rule, RuleLevel level) in overrides) d[rule] = level;
        return new ReadOnlyDictionary<string, RuleLevel>(d);
    }

    /// <summary>
    /// <c>IndustrialGlasses@1</c>: work on optical see-through glasses. No full-view panels, opaque backgrounds or
    /// <c>world</c> slot; a 10 degree keep-out at the centre of view; cards go <c>below</c> (10 to 30 degrees below the
    /// centre); at most 2 cards; consequential actions are held to confirm and need an audit sink and a registered
    /// name. Every rule is an error except <c>V-CLAIM-001</c> and <c>V-ANCHOR-001</c>, warnings.
    /// </summary>
    public static readonly RuleProfile IndustrialGlasses = new(
        "IndustrialGlasses", 1, null,
        viewBudgetHDeg: 60.0, viewBudgetVDeg: 35.0, maxCards: 2,
        minTargetDeg: 2.0, minTargetGapDeg: 0.5, minTextArcmin: 30.0, minStrokeArcmin: 2.0,
        panelDistanceM: new DoubleRange(0.6, 2.5), nearReachM: 0.65,
        centralKeepOutDeg: 10.0, belowBandDeg: new DoubleRange(10.0, 30.0), largePanelFraction: 0.5,
        defaultSlot: XrUiSlot.Below,
        allowFullscreen: false, allowOpaque: false, allowWorld: false,
        consequentialConfirm: XrUiConfirm.Hold,
        levels: Levels((XrUiRules.Claim001, RuleLevel.Warning), (XrUiRules.Anchor001, RuleLevel.Warning)));

    /// <summary>
    /// <c>ImmersiveVR@1</c>: headsets and immersive apps. Full-view panels, opaque backgrounds and the <c>world</c> slot
    /// are allowed (on an optical see-through device the intersection turns full-view panels and opaque backgrounds
    /// off); at most 6 cards; consequential actions are at least confirmed; an audit sink and a registered name are
    /// optional (<c>V-ACT-003</c> and <c>V-ACT-004</c> warnings). The keep-out rule <c>V-LAYOUT-002</c> is off and the target gap rule <c>V-TGT-002</c> a warning.
    /// </summary>
    public static readonly RuleProfile ImmersiveVR = new(
        "ImmersiveVR", 1, null,
        viewBudgetHDeg: 100.0, viewBudgetVDeg: 80.0, maxCards: 6,
        minTargetDeg: 1.5, minTargetGapDeg: 0.25, minTextArcmin: 24.0, minStrokeArcmin: 1.5,
        panelDistanceM: new DoubleRange(0.5, 3.0), nearReachM: 0.7,
        centralKeepOutDeg: 10.0, belowBandDeg: new DoubleRange(10.0, 30.0), largePanelFraction: 0.5,
        defaultSlot: XrUiSlot.Below,
        allowFullscreen: true, allowOpaque: true, allowWorld: true,
        consequentialConfirm: XrUiConfirm.Confirm,
        levels: Levels(
            (XrUiRules.Act003, RuleLevel.Warning),
            (XrUiRules.Act004, RuleLevel.Warning),
            (XrUiRules.Layout002, RuleLevel.Off),
            (XrUiRules.Tgt002, RuleLevel.Warning),
            (XrUiRules.Claim001, RuleLevel.Warning),
            (XrUiRules.Anchor001, RuleLevel.Warning)));

    /// <summary>
    /// <c>MixedRealityGame@1</c>: games that mix the scene with the room (video passthrough). UI in the scene (the
    /// <c>world</c> slot) and opaque backgrounds are allowed, full-view panels are not, and cards in the view keep out of
    /// the 10 degree keep-out at the centre of view (<c>V-LAYOUT-002</c> an error), so the player can see the way; at
    /// most 4 cards; consequential actions are at least confirmed; an audit sink is optional (<c>V-ACT-003</c> a
    /// warning). Its comfort values are those of <see cref="ImmersiveVR"/>.
    /// </summary>
    public static readonly RuleProfile MixedRealityGame = MixedRealityGameProfile.Create();

    /// <summary>Every built-in profile.</summary>
    public static IReadOnlyList<RuleProfile> All { get; } = Array.AsReadOnly(new[] { IndustrialGlasses, ImmersiveVR, MixedRealityGame });

    /// <summary>The built-in profile named <paramref name="name"/> (<c>id@version</c>), or null.</summary>
    public static RuleProfile? ByName(string name) => All.FirstOrDefault(p => p.Name == name);
}

/// <summary>The JSON form of rule profiles, <c>datamesh-xr-rules/1.0</c>.</summary>
internal static class RuleProfileJson
{
    public const string Schema = "datamesh-xr-rules/1.0";

    private static readonly HashSet<string> Keys = new(StringComparer.Ordinal)
    {
        "schema", "id", "version", "extends", "viewBudgetHDeg", "viewBudgetVDeg", "maxCards", "minTargetDeg",
        "minTargetGapDeg", "minTextArcmin", "minStrokeArcmin", "panelDistanceM", "nearReachM", "centralKeepOutDeg",
        "belowBandDeg", "largePanelFraction", "defaultSlot", "allowFullscreen", "allowOpaque", "allowWorld",
        "consequentialConfirm", "rules",
    };

    public static string Write(RuleProfile p)
    {
        var m = new OrderedDictionary<string, object?>(StringComparer.Ordinal)
        {
            ["schema"] = Schema,
            ["id"] = p.Id,
            ["version"] = (double)p.Version,
        };
        if (p.Extends != null) m["extends"] = p.Extends;
        m["viewBudgetHDeg"] = p.ViewBudgetHDeg;
        m["viewBudgetVDeg"] = p.ViewBudgetVDeg;
        m["maxCards"] = (double)p.MaxCards;
        m["minTargetDeg"] = p.MinTargetDeg;
        m["minTargetGapDeg"] = p.MinTargetGapDeg;
        m["minTextArcmin"] = p.MinTextArcmin;
        m["minStrokeArcmin"] = p.MinStrokeArcmin;
        m["panelDistanceM"] = new object?[] { p.PanelDistanceM.Start, p.PanelDistanceM.EndInclusive };
        m["nearReachM"] = p.NearReachM;
        m["centralKeepOutDeg"] = p.CentralKeepOutDeg;
        m["belowBandDeg"] = new object?[] { p.BelowBandDeg.Start, p.BelowBandDeg.EndInclusive };
        m["largePanelFraction"] = p.LargePanelFraction;
        m["defaultSlot"] = p.DefaultSlot.ToJson();
        m["allowFullscreen"] = p.AllowFullscreen;
        m["allowOpaque"] = p.AllowOpaque;
        m["allowWorld"] = p.AllowWorld;
        m["consequentialConfirm"] = p.ConsequentialConfirm.ToJson();
        var rules = new OrderedDictionary<string, object?>(StringComparer.Ordinal);
        foreach (string r in XrUiRules.Configurable) rules[r] = p.LevelOf(r).ToJson();
        m["rules"] = new ReadOnlyDictionary<string, object?>(rules);
        var b = new StringBuilder();
        StrictJson.Write(b, new ReadOnlyDictionary<string, object?>(m));
        return b.ToString();
    }

    private static bool IsId(string s)
    {
        if (s.Length < 1 || s.Length > 64 || !char.IsAsciiLetter(s[0])) return false;
        for (int k = 1; k < s.Length; k++)
            if (!char.IsAsciiLetterOrDigit(s[k])) return false;
        return true;
    }

    public static RuleProfile Read(string text, IEnumerable<RuleProfile> bases)
    {
        object? json;
        try
        {
            json = StrictJson.Read(text, 8).Value;
        }
        catch (JsonError e)
        {
            throw new ArgumentException($"rule profile: {e.Message} at {e.Line}:{e.Column}");
        }
        if (json is not IReadOnlyDictionary<string, object?> o) throw Bad("not a JSON object");
        foreach (string k in o.Keys)
            if (!Keys.Contains(k)) throw Bad($"unknown key \"{k}\"");
        if (Get(o, "schema") is not string schema || schema != Schema) throw Bad($"\"schema\" must be \"{Schema}\"");
        if (Get(o, "id") is not string id) throw Bad("\"id\" must be a string");
        if (!IsId(id)) throw Bad("\"id\" must be a letter, then letters and digits (at most 64)");
        if (RuleProfiles.All.Any(p => p.Id == id)) throw Bad($"\"{id}\" is a built-in profile; a custom profile needs its own name");
        int version = Int(o, "version") ?? throw Bad("\"version\" is required");
        if (version < 1) throw Bad("\"version\" must be 1 or more");
        object? ext = Get(o, "extends");
        string? extendsName = ext == null ? null : ext as string ?? throw Bad("\"extends\" must be a string");
        RuleProfile? b = extendsName == null ? null : bases.FirstOrDefault(p => p.Name == extendsName) ?? throw Bad($"\"extends\": no profile named \"{extendsName}\"");

        T Need<T>(string key, Func<IReadOnlyDictionary<string, object?>, string, T?> read, Func<RuleProfile, T> fromBase) where T : struct =>
            read(o, key) ?? (b != null ? fromBase(b) : throw Bad($"\"{key}\" is required without \"extends\""));

        var levels = new Dictionary<string, RuleLevel>(StringComparer.Ordinal);
        if (b != null)
            foreach (string r in XrUiRules.Configurable) levels[r] = b.LevelOf(r);
        object? rulesValue = Get(o, "rules");
        IReadOnlyDictionary<string, object?> rules = rulesValue == null
            ? new Dictionary<string, object?>()
            : rulesValue as IReadOnlyDictionary<string, object?> ?? throw Bad("\"rules\" must be an object");
        foreach (KeyValuePair<string, object?> kv in rules)
        {
            string rule = kv.Key;
            if (XrUiRules.Fixed.Contains(rule)) throw Bad($"\"rules\": {rule} is always an error and cannot be changed");
            if (!XrUiRules.Configurable.Contains(rule)) throw Bad($"\"rules\": unknown rule \"{rule}\"; the rule set is closed");
            int li = kv.Value is string lv ? Array.IndexOf(RuleLevels.Json, lv) : -1;
            if (li < 0) throw Bad($"\"rules\".{rule} must be error, warning or off");
            var level = (RuleLevel)li;
            if (rule == XrUiRules.Claim001 && level == RuleLevel.Error) throw Bad($"\"rules\": {XrUiRules.Claim001} is a heuristic: warning or off");
            if (rule == XrUiRules.Anchor001 && level == RuleLevel.Error) throw Bad($"\"rules\": {XrUiRules.Anchor001} is a reminder: warning or off");
            levels[rule] = level;
        }
        // V-ACT-004 came after the profile format: a profile without "extends" that leaves it out gets an error.
        if (!levels.ContainsKey(XrUiRules.Act004)) levels[XrUiRules.Act004] = RuleLevel.Error;
        // So did V-ANCHOR-001, which is never an error: a warning.
        if (!levels.ContainsKey(XrUiRules.Anchor001)) levels[XrUiRules.Anchor001] = RuleLevel.Warning;
        foreach (string r in XrUiRules.Configurable)
            if (!levels.ContainsKey(r)) throw Bad($"\"rules\".{r} is required without \"extends\"");

        double viewBudgetHDeg = Need("viewBudgetHDeg", Positive, p => p.ViewBudgetHDeg);
        double viewBudgetVDeg = Need("viewBudgetVDeg", Positive, p => p.ViewBudgetVDeg);
        int maxCards = Need("maxCards", Int, p => p.MaxCards);
        double minTargetDeg = Need("minTargetDeg", Positive, p => p.MinTargetDeg);
        double minTargetGapDeg = Need("minTargetGapDeg", NotNegative, p => p.MinTargetGapDeg);
        double minTextArcmin = Need("minTextArcmin", Positive, p => p.MinTextArcmin);
        double minStrokeArcmin = Need("minStrokeArcmin", Positive, p => p.MinStrokeArcmin);
        DoubleRange panelDistanceM = Need("panelDistanceM", Range, p => p.PanelDistanceM);
        double nearReachM = Need("nearReachM", Positive, p => p.NearReachM);
        double centralKeepOutDeg = Need("centralKeepOutDeg", NotNegative, p => p.CentralKeepOutDeg);
        DoubleRange belowBandDeg = Need("belowBandDeg", Range, p => p.BelowBandDeg);
        double largePanelFraction = Need("largePanelFraction", Positive, p => p.LargePanelFraction);
        XrUiSlot defaultSlot = Need("defaultSlot", (m, k) => EnumValue<XrUiSlot>(m, k, XrUiEnums.SlotJson), p => p.DefaultSlot);
        bool allowFullscreen = Need("allowFullscreen", Bool, p => p.AllowFullscreen);
        bool allowOpaque = Need("allowOpaque", Bool, p => p.AllowOpaque);
        bool allowWorld = Need("allowWorld", Bool, p => p.AllowWorld);
        XrUiConfirm consequentialConfirm = Need("consequentialConfirm", (m, k) => EnumValue<XrUiConfirm>(m, k, XrUiEnums.ConfirmJson), p => p.ConsequentialConfirm);

        var profile = new RuleProfile(id, version, extendsName, viewBudgetHDeg, viewBudgetVDeg, maxCards, minTargetDeg, minTargetGapDeg,
            minTextArcmin, minStrokeArcmin, panelDistanceM, nearReachM, centralKeepOutDeg, belowBandDeg, largePanelFraction, defaultSlot,
            allowFullscreen, allowOpaque, allowWorld, consequentialConfirm, new ReadOnlyDictionary<string, RuleLevel>(levels));
        if (profile.MaxCards < 1) throw Bad("\"maxCards\" must be 1 or more");
        if (profile.LargePanelFraction > 1.0) throw Bad("\"largePanelFraction\" must be at most 1");
        if (profile.ConsequentialConfirm == XrUiConfirm.None) throw Bad("\"consequentialConfirm\" must be confirm or hold");
        if (profile.DefaultSlot == XrUiSlot.BesideAnchor) throw Bad("\"defaultSlot\" cannot be beside-anchor: a card there names its anchor");
        return profile;
    }

    private static ArgumentException Bad(string message) => new("rule profile: " + message);

    /// <summary>The value at <paramref name="key"/>; null when absent or JSON null (as Kotlin's <c>map[key]</c>).</summary>
    private static object? Get(IReadOnlyDictionary<string, object?> o, string key) => o.TryGetValue(key, out object? v) ? v : null;

    private static double? Number(IReadOnlyDictionary<string, object?> o, string key)
    {
        object? v = Get(o, key);
        if (v == null) return null;
        return v is double d ? d : throw Bad($"\"{key}\" must be a number");
    }

    private static double? Positive(IReadOnlyDictionary<string, object?> o, string key)
    {
        double? d = Number(o, key);
        if (d != null && !(d.Value > 0.0)) throw Bad($"\"{key}\" must be positive");
        return d;
    }

    private static double? NotNegative(IReadOnlyDictionary<string, object?> o, string key)
    {
        double? d = Number(o, key);
        if (d != null && d.Value < 0.0) throw Bad($"\"{key}\" must not be negative");
        return d;
    }

    private static int? Int(IReadOnlyDictionary<string, object?> o, string key)
    {
        double? d = Number(o, key);
        if (d == null) return null;
        if (d.Value != Math.Floor(d.Value) || d.Value > 1_000_000) throw Bad($"\"{key}\" must be a whole number");
        // Kotlin's Double.toInt(): saturating.
        return d.Value <= int.MinValue ? int.MinValue : (int)d.Value;
    }

    private static bool? Bool(IReadOnlyDictionary<string, object?> o, string key)
    {
        object? v = Get(o, key);
        if (v == null) return null;
        return v is bool b ? b : throw Bad($"\"{key}\" must be true or false");
    }

    private static DoubleRange? Range(IReadOnlyDictionary<string, object?> o, string key)
    {
        object? v = Get(o, key);
        if (v == null) return null;
        if (v is not IReadOnlyList<object?> l) throw Bad($"\"{key}\" must be [min, max]");
        double? a = l.Count > 0 ? l[0] as double? : null;
        double? b = l.Count > 1 ? l[1] as double? : null;
        if (l.Count != 2 || a == null || b == null || a.Value < 0.0 || a.Value > b.Value) throw Bad($"\"{key}\" must be [min, max] with 0 <= min <= max");
        return new DoubleRange(a.Value, b.Value);
    }

    private static T? EnumValue<T>(IReadOnlyDictionary<string, object?> o, string key, string[] json) where T : struct, Enum
    {
        object? v = Get(o, key);
        if (v == null) return null;
        int k = v is string s ? Array.IndexOf(json, s) : -1;
        if (k < 0) throw Bad($"\"{key}\": not one of {string.Join(", ", json)}");
        return (T)Enum.ToObject(typeof(T), k);
    }
}
