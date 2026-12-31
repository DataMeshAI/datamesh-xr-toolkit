// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;
using System.Text;
using System.Text.RegularExpressions;

namespace DataMesh.Xr.Spec;

// Agent tool schemas (docs/spec/agent-tools.md), the port of the Kotlin toolkit-spec's XrToolSchema: what a program
// that generates views needs to know about one app on one device (the nodes, the registered actions, the effective
// limits), as plain JSON Schema, and a validate_ui tool that runs the validator. No model, SDK or vendor tool-call
// format: an app maps the plain definitions to whatever it uses. For the same inputs the export is the Kotlin text,
// byte for byte.

/// <summary>
/// One registered action, as a program that generates views sees it: plain data, so the spec needs no renderer. An app
/// builds these from its action registry.
/// </summary>
public sealed class XrToolAction
{
    private static readonly Regex IdPattern = new(@"\A[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}\z", RegexOptions.CultureInvariant);

    /// <summary>An action.</summary>
    /// <param name="id">The action ID (<c>[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}</c>).</param>
    /// <param name="consequence">Its registered consequence.</param>
    /// <param name="description">What it does, in a sentence for the model; plain text, at most 200 characters.</param>
    /// <exception cref="ArgumentException">The ID is not an action ID, or the description is blank or too long.</exception>
    public XrToolAction(string id, XrUiConfirm consequence, string description)
    {
        if (!IdPattern.IsMatch(id)) throw new ArgumentException($"\"{id}\" is not an action ID: [A-Za-z0-9][A-Za-z0-9._:/-]{{0,127}}");
        if (description.All(StrictJson.IsKotlinWhitespace) || StrictJson.CodePointCount(description, 0, description.Length) > XrUiFormat.MaxText)
            throw new ArgumentException($"action \"{id}\": the description must be non-blank and at most {XrUiFormat.MaxText} characters");
        Id = id;
        Consequence = consequence;
        Description = description;
    }

    /// <summary>An action with the wearer-facing <paramref name="name"/> the app registered for it (<c>XrAction.Name</c>).</summary>
    /// <param name="id">The action ID.</param>
    /// <param name="consequence">Its registered consequence.</param>
    /// <param name="description">What it does, in a sentence for the model.</param>
    /// <param name="name">What the wearer confirms: one line, at most 64 characters.</param>
    /// <exception cref="ArgumentException">The ID, description or name is not valid.</exception>
    public XrToolAction(string id, XrUiConfirm consequence, string description, string name) : this(id, consequence, description)
    {
        if (string.IsNullOrWhiteSpace(name) || name.EnumerateRunes().Count() > 64 || name.Any(char.IsControl))
            throw new ArgumentException($"action \"{id}\": the name must be one non-blank line of at most 64 characters");
        Name = name;
    }

    /// <summary>
    /// The wearer-facing name the app registered for it, or null. A button for an action that needs a confirmation
    /// shows this name beside it and in its confirmation prompts, so the model can label the button to match it.
    /// </summary>
    public string? Name { get; }

    /// <summary>The action ID.</summary>
    public string Id { get; }

    /// <summary>Its registered consequence.</summary>
    public XrUiConfirm Consequence { get; }

    /// <summary>What it does, in a sentence for the model.</summary>
    public string Description { get; }

    /// <inheritdoc/>
    public override string ToString() => $"XrToolAction({Id}, {Consequence.ToJson().ToUpperInvariant()})";
}

/// <summary>
/// One node of a kit, for the catalog: the extension point by which a kit tells a program that generates views about
/// its nodes.
/// </summary>
public sealed class XrToolKitNode
{
    private static readonly Regex TypePattern = new(@"\A[a-z][a-z0-9-]{0,31}\.[a-z][A-Za-z0-9]{0,31}\z", RegexOptions.CultureInvariant);

