// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Linq;
using System.Text;
using DataMesh.Xr.Spec;
using Xunit;

namespace DataMesh.Xr.Tests.Spec;

/// <summary>The parser, as the Kotlin toolkit-spec's XrUiParserTest checks it, positions and messages included.</summary>
public class XrUiParserTest
{
    /// <summary>The issue codes of docs/spec/ui.md, "Issue codes".</summary>
    internal static readonly string[] Codes =
    {
        "json.encoding", "json.syntax", "json.duplicate-key",
        "limit.size", "limit.depth", "limit.nodes", "limit.text",
        "schema.name", "schema.major", "schema.minor",
        "field.missing", "field.type", "field.unknown",
        "value.enum", "value.id", "value.version", "value.placeholder", "value.empty", "value.control", "value.duplicate",
        "node.unknown", "node.placement", "node.fallback",
        "kit.undeclared", "ref.anchor",
    };

    private static string Doc(string card, string extra = "") =>
        "{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"t\"" + extra + ",\"root\":{\"type\":\"card\",\"children\":[" + card + "]}}";

    private const string Kits = ",\"kits\":[\"demo/1.0\"]";

    private static XrUiNode Only(string json)
    {
        XrUiParseResult r = XrUiDoc.Parse(json);
        Assert.True(r.Ok && r.Issues.Count == 0, r.ToString());
        return Assert.Single(r.Doc!.Root.Children);
    }

    private static string[] CodesOf(string json) => XrUiDoc.Parse(json).Issues.Select(i => i.Code + " " + i.Path).ToArray();

    [Fact]
    public void Card()
    {
        var card = (XrUiCard)XrUiDoc.Parse(
            "{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"t\",\"anchors\":[{\"id\":\"a1\",\"entity\":\"entity:e\"}],\n" +
            "   \"root\":{\"type\":\"card\",\"slot\":\"beside-anchor\",\"anchor\":\"a1\",\"children\":[{\"type\":\"divider\"}]}}").OrThrow().Root;
        Assert.Equal(XrUiSlot.BesideAnchor, card.Slot);
        Assert.Equal("a1", card.AnchorId);
        Assert.Equal("card", card.Type);
        Assert.Single(card.Children);
        var plain = (XrUiCard)XrUiDoc.Parse(Doc("{\"type\":\"divider\"}")).OrThrow().Root;
        Assert.Null(plain.Slot);
        Assert.Null(plain.AnchorId);
    }

    [Fact]
    public void RowAndColumn()
    {
        var row = (XrUiRow)Only(Doc("{\"type\":\"row\",\"children\":[{\"type\":\"divider\"},{\"type\":\"column\",\"children\":[{\"type\":\"divider\"}]}]}"));
        Assert.Equal(new[] { "divider", "column" }, row.Children.Select(c => c.Type));
        Assert.IsType<XrUiColumn>(row.Children[1]);
    }

    [Fact]
    public void Text()
    {
        var t = (XrUiText)Only(Doc("{\"type\":\"text\",\"role\":\"title\",\"text\":\"At {data:p.t} now\"}"));
        Assert.Equal(XrUiTextRole.Title, t.Role);
        Assert.Equal("At {data:p.t} now", t.Text);
        Assert.Equal(XrUiTextRole.Body, ((XrUiText)Only(Doc("{\"type\":\"text\",\"text\":\"x\"}"))).Role);
    }

    [Fact]
    public void Value()
    {
        var v = (XrUiValue)Only(Doc("{\"type\":\"value\",\"label\":\"Flow\",\"bind\":\"data:line.flow\",\"unit\":\"m³/h\"}"));
        Assert.Equal("Flow", v.Label);
        Assert.Equal("line.flow", v.DataId);
        Assert.Equal("m³/h", v.Unit);
        Assert.Null(((XrUiValue)Only(Doc("{\"type\":\"value\",\"label\":\"Mode\",\"bind\":\"data:m\"}"))).Unit);
    }

