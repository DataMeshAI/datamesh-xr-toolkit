// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;

namespace DataMesh.Xr.Geometry;

/// <summary>
/// Float functions computed the way the Kotlin implementation computes them: Kotlin's float <c>pow</c>, <c>exp</c>,
/// <c>acos</c>, <c>atan2</c>, <c>sin</c> and friends go through double and back, so these do too. Keeping the same
/// rounding keeps the conformance fixtures' discrete decisions on the same frame.
/// </summary>
internal static class KMath
{
    private const double RadiansToDegrees = 57.29577951308232;
    private const double DegreesToRadians = 0.017453292519943295;

    public static float Pow(float x, float y) => (float)Math.Pow(x, y);
    public static float Exp(float x) => (float)Math.Exp(x);
    public static float Ln(float x) => (float)Math.Log(x);
    public static float Acos(float x) => (float)Math.Acos(x);
    public static float Atan2(float y, float x) => (float)Math.Atan2(y, x);
    public static float Hypot(float x, float y) => (float)Math.Sqrt((double)x * x + (double)y * y);
    public static float Sin(float x) => (float)Math.Sin(x);
    public static float Cos(float x) => (float)Math.Cos(x);
    public static float Tan(float x) => (float)Math.Tan(x);

    /// <summary>Degrees from radians (Java's <c>Math.toDegrees</c> on a float widened to double).</summary>
    public static float Deg(float radians) => (float)(radians * RadiansToDegrees);

    /// <summary>Radians from degrees (Java's <c>Math.toRadians</c> on a float widened to double).</summary>
    public static float Rad(float degrees) => (float)(degrees * DegreesToRadians);
}
