// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Globalization;
using System.Text;
using DataMesh.Xr.Commands;

namespace DataMesh.Xr.Voice;

/// <summary>
/// Matches recognised text to a command. A command's phrases are its <see cref="XrCommand.EffectivePhrases"/> (its
/// <see cref="XrCommand.Phrases"/>, or the label when it has none) plus any aliases. Only enabled commands match. The
/// rules, in order:
/// <list type="number">
/// <item><b>Exact</b>: the normalised text equals a phrase.</item>
/// <item><b>Contains</b>: the text contains a phrase ("go to the next page" contains "next page"). The longest phrase
/// wins, then the earlier command. In scripts written with spaces, a phrase must sit on word boundaries ("next" is not
/// found in "nextdoor"); in scripts written without spaces (Chinese, Japanese, Thai and similar) any substring
/// counts.</item>
/// </list>
/// Normalisation (<see cref="Normalize"/>) applies Unicode NFKC (full-width letters become ASCII), lower-cases with the
/// culture, turns punctuation and symbols into spaces and collapses whitespace.
/// </summary>
public sealed class CommandMatcher
{
    private readonly CultureInfo culture;
    private readonly Func<XrCommand, IEnumerable<string>> aliases;
    private readonly bool turkic;

    /// <summary>
    /// A matcher lower-casing with <paramref name="culture"/> (the invariant culture by default; for example Turkish
    /// dotted and dotless i) and with extra phrases from <paramref name="aliases"/> (none by default).
    /// </summary>
    public CommandMatcher(CultureInfo? culture = null, Func<XrCommand, IEnumerable<string>>? aliases = null)
    {
        this.culture = culture ?? CultureInfo.InvariantCulture;
        this.aliases = aliases ?? (_ => Array.Empty<string>());
        string lang = this.culture.TwoLetterISOLanguageName;
        turkic = lang == "tr" || lang == "az";
    }

    /// <summary>A matcher whose extra phrases are looked up by command label in <paramref name="aliasesByLabel"/>.</summary>
    public CommandMatcher(IReadOnlyDictionary<string, IReadOnlyCollection<string>> aliasesByLabel, CultureInfo? culture = null)
        : this(culture, c => aliasesByLabel.TryGetValue(c.Label, out IReadOnlyCollection<string>? a) ? a : Array.Empty<string>()) { }

    /// <summary>The enabled command that <paramref name="text"/> names, or null.</summary>
    public XrCommand? Match(string text, IReadOnlyList<XrCommand> commands)
    {
        string t = Normalize(text);
        if (t.Length == 0) return null;
        var candidates = new List<(XrCommand Command, List<string> Phrases)>();
        foreach (XrCommand c in commands)
        {
            if (c.Enabled) candidates.Add((c, PhrasesOf(c)));
        }
        foreach ((XrCommand c, List<string> ps) in candidates)
        {
            if (ps.Contains(t)) return c;
        }
        XrCommand? best = null;
        int bestLength = 0;
        foreach ((XrCommand c, List<string> ps) in candidates)
        {
            foreach (string p in ps)
            {
                if (p.Length > bestLength && ContainsPhrase(t, p)) { best = c; bestLength = p.Length; }
            }
        }
        return best;
    }

    /// <summary>The first alternative of <paramref name="result"/> that names a command, tried most likely first, or null.</summary>
    public XrCommand? Match(SpeechResult result, IReadOnlyList<XrCommand> commands)
    {
        foreach (SpeechAlternative a in result.Alternatives)
        {
            if (Match(a.Text, commands) is XrCommand c) return c;
        }
        return null;
    }

    /// <summary>
    /// Every normalised phrase of the enabled <paramref name="commands"/> (phrases and aliases), without duplicates: for
    /// example a grammar for an engine that recognises a fixed phrase list.
    /// </summary>
    public IReadOnlyList<string> Phrases(IReadOnlyList<XrCommand> commands)
    {
        var all = new List<string>();
        foreach (XrCommand c in commands)
        {
            if (!c.Enabled) continue;
            foreach (string p in PhrasesOf(c))
            {
                if (!all.Contains(p)) all.Add(p);
            }
        }
        return all;
    }