    [Fact]
    public void Status()
    {
        foreach (XrUiLevel level in Enum.GetValues<XrUiLevel>())
        {
            var s = (XrUiStatus)Only(Doc("{\"type\":\"status\",\"level\":\"" + level.ToJson() + "\",\"text\":\"x\"}"));
            Assert.Equal(level, s.Level);
        }
    }

    [Fact]
    public void Icon()
    {
        foreach (string name in XrUiIcons.Names) Assert.Equal(name, ((XrUiIcon)Only(Doc("{\"type\":\"icon\",\"name\":\"" + name + "\"}"))).Name);
        Assert.Equal(40, XrUiIcons.Names.Count);
        Assert.Equal(40, XrUiIcons.Names.Distinct().Count());
        Assert.Equal("Info", ((XrUiIcon)Only(Doc("{\"type\":\"icon\",\"name\":\"info\",\"label\":\"Info\"}"))).Label);
    }

    [Fact]
    public void Button()
    {
        var b = (XrUiButton)Only(Doc("{\"type\":\"button\",\"label\":\"Stop\",\"action\":\"line.stop\",\"confirm\":\"hold\",\"icon\":\"stop\"}"));
        Assert.Equal("Stop", b.Label);
        Assert.Equal("line.stop", b.ActionId);
        Assert.Equal(XrUiConfirm.Hold, b.Confirm);
        Assert.Equal("stop", b.Icon);
        var plain = (XrUiButton)Only(Doc("{\"type\":\"button\",\"label\":\"Go\",\"action\":\"go\"}"));
        Assert.Null(plain.Confirm);
        Assert.Null(plain.Icon);
    }

    [Fact]
    public void Toggle()
    {
        var t = (XrUiToggle)Only(Doc("{\"type\":\"toggle\",\"label\":\"Lights\",\"action\":\"lights.set\",\"bind\":\"data:lights.on\"}"));
        Assert.Equal("lights.set", t.ActionId);
        Assert.Equal("lights.on", t.DataId);
        Assert.Null(((XrUiToggle)Only(Doc("{\"type\":\"toggle\",\"label\":\"Fan\",\"action\":\"fan.set\"}"))).DataId);
    }

    [Fact]
    public void List()
    {
        var l = (XrUiList)Only(Doc(
            "{\"type\":\"list\",\"children\":[{\"type\":\"text\",\"text\":\"a\"},{\"type\":\"value\",\"label\":\"b\",\"bind\":\"data:b\"},{\"type\":\"button\",\"label\":\"c\",\"action\":\"c\"}]}"));
        Assert.Equal(new[] { "text", "value", "button" }, l.Children.Select(c => c.Type));
        Assert.Equal(new[] { "node.placement root.children[0].children[0].type" },
            CodesOf(Doc("{\"type\":\"list\",\"children\":[{\"type\":\"row\",\"children\":[{\"type\":\"divider\"}]}]}")));
    }

    [Fact]
    public void HintAndDivider()
    {
        Assert.Equal("Say \"Next\"", ((XrUiHint)Only(Doc("{\"type\":\"hint\",\"text\":\"Say \\\"Next\\\"\"}"))).Text);
        Assert.IsType<XrUiDivider>(Only(Doc("{\"type\":\"divider\"}")));
    }

    [Fact]
    public void KitNode()
    {
        XrUiDoc r = XrUiDoc.Parse(Doc(
            "{\"type\":\"demo.gauge\",\"bind\":\"data:g\",\"action\":\"g.open\",\"max\":120,\"fallback\":{\"type\":\"text\",\"text\":\"Gauge\"}}", Kits)).OrThrow();
        var k = (XrUiKitNode)Assert.Single(r.Root.Children);
        Assert.Equal("demo", k.Kit);
        Assert.Equal(120.0, k.Properties["max"]);
        Assert.Equal(new[] { "bind", "action", "max" }, k.Properties.Keys);
        Assert.Equal("Gauge", ((XrUiText)k.Fallback!).Text);
        Assert.Equal(new[] { "g" }, r.DataIds());
        Assert.Equal(new[] { "g.open" }, r.ActionIds());
        Assert.Contains("\"max\":120,", r.ToJson());
    }

