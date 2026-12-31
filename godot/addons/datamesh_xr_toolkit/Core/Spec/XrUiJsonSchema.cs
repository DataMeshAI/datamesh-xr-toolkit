// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Text;

namespace DataMesh.Xr.Spec;

/// <summary>
/// The JSON Schema (draft 2020-12) of a UI description, built from the format's own enums and limits: the port of the
/// Kotlin toolkit-spec's <c>XrUiJsonSchema</c>, key for key. With no actions and no catalog it is the published schema,
/// docs/spec/ui.schema.json; <see cref="XrToolSchema"/> narrows it to the app's registered actions and the catalog's
/// kit nodes.
/// </summary>
internal static class XrUiJsonSchema
{
    private const string Id = "[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}";
    private const string KitName = "[a-z][a-z0-9-]{0,31}";
    private const string Version = "(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})";
    private const string KitNodeType = "^" + KitName + "\\.[a-z][A-Za-z0-9]{0,31}$";

    /// <summary>The core node types with their <c>$defs</c> names and descriptions, in the order of docs/spec/ui.md.</summary>
    internal static readonly (string Type, string Def, string Description)[] Core =
    {
        ("card", "card", "A small card. Everything visible sits on a card. Cards do not nest; slot says where it goes (the rule profile's default slot without one), and beside-anchor needs an anchor"),
        ("row", "row", "Children side by side"),
        ("column", "column", "Children one above the other"),
        ("text", "textNode", "Plain text (never Markdown or HTML); role title, body (default) or caption. The text may hold {data:<id>} placeholders"),
        ("value", "value", "A label, a value bound to a data ID and an optional unit; the app's data source supplies the value and its status"),
        ("status", "status", "A status dot (normal, warning or alarm) and a line of text, which may hold placeholders"),
        ("icon", "iconNode", "An icon from the format's icon set; a label makes it readable by screen readers"),
        ("button", "button", "A button for a registered action. Its label is also its voice phrase. confirm may ask for a stronger confirmation than the registered one, never a weaker one. A button whose action needs a confirmation shows the action's registered name beside it and in its confirmation prompts: label it to match that name"),
        ("toggle", "toggle", "A switch for an on/off action. Its label is also its voice phrase; bind is the current state"),
        ("list", "list", "A scrolling, focusable list of text, value and button nodes"),
        ("hint", "hint", "A \"say X\" hint on one line; its text may hold placeholders"),
        ("divider", "divider", "A divider line"),
    };

    /// <summary>An ordered JSON object.</summary>
    internal static OrderedDictionary<string, object?> O(params (string Key, object? Value)[] pairs)
    {
        var m = new OrderedDictionary<string, object?>(StringComparer.Ordinal);
        foreach ((string k, object? v) in pairs) m[k] = v;
        return m;
    }

    /// <summary>A JSON array.</summary>
    internal static List<object?> L(params object?[] items) => new(items);

    private static List<object?> Strings(IEnumerable<string> items) => items.Cast<object?>().ToList();

    private static OrderedDictionary<string, object?> Ref(string name) => O(("$ref", "#/$defs/" + name));

    private static OrderedDictionary<string, object?> Node(string type, string description, (string, object?)[] properties, params string[] required)
    {
        OrderedDictionary<string, object?> props = O(("type", O(("const", type))));
        foreach ((string k, object? v) in properties) props[k] = v;
        return O(
            ("description", description),
            ("type", "object"),
            ("properties", props),
            ("required", Strings(new[] { "type" }.Concat(required))),
            ("additionalProperties", false));
    }

    private static OrderedDictionary<string, object?> Children(string item) => O(("type", "array"), ("minItems", 1), ("items", Ref(item)));

    private static List<object?> CoreRefs() => Core.Select(c => c.Def).Where(d => d != "card").Select(d => (object?)Ref(d)).ToList();

