// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.Globalization;
using System.Text;

namespace DataMesh.Xr.Spec;

/// <summary>A JSON syntax or encoding error: the first one found stops reading (docs/spec/ui.md, "Errors").</summary>
internal sealed class JsonError : Exception
{
    public JsonError(string code, string path, string message, int line, int column) : base(message)
    {
        Code = code;
        Path = path;
        Line = line;
        Column = column;
    }

    public string Code { get; }

    public string Path { get; }

    public int Line { get; }

    public int Column { get; }
}

/// <summary>
/// A strict RFC 8259 JSON reader for UI descriptions, the port of the Kotlin toolkit-spec's StrictJson. Objects become
/// read-only dictionaries that keep key order, arrays read-only lists, numbers doubles. It rejects duplicate keys,
/// comments, trailing commas, leading zeros, raw control characters in strings, unpaired surrogates and any whitespace
/// other than space, tab, line feed and carriage return, and it refuses nesting deeper than the limit before it can
/// exhaust the stack.
/// </summary>
/// <remarks>
/// It records the offset of every value under its document path, so later checks can report the line and column where
/// a value starts (<see cref="LineColumn"/>). Paths are written as in docs/spec/ui.md: <c>root.children[3].label</c>;
/// the document itself is the empty path.
/// </remarks>
internal sealed class StrictJson
{
    private readonly string s;
    private readonly int maxNesting;
    private int i;
    private int nesting;

    private StrictJson(string s, int maxNesting)
    {
        this.s = s;
        this.maxNesting = maxNesting;
    }

    public Dictionary<string, int> Offsets { get; } = new(StringComparer.Ordinal);

    private JsonError Fail(string code, string path, string message, int at)
    {
        (int line, int column) = LineColumn(s, at);
        return new JsonError(code, path, message, line, column);
    }

    private JsonError Syntax(string path, string message) => Fail("json.syntax", path, message, i);

    private JsonError Syntax(string path, string message, int at) => Fail("json.syntax", path, message, at);

    private void SkipSpace()
    {
        while (i < s.Length)
        {
            char c = s[i];
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') i++;
            else return;
        }
    }

    /// <summary>Kotlin's <c>Char.isWhitespace()</c>: Java's whitespace or a Unicode space separator.</summary>
    internal static bool IsKotlinWhitespace(char c)
    {
        if (c is (>= '\t' and <= '\r') or (>= '\u001C' and <= '\u001F')) return true;
        UnicodeCategory k = char.GetUnicodeCategory(c);
        return k is UnicodeCategory.SpaceSeparator or UnicodeCategory.LineSeparator or UnicodeCategory.ParagraphSeparator;
    }

    /// <summary>
    /// The character at <paramref name="at"/> for a message: the whole code point (a surrogate pair is one), written
    /// <c>'x' (U+0078)</c>, or <c>character U+000A</c> when it is a control character, whitespace or an unpaired surrogate.
    /// </summary>
    private static string Describe(string s, int at)
    {
        char c = s[at];
        bool pair = char.IsHighSurrogate(c) && at + 1 < s.Length && char.IsLowSurrogate(s[at + 1]);
        int cp = pair ? char.ConvertToUtf32(c, s[at + 1]) : c;
        string hex = "U+" + cp.ToString("X4", CultureInfo.InvariantCulture);
        bool hidden = cp < 0x20 || cp is >= 0x7F and <= 0x9F || cp is >= 0xD800 and <= 0xDFFF || (cp <= 0xFFFF && IsKotlinWhitespace(c));
        return hidden ? "character " + hex : "'" + (pair ? s.Substring(at, 2) : c.ToString()) + "' (" + hex + ")";
    }

    private object? Value(string path)
    {
        SkipSpace();
        if (i >= s.Length) throw Syntax(path, "unexpected end of input, expected a value");
        Offsets[path] = i;
        char c = s[i];
        switch (c)
        {
            case '{':
            case '[':
                if (++nesting > maxNesting) throw Fail("limit.depth", path, $"JSON nesting deeper than {maxNesting} levels", i);
                object v = c == '{' ? Obj(path) : Array(path);
                nesting--;
                return v;
            case '"': return String(path);
            case 't': return Word(path, "true", true);
            case 'f': return Word(path, "false", false);
            case 'n': return Word(path, "null", null);
            default:
                if (c == '-' || c is >= '0' and <= '9') return Number(path);
                throw Syntax(path, $"unexpected {Describe(s, i)}, expected a value");
        }
    }