    [Fact]
    public void AnchorsAndVoice()
    {
        XrUiDoc d = XrUiDoc.Parse(
            "{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"t\",\"anchors\":[{\"id\":\"a\",\"entity\":\"entity:p/part:s\",\"highlight\":\"glow\",\"offscreen\":\"arrow\"}],\n" +
            "   \"root\":{\"type\":\"card\",\"children\":[{\"type\":\"button\",\"label\":\"Next\",\"action\":\"go\"}]},\"voice\":[{\"phrase\":\"Onward\",\"action\":\"go\"}]}").OrThrow();
        XrUiAnchor a = Assert.Single(d.Anchors);
        Assert.Equal("p/part:s", a.EntityId);
        Assert.Equal(XrUiHighlight.Glow, a.Highlight);
        Assert.Equal(XrUiOffscreen.Arrow, a.Offscreen);
        Assert.Equal("Onward", Assert.Single(d.Voice).Phrase);
        Assert.Equal(new[] { "go" }, d.ActionIds());
        Assert.Equal(new XrUiVersion(1, 0), d.Version);
        Assert.Empty(d.Kits);
    }

    [Fact]
    public void DataIdsCoverPlaceholdersBindingsAndFallbacks()
    {
        XrUiDoc d = XrUiDoc.Parse(Doc(
            "{\"type\":\"text\",\"text\":\"{data:a} and {data:b}\"},{\"type\":\"value\",\"label\":\"x\",\"bind\":\"data:c\"},\n" +
            "{\"type\":\"status\",\"level\":\"normal\",\"text\":\"{data:a}\"},{\"type\":\"toggle\",\"label\":\"t\",\"action\":\"t\",\"bind\":\"data:d\"},\n" +
            "{\"type\":\"demo.x\",\"fallback\":{\"type\":\"hint\",\"text\":\"{data:e}\"}}", Kits)).OrThrow();
        Assert.Equal(new[] { "a", "b", "c", "d", "e" }, d.DataIds());
    }

    [Fact]
    public void IssuesCarryLineAndColumn()
    {
        XrUiParseResult r = XrUiDoc.Parse("{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"t\",\n\"root\":{\"type\":\"card\",\n  \"children\":[{\"type\":\"text\",\"text\":\"\"}]}}");
        XrUiIssue i = Assert.Single(r.Errors);
        Assert.Equal("value.empty", i.Code);
        Assert.Equal("root.children[0].text", i.Path);
        Assert.Equal(3, i.Line);
        Assert.Equal(37, i.Column);
        Assert.StartsWith("error value.empty at root.children[0].text (3:37)", i.ToString());
        XrUiIssue syntax = Assert.Single(XrUiDoc.Parse("{\"schema\":\n  \"x\",}").Errors);
        Assert.Equal("json.syntax", syntax.Code);
        Assert.Equal(2, syntax.Line);
        Assert.Equal(7, syntax.Column);
    }

    [Fact]
    public void ColumnsCountCodePoints()
    {
        // The rocket is two UTF-16 units and one column.
        XrUiIssue i = Assert.Single(XrUiDoc.Parse("{\"x\":\"\U0001F680\", }").Errors);
        Assert.Equal((1, 11), (i.Line, i.Column));
    }

    [Fact]
    public void IssuesAreSortedErrorsFirst()
    {
        XrUiParseResult r = XrUiDoc.Parse(
            "{\"schema\":\"datamesh-xr-ui/1.2\",\"id\":\"t\",\"zz\":1,\"root\":{\"type\":\"card\",\"children\":[{\"type\":\"text\",\"text\":\"{x}\"}]},\"aa\":2}");
        Assert.Equal(
            new[] { "Error value.placeholder root.children[0].text", "Warning field.unknown aa", "Warning schema.minor schema", "Warning field.unknown zz" },
            r.Issues.Select(i => $"{i.Severity} {i.Code} {i.Path}"));
        Assert.False(r.Ok);
        Assert.Single(r.Errors);
        Assert.Equal(3, r.Warnings.Count);
    }

