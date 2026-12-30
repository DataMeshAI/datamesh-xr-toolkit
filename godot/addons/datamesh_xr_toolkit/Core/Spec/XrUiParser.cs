// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.Globalization;
using System.Linq;
using System.Text;

namespace DataMesh.Xr.Spec;

/// <summary>
/// Reads a description: decoding and size, JSON syntax, then the model checks of docs/spec/ui.md ("Parsing"). The
/// first two stages stop at their first error; the model checks report every problem they find.
/// </summary>
internal static class XrUiParser
{
    internal static readonly HashSet<string> CoreTypes = new(StringComparer.Ordinal)
    {
        "card", "row", "column", "text", "value", "status", "icon", "button", "toggle", "list", "hint", "divider",
    };

    private static readonly HashSet<string> TopKeys = Keys("schema", "kits", "id", "anchors", "root", "voice");
    private static readonly HashSet<string> AnchorKeys = Keys("id", "entity", "highlight", "offscreen");
    private static readonly HashSet<string> VoiceKeys = Keys("phrase", "action");

    private static readonly Dictionary<string, HashSet<string>> NodeKeys = new(StringComparer.Ordinal)
    {
        ["card"] = Keys("type", "slot", "anchor", "children"),
        ["row"] = Keys("type", "children"),
        ["column"] = Keys("type", "children"),
        ["text"] = Keys("type", "role", "text"),
        ["value"] = Keys("type", "label", "bind", "unit"),
        ["status"] = Keys("type", "level", "text"),
        ["icon"] = Keys("type", "name", "label"),
        ["button"] = Keys("type", "label", "action", "confirm", "icon"),
        ["toggle"] = Keys("type", "label", "action", "bind"),
        ["list"] = Keys("type", "children"),
        ["hint"] = Keys("type", "text"),
        ["divider"] = Keys("type"),
    };

    private static HashSet<string> Keys(params string[] keys) => new(keys, StringComparer.Ordinal);

    /// <summary>Where a node sits, which decides the types it may have.</summary>
    private enum Place
    {
        Root,
        RootColumn,
        Content,
        List,
    }

    private static string Describe(Place p) => p switch
    {
        Place.Root => "the root",
        Place.RootColumn => "a child of the root column",
        Place.Content => "inside a card",
        _ => "a list item",
    };

    // The syntax of IDs, versions and type names (docs/spec/ui.md, "IDs"), written out instead of as regular
    // expressions so that every check is anchored at both ends and ASCII only.

    private static bool IsAsciiLetterOrDigit(char c) => c is (>= 'a' and <= 'z') or (>= 'A' and <= 'Z') or (>= '0' and <= '9');

    private static bool IsIdChar(char c) => IsAsciiLetterOrDigit(c) || c is '.' or '_' or ':' or '/' or '-';

    /// <summary>True when <c>s[start..end)</c> is an ID: a letter or digit, then letters, digits and <c>. _ : / -</c>, at most MaxId.</summary>
    internal static bool IsId(string s, int start, int end)
    {
        int n = end - start;
        if (n < 1 || n > XrUiFormat.MaxId || !IsAsciiLetterOrDigit(s[start])) return false;
        for (int k = start + 1; k < end; k++)
            if (!IsIdChar(s[k])) return false;
        return true;
    }

    /// <summary>The end of a <c>{data:&lt;id&gt;}</c> placeholder starting at <paramref name="at"/> (after its <c>}</c>), or -1.</summary>
    private static int PlaceholderEnd(string s, int at)
    {
        const string open = "{data:";
        if (!s.AsSpan(at).StartsWith(open, StringComparison.Ordinal)) return -1;
        int start = at + open.Length;
        int k = start;
        while (k < s.Length && IsIdChar(s[k])) k++;
        if (k >= s.Length || s[k] != '}' || !IsId(s, start, k)) return -1;
        return k + 1;
    }

    /// <summary><c>0|[1-9][0-9]{0,8}</c>: a version number.</summary>
    private static bool VersionNumber(string s, int start, int end, out int value)
    {
        value = 0;
        int n = end - start;
        if (n < 1 || n > 9) return false;
        if (s[start] == '0' && n > 1) return false;
        for (int k = start; k < end; k++)
        {
            if (s[k] is < '0' or > '9') return false;
            value = value * 10 + (s[k] - '0');
        }
        return true;
    }

    /// <summary><c>&lt;major&gt;.&lt;minor&gt;</c> in <c>s[start..)</c>.</summary>
    private static bool Version(string s, int start, out int major, out int minor)
    {
        minor = 0;
        int dot = s.IndexOf('.', start);
        major = 0;
        if (dot < 0) return false;
        return VersionNumber(s, start, dot, out major) && VersionNumber(s, dot + 1, s.Length, out minor);
    }

    /// <summary><c>[a-z][a-z0-9-]{0,31}</c>: a kit name.</summary>
    private static bool IsKitName(string s, int start, int end)
    {
        int n = end - start;
        if (n < 1 || n > 32 || s[start] is < 'a' or > 'z') return false;
        for (int k = start + 1; k < end; k++)
            if (!(s[k] is (>= 'a' and <= 'z') or (>= '0' and <= '9') or '-')) return false;
        return true;
    }