    /// <summary><paramref name="text"/> as the matcher compares it: NFKC, lower case, punctuation as spaces, single spaces, trimmed.</summary>
    public string Normalize(string text)
    {
        string folded = text.Normalize(NormalizationForm.FormKC);
        // Unicode special casing outside Turkic languages: capital I with a dot becomes i plus a combining dot.
        if (!turkic) folded = folded.Replace("\u0130", "i\u0307");
        folded = folded.ToLower(culture);
        var sb = new StringBuilder(folded.Length);
        bool space = false;
        foreach (char ch in folded)
        {
            UnicodeCategory cat = char.GetUnicodeCategory(ch);
            bool keep = char.IsLetterOrDigit(ch) || cat == UnicodeCategory.NonSpacingMark || cat == UnicodeCategory.SpacingCombiningMark;
            if (keep)
            {
                if (space && sb.Length > 0) sb.Append(' ');
                sb.Append(ch);
                space = false;
            }
            else
            {
                space = true;
            }
        }
        return sb.ToString();
    }

    private List<string> PhrasesOf(XrCommand c)
    {
        var list = new List<string>();
        foreach (string p in c.EffectivePhrases) Add(list, p);
        foreach (string p in aliases(c)) Add(list, p);
        return list;
    }

    private void Add(List<string> list, string phrase)
    {
        string n = Normalize(phrase);
        if (n.Length > 0 && !list.Contains(n)) list.Add(n);
    }

    /// <summary>Whether <paramref name="phrase"/> occurs in <paramref name="text"/> on word boundaries; a side next to an unspaced-script letter is a boundary.</summary>
    internal static bool ContainsPhrase(string text, string phrase)
    {
        int from = 0;
        while (true)
        {
            int i = text.IndexOf(phrase, from, StringComparison.Ordinal);
            if (i < 0) return false;
            int end = i + phrase.Length;
            bool startOk = i == 0 || text[i - 1] == ' ' || IsUnspaced(text[i - 1]) || IsUnspaced(phrase[0]);
            bool endOk = end == text.Length || text[end] == ' ' || IsUnspaced(text[end]) || IsUnspaced(phrase[phrase.Length - 1]);
            if (startOk && endOk) return true;
            from = i + 1;
        }
    }

    /// <summary>
    /// Letters of scripts written without spaces between words (Han, Hiragana, Katakana, Thai, Lao, Khmer, Myanmar,
    /// Tibetan; Basic Multilingual Plane blocks) and the Japanese long-vowel mark, U+30FC.
    /// </summary>
    internal static bool IsUnspaced(char ch) => ch switch
    {
        >= '\u0E00' and <= '\u0EFF' => true, // Thai, Lao
        >= '\u0F00' and <= '\u0FFF' => true, // Tibetan
        >= '\u1000' and <= '\u109F' => true, // Myanmar
        >= '\u1780' and <= '\u17FF' => true, // Khmer
        >= '\u19E0' and <= '\u19FF' => true, // Khmer symbols
        >= '\u2E80' and <= '\u2FDF' => true, // CJK and Kangxi radicals
        '\u3005' or '\u3007' => true, // ideographic iteration mark and zero
        >= '\u3021' and <= '\u3029' => true, // Hangzhou numerals
        >= '\u3038' and <= '\u303B' => true,
        >= '\u3041' and <= '\u3096' => true, // Hiragana
        >= '\u309D' and <= '\u309F' => true,
        >= '\u30A1' and <= '\u30FA' => true, // Katakana
        >= '\u30FC' and <= '\u30FF' => true, // long-vowel mark, Katakana iteration marks
        >= '\u31F0' and <= '\u31FF' => true, // Katakana phonetic extensions
        >= '\u3400' and <= '\u4DBF' => true, // CJK extension A
        >= '\u4E00' and <= '\u9FFF' => true, // CJK unified ideographs
        >= '\uA9E0' and <= '\uA9FF' => true, // Myanmar extended B
        >= '\uAA60' and <= '\uAA7F' => true, // Myanmar extended A
        >= '\uF900' and <= '\uFAFF' => true, // CJK compatibility ideographs
        >= '\uFF66' and <= '\uFF9D' => true, // half-width Katakana
        _ => false,
    };
}