    /// <summary>A kit node.</summary>
    /// <param name="type">The node type, <c>&lt;kit&gt;.&lt;node&gt;</c> (for example <c>industrial.trend</c>), with the kit's name.</param>
    /// <param name="description">What it shows, in a sentence for the model.</param>
    /// <param name="schema">
    /// A JSON Schema object (draft 2020-12, as JSON text) for the node's own properties, for example
    /// <c>{"properties": {"window": {"type": "string"}}, "required": ["window"]}</c>. It is applied together with the
    /// format's rules for kit nodes (<c>type</c>, <c>bind</c>, <c>action</c>, <c>fallback</c>), so it need not repeat them.
    /// It must be self-contained (no <c>$ref</c>) and must not set <c>additionalProperties: false</c>. <c>{}</c> allows
    /// any properties.
    /// </param>
    /// <exception cref="ArgumentException">The type, description or schema is not one.</exception>
    public XrToolKitNode(string type, string description, string schema = "{}")
    {
        if (!TypePattern.IsMatch(type)) throw new ArgumentException($"\"{type}\" is not a kit node type: <kit>.<node>");
        if (description.All(StrictJson.IsKotlinWhitespace)) throw new ArgumentException($"{type}: the description is blank");
        object? v;
        try
        {
            v = StrictJson.Read(schema, XrUiFormat.MaxNesting).Value;
        }
        catch (JsonError e)
        {
            throw new ArgumentException($"{type}: the schema is not JSON: {e.Message}");
        }
        if (v is not IReadOnlyDictionary<string, object?> map) throw new ArgumentException($"{type}: the schema must be a JSON object");
        if (schema.Contains("\"$ref\"", StringComparison.Ordinal)) throw new ArgumentException($"{type}: the schema must be self-contained (no $ref)");
        Type = type;
        Description = description;
        Schema = schema;
        SchemaMap = map;
    }

    /// <summary>The node type, <c>&lt;kit&gt;.&lt;node&gt;</c>.</summary>
    public string Type { get; }

    /// <summary>What it shows, in a sentence for the model.</summary>
    public string Description { get; }

    /// <summary>The JSON Schema of the node's own properties, as JSON text.</summary>
    public string Schema { get; }

    internal IReadOnlyDictionary<string, object?> SchemaMap { get; }

    /// <inheritdoc/>
    public override string ToString() => $"XrToolKitNode({Type})";
}

/// <summary>A kit's entry in the catalog.</summary>
public sealed class XrToolKit
{
    private static readonly Regex KitPattern = new(@"\A([a-z][a-z0-9-]{0,31})/(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})\z", RegexOptions.CultureInvariant);

    /// <summary>A kit.</summary>
    /// <param name="kit">
    /// The kit and its version, <c>&lt;kit&gt;/&lt;major&gt;.&lt;minor&gt;</c> (for example <c>industrial/1.0</c>), as a
    /// description's <c>kits</c> lists it and as <see cref="XrUiValidator.Kits"/> takes it.
    /// </param>
    /// <param name="nodes">Its nodes; each type starts with the kit's name.</param>
    /// <exception cref="ArgumentException">The kit is not <c>&lt;kit&gt;/&lt;major&gt;.&lt;minor&gt;</c>, or a node is not one of its own or is listed twice.</exception>
    public XrToolKit(string kit, IEnumerable<XrToolKitNode> nodes)
    {
        Match m = KitPattern.Match(kit);
        if (!m.Success) throw new ArgumentException($"\"{kit}\" is not <kit>/<major>.<minor>");
        string name = m.Groups[1].Value;
        XrToolKitNode[] list = nodes.ToArray();
        foreach (XrToolKitNode n in list)
            if (!n.Type.StartsWith(name + ".", StringComparison.Ordinal)) throw new ArgumentException($"{n.Type} is not a node of the kit {name}");
        if (list.Select(n => n.Type).Distinct(StringComparer.Ordinal).Count() != list.Length) throw new ArgumentException($"{kit}: a node type is listed twice");
        Kit = kit;
        Nodes = Array.AsReadOnly(list);
    }

    /// <summary>The kit and its version, <c>&lt;kit&gt;/&lt;major&gt;.&lt;minor&gt;</c>.</summary>
    public string Kit { get; }

    /// <summary>Its nodes.</summary>
    public IReadOnlyList<XrToolKitNode> Nodes { get; }