    private object? Word(string path, string w, object? v)
    {
        if (!s.AsSpan(i).StartsWith(w, StringComparison.Ordinal)) throw Syntax(path, $"unexpected {Describe(s, i)}, expected a value");
        i += w.Length;
        return v;
    }

    private void Digits(string path)
    {
        if (i >= s.Length || s[i] is < '0' or > '9') throw Syntax(path, "malformed number: expected a digit");
        while (i < s.Length && s[i] is >= '0' and <= '9') i++;
    }

    private double Number(string path)
    {
        int start = i;
        if (s[i] == '-') i++;
        if (i < s.Length && s[i] == '0')
        {
            i++;
            if (i < s.Length && s[i] is >= '0' and <= '9') throw Syntax(path, "malformed number: leading zero", start);
        }
        else Digits(path);
        if (i < s.Length && s[i] == '.')
        {
            i++;
            Digits(path);
        }
        if (i < s.Length && (s[i] == 'e' || s[i] == 'E'))
        {
            i++;
            if (i < s.Length && (s[i] == '+' || s[i] == '-')) i++;
            Digits(path);
        }
        double v = double.Parse(s.AsSpan(start, i - start), NumberStyles.Float, CultureInfo.InvariantCulture);
        if (double.IsInfinity(v)) throw Syntax(path, "number out of range", start);
        return v;
    }

    private static int HexDigit(char c) => c switch
    {
        >= '0' and <= '9' => c - '0',
        >= 'a' and <= 'f' => c - 'a' + 10,
        >= 'A' and <= 'F' => c - 'A' + 10,
        _ => -1,
    };

    private int Hex4(string path)
    {
        if (i + 4 > s.Length) throw Syntax(path, "malformed \\u escape");
        int v = 0;
        for (int k = 0; k < 4; k++)
        {
            int d = HexDigit(s[i + k]);
            if (d < 0) throw Syntax(path, "malformed \\u escape");
            v = v * 16 + d;
        }
        i += 4;
        return v;
    }

    private static string Unpaired(int u) => "unpaired surrogate \\u" + u.ToString("X4", CultureInfo.InvariantCulture);

    private string String(string path)
    {
        int open = i;
        i++;
        // Most strings have no escapes: take them as one slice.
        int run = i;
        StringBuilder? b = null;
        while (true)
        {
            if (i >= s.Length) throw Syntax(path, "unterminated string", open);
            char c = s[i];
            if (c == '"')
            {
                string tail = s.Substring(run, i - run);
                i++;
                return b == null ? tail : b.Append(tail).ToString();
            }
            if (c == '\\')
            {
                b ??= new StringBuilder();
                b.Append(s, run, i - run);
                i++;
                if (i >= s.Length) throw Syntax(path, "unterminated string", open);
                char e = s[i++];
                switch (e)
                {
                    case '"':
                    case '\\':
                    case '/': b.Append(e); break;
                    case 'b': b.Append('\b'); break;
                    case 'f': b.Append('\f'); break;
                    case 'n': b.Append('\n'); break;
                    case 'r': b.Append('\r'); break;
                    case 't': b.Append('\t'); break;
                    case 'u':
                        int at = i - 2;
                        int u = Hex4(path);
                        if (u is >= 0xD800 and <= 0xDBFF)
                        {
                            if (i + 1 >= s.Length || s[i] != '\\' || s[i + 1] != 'u') throw Fail("json.encoding", path, Unpaired(u), at);
                            i += 2;
                            int low = Hex4(path);
                            if (low is < 0xDC00 or > 0xDFFF) throw Fail("json.encoding", path, Unpaired(u), at);
                            b.Append((char)u).Append((char)low);
                        }
                        else if (u is >= 0xDC00 and <= 0xDFFF) throw Fail("json.encoding", path, Unpaired(u), at);
                        else b.Append((char)u);
                        break;
                    default: throw Syntax(path, "malformed escape \\" + e, i - 2);
                }
                run = i;
                continue;
            }
            if (c < 0x20) throw Syntax(path, $"raw control character U+{((int)c).ToString("X4", CultureInfo.InvariantCulture)} in a string (escape it)");
            i++;
        }
    }

