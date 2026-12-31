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
/// The validator beyond the ui-validate cases (which cover every rule failing and passing): the pump views across
/// profiles, structure, determinism, kit versions, voice phrases and the order of findings.
/// </summary>
public class XrUiValidatorTest
{
    private static readonly DeviceProfile Generic = new DeviceProfile.Builder("generic-stub").ViewBudgetHDeg(new(40.0, Source.Assumed)).Build();

    private static readonly Dictionary<string, XrUiConfirm> PumpActions = new()
    {
        ["view.sensor"] = XrUiConfirm.None, ["view.record"] = XrUiConfirm.None, ["view.details"] = XrUiConfirm.None, ["view.note"] = XrUiConfirm.None,
        ["view.overview"] = XrUiConfirm.None, ["record.submit"] = XrUiConfirm.Hold,
    };

    private static readonly HashSet<string> PumpData = new() { "pump-b.temp", "pump-b.temp.series" };

    private static readonly Dictionary<string, string> PumpNames = new() { ["record.submit"] = "Submit record" };

    private static XrUiValidator Validator(RuleProfile? rule = null, DeviceProfile? device = null, bool noDevice = false,
        Dictionary<string, XrUiConfirm>? actions = null, HashSet<string>? data = null, bool audit = true, string[]? kits = null, bool lightFills = false,
        Dictionary<string, string>? names = null)
    {
        LayoutLimits limits = LayoutLimits.Of(rule ?? RuleProfiles.IndustrialGlasses, noDevice ? null : device ?? ProfilesTest.Glasses).OrThrow();
        HashSet<string> d = data ?? PumpData;
        return new XrUiValidator(limits, actions ?? PumpActions, names ?? PumpNames, d.Contains, audit, kits, lightFills);
    }

    private static byte[] Pump(string name) => File.ReadAllBytes(Path.Combine(UiConformanceTest.UiDir, name + ".json"));

    private static string Card(string children) =>
        "{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"t\",\"root\":{\"type\":\"card\",\"slot\":\"below\",\"children\":[" + children + "]}}";

    private static HashSet<string> Rules(ValidationReport r) => r.Findings.Select(f => f.Rule).ToHashSet();

    [Fact]
    public void ThePumpViewsPassUnderEveryProfileAndStubDevice()
    {
        foreach (RuleProfile rule in RuleProfiles.All)
        foreach (DeviceProfile? device in new[] { ProfilesTest.Glasses, ProfilesTest.Headset, Generic, null })
        foreach (string view in new[] { "pump-overview", "pump-sensor", "pump-record" })
        {
            ValidationReport r = Validator(rule, device, noDevice: device == null).Validate(Pump(view));
            Assert.True(r.Ok && r.Findings.Count == 0, $"{view} {rule.Name} {device?.Id}: {r}");
        }
    }

    [Fact]
    public void ABesideAnchorCardMustFitTheBelowBand()
    {
        // It goes in the below row when its entity is lost; the same wording as the Kotlin validator test.
        ValidationReport r = Validator(device: BuiltInDeviceProfiles.XrealAura).Validate(Pump("validate-beside-tall"));
        Assert.Equal(new[] { (XrUiRules.Layout002, "root") }, r.Findings.Select(f => (f.Rule, f.Path)));
        Assert.Equal(
            "the card is about 12.6 degrees tall and the \"below\" band has 9.4: a \"beside-anchor\" card moves into that band when its entity is lost, so it must fit there too, and this one would reach into the 10.0 degree keep-out at the centre of view; shorten it",
            r.Findings.Single().Message);
        Assert.True(Validator(RuleProfiles.ImmersiveVR, ProfilesTest.Glasses).Validate(Pump("validate-beside-tall")).Ok);
    }