    private static OrderedDictionary<string, object?> KitShape(string description, List<object?> fallbacks) => O(
        ("description", description),
        ("type", "object"),
        ("properties", O(
            ("type", O(("type", "string"), ("pattern", KitNodeType))),
            ("bind", Ref("data")),
            ("action", Ref("action")),
            ("fallback", O(("oneOf", fallbacks))))),
        ("required", L("type")),
        ("additionalProperties", Ref("kitValue")));

    private static List<object?> With(List<object?> list, params object?[] more)
    {
        var l = new List<object?>(list);
        l.AddRange(more);
        return l;
    }

    /// <summary>
    /// The schema. <paramref name="actions"/> null allows any action ID (the published schema); otherwise only those.
    /// <paramref name="catalog"/> null allows any kit node (the published schema); otherwise a kit node is one of the
    /// catalog's nodes, or of another kit with a <c>fallback</c>.
    /// </summary>
    public static OrderedDictionary<string, object?> Build(IReadOnlyList<string>? actions, XrNodeCatalog? catalog)
    {
        Dictionary<string, string> desc = Core.ToDictionary(c => c.Type, c => c.Description, StringComparer.Ordinal);
        string[] kitTypes = catalog == null ? Array.Empty<string>() : catalog.Kits.SelectMany(k => k.Nodes.Select(n => n.Type)).ToArray();
        OrderedDictionary<string, object?> card = Node("card", desc["card"], new (string, object?)[]
        {
            ("slot", O(("enum", Strings(XrUiEnums.SlotJson)))),
            ("anchor", Ref("id")),
            ("children", Children("content")),
        }, "children");
        card["if"] = O(("properties", O(("slot", O(("const", XrUiSlot.BesideAnchor.ToJson()))))), ("required", L("slot")));
        card["then"] = O(("required", L("anchor")));
        var rootChild = L(Ref("card"), Ref(catalog == null ? "rootKitNode" : "otherRootKitNode"));
        rootChild.AddRange(kitTypes.Select(t => (object?)Ref("rootKit:" + t)));
        var content = With(CoreRefs(), Ref(catalog == null ? "kitNode" : "otherKitNode"));
        content.AddRange(kitTypes.Select(t => (object?)Ref("kit:" + t)));
        OrderedDictionary<string, object?> defs = O(
            ("id", O(("type", "string"), ("pattern", "^" + Id + "$"))),
            ("data", O(("type", "string"), ("pattern", "^data:" + Id + "$"))),
            ("action", actions == null
                ? O(("description", "An action ID the app registered"), ("$ref", "#/$defs/id"))
                : actions.Count == 0
                    ? O(("description", "No action is registered: a view cannot name one"), ("not", O()))
                    : O(("description", "One of the actions the app registered (see the export's actions)"), ("enum", Strings(actions)))),
            ("string", O(
                ("type", "string"), ("minLength", 1), ("maxLength", XrUiFormat.MaxText),
                ("pattern", "^[^\\u0000-\\u0009\\u000B-\\u001F\\u007F]*$"))),
            ("label", O(("allOf", L(Ref("string"), O(("pattern", "^[^{]*$")), O(("pattern", "\\S")))))),
            ("text", O(("allOf", L(Ref("string"), O(("pattern", "^([^{]|\\{data:" + Id + "\\})*$")), O(("pattern", "\\S")))))),
            ("iconName", O(("enum", Strings(XrUiIcons.Names)))),
            ("anchor", O(
                ("type", "object"),
                ("properties", O(
                    ("id", Ref("id")),
                    ("entity", O(("type", "string"), ("pattern", "^entity:" + Id + "$"))),
                    ("highlight", O(("enum", Strings(XrUiEnums.HighlightJson)))),
                    ("offscreen", O(("enum", Strings(XrUiEnums.OffscreenJson)))))),
                ("required", L("id", "entity")),
                ("additionalProperties", false))),
            ("card", card),
            ("rootColumn", Node("column", "The root column: its children are cards and kit nodes", new (string, object?)[] { ("children", Children("rootChild")) }, "children")),
            ("rootChild", O(("oneOf", rootChild))),
            ("content", O(("oneOf", content))),
            ("listItem", O(("oneOf", L(Ref("textNode"), Ref("value"), Ref("button"))))),
            ("row", Node("row", desc["row"], new (string, object?)[] { ("children", Children("content")) }, "children")),
            ("column", Node("column", desc["column"], new (string, object?)[] { ("children", Children("content")) }, "children")),
            ("textNode", Node("text", desc["text"], new (string, object?)[] { ("role", O(("enum", Strings(XrUiEnums.TextRoleJson)))), ("text", Ref("text")) }, "text")),
            ("value", Node("value", desc["value"], new (string, object?)[] { ("label", Ref("label")), ("bind", Ref("data")), ("unit", Ref("label")) }, "label", "bind")),
            ("status", Node("status", desc["status"], new (string, object?)[] { ("level", O(("enum", Strings(XrUiEnums.LevelJson)))), ("text", Ref("text")) }, "level", "text")),
            ("iconNode", Node("icon", desc["icon"], new (string, object?)[] { ("name", Ref("iconName")), ("label", Ref("label")) }, "name")),
            ("button", Node("button", desc["button"], new (string, object?)[]
            {
                ("label", Ref("label")), ("action", Ref("action")),
                ("confirm", O(("enum", Strings(XrUiEnums.ConfirmJson)))), ("icon", Ref("iconName")),
            }, "label", "action")),
            ("toggle", Node("toggle", desc["toggle"], new (string, object?)[] { ("label", Ref("label")), ("action", Ref("action")), ("bind", Ref("data")) }, "label", "action")),
            ("list", Node("list", desc["list"], new (string, object?)[] { ("children", Children("listItem")) }, "children")),
            ("hint", Node("hint", desc["hint"], new (string, object?)[] { ("text", Ref("text")) }, "text")),
            ("divider", Node("divider", desc["divider"], Array.Empty<(string, object?)>())),
            ("kitNode", KitShape(
                "A node of a kit (<kit>.<node>), whose kit is listed in kits. Its fallback is a core node, shown where the kit is not installed",
                CoreRefs())),
            ("rootKitNode", KitShape("A kit node as a child of the root column; its fallback may be a card", With(CoreRefs(), Ref("card")))),
            ("kitValue", O(("anyOf", L(
                O(("type", L("number", "boolean", "null"))),
                O(("type", "string"), ("maxLength", XrUiFormat.MaxText)),
                O(("type", "array"), ("items", Ref("kitValue"))),
                O(("type", "object"), ("additionalProperties", Ref("kitValue"))))))));
        if (catalog != null)
        {
            OrderedDictionary<string, object?> other = O(("required", L("fallback")));
            if (kitTypes.Length > 0) other["properties"] = O(("type", O(("not", O(("enum", Strings(kitTypes)))))));
            defs["otherKitNode"] = O(
                ("description", "A node of a kit that is not in the catalog: it shows its fallback, so it must have one"),
                ("allOf", L(Ref("kitNode"), other)));
            defs["otherRootKitNode"] = O(
                ("description", "A root column child of a kit that is not in the catalog: it must have a fallback"),
                ("allOf", L(Ref("rootKitNode"), other)));
            foreach (XrToolKit kit in catalog.Kits)
            {
                foreach (XrToolKitNode n in kit.Nodes)
                {
                    foreach ((string prefix, string shape) in new[] { ("kit:", "kitNode"), ("rootKit:", "rootKitNode") })
                    {
                        defs[prefix + n.Type] = O(
                            ("description", n.Description + " (kit " + kit.Kit + ")"),
                            ("allOf", L(Ref(shape), O(("properties", O(("type", O(("const", n.Type)))))), n.SchemaMap)));
                    }
                }
            }
        }
        OrderedDictionary<string, object?> top = O(
            ("type", "object"),
            ("properties", O(
                ("schema", O(("const", XrUiFormat.Schema))),
                ("kits", O(("type", "array"), ("items", O(("type", "string"), ("pattern", "^" + KitName + "/" + Version + "$"))))),
                ("id", Ref("id")),
                ("anchors", O(("type", "array"), ("items", Ref("anchor")))),
                ("root", O(("oneOf", L(Ref("card"), Ref("rootColumn"))))),
                ("voice", O(
                    ("type", "array"),
                    ("items", O(
                        ("type", "object"),
                        ("properties", O(("phrase", Ref("label")), ("action", Ref("action")))),
                        ("required", L("phrase", "action")),
                        ("additionalProperties", false))))))),
            ("required", L("schema", "id", "root")),
            ("additionalProperties", false));
        const string description = "The structure of a UI description (docs/spec/ui.md). The parser checks more than this schema can: the limits on depth and node count, declared anchors and kits, and code points of text. A description of a newer minor version is checked by that version's schema.";
        OrderedDictionary<string, object?> result = actions == null && catalog == null
            ? O(
                ("$schema", "https://json-schema.org/draft/2020-12/schema"),
                ("$id", "https://datameshai.github.io/datamesh-xr-toolkit/spec/ui.schema.json"),
                ("title", "DataMesh XR UI description, format " + XrUiFormat.Schema),
                ("description", description))
            : O(("description", description));
        foreach (KeyValuePair<string, object?> e in top) result[e.Key] = e.Value;
        result["$defs"] = defs;
        return result;
    }
}