    private static string Index(string path, int n) => path + "[" + n.ToString(CultureInfo.InvariantCulture) + "]";

    private IReadOnlyList<object?> Array(string path)
    {
        i++;
        var output = new List<object?>();
        SkipSpace();
        if (i < s.Length && s[i] == ']')
        {
            i++;
            return output.AsReadOnly();
        }
        while (true)
        {
            output.Add(Value(Index(path, output.Count)));
            SkipSpace();
            if (i >= s.Length) throw Syntax(path, "unexpected end of input, expected ',' or ']'");
            switch (s[i])
            {
                case ',':
                    i++;
                    SkipSpace();
                    if (i < s.Length && s[i] == ']') throw Syntax(path, "trailing comma before ']'");
                    break;
                case ']':
                    i++;
                    return output.AsReadOnly();
                default: throw Syntax(path, $"unexpected {Describe(s, i)}, expected ',' or ']'");
            }
        }
    }

    private IReadOnlyDictionary<string, object?> Obj(string path)
    {
        i++;
        var output = new OrderedDictionary<string, object?>(StringComparer.Ordinal);
        SkipSpace();
        if (i < s.Length && s[i] == '}')
        {
            i++;
            return new ReadOnlyDictionary<string, object?>(output);
        }
        while (true)
        {
            SkipSpace();
            if (i >= s.Length) throw Syntax(path, "unexpected end of input, expected a key");
            if (s[i] != '"') throw Syntax(path, s[i] == '}' ? "trailing comma before '}'" : $"unexpected {Describe(s, i)}, expected a key in quotes");
            int keyAt = i;
            string key = String(path);
            string child = path.Length == 0 ? key : path + "." + key;
            if (output.ContainsKey(key)) throw Fail("json.duplicate-key", child, $"duplicate key \"{key}\"", keyAt);
            SkipSpace();
            if (i >= s.Length || s[i] != ':') throw Syntax(child, "expected ':' after the key");
            i++;
            output[key] = Value(child);
            SkipSpace();
            if (i >= s.Length) throw Syntax(path, "unexpected end of input, expected ',' or '}'");
            switch (s[i])
            {
                case ',': i++; break;
                case '}':
                    i++;
                    return new ReadOnlyDictionary<string, object?>(output);
                default: throw Syntax(path, $"unexpected {Describe(s, i)}, expected ',' or '}}'");
            }
        }
    }

    /// <summary>
    /// The start of the first ill-formed UTF-8 sequence in <paramref name="bytes"/> (Unicode table 3-7: no overlong
    /// forms, no encoded surrogates, nothing above U+10FFFF), or -1 when they are well formed.
    /// </summary>
    private static int FirstIllFormed(byte[] bytes)
    {
        int k = 0;
        while (k < bytes.Length)
        {
            int b0 = bytes[k];
            if (b0 < 0x80)
            {
                k++;
                continue;
            }
            int n;
            int lo = 0x80, hi = 0xBF;
            if (b0 is >= 0xC2 and <= 0xDF) n = 1;
            else if (b0 is >= 0xE0 and <= 0xEF)
            {
                n = 2;
                if (b0 == 0xE0) lo = 0xA0;
                else if (b0 == 0xED) hi = 0x9F;
            }
            else if (b0 is >= 0xF0 and <= 0xF4)
            {
                n = 3;
                if (b0 == 0xF0) lo = 0x90;
                else if (b0 == 0xF4) hi = 0x8F;
            }
            else return k;
            if (k + n >= bytes.Length) return k;
            if (bytes[k + 1] < lo || bytes[k + 1] > hi) return k;
            for (int m = 2; m <= n; m++)
                if (bytes[k + m] is < 0x80 or > 0xBF) return k;
            k += n + 1;
        }
        return -1;
    }

