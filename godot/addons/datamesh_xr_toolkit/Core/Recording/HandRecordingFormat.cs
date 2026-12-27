// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Globalization;
using System.Text;
using System.Text.Json;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;

namespace DataMesh.Xr.Recording;

/// <summary>
/// The text form of a <see cref="HandRecording"/> (version 1, see docs/recording.md). Header line:
/// <code>{"format":"datamesh-xr-hands","version":1,"position":"mm","rotation":"xyzw"}</code>
/// then one line per frame:
/// <code>{"t":33,"head":[x,y,z,qx,qy,qz,qw],"left":{"tracked":true,"joints":[[x,y,z,qx,qy,qz,qw],...]},"right":null}</code>
/// A pose is 7 numbers: the position in millimetres (1 decimal) and the rotation quaternion x, y, z, w (4 decimals).
/// The writer rounds exactly as the Kotlin writer does, so text read and written again is identical.
/// </summary>
public static class HandRecordingFormat
{
    /// <summary>The format version this code writes and the highest one it reads.</summary>
    public const int FormatVersion = 1;

    /// <summary>The format name in the header line.</summary>
    public const string FormatName = "datamesh-xr-hands";

    private static readonly HandJoint[] Joints = (HandJoint[])Enum.GetValues(typeof(HandJoint));

    /// <summary>The header line.</summary>
    public static string Header() =>
        "{\"format\":\"" + FormatName + "\",\"version\":" + FormatVersion + ",\"position\":\"mm\",\"rotation\":\"xyzw\"}";

    /// <summary>Checks a header line; throws <see cref="FormatException"/> when it is not a hand recording or is newer than <see cref="FormatVersion"/>.</summary>
    public static void CheckHeader(string line)
    {
        using JsonDocument doc = Parse(line);
        JsonElement h = doc.RootElement;
        if (h.ValueKind != JsonValueKind.Object) throw new FormatException("header is not an object");
        string? format = h.TryGetProperty("format", out JsonElement f) && f.ValueKind == JsonValueKind.String ? f.GetString() : null;
        if (format != FormatName) throw new FormatException($"not a hand recording (format {format ?? "null"})");
        if (!h.TryGetProperty("version", out JsonElement v) || v.ValueKind != JsonValueKind.Number)
            throw new FormatException("header has no version");
        int version = (int)v.GetDouble();
        if (version < 1 || version > FormatVersion)
            throw new FormatException($"format version {version} is newer than this reader ({FormatVersion})");
    }

    /// <summary>One frame as a line of text (without the line break).</summary>
    public static string FrameLine(HandsFrame f)
    {
        var b = new StringBuilder(2800);
        b.Append("{\"t\":").Append(f.TimeMs.ToString(CultureInfo.InvariantCulture));
        b.Append(",\"head\":"); AppendPose(b, f.Head);
        b.Append(",\"left\":"); AppendHand(b, f.Left);
        b.Append(",\"right\":"); AppendHand(b, f.Right);
        b.Append('}');
        return b.ToString();
    }

    /// <summary>Parses one frame line; throws <see cref="FormatException"/> when it does not parse.</summary>
    public static HandsFrame ParseFrame(string line)
    {
        using JsonDocument doc = Parse(line);
        JsonElement o = doc.RootElement;
        if (o.ValueKind != JsonValueKind.Object) throw new FormatException("frame is not an object");
        if (!o.TryGetProperty("t", out JsonElement t) || t.ValueKind != JsonValueKind.Number)
            throw new FormatException("frame has no time \"t\"");
        return new HandsFrame(
            Left: ParseHand(o, "left", HandSide.Left),
            Right: ParseHand(o, "right", HandSide.Right),
            Head: ParsePose(o.TryGetProperty("head", out JsonElement head) ? head : default, "head"),
            TimeMs: (long)t.GetDouble());
    }