    /// <inheritdoc/>
    public override string ToString() => $"XrToolKit({Kit}, {Nodes.Count} nodes)";
}

/// <summary>
/// The nodes a program that generates views may use: the twelve core nodes, plus the nodes of the <see cref="Kits"/>
/// the app installs. A kit node of another kit is still allowed with a <c>fallback</c>, which is what shows.
/// </summary>
public sealed class XrNodeCatalog
{
    private XrNodeCatalog(IReadOnlyList<XrToolKit> kits) => Kits = kits;

    /// <summary>The core nodes only.</summary>
    public static XrNodeCatalog Core { get; } = new(Array.Empty<XrToolKit>());

    /// <summary>The installed kits that describe their nodes, in the order added.</summary>
    public IReadOnlyList<XrToolKit> Kits { get; }

    /// <summary>The kits as <see cref="XrUiValidator"/> takes them (<c>&lt;kit&gt;/&lt;major&gt;.&lt;minor&gt;</c>).</summary>
    public IReadOnlyList<string> KitIds => Kits.Select(k => k.Kit).ToArray();

    /// <summary>This catalog with <paramref name="kit"/> added.</summary>
    /// <exception cref="ArgumentException">A kit of the same name is in it.</exception>
    public XrNodeCatalog Plus(XrToolKit kit)
    {
        string name = NameOf(kit);
        if (Kits.Any(k => NameOf(k) == name)) throw new ArgumentException($"the kit {name} is already in the catalog");
        return new XrNodeCatalog(Array.AsReadOnly(Kits.Append(kit).ToArray()));
    }

    private static string NameOf(XrToolKit k) => k.Kit.Substring(0, k.Kit.IndexOf('/'));

    /// <inheritdoc/>
    public override string ToString() => "XrNodeCatalog(core" + string.Concat(Kits.Select(k => " + " + k.Kit)) + ")";
}

/// <summary>
/// Exports what a program that generates views needs as agent tool schemas, and runs its <c>validate_ui</c> calls
/// (docs/spec/agent-tools.md): the port of the Kotlin <c>XrToolSchema</c>, which writes the same text for the same inputs.
/// </summary>
/// <remarks>
/// The export is one JSON document: the node catalog, the registered actions with the confirmation each gets, the
/// effective layout limits, and <c>tools</c>, plain tool definitions (<c>name</c>, <c>description</c>,
/// <c>inputSchema</c>, <c>outputSchema</c>: JSON Schema draft 2020-12) that an app maps to the tool format of whatever
/// generates its views. The one tool is <c>validate_ui</c>. The toolkit calls no model. No action is exported as a tool
/// a model can call: a model can only put an action in a view, where a person invokes it (and confirms it when it needs
/// a confirmation).
/// </remarks>
public static class XrToolSchema
{
    /// <summary>The name of the export document's format, written as its <c>schema</c>.</summary>
    public const string Schema = "datamesh-xr-tools/1.0";

    /// <summary>The name of the validation tool.</summary>
    public const string ValidateUiTool = "validate_ui";

    private static OrderedDictionary<string, object?> O(params (string, object?)[] pairs) => XrUiJsonSchema.O(pairs);

    private static List<object?> L(params object?[] items) => XrUiJsonSchema.L(items);