    /// <summary><c>[a-z][A-Za-z0-9]{0,31}</c>: a node name.</summary>
    private static bool IsNodeName(string s, int start, int end)
    {
        int n = end - start;
        if (n < 1 || n > 32 || s[start] is < 'a' or > 'z') return false;
        for (int k = start + 1; k < end; k++)
            if (!IsAsciiLetterOrDigit(s[k])) return false;
        return true;
    }

    /// <summary><c>(&lt;kit&gt;.)?&lt;node&gt;</c>: a type name.</summary>
    private static bool IsTypeName(string s)
    {
        int dot = s.IndexOf('.');
        return dot < 0 ? IsNodeName(s, 0, s.Length) : IsKitName(s, 0, dot) && IsNodeName(s, dot + 1, s.Length);
    }

    public static XrUiParseResult Parse(byte[] bytes)
    {
        if (bytes.Length > XrUiFormat.MaxBytes) return TooLarge(bytes.Length);
        string text;
        try
        {
            text = StrictJson.Decode(bytes);
        }
        catch (JsonError e)
        {
            return Single(e);
        }
        return ParseChecked(text);
    }

    public static XrUiParseResult Parse(string text)
    {
        try
        {
            StrictJson.CheckSurrogates(text);
        }
        catch (JsonError e)
        {
            return Single(e);
        }
        int size = Utf8Size(text);
        if (size > XrUiFormat.MaxBytes) return TooLarge(size);
        return ParseChecked(text);
    }

    private static int Utf8Size(string text)
    {
        int n = 0;
        for (int k = 0; k < text.Length; k++)
        {
            char c = text[k];
            if (c < 0x80) n += 1;
            else if (c < 0x800) n += 2;
            else if (char.IsHighSurrogate(c))
            {
                k++;
                n += 4;
            }
            else n += 3;
        }
        return n;
    }

    private static XrUiParseResult TooLarge(int size) => new(null, new[]
    {
        new XrUiIssue(XrUiSeverity.Error, "limit.size", "", $"description is {size} bytes, more than {XrUiFormat.MaxBytes}", 0, 0),
    });

    private static XrUiParseResult Single(JsonError e) =>
        new(null, new[] { new XrUiIssue(XrUiSeverity.Error, e.Code, e.Path, e.Message, e.Line, e.Column) });

    private static XrUiParseResult ParseChecked(string text)
    {
        object? value;
        Dictionary<string, int> offsets;
        try
        {
            (value, offsets) = StrictJson.Read(text, XrUiFormat.MaxNesting);
        }
        catch (JsonError e)
        {
            return Single(e);
        }
        return new Checker(text, offsets).Run(value);
    }

    private sealed class Checker
    {
        private readonly string text;
        private readonly Dictionary<string, int> offsets;
        private readonly List<XrUiIssue> issues = new();
        private bool newer;
        private int nodes;
        private HashSet<string> kits = new(StringComparer.Ordinal);
        private HashSet<string> anchorIds = new(StringComparer.Ordinal);

        public Checker(string text, Dictionary<string, int> offsets)
        {
            this.text = text;
            this.offsets = offsets;
        }

        private static string Before(string s, char c)
        {
            int k = s.LastIndexOf(c);
            return k < 0 ? "" : s.Substring(0, k);
        }

        private void Issue(XrUiSeverity severity, string code, string path, string message, string? at = null)
        {
            at ??= path;
            int line = 0, column = 0;
            if (offsets.TryGetValue(at, out int offset) || offsets.TryGetValue(Before(at, '.'), out offset))
                (line, column) = StrictJson.LineColumn(text, offset);
            issues.Add(new XrUiIssue(severity, code, path, message, line, column));
        }

        private void Error(string code, string path, string message, string? at = null) => Issue(XrUiSeverity.Error, code, path, message, at);

        /// <summary>An error for a known minor version, a warning for a newer one.</summary>
        private void UnknownField(string path, string key) => Issue(
            newer ? XrUiSeverity.Warning : XrUiSeverity.Error, "field.unknown", path,
            newer ? $"unknown field \"{key}\" (ignored: the description is a newer minor version)" : $"unknown field \"{key}\"");

        private static string Child(string path, string key) => path.Length == 0 ? key : path + "." + key;

        private static string Index(string path, int n) => path + "[" + n.ToString(CultureInfo.InvariantCulture) + "]";

        private static string TypeName(object? v) => v switch
        {
            null => "null",
            string => "a string",
            double => "a number",
            bool => "a boolean",
            IReadOnlyList<object?> => "an array",
            _ => "an object",
        };

