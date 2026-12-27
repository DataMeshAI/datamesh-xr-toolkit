// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Linq;
using System.Reflection;
using System.Text.Json;

namespace DataMesh.Xr.Tests.Conformance;

/// <summary>
/// Applies a scenario's config overrides to a config record: each JSON key is the Kotlin property name, and the C#
/// property is the same name in PascalCase. Missing keys keep the defaults; an unknown key is an error (a silently
/// ignored override would let a case pass for the wrong reason). Nested configs are nested objects.
/// </summary>
internal static class ConfigBinder
{
    /// <summary>A default <typeparamref name="T"/> with the overrides in <paramref name="overrides"/> (an object, or undefined for none).</summary>
    public static T Bind<T>(JsonElement overrides, params string[] ignoredKeys) where T : class =>
        (T)Bind(typeof(T), CreateDefault(typeof(T)), overrides, ignoredKeys);

    /// <summary>The default instance of a config type: its parameterless constructor, or its constructor with every optional parameter at its default.</summary>
    public static object CreateDefault(Type type)
    {
        ConstructorInfo? empty = type.GetConstructor(Type.EmptyTypes);
        if (empty != null) return empty.Invoke(null);
        ConstructorInfo ctor = type.GetConstructors().Single(c => c.GetParameters().All(p => p.HasDefaultValue));
        return ctor.Invoke(ctor.GetParameters().Select(p => p.DefaultValue).ToArray());
    }

    private static object Bind(Type type, object instance, JsonElement overrides, string[] ignoredKeys)
    {
        if (overrides.ValueKind == JsonValueKind.Undefined || overrides.ValueKind == JsonValueKind.Null) return instance;
        if (overrides.ValueKind != JsonValueKind.Object) throw new FormatException($"config for {type.Name} is not an object");
        // Records have a compiler-generated clone method; work on a copy so defaults are never shared.
        object copy = type.GetMethod("<Clone>$")!.Invoke(instance, null)!;
        foreach (JsonProperty p in overrides.EnumerateObject())
        {
            if (ignoredKeys.Contains(p.Name)) continue;
            string name = char.ToUpperInvariant(p.Name[0]) + p.Name.Substring(1);
            PropertyInfo prop = type.GetProperty(name, BindingFlags.Public | BindingFlags.Instance)
                ?? throw new FormatException($"unknown config key \"{p.Name}\" for {type.Name}");
            prop.SetValue(copy, Convert(prop.PropertyType, prop.GetValue(copy), p.Value, p.Name));
        }
        return copy;
    }

    private static object? Convert(Type type, object? current, JsonElement v, string key)
    {
        Type? nullable = Nullable.GetUnderlyingType(type);
        if (v.ValueKind == JsonValueKind.Null)
        {
            if (type.IsValueType && nullable == null) throw new FormatException($"config key \"{key}\" cannot be null");
            return null;
        }
        Type t = nullable ?? type;
        if (t == typeof(float)) return (float)v.GetDouble();
        if (t == typeof(double)) return v.GetDouble();
        if (t == typeof(long)) return Integral(v, key);
        if (t == typeof(int)) return (int)Integral(v, key);
        if (t == typeof(bool)) return v.GetBoolean();
        if (t.IsClass) return Bind(t, current ?? CreateDefault(t), v, Array.Empty<string>());
        throw new FormatException($"config key \"{key}\" has an unsupported type {t.Name}");
    }

    private static long Integral(JsonElement v, string key)
    {
        double d = v.GetDouble();
        if (d != Math.Floor(d)) throw new FormatException($"config key \"{key}\" must be an integer, not {d}");
        return (long)d;
    }
}