    /// <summary>Decodes <paramref name="bytes"/> as UTF-8, refusing malformed sequences and a byte order mark.</summary>
    public static string Decode(byte[] bytes)
    {
        if (bytes.Length >= 3 && bytes[0] == 0xEF && bytes[1] == 0xBB && bytes[2] == 0xBF)
            throw new JsonError("json.encoding", "", "byte order mark at the start (write UTF-8 without one)", 1, 1);
        int bad = FirstIllFormed(bytes);
        if (bad >= 0) throw new JsonError("json.encoding", "", $"invalid UTF-8 at byte offset {bad}", 0, 0);
        return Encoding.UTF8.GetString(bytes);
    }

    /// <summary>Rejects a string holding an unpaired surrogate (it cannot be encoded as UTF-8).</summary>
    public static void CheckSurrogates(string text)
    {
        int k = 0;
        while (k < text.Length)
        {
            char c = text[k];
            if (char.IsHighSurrogate(c) && k + 1 < text.Length && char.IsLowSurrogate(text[k + 1])) k += 2;
            else if (char.IsSurrogate(c))
                throw new JsonError("json.encoding", "", "unpaired surrogate U+" + ((int)c).ToString("X4", CultureInfo.InvariantCulture), 0, 0);
            else k++;
        }
    }

    /// <summary>The number of code points in <c>text[start..end)</c>; an unpaired surrogate counts as one.</summary>
    public static int CodePointCount(string text, int start, int end)
    {
        int n = 0;
        for (int k = start; k < end; k++)
        {
            if (char.IsHighSurrogate(text[k]) && k + 1 < end && char.IsLowSurrogate(text[k + 1])) k++;
            n++;
        }
        return n;
    }

    /// <summary>The line and column (1-based; columns in code points) of the character at <paramref name="offset"/>.</summary>
    public static (int Line, int Column) LineColumn(string text, int offset)
    {
        int at = Math.Min(offset, text.Length);
        int line = 1;
        int start = 0;
        for (int k = 0; k < at; k++)
        {
            if (text[k] == '\n')
            {
                line++;
                start = k + 1;
            }
        }
        return (line, CodePointCount(text, start, at) + 1);
    }

    /// <summary>The value in <paramref name="text"/>, with the offsets of its values by path. Throws <see cref="JsonError"/>.</summary>
    public static (object? Value, Dictionary<string, int> Offsets) Read(string text, int maxNesting)
    {
        var p = new StrictJson(text, maxNesting);
        object? v = p.Value("");
        p.SkipSpace();
        if (p.i != text.Length) throw p.Syntax("", $"unexpected {Describe(text, p.i)} after the value");
        return (v, p.Offsets);
    }

    /// <summary>Appends <paramref name="v"/> (a value as <see cref="Read"/> returns it, or a number) as compact JSON.</summary>
    public static void Write(StringBuilder output, object? v)
    {
        switch (v)
        {
            case null: output.Append("null"); break;
            case bool b: output.Append(b ? "true" : "false"); break;
            case string str: WriteString(output, str); break;
            case double d: WriteNumber(output, d); break;
            case float f: WriteNumber(output, f); break;
            case int n: WriteNumber(output, n); break;
            case long l: WriteNumber(output, l); break;
            case IReadOnlyDictionary<string, object?> map:
                output.Append('{');
                bool first = true;
                foreach (KeyValuePair<string, object?> kv in map)
                {
                    if (!first) output.Append(',');
                    first = false;
                    WriteString(output, kv.Key);
                    output.Append(':');
                    Write(output, kv.Value);
                }
                output.Append('}');
                break;
            case IReadOnlyList<object?> list:
                output.Append('[');
                for (int n = 0; n < list.Count; n++)
                {
                    if (n > 0) output.Append(',');
                    Write(output, list[n]);
                }
                output.Append(']');
                break;
            default: throw new ArgumentException("not a JSON value: " + v.GetType().FullName);
        }
    }