    [Fact]
    public void PathsSortByUtf16CodeUnits()
    {
        // Ordinal order puts "Z" before "a" and "_" between them; a culture-aware sort would not.
        XrUiParseResult r = XrUiDoc.Parse("{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"t\",\"a\":1,\"_\":1,\"Z\":1,\"root\":{\"type\":\"card\",\"children\":[{\"type\":\"divider\"}]}}");
        Assert.Equal(new[] { "Z", "_", "a" }, r.Issues.Select(i => i.Path));
    }

    [Fact]
    public void LimitsAreExact()
    {
        string max = new('x', XrUiFormat.MaxText);
        Assert.True(XrUiDoc.Parse(Doc("{\"type\":\"text\",\"text\":\"" + max + "\"}")).Ok);
        Assert.Equal(new[] { "limit.text root.children[0].text" }, CodesOf(Doc("{\"type\":\"text\",\"text\":\"" + max + "y\"}")));
        // 63 dividers and the card: 64 nodes.
        Assert.True(XrUiDoc.Parse(Doc(string.Join(",", Enumerable.Repeat("{\"type\":\"divider\"}", 63)))).Ok);
        Assert.Equal(new[] { "limit.nodes root" }, CodesOf(Doc(string.Join(",", Enumerable.Repeat("{\"type\":\"divider\"}", 64)))));
        // Depth 8: the card and seven levels below it.
        string deep = "{\"type\":\"divider\"}";
        for (int k = 0; k < 6; k++) deep = "{\"type\":\"row\",\"children\":[" + deep + "]}";
        Assert.True(XrUiDoc.Parse(Doc(deep)).Ok);
        Assert.Equal("limit.depth", Assert.Single(XrUiDoc.Parse(Doc("{\"type\":\"row\",\"children\":[" + deep + "]}")).Errors).Code);
        // Size: exactly MaxBytes is read, one more byte is not.
        string b = Doc("{\"type\":\"divider\"}");
        string fits = b.Replace("\"id\"", new string(' ', XrUiFormat.MaxBytes - b.Length) + "\"id\"");
        Assert.Equal(XrUiFormat.MaxBytes, Encoding.UTF8.GetByteCount(fits));
        Assert.True(XrUiDoc.Parse(fits).Ok);
        Assert.True(XrUiDoc.Parse(Encoding.UTF8.GetBytes(fits)).Ok);
        Assert.Equal("limit.size", Assert.Single(XrUiDoc.Parse(" " + fits).Errors).Code);
        Assert.Equal("limit.size", Assert.Single(XrUiDoc.Parse(Encoding.UTF8.GetBytes(" " + fits)).Errors).Code);
    }

    [Fact]
    public void SizeCountsUtf8Bytes()
    {
        // "é" is two bytes and the rocket four: the limit is on bytes, not on characters.
        string b = Doc("{\"type\":\"text\",\"text\":\"\u00e9\U0001F680\"}");
        int bytes = Encoding.UTF8.GetByteCount(b);
        Assert.Equal(b.Length + 3, bytes);
        string fits = b.Replace("\"id\"", new string(' ', XrUiFormat.MaxBytes - bytes) + "\"id\"");
        Assert.True(XrUiDoc.Parse(fits).Ok);
        string over = " " + fits;
        Assert.True(over.Length < XrUiFormat.MaxBytes);
        Assert.Equal("limit.size", Assert.Single(XrUiDoc.Parse(over).Errors).Code);
    }

    [Fact]
    public void UnpairedSurrogatesInAStringAreRefused()
    {
        Assert.Equal("json.encoding", Assert.Single(XrUiDoc.Parse(Doc("{\"type\":\"text\",\"text\":\"a\uD800\"}")).Errors).Code);
        Assert.Equal("json.encoding", Assert.Single(XrUiDoc.Parse(Doc("{\"type\":\"text\",\"text\":\"\\udc00\"}")).Errors).Code);
        Assert.True(XrUiDoc.Parse(Doc("{\"type\":\"text\",\"text\":\"\U0001F680\"}")).Ok);
        Assert.Equal("\U0001F680", ((XrUiText)XrUiDoc.Parse(Doc("{\"type\":\"text\",\"text\":\"\\ud83d\\ude80\"}")).OrThrow().Root.Children[0]).Text);
    }