        public XrUiParseResult Run(object? value)
        {
            if (value is not IReadOnlyDictionary<string, object?> top)
            {
                Error("field.type", "", $"the description must be a JSON object, not {TypeName(value)}");
                return Result(null);
            }
            XrUiVersion? version = Schema(top);
            if (version == null) return Result(null);
            LongStrings(top, "");
            foreach (string key in top.Keys)
                if (!TopKeys.Contains(key)) UnknownField(key, key);
            IReadOnlyList<XrUiKit>? kitList = Kits(top.GetValueOrDefault("kits"), top.ContainsKey("kits"));
            string? id = Id(top, "", "id", true);
            IReadOnlyList<XrUiAnchor>? anchors = Anchors(top.GetValueOrDefault("anchors"), top.ContainsKey("anchors"));
            IReadOnlyList<XrUiVoiceAlias>? voice = Voice(top.GetValueOrDefault("voice"), top.ContainsKey("voice"));
            XrUiNode? root = null;
            if (!top.ContainsKey("root")) Error("field.missing", "root", "missing \"root\": a card, or a column of cards", "");
            else root = Node(top["root"], "root", Place.Root, 1);
            if (nodes > XrUiFormat.MaxNodes) Error("limit.nodes", "root", $"{nodes} nodes, more than {XrUiFormat.MaxNodes} (fallbacks count)");
            bool hasErrors = issues.Any(i => i.Severity == XrUiSeverity.Error);
            XrUiDoc? doc = hasErrors || root == null || id == null || kitList == null || anchors == null || voice == null
                ? null
                : new XrUiDoc(version, kitList, id, anchors, root, voice);
            return Result(doc);
        }

        private XrUiParseResult Result(XrUiDoc? doc)
        {
            bool anyError = issues.Any(i => i.Severity == XrUiSeverity.Error);
            if (doc == null && !anyError) throw new InvalidOperationException("refused without an error: " + string.Join("; ", issues));
            // Stable, ordinal: errors first, then by path, then by code (docs/spec/ui.md, "Issues").
            XrUiIssue[] sorted = issues.OrderBy(i => (int)i.Severity).ThenBy(i => i.Path, StringComparer.Ordinal)
                .ThenBy(i => i.Code, StringComparer.Ordinal).ToArray();
            return new XrUiParseResult(anyError ? null : doc, Array.AsReadOnly(sorted));
        }

        /// <summary>The declared version, or null after reporting the only issue.</summary>
        private XrUiVersion? Schema(IReadOnlyDictionary<string, object?> top)
        {
            if (!top.TryGetValue("schema", out object? v))
            {
                Error("field.missing", "schema", $"missing \"schema\": write \"{XrUiFormat.Schema}\"", "");
                return null;
            }
            if (v is not string s)
            {
                Error("field.type", "schema", $"\"schema\" must be a string such as \"{XrUiFormat.Schema}\", not {TypeName(v)}");
                return null;
            }
            int slash = s.IndexOf('/');
            if (slash < 0 || !Version(s, slash + 1, out int major, out int minor) ||
                slash != XrUiFormat.Name.Length || string.CompareOrdinal(s, 0, XrUiFormat.Name, 0, slash) != 0)
            {
                Error("schema.name", "schema", $"\"{s}\" is not the format {XrUiFormat.Name}/<major>.<minor>");
                return null;
            }
            var version = new XrUiVersion(major, minor);
            if (major != XrUiFormat.Major)
            {
                Error("schema.major", "schema", $"major version {major} is not supported: this reader reads {XrUiFormat.Major}.x");
                return null;
            }
            if (minor > XrUiFormat.Minor)
            {
                newer = true;
                Issue(XrUiSeverity.Warning, "schema.minor", "schema",
                    $"version {version} is newer than {XrUiFormat.Major}.{XrUiFormat.Minor}: unknown fields are ignored");
            }
            return version;
        }

        /// <summary>Every string value anywhere, kit properties included, is at most MaxText code points.</summary>
        private void LongStrings(object? v, string path)
        {
            switch (v)
            {
                case string s:
                    int n = StrictJson.CodePointCount(s, 0, s.Length);
                    if (n > XrUiFormat.MaxText)
                        Error("limit.text", path, $"string of {n} characters, more than {XrUiFormat.MaxText}: shorten it (text is never cut)");
                    break;
                case IReadOnlyDictionary<string, object?> map:
                    foreach (KeyValuePair<string, object?> kv in map) LongStrings(kv.Value, Child(path, kv.Key));
                    break;
                case IReadOnlyList<object?> list:
                    for (int k = 0; k < list.Count; k++) LongStrings(list[k], Index(path, k));
                    break;
            }
        }

        private IReadOnlyList<XrUiKit>? Kits(object? v, bool present)
        {
            if (!present) return Array.Empty<XrUiKit>();
            if (v is not IReadOnlyList<object?> list)
            {
                Error("field.type", "kits", "\"kits\" must be an array of \"<kit>/<major>.<minor>\" strings");
                return null;
            }
            var output = new List<XrUiKit>();
            var names = new HashSet<string>(StringComparer.Ordinal);
            bool ok = true;
            for (int n = 0; n < list.Count; n++)
            {
                string path = Index("kits", n);
                if (list[n] is not string k)
                {
                    Error("field.type", path, $"a kit is a string such as \"industrial/1.0\", not {TypeName(list[n])}");
                    ok = false;
                    continue;
                }
                int slash = k.IndexOf('/');
                if (slash < 0 || !IsKitName(k, 0, slash) || !Version(k, slash + 1, out int major, out int minor))
                {
                    Error("value.version", path, $"\"{k}\" is not \"<kit>/<major>.<minor>\" (kit names are lower case)");
                    ok = false;
                    continue;
                }
                string name = k.Substring(0, slash);
                if (!names.Add(name))
                {
                    Error("value.duplicate", path, $"kit \"{name}\" is listed twice");
                    ok = false;
                    continue;
                }
                output.Add(new XrUiKit(name, new XrUiVersion(major, minor)));
            }
            kits = names;
            return ok ? output.AsReadOnly() : null;
        }

