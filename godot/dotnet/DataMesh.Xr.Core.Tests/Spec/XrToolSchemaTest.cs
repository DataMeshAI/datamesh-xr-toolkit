// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text;
using System.Text.Json;
using DataMesh.Xr.Spec;
using DataMesh.Xr.Tests.Conformance;
using Xunit;

namespace DataMesh.Xr.Tests.Spec;

/// <summary>
/// The agent tool export (docs/spec/agent-tools.md), the C# side of the Kotlin <c>XrToolSchemaTest</c>: the published
/// JSON Schema and the example export, both written by the Kotlin toolkit, must come out of the C# port byte for byte,
/// and <c>validate_ui</c> must give the Kotlin verdict on every <c>ui-validate</c> case.
/// </summary>
public class XrToolSchemaTest
{
    private static readonly string Root = Path.GetDirectoryName(Path.GetDirectoryName(UiConformanceTest.UiDir))!;

    /// <summary>The pump example's actions (examples/pump-alarm): views by tap, the record held to confirm.</summary>
    private static readonly XrToolAction[] PumpActions =
    {
        new("view.overview", XrUiConfirm.None, "Shows the overview of the pump in alarm"),
        new("view.details", XrUiConfirm.None, "Shows the pump's value and its trend"),
        new("view.sensor", XrUiConfirm.None, "Shows where the temperature sensor is"),
        new("view.record", XrUiConfirm.None, "Shows the record card for the gauge reading"),
        new("view.note", XrUiConfirm.None, "Shows the card for a spoken observation"),
        new("record.submit", XrUiConfirm.Hold, "Submits the record; refuses an empty one", "Submit record"),
    };