    /// <summary>
    /// The export document as JSON (two-space indentation). <paramref name="actions"/> are the app's registered actions,
    /// in the order to list them; their IDs must be unique. <paramref name="catalog"/> is the core nodes plus the
    /// installed kits. <paramref name="limits"/> are the effective limits the views will be checked against. The same
    /// inputs always give the same text.
    /// </summary>
    /// <exception cref="ArgumentException">An action ID is listed twice.</exception>
    public static string Export(IReadOnlyList<XrToolAction> actions, XrNodeCatalog catalog, LayoutLimits limits)
    {
        string[] ids = actions.Select(a => a.Id).ToArray();
        if (ids.Distinct(StringComparer.Ordinal).Count() != ids.Length) throw new ArgumentException("an action ID is listed twice");
        OrderedDictionary<string, object?> view = XrUiJsonSchema.Build(ids, catalog);
        var defs = new OrderedDictionary<string, object?>((OrderedDictionary<string, object?>)view["$defs"]!, StringComparer.Ordinal);
        view.Remove("$defs");
        defs["view"] = view;
        OrderedDictionary<string, object?> input = O(
            ("$schema", "https://json-schema.org/draft/2020-12/schema"),
            ("type", "object"),
            ("properties", O(("view", O(("$ref", "#/$defs/view"))))),
            ("required", L("view")),
            ("additionalProperties", false),
            ("$defs", defs));
        OrderedDictionary<string, object?> doc = O(
            ("schema", Schema),
            ("format", XrUiFormat.Schema),
            ("nodes", Nodes(catalog)),
            ("actions", actions.Select(a => (object?)ActionEntry(a, limits)).ToList()),
            ("kits", catalog.KitIds.Cast<object?>().ToList()),
            ("limits", Limits(limits)),
            ("tools", L(O(
                ("name", ValidateUiTool),
                ("description", "Checks a UI description (one view, format " + XrUiFormat.Schema + ") against this app's " +
                    "actions, data, kits and the device's layout limits, and returns every finding. A view with an " +
                    "error is never shown: fix each finding (rule, path, message) and call again until ok is true. " +
                    "Nothing is shown or run by this call."),
                ("inputSchema", input),
                ("outputSchema", Output())))));
        return PrettyJson.Write(doc);
    }

    /// <summary>
    /// Runs a <c>validate_ui</c> call: <paramref name="arguments"/> is the call's JSON arguments,
    /// <c>{"view": &lt;description&gt;}</c> (the view may also be given as a JSON string holding the description).
    /// Returns the result as JSON, in the shape of the tool's <c>outputSchema</c> (<see cref="Result(ValidationReport)"/>). Never throws
    /// for bad input: arguments that are not such an object give one <c>V-SCHEMA-001</c> error at the empty path, with
    /// an empty hash.
    /// </summary>
    public static string ValidateUi(XrUiValidator validator, string arguments)
    {
        object? args;
        try
        {
            args = StrictJson.Read(arguments, XrUiFormat.MaxNesting + 1).Value;
        }
        catch (JsonError e)
        {
            return Refused($"the arguments are not strict JSON ({e.Code}): {e.Message}");
        }
        if (args is not IReadOnlyDictionary<string, object?> map) return Refused("the arguments must be an object: {\"view\": <the UI description>}");
        string? extra = map.Keys.FirstOrDefault(k => k != "view");
        if (extra != null) return Refused($"unknown argument \"{extra}\": the only argument is view");
        object? view = map.TryGetValue("view", out object? v) ? v : null;
        string text;
        switch (view)
        {
            case null: return Refused("missing argument view: {\"view\": <the UI description>}");
            case string s: text = s; break;
            case IReadOnlyDictionary<string, object?> obj:
                var b = new StringBuilder();
                StrictJson.Write(b, obj);
                text = b.ToString();
                break;
            default: return Refused("view must be the UI description, an object");
        }
        return Result(validator.Validate(text));
    }

    /// <summary>
    /// <paramref name="report"/> as a <c>validate_ui</c> result:
    /// <c>{"ok": ..., "hash": ..., "findings": [{"rule", "severity", "path", "message"}]}</c>.
    /// </summary>
    public static string Result(ValidationReport report) => Result(report.Ok, report.Hash, report.Findings);

    /// <summary>One action's entry, with its <c>name</c> when the app registered one.</summary>
    private static OrderedDictionary<string, object?> ActionEntry(XrToolAction a, LayoutLimits limits)
    {
        OrderedDictionary<string, object?> entry = O(
            ("id", a.Id),
            ("description", a.Description),
            ("registered", a.Consequence.ToJson()),
            ("confirmation", limits.ConfirmationFor(a.Consequence, null).ToJson()));
        if (a.Name != null) entry["name"] = a.Name;
        return entry;
    }

    private static string Refused(string message) =>
        Result(false, "", new[] { new Finding(XrUiRules.Schema001, XrUiSeverity.Error, "", message) });