        /// <summary>A required or optional ID field of <paramref name="obj"/>; null when absent or bad (bad is reported).</summary>
        private string? Id(IReadOnlyDictionary<string, object?> obj, string path, string key, bool required, string prefix = "")
        {
            string p = Child(path, key);
            if (!obj.TryGetValue(key, out object? v))
            {
                if (required) Error("field.missing", p, $"missing \"{key}\"", path);
                return null;
            }
            return IdValue(v, p, prefix);
        }

        private string? IdValue(object? v, string path, string prefix)
        {
            if (v is not string s)
            {
                Error("field.type", path, $"expected a string {(prefix.Length == 0 ? "ID" : $"\"{prefix}<id>\"")}, not {TypeName(v)}");
                return null;
            }
            if (!s.StartsWith(prefix, StringComparison.Ordinal) || !IsId(s, prefix.Length, s.Length))
            {
                string shape = prefix.Length == 0 ? "an ID" : $"\"{prefix}<id>\"";
                Error("value.id", path, $"\"{s}\" is not {shape} (letters, digits and . _ : / -, at most {XrUiFormat.MaxId}, starting with a letter or digit)");
                return null;
            }
            return s.Substring(prefix.Length);
        }

        private (bool Ok, T? Value) EnumValue<T>(IReadOnlyDictionary<string, object?> obj, string path, string key, string[] json)
            where T : struct, Enum
        {
            if (!obj.TryGetValue(key, out object? v)) return (true, null);
            string p = Child(path, key);
            string allowed = string.Join(", ", json.Select(j => "\"" + j + "\""));
            if (v is not string s)
            {
                Error("field.type", p, $"\"{key}\" must be one of {allowed}, not {TypeName(v)}");
                return (false, null);
            }
            int k = Array.IndexOf(json, s);
            if (k < 0)
            {
                Error("value.enum", p, $"\"{s}\" is not one of {allowed}");
                return (false, null);
            }
            return (true, (T)Enum.ToObject(typeof(T), k));
        }

        /// <summary>Kotlin's <c>String.isBlank()</c>: empty or only whitespace characters.</summary>
        private static bool IsBlank(string s)
        {
            foreach (char c in s)
                if (!StrictJson.IsKotlinWhitespace(c)) return false;
            return true;
        }

        /// <summary>A display string, required or optional; placeholders only where allowed. Null when absent or bad.</summary>
        private (bool Ok, string? Value) Display(IReadOnlyDictionary<string, object?> obj, string path, string key, bool required, bool placeholders)
        {
            string p = Child(path, key);
            if (!obj.TryGetValue(key, out object? v))
            {
                if (required)
                {
                    Error("field.missing", p, $"missing \"{key}\"", path);
                    return (false, null);
                }
                return (true, null);
            }
            if (v is not string s)
            {
                Error("field.type", p, $"\"{key}\" must be a string, not {TypeName(v)}");
                return (false, null);
            }
            if (IsBlank(s))
            {
                Error("value.empty", p, $"\"{key}\" is empty");
                return (false, null);
            }
            bool ok = true;
            foreach (char c in s)
            {
                if ((c < 0x20 && c != '\n') || c == 0x7F)
                {
                    Error("value.control", p, $"control character U+{((int)c).ToString("X4", CultureInfo.InvariantCulture)} (only line feeds are allowed)");
                    ok = false;
                    break;
                }
            }
            int k = s.IndexOf('{');
            while (k >= 0)
            {
                int end = placeholders ? PlaceholderEnd(s, k) : -1;
                if (end < 0)
                {
                    Error("value.placeholder", p, placeholders
                        ? "'{' starts no {data:<id>} placeholder (there are no other templates)"
                        : $"\"{key}\" holds no placeholders: only text may use {{data:<id>}}");
                    ok = false;
                    break;
                }
                k = s.IndexOf('{', end);
            }
            return (ok, ok ? s : null);
        }

        private IReadOnlyList<XrUiAnchor>? Anchors(object? v, bool present)
        {
            if (!present)
            {
                anchorIds = new HashSet<string>(StringComparer.Ordinal);
                return Array.Empty<XrUiAnchor>();
            }
            if (v is not IReadOnlyList<object?> list)
            {
                Error("field.type", "anchors", "\"anchors\" must be an array of objects");
                return null;
            }
            var output = new List<XrUiAnchor>();
            var ids = new HashSet<string>(StringComparer.Ordinal);
            bool ok = true;
            for (int n = 0; n < list.Count; n++)
            {
                string path = Index("anchors", n);
                if (list[n] is not IReadOnlyDictionary<string, object?> obj)
                {
                    Error("field.type", path, $"an anchor is an object, not {TypeName(list[n])}");
                    ok = false;
                    continue;
                }
                foreach (string key in obj.Keys)
                    if (!AnchorKeys.Contains(key)) UnknownField(Child(path, key), key);
                string? id = Id(obj, path, "id", true);
                if (id != null && !ids.Add(id))
                {
                    Error("value.duplicate", path + ".id", $"anchor \"{id}\" is declared twice");
                    ok = false;
                }
                string? entity = Id(obj, path, "entity", true, "entity:");
                (bool hOk, XrUiHighlight? h) = EnumValue<XrUiHighlight>(obj, path, "highlight", XrUiEnums.HighlightJson);
                (bool oOk, XrUiOffscreen? o) = EnumValue<XrUiOffscreen>(obj, path, "offscreen", XrUiEnums.OffscreenJson);
                if (id == null || entity == null || !hOk || !oOk) ok = false;
                else output.Add(new XrUiAnchor(id, entity, h ?? XrUiHighlight.None, o ?? XrUiOffscreen.None));
            }
            anchorIds = ids;
            return ok ? output.AsReadOnly() : null;
        }