    [Fact]
    public void StructureFindingsComeFromTheParser()
    {
        XrUiValidator v = Validator();
        Assert.Equal(new[] { XrUiRules.Schema001 }, Rules(v.Validate("{")));
        Assert.Equal(new[] { XrUiRules.Schema002 }, Rules(v.Validate("{\"schema\":\"datamesh-xr-ui/2.0\"}")));
        Assert.Equal(new[] { XrUiRules.Schema004 }, Rules(v.Validate(Card("{\"type\":\"text\",\"text\":\"" + new string('x', XrUiFormat.MaxText + 1) + "\"}"))));
        Assert.Equal(new[] { XrUiRules.Schema003 }, Rules(v.Validate(Enumerable.Repeat((byte)' ', XrUiFormat.MaxBytes + 1).ToArray())));
        ValidationReport minor = v.Validate("{\"schema\":\"datamesh-xr-ui/1.3\",\"id\":\"t\",\"root\":{\"type\":\"card\",\"children\":[{\"type\":\"divider\"}]}}");
        Assert.True(minor.Ok);
        Assert.Equal(new[] { XrUiRules.Schema001 }, minor.Warnings.Select(f => f.Rule));
        Assert.StartsWith("schema.minor: ", minor.Warnings[0].Message);
    }

    [Fact]
    public void AKitNeedsTheSameMajorAndAtLeastTheMinorVersion()
    {
        string doc = "{\"schema\":\"datamesh-xr-ui/1.0\",\"kits\":[\"industrial/1.2\"],\"id\":\"t\",\"root\":{\"type\":\"column\",\"children\":[" +
            "{\"type\":\"industrial.cutaway\",\"mode\":\"variant\"},{\"type\":\"card\",\"children\":[{\"type\":\"text\",\"text\":\"Cutaway\"}]}]}}";
        Assert.Equal(new[] { XrUiRules.Kit001 }, Rules(Validator().Validate(doc)));
        Assert.Equal(new[] { XrUiRules.Kit001 }, Rules(Validator(kits: new[] { "industrial/1.1" }).Validate(doc)));
        Assert.Equal(new[] { XrUiRules.Kit001 }, Rules(Validator(kits: new[] { "industrial/2.2" }).Validate(doc)));
        Assert.True(Validator(kits: new[] { "industrial/1.2" }).Validate(doc).Ok);
        Assert.True(Validator(kits: new[] { "industrial/1.3" }).Validate(doc).Ok);
        Assert.Throws<ArgumentException>(() => Validator(kits: new[] { "industrial" }));
        Assert.Throws<ArgumentException>(() => Validator(kits: new[] { "industrial/1.0\n" }));
    }

    [Theory]
    [InlineData("Start", "Stop", false)]
    [InlineData("Stop", "Shop", true)]
    [InlineData("Next  step", "next step", true)]
    [InlineData("Start up", "Startup", true)]
    [InlineData("Pump A", "Pump B", false)]
    [InlineData("Valve 1", "Valve 2", false)]
    public void VoicePhrasesMustBeClearlyDifferent(string a, string b, bool clash)
    {
        var actions = new Dictionary<string, XrUiConfirm> { ["a"] = XrUiConfirm.None, ["b"] = XrUiConfirm.None };
        string doc = Card("{\"type\":\"row\",\"children\":[{\"type\":\"button\",\"label\":\"" + a + "\",\"action\":\"a\"},{\"type\":\"button\",\"label\":\"" + b + "\",\"action\":\"b\"}]}");
        ValidationReport r = Validator(actions: actions, data: new HashSet<string>()).Validate(doc);
        Assert.Equal(clash ? new[] { XrUiRules.Voice001 } : Array.Empty<string>(), Rules(r).ToArray());
    }

    [Fact]
    public void FoldingAndDistanceWorkOnCodePoints()
    {
        Assert.Equal("next step", XrUiValidator.Fold("  Next \t\n Step "));
        Assert.Equal(1, XrUiValidator.Distance("\U0001F680a", "\U0001F680b"));
        Assert.Equal(3, XrUiValidator.Distance("", "abc"));
        Assert.False(XrUiValidator.TooClose("pump a", "pump b"));
        Assert.True(XrUiValidator.TooClose("record", "records"));
    }