    private static string Result(bool ok, string hash, IReadOnlyList<Finding> findings) => PrettyJson.Write(O(
        ("ok", ok),
        ("hash", hash),
        ("findings", findings.Select(f => (object?)O(
            ("rule", f.Rule),
            ("severity", f.Severity == XrUiSeverity.Error ? "error" : "warning"),
            ("path", f.Path),
            ("message", f.Message))).ToList())));

    private static List<object?> Nodes(XrNodeCatalog catalog)
    {
        var nodes = XrUiJsonSchema.Core.Select(c => (object?)O(("type", c.Type), ("description", c.Description))).ToList();
        foreach (XrToolKit k in catalog.Kits)
            foreach (XrToolKitNode n in k.Nodes)
                nodes.Add(O(("type", n.Type), ("kit", k.Kit), ("description", n.Description)));
        return nodes;
    }

    private static OrderedDictionary<string, object?> Limits(LayoutLimits l)
    {
        var rules = new OrderedDictionary<string, object?>(StringComparer.Ordinal);
        foreach (string r in XrUiRules.All.OrderBy(r => r, StringComparer.Ordinal)) rules[r] = l.LevelOf(r).ToJson();
        return O(
            ("rule", l.Rule.Name),
            ("device", l.Device?.Id),
            ("maxCards", l.MaxCards),
            ("defaultSlot", l.DefaultSlot.ToJson()),
            ("slots", Enum.GetValues<XrUiSlot>().Where(s => s != XrUiSlot.World || l.AllowWorld).Select(s => (object?)s.ToJson()).ToList()),
            ("allowFullscreen", l.AllowFullscreen),
            ("allowOpaque", l.AllowOpaque),
            ("allowWorld", l.AllowWorld),
            ("viewBudgetHDeg", l.ViewBudgetHDeg),
            ("viewBudgetVDeg", l.ViewBudgetVDeg),
            ("centralKeepOutDeg", l.CentralKeepOutDeg),
            ("belowBandDeg", L(l.BelowBandDeg.Start, l.BelowBandDeg.EndInclusive)),
            ("minTextArcmin", l.MinTextArcmin),
            ("minTargetDeg", l.MinTargetDeg),
            ("minTargetGapDeg", l.MinTargetGapDeg),
            ("fontScale", l.FontScale),
            ("consequentialConfirm", l.ConsequentialConfirm.ToJson()),
            ("unverified", l.Unverified.Cast<object?>().ToList()),
            ("rules", rules),
            ("format", O(
                ("maxBytes", XrUiFormat.MaxBytes),
                ("maxDepth", XrUiFormat.MaxDepth),
                ("maxNodes", XrUiFormat.MaxNodes),
                ("maxText", XrUiFormat.MaxText),
                ("maxId", XrUiFormat.MaxId))));
    }

    private static OrderedDictionary<string, object?> Output() => O(
        ("$schema", "https://json-schema.org/draft/2020-12/schema"),
        ("type", "object"),
        ("properties", O(
            ("ok", O(("type", "boolean"), ("description", "True when no finding is an error: the view may be shown"))),
            ("hash", O(("type", "string"), ("description", "SHA-256 of the inputs, for caching a verdict; empty when the arguments were not a view"))),
            ("findings", O(
                ("type", "array"),
                ("description", "Errors first, then by path, then by rule"),
                ("items", O(
                    ("type", "object"),
                    ("properties", O(
                        ("rule", O(("type", "string"), ("description", "The rule ID, for example V-LAYOUT-001"))),
                        ("severity", O(("enum", L("error", "warning")), ("description", "error: the view is refused; warning: it is shown"))),
                        ("path", O(("type", "string"), ("description", "Where, for example root.children[3].label; empty for the whole view"))),
                        ("message", O(("type", "string"), ("description", "What is wrong and what to change"))))),
                    ("required", L("rule", "severity", "path", "message")),
                    ("additionalProperties", false))))))),
        ("required", L("ok", "hash", "findings")),
        ("additionalProperties", false));
}