        private IReadOnlyList<XrUiVoiceAlias>? Voice(object? v, bool present)
        {
            if (!present) return Array.Empty<XrUiVoiceAlias>();
            if (v is not IReadOnlyList<object?> list)
            {
                Error("field.type", "voice", "\"voice\" must be an array of {\"phrase\", \"action\"} objects");
                return null;
            }
            var output = new List<XrUiVoiceAlias>();
            bool ok = true;
            for (int n = 0; n < list.Count; n++)
            {
                string path = Index("voice", n);
                if (list[n] is not IReadOnlyDictionary<string, object?> obj)
                {
                    Error("field.type", path, $"a voice alias is an object, not {TypeName(list[n])}");
                    ok = false;
                    continue;
                }
                foreach (string key in obj.Keys)
                    if (!VoiceKeys.Contains(key)) UnknownField(Child(path, key), key);
                (bool pOk, string? phrase) = Display(obj, path, "phrase", true, false);
                string? action = Id(obj, path, "action", true);
                if (!pOk || phrase == null || action == null) ok = false;
                else output.Add(new XrUiVoiceAlias(phrase, action));
            }
            return ok ? output.AsReadOnly() : null;
        }

        private IReadOnlyList<XrUiNode>? Children(IReadOnlyDictionary<string, object?> obj, string path, Place place, int depth)
        {
            string p = path + ".children";
            if (!obj.TryGetValue("children", out object? v))
            {
                Error("field.missing", p, "missing \"children\"", path);
                return null;
            }
            if (v is not IReadOnlyList<object?> list)
            {
                Error("field.type", p, $"\"children\" must be an array of nodes, not {TypeName(v)}");
                return null;
            }
            if (list.Count == 0)
            {
                Error("value.empty", p, "\"children\" is empty");
                return null;
            }
            var output = new List<XrUiNode>();
            bool ok = true;
            for (int n = 0; n < list.Count; n++)
            {
                XrUiNode? node = Node(list[n], Index(p, n), place, depth + 1);
                if (node == null) ok = false;
                else output.Add(node);
            }
            return ok ? output.AsReadOnly() : null;
        }

        private static bool Allowed(string type, Place place) => place switch
        {
            Place.Root => type is "card" or "column",
            Place.RootColumn => !CoreTypes.Contains(type) || type == "card",
            Place.Content => type != "card",
            _ => type is "text" or "value" or "button",
        };

        private static string PlacementHint(Place place) => place switch
        {
            Place.Root => "the root must be a card or a column",
            Place.RootColumn => "the root column holds cards and kit nodes",
            Place.Content => "cards do not nest",
            _ => "list items are text, value or button nodes",
        };

        /// <summary>
        /// Checks the node at <paramref name="path"/>; null when it has an error. <paramref name="fallbackOf"/> is the
        /// place of the kit node a fallback replaces (null when this is not a fallback).
        /// </summary>
        private XrUiNode? Node(object? v, string path, Place place, int depth, Place? fallbackOf = null)
        {
            if (depth > XrUiFormat.MaxDepth)
            {
                Error("limit.depth", path, $"node at depth {depth}, deeper than {XrUiFormat.MaxDepth}");
                return null;
            }
            nodes++;
            if (v is not IReadOnlyDictionary<string, object?> obj)
            {
                Error("field.type", path, $"a node is an object with a \"type\", not {TypeName(v)}");
                return null;
            }
            if (!obj.TryGetValue("type", out object? t))
            {
                Error("field.missing", path + ".type", "missing \"type\"", path);
                return null;
            }
            if (t is not string type)
            {
                Error("field.type", path + ".type", $"\"type\" must be a string, not {TypeName(t)}");
                return null;
            }
            if (!CoreTypes.Contains(type)) return KitNode(obj, type, path, place, depth, fallbackOf);
            // A fallback inside the root column may be any core node: it is shown as a card in the default slot.
            bool ok = fallbackOf == Place.RootColumn || Allowed(type, place);
            if (!ok) Error("node.placement", path + ".type", $"\"{type}\" cannot be {Describe(place)}: {PlacementHint(place)}");
            HashSet<string> known = NodeKeys[type];
            foreach (string key in obj.Keys)
                if (!known.Contains(key)) UnknownField(Child(path, key), key);
            Place inner = type == "list" ? Place.List
                : type == "column" && place == Place.Root && fallbackOf == null ? Place.RootColumn
                : Place.Content;
            XrUiNode? node = Core(obj, type, path, inner, depth);
            return ok ? node : null;
        }