    [Fact]
    public void FindingsAreSortedErrorsFirstThenPathThenRule()
    {
        ValidationReport r = Validator().Validate(Card("{\"type\":\"text\",\"text\":\"Measured\"},{\"type\":\"button\",\"label\":\"Go\",\"action\":\"nope\"}"));
        Assert.Equal(new[] { XrUiSeverity.Error, XrUiSeverity.Warning }, r.Findings.Select(f => f.Severity));
        Assert.False(r.Ok);
        Assert.StartsWith("error V-ACT-001 at root.children[1].action", r.ToString());
    }

    [Fact]
    public void TheHashIsDeterministic()
    {
        byte[] bytes = Pump("pump-overview");
        ValidationReport a = Validator().Validate(bytes);
        Assert.Equal(a.Hash, Validator().Validate(Encoding.UTF8.GetString(bytes)).Hash);
        Assert.Equal(a.Hash, Validator().Validate(XrUiDoc.Parse(bytes).OrThrow()).Hash);
        Assert.Equal(64, a.Hash.Length);
        Assert.NotEqual(a.Hash, Validator(device: ProfilesTest.Headset).Validate(bytes).Hash);
        Assert.NotEqual(a.Hash, Validator(data: new HashSet<string> { "pump-b.temp.series" }).Validate(bytes).Hash);
        Assert.NotEqual(a.Hash, Validator(audit: false).Validate(bytes).Hash);
        Assert.Equal(Validator().Validate("{").Hash, Validator().Validate("{").Hash);
        Assert.NotEqual(Validator().Validate("{").Hash, Validator().Validate("[").Hash);
    }

    [Fact]
    public void TheEstimateIsAFixedFormula()
    {
        Assert.Equal(0.04973, XrUiLayout.DegPerDp, 5);
        XrUiNode Node(string json) => XrUiDoc.Parse(Card(json)).OrThrow().Root.Children[0];
        Assert.Equal(new XrUiSizeDp(0, 1), XrUiLayout.SizeDp(Node("{\"type\":\"divider\"}")));
        // Wide code points take a full em; text scales with the font.
        Assert.Equal(2 * 17.0, XrUiLayout.SizeDp(Node("{\"type\":\"text\",\"text\":\"\\u6cf5\\u6cf5\"}")).Width, 9);
        Assert.Equal(25 * 1.3, XrUiLayout.SizeDp(Node("{\"type\":\"text\",\"text\":\"ab\"}"), 1.3).Height, 9);
        // The sizes of toolkit-ui's components: a 64 dp button; controls in a row each as wide as the widest, 12 dp apart.
        XrUiSizeDp submit = XrUiLayout.SizeDp(Node("{\"type\":\"button\",\"label\":\"Submit\",\"action\":\"a\"}"));
        Assert.Equal(2 * 16 + 6 * 0.6 * 17, submit.Width, 9);
        Assert.Equal(64.0, submit.Height);
        XrUiSizeDp row = XrUiLayout.SizeDp(Node("{\"type\":\"row\",\"children\":[{\"type\":\"button\",\"label\":\"A\",\"action\":\"a\"},{\"type\":\"button\",\"label\":\"Submit\",\"action\":\"b\"}]}"));
        Assert.Equal(2 * submit.Width + 12, row.Width, 9);
        Assert.Throws<ArgumentException>(() => XrUiLayout.SizeDp(Node("{\"type\":\"divider\"}"), 0));
    }