    /// <summary>
    /// A pose from seven JSON numbers (position in millimetres, rotation x, y, z, w), or null for JSON <c>null</c> or a
    /// missing value. Shared with the conformance runner, whose scene poses use the same layout.
    /// </summary>
    public static Pose3? ParsePose(JsonElement v, string what)
    {
        if (v.ValueKind == JsonValueKind.Undefined || v.ValueKind == JsonValueKind.Null) return null;
        if (v.ValueKind != JsonValueKind.Array) throw new FormatException($"{what} is not an array");
        if (v.GetArrayLength() != 7) throw new FormatException($"{what} has {v.GetArrayLength()} numbers, not 7");
        var n = new float[7];
        int k = 0;
        foreach (JsonElement e in v.EnumerateArray())
        {
            if (e.ValueKind != JsonValueKind.Number) throw new FormatException($"{what} holds a non-number");
            n[k++] = (float)e.GetDouble();
        }
        return new Pose3(new Vec3(n[0] / 1000f, n[1] / 1000f, n[2] / 1000f), new Quat(n[3], n[4], n[5], n[6]));
    }

    private static JsonDocument Parse(string line)
    {
        try { return JsonDocument.Parse(line); }
        catch (JsonException e) { throw new FormatException(e.Message, e); }
    }

    private static HandFrame? ParseHand(JsonElement frame, string key, HandSide side)
    {
        if (!frame.TryGetProperty(key, out JsonElement o) || o.ValueKind == JsonValueKind.Null) return null;
        if (o.ValueKind != JsonValueKind.Object) throw new FormatException($"{key} is not an object");
        if (!o.TryGetProperty("tracked", out JsonElement tr) || (tr.ValueKind != JsonValueKind.True && tr.ValueKind != JsonValueKind.False))
            throw new FormatException($"{key} has no \"tracked\"");
        var map = new Dictionary<HandJoint, Pose3>();
        if (o.TryGetProperty("joints", out JsonElement list) && list.ValueKind != JsonValueKind.Null)
        {
            if (list.ValueKind != JsonValueKind.Array) throw new FormatException($"{key} joints is not an array");
            int count = list.GetArrayLength();
            if (count != 0 && count != Joints.Length) throw new FormatException($"{key} has {count} joints, not {Joints.Length}");
            int k = 0;
            foreach (JsonElement p in list.EnumerateArray())
            {
                if (ParsePose(p, Joints[k].ToString()) is Pose3 pose) map[Joints[k]] = pose;
                k++;
            }
        }
        return new HandFrame(side, tr.GetBoolean(), map);
    }

    private static void AppendHand(StringBuilder b, HandFrame? h)
    {
        if (h == null) { b.Append("null"); return; }
        b.Append("{\"tracked\":").Append(h.Tracked ? "true" : "false").Append(",\"joints\":[");
        if (h.Joints.Count > 0)
        {
            for (int k = 0; k < Joints.Length; k++)
            {
                if (k > 0) b.Append(',');
                AppendPose(b, h[Joints[k]]);
            }
        }
        b.Append("]}");
    }

    private static void AppendPose(StringBuilder b, Pose3? pose)
    {
        if (pose is not Pose3 p) { b.Append("null"); return; }
        b.Append('[');
        AppendNumber(b, p.Position.X * 1000f, 1); b.Append(',');
        AppendNumber(b, p.Position.Y * 1000f, 1); b.Append(',');
        AppendNumber(b, p.Position.Z * 1000f, 1); b.Append(',');
        AppendNumber(b, p.Rotation.X, 4); b.Append(',');
        AppendNumber(b, p.Rotation.Y, 4); b.Append(',');
        AppendNumber(b, p.Rotation.Z, 4); b.Append(',');
        AppendNumber(b, p.Rotation.W, 4);
        b.Append(']');
    }

    /// <summary>
    /// <paramref name="v"/> rounded to <paramref name="decimals"/> without trailing zeros, independent of the culture.
    /// Rounds half up in double, as Java's <c>Math.round</c> does (C#'s default rounding is half to even).
    /// </summary>
    private static void AppendNumber(StringBuilder b, float v, int decimals)
    {
        if (!float.IsFinite(v)) throw new ArgumentException($"a pose holds a non-finite number ({v})");
        long scale = 1;
        for (int i = 0; i < decimals; i++) scale *= 10;
        long r = (long)Math.Floor((double)v * scale + 0.5);
        if (r < 0) b.Append('-');
        long a = Math.Abs(r);
        b.Append((a / scale).ToString(CultureInfo.InvariantCulture));
        long frac = a % scale;
        if (frac == 0) return;
        int digits = decimals;
        while (frac % 10 == 0) { frac /= 10; digits--; }
        b.Append('.').Append(frac.ToString(CultureInfo.InvariantCulture).PadLeft(digits, '0'));
    }
}