    [Fact]
    public void UnicodeEscapesTakeAsciiHexDigitsOnly()
    {
        Assert.Equal("A\u00e9", ((XrUiText)XrUiDoc.Parse(Doc("{\"type\":\"text\",\"text\":\"\\u0041\\u00E9\"}")).OrThrow().Root.Children[0]).Text);
        // Arabic-Indic digits and fullwidth letters are digits to some libraries, never to JSON.
        foreach (string bad in new[] { "\\u\u0660\u0660\u0664\u0661", "\\u00\uFF21\uFF22", "\\u00\uFF41\uFF42" })
            Assert.Equal("json.syntax", Assert.Single(XrUiDoc.Parse(Doc("{\"type\":\"text\",\"text\":\"" + bad + "\"}")).Errors).Code);
    }

    [Fact]
    public void DeepNestingIsRefusedWithoutOverflow()
    {
        Assert.Equal("limit.depth", Assert.Single(XrUiDoc.Parse(new string('[', 60_000)).Errors).Code);
        Assert.Equal("limit.depth", Assert.Single(XrUiDoc.Parse(string.Concat(Enumerable.Repeat("{\"a\":", 12_000))).Errors).Code);
    }

    [Fact]
    public void NumbersFollowTheJsonGrammar()
    {
        foreach (string bad in new[] { "01", "1.", ".5", "+1", "1e", "-", "0x10", "1e400", "NaN", "Infinity" })
        {
            XrUiParseResult r = XrUiDoc.Parse(Doc("{\"type\":\"demo.n\",\"v\":" + bad + "}", Kits));
            Assert.True(r.Errors.Count == 1 && r.Errors[0].Code == "json.syntax", bad + ": " + r);
        }
        foreach (string good in new[] { "0", "-0", "1.5", "-2.5e-3", "1E+2", "123456789" })
            Assert.True(XrUiDoc.Parse(Doc("{\"type\":\"demo.n\",\"v\":" + good + "}", Kits)).Ok, good);
    }

    [Theory]
    [InlineData("1.5", "1.5")]
    [InlineData("-0", "0")]
    [InlineData("-0.25", "-0.25")]
    [InlineData("1e21", "1.0E21")]
    [InlineData("1e-4", "1.0E-4")]
    [InlineData("0.001", "0.001")]
    [InlineData("12345678.5", "1.23456785E7")]
    [InlineData("123456.789", "123456.789")]
    [InlineData("0.30000000000000004", "0.30000000000000004")]
    [InlineData("5e-324", "4.9E-324")]
    [InlineData("1e300", "1.0E300")]
    [InlineData("9007199254740993", "9.007199254740992E15")]
    public void NumbersAreWrittenAsJavaWritesThem(string input, string written)
    {
        // The expected texts are JDK 21's Double.toString of the same values.
        XrUiDoc d = XrUiDoc.Parse(Doc("{\"type\":\"demo.n\",\"v\":" + input + "}", Kits)).OrThrow();
        Assert.Contains("\"v\":" + written + "}", d.ToJson());
    }

    [Fact]
    public void SyntaxMessagesNameWholeCodePoints()
    {
        XrUiIssue emoji = Assert.Single(XrUiDoc.Parse("{\"schema\":\"x\"\U0001F680}").Errors);
        Assert.Equal("unexpected '\U0001F680' (U+1F680), expected ',' or '}'", emoji.Message);
        Assert.Equal((1, 14), (emoji.Line, emoji.Column));
        // The message is whole code points, so a strict UTF-8 encoder takes it.
        new UTF8Encoding(false, true).GetBytes(emoji.ToString());
        Assert.Equal("unexpected 'x' (U+0078), expected a key in quotes", Assert.Single(XrUiDoc.Parse("{x}").Errors).Message);
        Assert.Equal("unexpected character U+00A0 after the value", Assert.Single(XrUiDoc.Parse("{}\u00a0").Errors).Message);
        Assert.Equal("unexpected character U+0085, expected a value", Assert.Single(XrUiDoc.Parse("\u0085").Errors).Message);
    }