    /// <summary>Every rule fails in at least one ui-validate case, enough cases pass, and every case's input exists.</summary>
    [Fact]
    public void TheValidateCasesCoverEveryRule()
    {
        var seen = new HashSet<string>();
        int passing = 0, cases = 0;
        foreach (string f in Directory.GetFiles(UiConformanceTest.UiDir, "*.expected.jsonl"))
        {
            string[] lines = File.ReadAllLines(f).Where(l => l.Trim().Length > 0).ToArray();
            using JsonDocument s = JsonDocument.Parse(lines[0]);
            if (s.RootElement.GetProperty("subject").GetString() != UiValidateSubject.Name) continue;
            cases++;
            Assert.True(File.Exists(Path.Combine(UiConformanceTest.UiDir, s.RootElement.GetProperty("input").GetString()!)), f);
            CaseResult r = ConformanceRunner.Run(f);
            Assert.True(r.Passed, r.Summary + "\n" + string.Join("\n", r.Mismatches));
            using JsonDocument head = JsonDocument.Parse(lines[1]);
            if (head.RootElement.GetProperty("ok").GetBoolean()) passing++;
            foreach (string l in lines.Skip(2))
            {
                using JsonDocument d = JsonDocument.Parse(l);
                seen.Add(d.RootElement.GetProperty("rule").GetString()!);
            }
        }
        Assert.True(cases >= 30, $"{cases} ui-validate cases");
        Assert.True(passing >= 10, $"{passing} passing cases");
        Assert.Equal(XrUiRules.All.OrderBy(x => x, StringComparer.Ordinal), seen.OrderBy(x => x, StringComparer.Ordinal));
    }

    [Fact]
    public void ConsequentialButtonsNeedARegisteredName()
    {
        // The label is the model's; the wearer confirms by the registered name, so a consequential action needs one.
        string doc = Card("{\"type\":\"button\",\"label\":\"View\",\"action\":\"record.submit\"}");
        Assert.True(Validator().Validate(doc).Ok);
        ValidationReport ind = Validator(names: new Dictionary<string, string>()).Validate(doc);
        Assert.False(ind.Ok);
        Assert.Equal(new[] { (XrUiRules.Act004, XrUiSeverity.Error, "root.children[0].action") },
            ind.Findings.Select(f => (f.Rule, f.Severity, f.Path)).ToArray());
        ValidationReport vr = Validator(RuleProfiles.ImmersiveVR, ProfilesTest.Headset, names: new Dictionary<string, string>()).Validate(doc);
        Assert.True(vr.Ok);
        Assert.Equal(new[] { (XrUiRules.Act004, XrUiSeverity.Warning) }, vr.Findings.Select(f => (f.Rule, f.Severity)).ToArray());
        // The effective level counts: a NONE action a description asks to hold needs a name too.
        Assert.Equal(new[] { XrUiRules.Act004 },
            Validator().Validate(Card("{\"type\":\"button\",\"label\":\"Back\",\"action\":\"view.overview\",\"confirm\":\"hold\"}")).Findings.Select(f => f.Rule).ToArray());
        Assert.NotEqual(Validator().Validate(doc).Hash, Validator(names: new() { ["record.submit"] = "Send" }).Validate(doc).Hash);
    }

    [Fact]
    public void ARegisteredNameWidensItsButtonByTheNameBesideIt()
    {
        var b = (XrUiButton)XrUiDoc.Parse(Card("{\"type\":\"button\",\"label\":\"View\",\"action\":\"record.submit\"}")).OrThrow().Root.Children[0];
        var actions = new Dictionary<string, XrUiConfirm> { ["record.submit"] = XrUiConfirm.Hold };
        XrUiSizeDp plain = XrUiLayout.SizeDp(b, 1.3);
        XrUiSizeDp named = XrUiLayout.SizeDp(b, 1.3, null, actions, PumpNames);
        Assert.Equal(plain.Height, named.Height, 9);
        Assert.Equal(plain.Width + 8.0 + 13 * 0.6 * 14.0 * 1.3, named.Width, 9);
        Assert.Equal(plain, XrUiLayout.SizeDp(b, 1.3, null, actions, new Dictionary<string, string>()));
    }
}