        private XrUiNode? Core(IReadOnlyDictionary<string, object?> obj, string type, string path, Place inner, int depth)
        {
            switch (type)
            {
                case "card":
                {
                    (bool sOk, XrUiSlot? slot) = EnumValue<XrUiSlot>(obj, path, "slot", XrUiEnums.SlotJson);
                    bool hasAnchor = obj.TryGetValue("anchor", out object? a);
                    string? anchor = null;
                    if (hasAnchor)
                    {
                        anchor = IdValue(a, path + ".anchor", "");
                        if (anchor != null && !anchorIds.Contains(anchor))
                            Error("ref.anchor", path + ".anchor", $"anchor \"{anchor}\" is not declared in \"anchors\"");
                    }
                    bool anchorOk = !hasAnchor || (anchor != null && anchorIds.Contains(anchor));
                    if (slot == XrUiSlot.BesideAnchor && !hasAnchor)
                        Error("field.missing", path + ".anchor", "a card in the slot \"beside-anchor\" names an \"anchor\"", path);
                    IReadOnlyList<XrUiNode>? children = Children(obj, path, inner, depth);
                    return sOk && anchorOk && !(slot == XrUiSlot.BesideAnchor && anchor == null) && children != null
                        ? new XrUiCard(slot, anchor, children)
                        : null;
                }
                case "row":
                {
                    IReadOnlyList<XrUiNode>? c = Children(obj, path, inner, depth);
                    return c == null ? null : new XrUiRow(c);
                }
                case "column":
                {
                    IReadOnlyList<XrUiNode>? c = Children(obj, path, inner, depth);
                    return c == null ? null : new XrUiColumn(c);
                }
                case "list":
                {
                    IReadOnlyList<XrUiNode>? c = Children(obj, path, inner, depth);
                    return c == null ? null : new XrUiList(c);
                }
                case "text":
                {
                    (bool rOk, XrUiTextRole? role) = EnumValue<XrUiTextRole>(obj, path, "role", XrUiEnums.TextRoleJson);
                    (bool tOk, string? text) = Display(obj, path, "text", true, true);
                    return rOk && tOk && text != null ? new XrUiText(role ?? XrUiTextRole.Body, text) : null;
                }
                case "value":
                {
                    (bool lOk, string? label) = Display(obj, path, "label", true, false);
                    string? data = Id(obj, path, "bind", true, "data:");
                    (bool uOk, string? unit) = Display(obj, path, "unit", false, false);
                    return lOk && label != null && data != null && uOk ? new XrUiValue(label, data, unit) : null;
                }
                case "status":
                {
                    (bool lOk, XrUiLevel? level) = EnumValue<XrUiLevel>(obj, path, "level", XrUiEnums.LevelJson);
                    if (!obj.ContainsKey("level")) Error("field.missing", path + ".level", "missing \"level\"", path);
                    (bool tOk, string? text) = Display(obj, path, "text", true, true);
                    return lOk && level != null && tOk && text != null ? new XrUiStatus(level.Value, text) : null;
                }
                case "icon":
                {
                    (bool nOk, string? name) = Icon(obj, path, "name", true);
                    (bool lOk, string? label) = Display(obj, path, "label", false, false);
                    return nOk && name != null && lOk ? new XrUiIcon(name, label) : null;
                }
                case "button":
                {
                    (bool lOk, string? label) = Display(obj, path, "label", true, false);
                    string? action = Id(obj, path, "action", true);
                    (bool cOk, XrUiConfirm? confirm) = EnumValue<XrUiConfirm>(obj, path, "confirm", XrUiEnums.ConfirmJson);
                    (bool iOk, string? icon) = Icon(obj, path, "icon", false);
                    return lOk && label != null && action != null && cOk && iOk ? new XrUiButton(label, action, confirm, icon) : null;
                }
                case "toggle":
                {
                    (bool lOk, string? label) = Display(obj, path, "label", true, false);
                    string? action = Id(obj, path, "action", true);
                    bool hasBind = obj.TryGetValue("bind", out object? b);
                    string? data = hasBind ? IdValue(b, path + ".bind", "data:") : null;
                    return lOk && label != null && action != null && (!hasBind || data != null) ? new XrUiToggle(label, action, data) : null;
                }
                case "hint":
                {
                    (bool tOk, string? text) = Display(obj, path, "text", true, true);
                    return tOk && text != null ? new XrUiHint(text) : null;
                }
                default:
                    return new XrUiDivider(); // "divider": the only other core type
            }
        }

        /// <summary>An icon name. An unknown name is an error, or a warning (kept, no glyph) in a newer minor version.</summary>
        private (bool Ok, string? Name) Icon(IReadOnlyDictionary<string, object?> obj, string path, string key, bool required)
        {
            string p = Child(path, key);
            if (!obj.TryGetValue(key, out object? v))
            {
                if (required)
                {
                    Error("field.missing", p, $"missing \"{key}\"", path);
                    return (false, null);
                }
                return (true, null);
            }
            if (v is not string s)
            {
                Error("field.type", p, $"\"{key}\" must be an icon name, not {TypeName(v)}");
                return (false, null);
            }
            if (XrUiIcons.Contains(s)) return (true, s);
            if (newer)
            {
                // Kept as written: a renderer shows no glyph for a name it does not know.
                Issue(XrUiSeverity.Warning, "value.enum", p, $"unknown icon \"{s}\" (not shown: the description is a newer minor version)");
                return (true, s);
            }
            Error("value.enum", p, $"unknown icon \"{s}\": see the icon list in docs/spec/ui.md");
            return (false, null);
        }