    private static LayoutLimits Aura => LayoutLimits.Of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).OrThrow();

    private static JsonElement Parse(string json)
    {
        using JsonDocument d = JsonDocument.Parse(json);
        return d.RootElement.Clone();
    }

    private static string Pinned(string relative) => File.ReadAllText(Path.Combine(Root, relative), new UTF8Encoding(false));

    [Fact]
    public void ThePublishedSchemaIsTheKotlinOne()
    {
        Assert.Equal(Pinned("docs/spec/ui.schema.json"), PrettyJson.Write(XrUiJsonSchema.Build(null, null)));
    }

    [Fact]
    public void TheExampleExportIsTheKotlinOne()
    {
        Assert.Equal(Pinned("docs/spec/agent-tools.example.json"), XrToolSchema.Export(PumpActions, XrNodeCatalog.Core, Aura));
    }

    [Fact]
    public void TheOnlyToolIsValidateUiAndNoActionIsCallable()
    {
        JsonElement doc = Parse(XrToolSchema.Export(PumpActions, XrNodeCatalog.Core, Aura));
        JsonElement[] tools = doc.GetProperty("tools").EnumerateArray().ToArray();
        Assert.Equal(new[] { XrToolSchema.ValidateUiTool }, tools.Select(t => t.GetProperty("name").GetString()));
        // The held action is in the catalog and may be put in a view ...
        JsonElement held = doc.GetProperty("actions").EnumerateArray().Single(a => a.GetProperty("id").GetString() == "record.submit");
        Assert.Equal("hold", held.GetProperty("confirmation").GetString());
        JsonElement input = tools[0].GetProperty("inputSchema");
        Assert.Equal(PumpActions.Select(a => a.Id),
            input.GetProperty("$defs").GetProperty("action").GetProperty("enum").EnumerateArray().Select(e => e.GetString()));
        // ... but no tool takes an action ID as an argument or is named after one.
        Assert.Equal(new[] { "view" }, input.GetProperty("properties").EnumerateObject().Select(p => p.Name));
        foreach (JsonElement t in tools) Assert.DoesNotContain(PumpActions, a => t.GetProperty("name").GetString()!.Contains(a.Id, StringComparison.Ordinal));
    }

    [Fact]
    public void AConfirmActionIsHeldUnderIndustrialGlasses()
    {
        var actions = new[] { new XrToolAction("line.stop", XrUiConfirm.Confirm, "Stops the line") };
        JsonElement industrial = Parse(XrToolSchema.Export(actions, XrNodeCatalog.Core, Aura)).GetProperty("actions")[0];
        Assert.Equal("confirm", industrial.GetProperty("registered").GetString());
        Assert.Equal("hold", industrial.GetProperty("confirmation").GetString());
        LayoutLimits vr = LayoutLimits.Of(RuleProfiles.ImmersiveVR, null).OrThrow();
        Assert.Equal("confirm", Parse(XrToolSchema.Export(actions, XrNodeCatalog.Core, vr)).GetProperty("actions")[0].GetProperty("confirmation").GetString());
    }

    [Fact]
    public void TheLimitsAreTheEffectiveOnes()
    {
        LayoutLimits aura = Aura;
        JsonElement limits = Parse(XrToolSchema.Export(PumpActions, XrNodeCatalog.Core, aura)).GetProperty("limits");
        Assert.Equal("IndustrialGlasses@1", limits.GetProperty("rule").GetString());
        Assert.Equal(BuiltInDeviceProfiles.XrealAuraId, limits.GetProperty("device").GetString());
        Assert.Equal(2, limits.GetProperty("maxCards").GetInt32());
        Assert.Equal(new[] { aura.BelowBandDeg.Start, aura.BelowBandDeg.EndInclusive }, limits.GetProperty("belowBandDeg").EnumerateArray().Select(e => e.GetDouble()));
        Assert.DoesNotContain("world", limits.GetProperty("slots").EnumerateArray().Select(e => e.GetString()));
        JsonElement vr = Parse(XrToolSchema.Export(PumpActions, XrNodeCatalog.Core, LayoutLimits.Of(RuleProfiles.ImmersiveVR, null).OrThrow())).GetProperty("limits");
        Assert.Equal("off", vr.GetProperty("rules").GetProperty("V-LAYOUT-002").GetString());
        Assert.Equal(JsonValueKind.Null, vr.GetProperty("device").ValueKind);
        Assert.Contains("world", vr.GetProperty("slots").EnumerateArray().Select(e => e.GetString()));
    }

    [Fact]
    public void TheExportIsDeterministic()
    {
        Assert.Equal(XrToolSchema.Export(PumpActions, XrNodeCatalog.Core, Aura), XrToolSchema.Export(PumpActions.ToList(), XrNodeCatalog.Core, Aura));
    }

    [Fact]
    public void AKitInTheCatalogDescribesItsNodes()
    {
        var kit = new XrToolKit("industrial/1.0", new[]
        {
            new XrToolKitNode("industrial.trend", "A trend line of a time series", """{"properties":{"window":{"type":"string"}},"required":["window"]}"""),
        });
        XrNodeCatalog catalog = XrNodeCatalog.Core.Plus(kit);
        Assert.Equal(new[] { "industrial/1.0" }, catalog.KitIds);
        JsonElement doc = Parse(XrToolSchema.Export(PumpActions, catalog, Aura));
        Assert.Equal(new[] { "industrial/1.0" }, doc.GetProperty("kits").EnumerateArray().Select(e => e.GetString()));
        Assert.Contains(doc.GetProperty("nodes").EnumerateArray(),
            n => n.GetProperty("type").GetString() == "industrial.trend" && n.TryGetProperty("kit", out JsonElement k) && k.GetString() == "industrial/1.0");
        JsonElement defs = doc.GetProperty("tools")[0].GetProperty("inputSchema").GetProperty("$defs");
        Assert.True(defs.TryGetProperty("kit:industrial.trend", out _));
        Assert.True(defs.TryGetProperty("rootKit:industrial.trend", out _));
        Assert.Equal(new[] { "fallback" }, defs.GetProperty("otherKitNode").GetProperty("allOf")[1].GetProperty("required").EnumerateArray().Select(e => e.GetString()));
        Assert.Throws<ArgumentException>(() => catalog.Plus(new XrToolKit("industrial/2.0", Array.Empty<XrToolKitNode>())));
    }

    [Fact]
    public void BadKitEntriesAndActionsAreRefused()
    {
        Assert.Throws<ArgumentException>(() => new XrToolKitNode("trend", "no kit name"));
        Assert.Throws<ArgumentException>(() => new XrToolKitNode("industrial.trend", "not JSON", "{"));
        Assert.Throws<ArgumentException>(() => new XrToolKitNode("industrial.trend", "an array", "[]"));
        Assert.Throws<ArgumentException>(() => new XrToolKitNode("industrial.trend", "a ref", """{"$ref":"#/x"}"""));
        Assert.Throws<ArgumentException>(() => new XrToolKit("industrial/1.0", new[] { new XrToolKitNode("game.wheel", "another kit's node") }));
        Assert.Throws<ArgumentException>(() => new XrToolAction("has space", XrUiConfirm.None, "not an ID"));
        Assert.Throws<ArgumentException>(() => new XrToolAction("a", XrUiConfirm.None, " "));
        Assert.Throws<ArgumentException>(() => new XrToolAction("a\n", XrUiConfirm.None, "a line feed after the ID"));
        Assert.Throws<ArgumentException>(() => new XrToolAction("a", XrUiConfirm.None, new string('x', XrUiFormat.MaxText + 1)));
        var twice = new[] { new XrToolAction("a", XrUiConfirm.None, "one"), new XrToolAction("a", XrUiConfirm.Hold, "two") };
        Assert.Throws<ArgumentException>(() => XrToolSchema.Export(twice, XrNodeCatalog.Core, Aura));
    }

    private static XrUiValidator Validator => new(Aura, PumpActions.ToDictionary(a => a.Id, a => a.Consequence), _ => true, audit: true);

    private static string Quote(string s)
    {
        var b = new StringBuilder();
        StrictJson.WriteString(b, s);
        return b.ToString();
    }

    [Fact]
    public void ValidateUiReturnsTheValidatorsFindings()
    {
        XrUiValidator validator = Validator;
        string overview = File.ReadAllText(Path.Combine(Root, "conformance/ui/pump-overview.json"));
        JsonElement ok = Parse(XrToolSchema.ValidateUi(validator, "{\"view\":" + overview + "}"));
        Assert.True(ok.GetProperty("ok").GetBoolean());
        var compact = new StringBuilder();
        StrictJson.Write(compact, StrictJson.Read(overview, 32).Value);
        Assert.Equal(validator.Validate(compact.ToString()).Hash, ok.GetProperty("hash").GetString());

        string tall = File.ReadAllText(Path.Combine(Root, "conformance/ui/pump-overview-tall.json"));
        JsonElement refused = Parse(XrToolSchema.ValidateUi(validator, "{\"view\":" + tall + "}"));
        Assert.False(refused.GetProperty("ok").GetBoolean());
        ValidationReport report = validator.Validate(tall);
        Assert.Equal(report.Findings.Select(f => (f.Rule, f.Severity == XrUiSeverity.Error ? "error" : "warning", f.Path)),
            refused.GetProperty("findings").EnumerateArray().Select(f =>
                (f.GetProperty("rule").GetString()!, f.GetProperty("severity").GetString()!, f.GetProperty("path").GetString()!)));
        Assert.Contains(report.Findings, f => f.Rule == XrUiRules.Layout002);

        // The view as a JSON string gives the same verdict, and Result() is what ValidateUi returns.
        Assert.Equal(XrToolSchema.Result(report), XrToolSchema.ValidateUi(validator, "{\"view\":" + Quote(tall) + "}"));
    }

    [Fact]
    public void ValidateUiRefusesBadArgumentsWithAFinding()
    {
        XrUiValidator validator = Validator;
        foreach (string args in new[] { "", "[]", "{}", """{"view":1}""", """{"view":null}""", """{"view":{},"x":1}""", """{"view":{}""" })
        {
            JsonElement r = Parse(XrToolSchema.ValidateUi(validator, args));
            Assert.False(r.GetProperty("ok").GetBoolean(), args);
            JsonElement[] f = r.GetProperty("findings").EnumerateArray().ToArray();
            Assert.True(f.Length > 0 && f.All(x => x.GetProperty("severity").GetString() == "error"), args);
        }
        Assert.Equal("", Parse(XrToolSchema.ValidateUi(validator, "[]")).GetProperty("hash").GetString());
        const string unregistered = """{"view":{"schema":"datamesh-xr-ui/1.0","id":"v","root":{"type":"card","children":[{"type":"button","label":"Go","action":"line.stop"}]}}}""";
        JsonElement u = Parse(XrToolSchema.ValidateUi(validator, unregistered));
        Assert.False(u.GetProperty("ok").GetBoolean());
        Assert.Contains(u.GetProperty("findings").EnumerateArray(), f => f.GetProperty("rule").GetString() == XrUiRules.Act001);
    }

    /// <summary>
    /// Every <c>ui-validate</c> case through <c>validate_ui</c>, the view given as a JSON string of the input: the same
    /// result and findings (rule, severity, path, in order) as the case's Kotlin lines, and the same text as
    /// <see cref="XrToolSchema.Result(ValidationReport)"/> of the validator's report.
    /// </summary>
    [Fact]
    public void ValidateUiGivesTheKotlinVerdictOnEveryUiValidateCase()
    {
        int checkedCases = 0;
        foreach (string file in Directory.GetFiles(UiConformanceTest.UiDir, "*.expected.jsonl").OrderBy(f => f, StringComparer.Ordinal))
        {
            string[] lines = File.ReadAllLines(file).Where(l => l.Trim().Length > 0).ToArray();
            JsonElement s = Parse(lines[0]);
            if (s.GetProperty("subject").GetString() != UiValidateSubject.Name) continue;
            string name = Path.GetFileName(file);
            XrUiValidator? validator = ValidatorOf(s);
            if (validator == null)
            {
                Assert.Equal("{\"ok\":false,\"incompatible\":true}", lines[1].Replace(" ", ""));
                continue;
            }
            string text = StrictJson.Decode(File.ReadAllBytes(Path.Combine(UiConformanceTest.UiDir, s.GetProperty("input").GetString()!)));
            string result = XrToolSchema.ValidateUi(validator, "{\"view\":" + Quote(text) + "}");
            Assert.Equal(XrToolSchema.Result(validator.Validate(text)), result);
            JsonElement r = Parse(result);
            var actual = new List<string> { r.GetProperty("ok").GetBoolean() ? "true" : "false" };
            actual.AddRange(r.GetProperty("findings").EnumerateArray().Select(f =>
                f.GetProperty("severity").GetString() + " " + f.GetProperty("rule").GetString() + " " + f.GetProperty("path").GetString()));
            var expected = new List<string> { Parse(lines[1]).GetProperty("ok").GetBoolean() ? "true" : "false" };
            expected.AddRange(lines.Skip(2).Select(Parse).Select(f =>
                f.GetProperty("severity").GetString() + " " + f.GetProperty("rule").GetString() + " " + f.GetProperty("path").GetString()));
            Assert.True(expected.SequenceEqual(actual), name + ":\nexpected " + string.Join("\n", expected) + "\nactual " + string.Join("\n", actual));
            checkedCases++;
        }
        Assert.True(checkedCases >= 50, $"{checkedCases} ui-validate cases checked");
    }

    private static readonly string[] ConfirmJson = { "none", "confirm", "hold" };

    /// <summary>The validator of a <c>ui-validate</c> scenario, as <see cref="UiValidateSubject"/> builds it; null when the profiles do not intersect.</summary>
    private static XrUiValidator? ValidatorOf(JsonElement s)
    {
        JsonElement rulesEl = s.GetProperty("rules");
        RuleProfile rules = rulesEl.ValueKind == JsonValueKind.String ? RuleProfiles.ByName(rulesEl.GetString()!)! : RuleProfile.FromJson(rulesEl.GetRawText());
        JsonElement dev = s.GetProperty("device");
        DeviceProfile? device = dev.ValueKind == JsonValueKind.Null ? null : UiValidateSubject.Device(dev);
        if (LayoutLimits.Of(rules, device) is not LimitsResult.Ok ok) return null;
        var actions = new Dictionary<string, XrUiConfirm>();
        foreach (JsonProperty p in s.GetProperty("actions").EnumerateObject()) actions[p.Name] = (XrUiConfirm)Array.IndexOf(ConfirmJson, p.Value.GetString());
        var names = new Dictionary<string, string>(StringComparer.Ordinal);
        if (s.TryGetProperty("names", out JsonElement namesEl))
            foreach (JsonProperty p in namesEl.EnumerateObject()) names[p.Name] = p.Value.GetString()!;
        var data = new HashSet<string>(s.GetProperty("data").EnumerateArray().Select(x => x.GetString()!), StringComparer.Ordinal);
        return new XrUiValidator(ok.Limits, actions, names, data.Contains, s.GetProperty("audit").GetBoolean(),
            s.GetProperty("kits").EnumerateArray().Select(x => x.GetString()!).ToArray(), s.GetProperty("lightFills").GetBoolean())
        {
            SceneEntities = s.TryGetProperty("sceneEntities", out JsonElement scene) && scene.GetBoolean(),
        };
    }
}