/// <summary>
/// Writes JSON with two-space indentation, as Python's <c>json.dumps(value, indent=2)</c> does (non-ASCII escaped as
/// <c>\uXXXX</c>), the port of the Kotlin toolkit-spec's <c>PrettyJson</c>, so the two write the same bytes. Maps keep
/// their key order; whole numbers are written without a point.
/// </summary>
internal static class PrettyJson
{
    public static string Write(object? value)
    {
        var b = new StringBuilder();
        Write(b, value, 0);
        return b.Append('\n').ToString();
    }

    private static void Write(StringBuilder output, object? v, int indent)
    {
        switch (v)
        {
            case null: output.Append("null"); break;
            case bool b: output.Append(b ? "true" : "false"); break;
            case int n: output.Append(n.ToString(CultureInfo.InvariantCulture)); break;
            case long l: output.Append(l.ToString(CultureInfo.InvariantCulture)); break;
            case double d: StrictJson.WriteNumber(output, d); break;
            case float f: StrictJson.WriteNumber(output, f); break;
            case string s: String(output, s); break;
            case IReadOnlyDictionary<string, object?> map:
                if (map.Count == 0)
                {
                    output.Append("{}");
                    break;
                }
                output.Append("{\n");
                bool first = true;
                foreach (KeyValuePair<string, object?> kv in map)
                {
                    if (!first) output.Append(",\n");
                    first = false;
                    output.Append(' ', indent + 2);
                    String(output, kv.Key);
                    output.Append(": ");
                    Write(output, kv.Value, indent + 2);
                }
                output.Append('\n').Append(' ', indent).Append('}');
                break;
            case IEnumerable list:
                var items = list.Cast<object?>().ToList();
                if (items.Count == 0)
                {
                    output.Append("[]");
                    break;
                }
                output.Append("[\n");
                for (int k = 0; k < items.Count; k++)
                {
                    if (k > 0) output.Append(",\n");
                    output.Append(' ', indent + 2);
                    Write(output, items[k], indent + 2);
                }
                output.Append('\n').Append(' ', indent).Append(']');
                break;
            default: throw new ArgumentException("not a JSON value: " + v.GetType().FullName);
        }
    }

    private static void String(StringBuilder output, string s)
    {
        output.Append('"');
        foreach (char c in s)
        {
            switch (c)
            {
                case '"': output.Append("\\\""); break;
                case '\\': output.Append("\\\\"); break;
                case '\n': output.Append("\\n"); break;
                case '\r': output.Append("\\r"); break;
                case '\t': output.Append("\\t"); break;
                default:
                    if (c < 0x20 || c >= 0x7F) output.Append("\\u").Append(((int)c).ToString("x4", CultureInfo.InvariantCulture));
                    else output.Append(c);
                    break;
            }
        }
        output.Append('"');
    }
}