        private XrUiNode? KitNode(IReadOnlyDictionary<string, object?> obj, string type, string path, Place place, int depth, Place? fallbackOf)
        {
            bool ok = true;
            if (!IsTypeName(type))
            {
                Error("node.unknown", path + ".type", $"\"{type}\" is neither a core node type nor a kit node type \"<kit>.<node>\"");
                return null;
            }
            if (fallbackOf != null)
            {
                Error("node.fallback", path + ".type", $"a fallback must be a core node, not \"{type}\"");
                ok = false;
            }
            else if (place is Place.Root or Place.List)
            {
                Error("node.placement", path + ".type", $"\"{type}\" cannot be {Describe(place)}: {PlacementHint(place)}");
                ok = false;
            }
            int dot = type.IndexOf('.');
            string kit = dot < 0 ? "" : type.Substring(0, dot);
            if (kit.Length > 0 && !kits.Contains(kit))
            {
                Error("kit.undeclared", path + ".type", $"kit \"{kit}\" is not listed in \"kits\"");
                ok = false;
            }
            bool hasFallback = obj.ContainsKey("fallback");
            if (kit.Length == 0)
            {
                if (!hasFallback)
                {
                    Error("node.unknown", path + ".type", $"unknown node type \"{type}\" without a \"fallback\"");
                    ok = false;
                }
                else Issue(XrUiSeverity.Warning, "node.unknown", path + ".type", $"unknown node type \"{type}\": its fallback is shown");
            }
            var props = new OrderedDictionary<string, object?>(StringComparer.Ordinal);
            foreach (KeyValuePair<string, object?> kv in obj)
                if (kv.Key != "type" && kv.Key != "fallback") props[kv.Key] = kv.Value;
            if (props.TryGetValue("bind", out object? bind) && IdValue(bind, path + ".bind", "data:") == null) ok = false;
            if (props.TryGetValue("action", out object? action) && IdValue(action, path + ".action", "") == null) ok = false;
            XrUiNode? fallback = hasFallback ? Node(obj["fallback"], path + ".fallback", place, depth, place) : null;
            if (hasFallback && fallback == null) ok = false;
            return ok ? new XrUiKitNode(type, new ReadOnlyDictionary<string, object?>(props), fallback) : null;
        }
    }
}

/// <summary>Collects the action and data IDs of a description, in document order.</summary>
internal static class XrUiRefs
{
    public static IReadOnlyList<string> Actions(XrUiDoc doc)
    {
        var output = new List<string>();
        var seen = new HashSet<string>(StringComparer.Ordinal);
        void Add(string id)
        {
            if (seen.Add(id)) output.Add(id);
        }
        Walk(doc.Root, n =>
        {
            switch (n)
            {
                case XrUiButton b: Add(b.ActionId); break;
                case XrUiToggle t: Add(t.ActionId); break;
                case XrUiKitNode k when k.Properties.TryGetValue("action", out object? a) && a is string s: Add(s); break;
            }
        });
        foreach (XrUiVoiceAlias v in doc.Voice) Add(v.ActionId);
        return output.AsReadOnly();
    }

    public static IReadOnlyList<string> Data(XrUiDoc doc)
    {
        var output = new List<string>();
        var seen = new HashSet<string>(StringComparer.Ordinal);
        void Add(string id)
        {
            if (seen.Add(id)) output.Add(id);
        }
        // Every "{data:...}" in order, as the Kotlin regex \{data:([^}]*)\} finds them.
        void Text(string s)
        {
            const string open = "{data:";
            int k = s.IndexOf(open, StringComparison.Ordinal);
            while (k >= 0)
            {
                int end = s.IndexOf('}', k + open.Length);
                if (end < 0) return;
                Add(s.Substring(k + open.Length, end - k - open.Length));
                k = s.IndexOf(open, end + 1, StringComparison.Ordinal);
            }
        }
        Walk(doc.Root, n =>
        {
            switch (n)
            {
                case XrUiText t: Text(t.Text); break;
                case XrUiStatus s: Text(s.Text); break;
                case XrUiHint h: Text(h.Text); break;
                case XrUiValue v: Add(v.DataId); break;
                case XrUiToggle t when t.DataId != null: Add(t.DataId); break;
                case XrUiKitNode k when k.Properties.TryGetValue("bind", out object? b) && b is string s:
                    Add(s.StartsWith("data:", StringComparison.Ordinal) ? s.Substring(5) : s);
                    break;
            }
        });
        return output.AsReadOnly();
    }

    private static void Walk(XrUiNode n, Action<XrUiNode> visit)
    {
        visit(n);
        foreach (XrUiNode c in n.Children) Walk(c, visit);
        if (n.Fallback != null) Walk(n.Fallback, visit);
    }
}