    [Fact]
    public void AnErrorStopsTheDescription()
    {
        XrUiParseResult r = XrUiDoc.Parse(Doc("{\"type\":\"text\",\"text\":\"ok\"},{\"type\":\"text\"}"));
        Assert.Null(r.Doc);
        Assert.Equal(new[] { "field.missing root.children[1].text" }, r.Issues.Select(i => i.Code + " " + i.Path));
        Assert.Throws<XrUiException>(() => r.OrThrow());
    }

    [Fact]
    public void BlankTextIsKotlinsBlank()
    {
        // U+001C is whitespace to Kotlin's isBlank (so the text is empty), U+0085 is not (so it is a control character).
        Assert.Equal(new[] { "value.empty root.children[0].text" }, CodesOf(Doc("{\"type\":\"text\",\"text\":\"\\u001c\"}")));
        Assert.Equal(new[] { "value.empty root.children[0].text" }, CodesOf(Doc("{\"type\":\"text\",\"text\":\"\u00a0\u3000\"}")));
        Assert.True(XrUiDoc.Parse(Doc("{\"type\":\"text\",\"text\":\"\u0085\"}")).Ok);
    }

    [Fact]
    public void AFallbackOnACoreNodeIsAnUnknownField() =>
        Assert.Equal(new[] { "field.unknown root.children[0].fallback" }, CodesOf(Doc("{\"type\":\"divider\",\"fallback\":{\"type\":\"divider\"}}")));

    [Fact]
    public void KitNodesCannotBeTheRootOrAListItem()
    {
        Assert.Equal(new[] { "node.placement root.type" }, CodesOf(
            "{\"schema\":\"datamesh-xr-ui/1.0\",\"kits\":[\"demo/1.0\"],\"id\":\"t\",\"root\":{\"type\":\"demo.x\",\"fallback\":{\"type\":\"card\",\"children\":[{\"type\":\"divider\"}]}}}"));
        // Its fallback is checked in the same place: a divider is no list item either.
        Assert.Equal(
            new[] { "node.placement root.children[0].children[0].fallback.type", "node.placement root.children[0].children[0].type" },
            CodesOf(Doc("{\"type\":\"list\",\"children\":[{\"type\":\"demo.x\",\"fallback\":{\"type\":\"divider\"}}]}", Kits)));
    }

    [Fact]
    public void KitBindAndActionAreChecked()
    {
        Assert.Equal(new[] { "value.id root.children[0].bind" }, CodesOf(Doc("{\"type\":\"demo.x\",\"bind\":\"x\"}", Kits)));
        Assert.Equal(new[] { "field.type root.children[0].action" }, CodesOf(Doc("{\"type\":\"demo.x\",\"action\":3}", Kits)));
    }

    [Fact]
    public void IdsAreAnchoredAtBothEnds()
    {
        // A trailing line feed would slip through a regular expression ending in $.
        Assert.Equal(new[] { "value.id id" }, CodesOf("{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"t\\n\",\"root\":{\"type\":\"card\",\"children\":[{\"type\":\"divider\"}]}}"));
        Assert.Equal(new[] { "schema.name schema" }, CodesOf("{\"schema\":\"datamesh-xr-ui/1.0\\n\",\"id\":\"t\"}"));
        Assert.Equal(new[] { "value.id id" }, CodesOf("{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"" + new string('a', 129) + "\",\"root\":{\"type\":\"card\",\"children\":[{\"type\":\"divider\"}]}}"));
        Assert.True(XrUiDoc.Parse("{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"" + new string('a', 128) + "\",\"root\":{\"type\":\"card\",\"children\":[{\"type\":\"divider\"}]}}").Ok);
    }
}