    /// <summary>A number: whole numbers below 2^53 without a decimal point, others as Java's Double.toString writes them.</summary>
    public static void WriteNumber(StringBuilder output, double d)
    {
        if (double.IsNaN(d) || double.IsInfinity(d)) throw new ArgumentException("JSON has no NaN or infinity");
        if (d == Math.Round(d) && Math.Abs(d) < 9.007199254740992E15) output.Append(((long)d).ToString(CultureInfo.InvariantCulture));
        else output.Append(JavaDouble(d));
    }

    /// <summary>
    /// <paramref name="d"/> (finite, not whole or at least 2^53) as Java's <c>Double.toString</c> writes it since JDK 19:
    /// the shortest digits that round-trip, plain for 10^-3 &lt;= |d| &lt; 10^7 (<c>0.25</c>), otherwise
    /// <c>d.dddE[-]n</c> (<c>1.0E-5</c>, <c>1.0E21</c>).
    /// </summary>
    internal static string JavaDouble(double d)
    {
        string r = d.ToString("R", CultureInfo.InvariantCulture);
        bool negative = r[0] == '-';
        if (negative) r = r.Substring(1);
        int e = r.IndexOfAny(new[] { 'E', 'e' });
        int exp = e < 0 ? 0 : int.Parse(r.AsSpan(e + 1), NumberStyles.AllowLeadingSign, CultureInfo.InvariantCulture);
        string mantissa = e < 0 ? r : r.Substring(0, e);
        int dot = mantissa.IndexOf('.');
        string digits = dot < 0 ? mantissa : mantissa.Remove(dot, 1);
        // The decimal point sits after `point` digits.
        int point = (dot < 0 ? mantissa.Length : dot) + exp;
        int lead = 0;
        while (lead < digits.Length - 1 && digits[lead] == '0') lead++;
        digits = digits.Substring(lead);
        point -= lead;
        digits = digits.TrimEnd('0');
        if (digits.Length == 0) digits = "0";
        if (digits.Length == 1)
        {
            // Java always has two digits to choose from (d.d) and takes the closer one when it still round-trips:
            // 4.9E-324, not 5.0E-324. Only subnormal numbers are wide enough for this to differ.
            string two = Math.Abs(d).ToString("E1", CultureInfo.InvariantCulture);
            if (double.Parse(two, NumberStyles.Float, CultureInfo.InvariantCulture) == Math.Abs(d) && two[0] != '0')
            {
                digits = (two.Substring(0, 1) + two.Substring(2, 1)).TrimEnd('0');
                point = int.Parse(two.AsSpan(4), NumberStyles.AllowLeadingSign, CultureInfo.InvariantCulture) + 1;
            }
        }
        var b = new StringBuilder();
        if (negative) b.Append('-');
        double a = Math.Abs(d);
        if (a >= 1e-3 && a < 1e7)
        {
            if (point <= 0) b.Append("0.").Append('0', -point).Append(digits);
            else if (point >= digits.Length) b.Append(digits).Append('0', point - digits.Length).Append(".0");
            else b.Append(digits, 0, point).Append('.').Append(digits, point, digits.Length - point);
        }
        else
        {
            b.Append(digits[0]).Append('.');
            if (digits.Length > 1) b.Append(digits, 1, digits.Length - 1);
            else b.Append('0');
            b.Append('E').Append((point - 1).ToString(CultureInfo.InvariantCulture));
        }
        return b.ToString();
    }

    /// <summary>A JSON string: only <c>"</c>, <c>\</c>, control characters and DEL escaped.</summary>
    public static void WriteString(StringBuilder output, string str)
    {
        output.Append('"');
        foreach (char c in str)
        {
            switch (c)
            {
                case '"': output.Append("\\\""); break;
                case '\\': output.Append("\\\\"); break;
                case '\n': output.Append("\\n"); break;
                case '\r': output.Append("\\r"); break;
                case '\t': output.Append("\\t"); break;
                default:
                    if (c < 0x20 || c == 0x7F) output.Append("\\u").Append(((int)c).ToString("x4", CultureInfo.InvariantCulture));
                    else output.Append(c);
                    break;
            }
        }
        output.Append('"');
    }
}