/// <summary>Writes the canonical form (docs/spec/ui.md, "Canonical form").</summary>
internal static class XrUiWriter
{
    public static string Doc(XrUiDoc d)
    {
        var o = new StringBuilder();
        o.Append("{\"schema\":");
        StrictJson.WriteString(o, $"{XrUiFormat.Name}/{d.Version}");
        if (d.Kits.Count > 0)
        {
            o.Append(",\"kits\":[");
            for (int n = 0; n < d.Kits.Count; n++)
            {
                if (n > 0) o.Append(',');
                StrictJson.WriteString(o, d.Kits[n].ToString());
            }
            o.Append(']');
        }
        o.Append(",\"id\":");
        StrictJson.WriteString(o, d.Id);
        if (d.Anchors.Count > 0)
        {
            o.Append(",\"anchors\":[");
            for (int n = 0; n < d.Anchors.Count; n++)
            {
                XrUiAnchor a = d.Anchors[n];
                if (n > 0) o.Append(',');
                o.Append("{\"id\":");
                StrictJson.WriteString(o, a.Id);
                o.Append(",\"entity\":");
                StrictJson.WriteString(o, "entity:" + a.EntityId);
                if (a.Highlight != XrUiHighlight.None) Field(o, "highlight", a.Highlight.ToJson());
                if (a.Offscreen != XrUiOffscreen.None) Field(o, "offscreen", a.Offscreen.ToJson());
                o.Append('}');
            }
            o.Append(']');
        }
        o.Append(",\"root\":");
        Node(o, d.Root);
        if (d.Voice.Count > 0)
        {
            o.Append(",\"voice\":[");
            for (int n = 0; n < d.Voice.Count; n++)
            {
                if (n > 0) o.Append(',');
                o.Append("{\"phrase\":");
                StrictJson.WriteString(o, d.Voice[n].Phrase);
                Field(o, "action", d.Voice[n].ActionId);
                o.Append('}');
            }
            o.Append(']');
        }
        return o.Append('}').ToString();
    }

    private static void Field(StringBuilder o, string key, string? value)
    {
        if (value == null) return;
        o.Append(",\"").Append(key).Append("\":");
        StrictJson.WriteString(o, value);
    }

    public static void Node(StringBuilder o, XrUiNode n)
    {
        o.Append("{\"type\":");
        StrictJson.WriteString(o, n.Type);
        switch (n)
        {
            case XrUiCard c:
                Field(o, "slot", c.Slot?.ToJson());
                Field(o, "anchor", c.AnchorId);
                break;
            case XrUiText t:
                if (t.Role != XrUiTextRole.Body) Field(o, "role", t.Role.ToJson());
                Field(o, "text", t.Text);
                break;
            case XrUiValue v:
                Field(o, "label", v.Label);
                Field(o, "bind", "data:" + v.DataId);
                Field(o, "unit", v.Unit);
                break;
            case XrUiStatus s:
                Field(o, "level", s.Level.ToJson());
                Field(o, "text", s.Text);
                break;
            case XrUiIcon i:
                Field(o, "name", i.Name);
                Field(o, "label", i.Label);
                break;
            case XrUiButton b:
                Field(o, "label", b.Label);
                Field(o, "action", b.ActionId);
                Field(o, "confirm", b.Confirm?.ToJson());
                Field(o, "icon", b.Icon);
                break;
            case XrUiToggle t:
                Field(o, "label", t.Label);
                Field(o, "action", t.ActionId);
                Field(o, "bind", t.DataId == null ? null : "data:" + t.DataId);
                break;
            case XrUiHint h:
                Field(o, "text", h.Text);
                break;
            case XrUiKitNode k:
                foreach (string key in k.Properties.Keys.OrderBy(x => x, StringComparer.Ordinal))
                {
                    o.Append(',');
                    StrictJson.WriteString(o, key);
                    o.Append(':');
                    StrictJson.Write(o, Canonical(k.Properties[key]));
                }
                break;
        }
        if (n is XrUiCard or XrUiRow or XrUiColumn or XrUiList)
        {
            o.Append(",\"children\":[");
            for (int k = 0; k < n.Children.Count; k++)
            {
                if (k > 0) o.Append(',');
                Node(o, n.Children[k]);
            }
            o.Append(']');
        }
        if (n.Fallback != null)
        {
            o.Append(",\"fallback\":");
            Node(o, n.Fallback);
        }
        o.Append('}');
    }

    /// <summary>Kit property values with object keys sorted, so the canonical form does not depend on the input's key order.</summary>
    private static object? Canonical(object? v)
    {
        switch (v)
        {
            case IReadOnlyDictionary<string, object?> map:
                var sorted = new OrderedDictionary<string, object?>(StringComparer.Ordinal);
                foreach (string key in map.Keys.OrderBy(x => x, StringComparer.Ordinal)) sorted[key] = Canonical(map[key]);
                return new ReadOnlyDictionary<string, object?>(sorted);
            case IReadOnlyList<object?> list:
                var output = new object?[list.Count];
                for (int k = 0; k < list.Count; k++) output[k] = Canonical(list[k]);
                return output;
            default:
                return v;
        }
    }
}
