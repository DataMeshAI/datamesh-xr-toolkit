// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Text;
using DataMesh.Xr.Spec;
using Xunit;

namespace DataMesh.Xr.Tests.Spec;

/// <summary>
/// Malformed input never crashes the parser: random byte edits, truncations and splices of the fixtures, random bytes,
/// and oversized and deeply nested input all give a result, and a result is accepted exactly when it has no error.
/// Seeded, so a failure reproduces.
/// </summary>
public class XrUiFuzzTest
{
    private static readonly byte[][] Inputs = Directory.GetFiles(UiConformanceTest.UiDir, "*.json")
        .OrderBy(f => f, StringComparer.Ordinal).Select(File.ReadAllBytes).ToArray();

    private static void Check(byte[] bytes)
    {
        XrUiParseResult r;
        try
        {
            r = XrUiDoc.Parse(bytes);
        }
        catch (Exception e)
        {
            throw new Exception("parser threw on " + Encoding.UTF8.GetString(bytes, 0, Math.Min(bytes.Length, 200)), e);
        }
        Assert.Equal(r.Ok, r.Errors.Count == 0);
        if (r.Doc != null)
        {
            // Whatever is accepted round-trips and stays within the limits.
            XrUiDoc again = XrUiDoc.Parse(r.Doc.ToJson()).OrThrow();
            Assert.Equal(r.Doc.ToJson(), again.ToJson());
        }
    }

    [Fact]
    public void MutatedFixtures()
    {
        var rnd = new Random(0x5eed);
        string[] tokens = { "{", "}", "[", "]", ",", ":", "\"", "\\", "\\u", "null", "1e999", "-", "{\"type\":\"card\"}", "\u0000", "é", "\\u0660" };
        for (int n = 0; n < 20_000; n++)
        {
            var b = new List<byte>(Inputs[rnd.Next(Inputs.Length)]);
            int edits = 1 + rnd.Next(4);
            for (int e = 0; e < edits && b.Count > 0; e++)
            {
                switch (rnd.Next(5))
                {
                    case 0: b[rnd.Next(b.Count)] = (byte)rnd.Next(256); break;
                    case 1: b.RemoveAt(rnd.Next(b.Count)); break;
                    case 2: b.InsertRange(rnd.Next(b.Count + 1), Encoding.UTF8.GetBytes(tokens[rnd.Next(tokens.Length)])); break;
                    case 3: Truncate(b, rnd.Next(b.Count)); break;
                    default:
                        int from = rnd.Next(b.Count);
                        int len = Math.Min(b.Count - from, rnd.Next(64));
                        b.InsertRange(rnd.Next(b.Count + 1), b.GetRange(from, len));
                        break;
                }
            }
            Check(b.ToArray());
        }
    }

    private static void Truncate(List<byte> b, int length) => b.RemoveRange(length, b.Count - length);

    [Fact]
    public void RandomBytes()
    {
        var rnd = new Random(7);
        for (int n = 0; n < 5_000; n++)
        {
            var bytes = new byte[rnd.Next(200)];
            rnd.NextBytes(bytes);
            Check(bytes);
        }
    }

    /// <summary>One line of tens of thousands of values at the size limit parses in linear time.</summary>
    [Fact]
    public void AFullSizeSingleLineIsFast()
    {
        const string head = "{\"schema\":\"datamesh-xr-ui/1.0\",\"kits\":[\"demo/1.0\"],\"id\":\"x\",\"root\":{\"type\":\"card\",\"children\":[{\"type\":\"demo.x\",\"note\":\"é\",\"v\":[";
        const string tail = "0]}]}}";
        int n = (XrUiFormat.MaxBytes - Encoding.UTF8.GetByteCount(head) - tail.Length) / 2;
        string text = head + string.Concat(Enumerable.Repeat("0,", n)) + tail;
        Assert.True(Encoding.UTF8.GetByteCount(text) <= XrUiFormat.MaxBytes);
        XrUiDoc.Parse(text); // warm up
        var watch = Stopwatch.StartNew();
        XrUiParseResult r = XrUiDoc.Parse(text);
        long ms = watch.ElapsedMilliseconds;
        Assert.True(r.Ok, r.ToString());
        Assert.True(ms < 1_000, $"took {ms} ms");
    }

    [Fact]
    public void OversizedAndDeepInput()
    {
        Check(Enumerable.Repeat((byte)'[', 10_000_000).ToArray());
        Check(Encoding.UTF8.GetBytes("{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"x\",\"root\":" + string.Concat(Enumerable.Repeat("{\"type\":\"row\",\"children\":[", 5_000))));
        Check(Enumerable.Repeat((byte)'[', XrUiFormat.MaxBytes).ToArray());
        string wide = "{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"x\",\"root\":{\"type\":\"card\",\"children\":[" +
            string.Join(",", Enumerable.Repeat("{\"type\":\"divider\"}", 10_000)) + "]}}";
        Assert.Equal("limit.size", Assert.Single(XrUiDoc.Parse(wide).Errors).Code);
    }
}
