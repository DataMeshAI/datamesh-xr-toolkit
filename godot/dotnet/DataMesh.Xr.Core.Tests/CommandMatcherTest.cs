// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Globalization;
using DataMesh.Xr.Commands;
using DataMesh.Xr.Voice;
using Xunit;

namespace DataMesh.Xr.Tests;

/// <summary>Mirrors the Kotlin CommandMatcherTest. Non-Latin phrases are written as \u escapes: sources contain no CJK characters.</summary>
public class CommandMatcherTest
{
    private static XrCommand Cmd(string label, bool enabled = true, params string[] phrases) =>
        new(label.ToLowerInvariant(), label, Phrases: phrases.Length == 0 ? null : phrases, Enabled: enabled);

    private static readonly XrCommand[] Commands = { Cmd("Next"), Cmd("Next page"), Cmd("Settings", enabled: false) };
    private readonly CommandMatcher matcher = new();

    private static Dictionary<string, IReadOnlyCollection<string>> Aliases(string label, params string[] phrases) => new() { [label] = phrases };

    [Fact]
    public void ExactMatchWinsIgnoringCaseAndSpaces()
    {
        Assert.Equal("Next page", matcher.Match("  next   PAGE ", Commands)?.Label);
        Assert.Equal("Next", matcher.Match("next", Commands)?.Label);
    }

    [Fact]
    public void PhraseContainingALabelMatches() => Assert.Equal("Next", matcher.Match("go to next", Commands)?.Label);

    [Fact]
    public void TheLongestContainedPhraseWins() => Assert.Equal("Next page", matcher.Match("go to the next page please", Commands)?.Label);

    [Fact]
    public void DisabledAndUnknownDoNotMatch()
    {
        Assert.Null(matcher.Match("settings", Commands));
        Assert.Null(matcher.Match("hello", Commands));
        Assert.Null(matcher.Match("   ", Commands));
        Assert.Null(matcher.Match("?!", Commands));
    }

    [Fact]
    public void PunctuationIsIgnored()
    {
        Assert.Equal("Next page", matcher.Match("Next, page!", Commands)?.Label);
        Assert.Equal("Next", matcher.Match("\"next.\"", Commands)?.Label);
    }

    [Fact]
    public void LatinPhrasesNeedWordBoundaries()
    {
        Assert.Null(matcher.Match("nextdoor", Commands));
        Assert.Null(matcher.Match("annex texts", new[] { Cmd("ex") }));
    }

    [Fact]
    public void FullWidthLettersAreFolded() => Assert.Equal("Next", matcher.Match("\uFF2E\uFF25\uFF38\uFF34", Commands)?.Label);

    [Fact]
    public void ChineseContainsWorksWithoutSpaces()
    {
        const string next = "\u4E0B\u4E00\u9875", confirm = "\u786E\u8BA4";
        var zh = new[] { Cmd(confirm), Cmd(next) };
        Assert.Equal(next, matcher.Match("\u8BF7\u7FFB\u5230\u4E0B\u4E00\u9875", zh)?.Label);
        Assert.Equal(confirm, matcher.Match("\u786E\u8BA4\u3002", zh)?.Label);
        Assert.Null(matcher.Match("\u53D6\u6D88", zh));
    }

    [Fact]
    public void JapaneseContainsWorksWithoutSpaces()
    {
        const string next = "\u6B21\u3078", menu = "\u30E1\u30CB\u30E5\u30FC";
        var ja = new[] { Cmd(next), Cmd(menu) };
        Assert.Equal(next, matcher.Match("\u6B21\u3078\u9032\u3093\u3067", ja)?.Label);
        Assert.Equal(menu, matcher.Match("\u30E1\u30CB\u30E5\u30FC\u3092\u958B\u3044\u3066", ja)?.Label);
    }

    [Fact]
    public void CyrillicKeepsWordBoundaries()
    {
        const string next = "\u0414\u0430\u043B\u0435\u0435";
        var ru = new[] { Cmd(next) };
        Assert.Equal(next, matcher.Match("\u0434\u0430\u043B\u0435\u0435!", ru)?.Label);
        Assert.Equal(next, matcher.Match("\u043F\u043E\u0436\u0430\u043B\u0443\u0439\u0441\u0442\u0430 \u0434\u0430\u043B\u0435\u0435", ru)?.Label);
    }

    [Fact]
    public void CultureAwareLowerCase()
    {
        var cancel = new[] { Cmd("iptal") };
        // Capital I with a dot lower-cases to plain i only in Turkish.
        Assert.Equal("iptal", new CommandMatcher(new CultureInfo("tr")).Match("\u0130PTAL", cancel)?.Label);
        Assert.Null(new CommandMatcher().Match("\u0130PTAL", cancel));
    }

    [Fact]
    public void AliasesMatchLikeLabels()
    {
        var m = new CommandMatcher(Aliases("Next", "forward", "\u4E0B\u4E00\u4E2A"));
        Assert.Equal("Next", m.Match("forward", Commands)?.Label);
        Assert.Equal("Next", m.Match("go forward now", Commands)?.Label);
        Assert.Equal("Next", m.Match("\u8BF7\u4E0B\u4E00\u4E2A", Commands)?.Label);
        var byFunc = new CommandMatcher(aliases: c => c.Label == "Next page" ? new[] { "page down" } : Array.Empty<string>());
        Assert.Equal("Next page", byFunc.Match("Page Down", Commands)?.Label);
    }

    [Fact]
    public void AnExactAliasBeatsAContainedLabel() =>
        Assert.Equal("Next page", new CommandMatcher(Aliases("Next page", "next please")).Match("next please", Commands)?.Label);

    [Fact]
    public void ResultAlternativesAreTriedInOrder()
    {
        var r = new SpeechResult(new[] { new SpeechAlternative("nest", 0.6f), new SpeechAlternative("next", 0.3f) }, isFinal: true);
        Assert.Equal("Next", matcher.Match(r, Commands)?.Label);
        Assert.Equal("Next", matcher.Match(new SpeechResult("next"), Commands)?.Label);
        Assert.Throws<ArgumentException>(() => new SpeechResult(Array.Empty<SpeechAlternative>(), true));
    }

    [Fact]
    public void PhrasesListsEnabledLabelsAndAliases() =>
        Assert.Equal(new[] { "next", "forward", "next page" }, new CommandMatcher(Aliases("Next", "Forward!", "next")).Phrases(Commands));

    [Fact]
    public void CommandPhrasesReplaceTheLabel()
    {
        // C# XrCommand.Phrases: when given, they are the command's phrases instead of its label.
        var cmds = new[] { Cmd("Next", true, "forward", "go on") };
        Assert.Equal("Next", matcher.Match("please go on", cmds)?.Label);
        Assert.Null(matcher.Match("next", cmds));
        Assert.Equal(new[] { "forward", "go on" }, matcher.Phrases(cmds));
    }

    [Fact]
    public void NormalizeCollapsesAndTrims()
    {
        Assert.Equal("a b c", matcher.Normalize("  A,\tb...C  "));
        Assert.True(CommandMatcher.ContainsPhrase("go next", "next"));
        Assert.False(CommandMatcher.ContainsPhrase("gonext", "next"));
    }
}
