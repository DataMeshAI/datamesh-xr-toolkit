// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;

// Anchoring UI to an entity in the room (docs/entity-anchoring.md): which entity is meant and where it is. The C# port
// of the Kotlin toolkit-core package com.datamesh.xr.toolkit.entity.
namespace DataMesh.Xr.Entity;

/// <summary>
/// How far to trust an <see cref="EntityFix"/>. Whatever the confidence, an overlay drawn from a fix only shows roughly
/// where the entity is: the toolkit makes no precision claim, and a <see cref="Locked"/> fix is no measurement.
/// </summary>
public enum FixConfidence
{
    /// <summary>The locator tracks the entity (for example a marker in view): draw solid.</summary>
    Locked,

    /// <summary>The position is a rough one (placed by hand, estimated, or held from a while ago): draw dashed, with a caption.</summary>
    Approximate,

    /// <summary>The entity is not found now: draw nothing.</summary>
    Lost,
}

/// <summary>
/// Where a locator thinks an entity is. A plain class (fields can be added later); two fixes are equal when all their
/// values are.
/// </summary>
public sealed class EntityFix : IEquatable<EntityFix>
{
    /// <summary>A fix; a fix without a pose must be <see cref="FixConfidence.Lost"/>, and the extent must not be negative.</summary>
    /// <param name="pose">The entity's centre and rotation in the XROrigin3D's local space (metres), or null when not found.</param>
    /// <param name="extentM">The entity's rough size along its own x, y and z axes (metres), or null when unknown.</param>
    /// <param name="confidence">How far to trust <paramref name="pose"/>.</param>
    /// <param name="timeMs">When the locator made the fix, on the caller's clock (milliseconds).</param>
    /// <exception cref="ArgumentException">A fix without a pose that is not lost, or a negative extent.</exception>
    public EntityFix(Pose3? pose, Vec3? extentM, FixConfidence confidence, long timeMs)
    {
        if (pose == null && confidence != FixConfidence.Lost)
            throw new ArgumentException($"a fix without a pose must be LOST, got {confidence}", nameof(confidence));
        if (extentM is Vec3 e && !(e.X >= 0f && e.Y >= 0f && e.Z >= 0f))
            throw new ArgumentException($"extentM must not be negative: {e}", nameof(extentM));
        Pose = pose;
        ExtentM = extentM;
        Confidence = confidence;
        TimeMs = timeMs;
    }

    /// <summary>
    /// The entity's pose, its centre, in the XROrigin3D's local space (metres, +Y up, -Z forward; ActivitySpace on
    /// Android XR); null when it is not found now. Its rotation turns the entity's own axes, along which
    /// <see cref="ExtentM"/> is measured.
    /// </summary>
    public Pose3? Pose { get; }

    /// <summary>The entity's rough size along its own x, y and z axes (metres), or null when unknown.</summary>
    public Vec3? ExtentM { get; }

    /// <summary>How far to trust <see cref="Pose"/>. Always <see cref="FixConfidence.Lost"/> when <see cref="Pose"/> is null.</summary>
    public FixConfidence Confidence { get; }

    /// <summary>When the locator made this fix, on the caller's clock (milliseconds).</summary>
    public long TimeMs { get; }

    /// <summary>Whether there is something to draw: a pose that is not <see cref="FixConfidence.Lost"/>.</summary>
    public bool Found => Pose != null && Confidence != FixConfidence.Lost;

    /// <summary>A fix that found nothing at <paramref name="timeMs"/>.</summary>
    public static EntityFix Lost(long timeMs) => new(null, null, FixConfidence.Lost, timeMs);

    /// <inheritdoc />
    public bool Equals(EntityFix? other) =>
        other is not null && Pose == other.Pose && ExtentM == other.ExtentM && Confidence == other.Confidence && TimeMs == other.TimeMs;

    /// <inheritdoc />
    public override bool Equals(object? obj) => obj is EntityFix f && Equals(f);

    /// <inheritdoc />
    public override int GetHashCode() => HashCode.Combine(Pose, ExtentM, Confidence, TimeMs);

    /// <summary>Value equality.</summary>
    public static bool operator ==(EntityFix? a, EntityFix? b) => a is null ? b is null : a.Equals(b);

    /// <summary>Value inequality.</summary>
    public static bool operator !=(EntityFix? a, EntityFix? b) => !(a == b);

    /// <inheritdoc />
    public override string ToString() => $"EntityFix(pose={Pose?.ToString() ?? "null"}, extentM={ExtentM?.ToString() ?? "null"}, confidence={Confidence}, timeMs={TimeMs})";
}

/// <summary>
/// Finds an entity in the room: which one of several identical machines is meant, and where it is. The app or a
/// connector implements this (a marker or code it can read, visual recognition, the pose from a digital twin); the
/// toolkit only defines the interface and ships <see cref="FixedPoseLocator"/>. Entities are opaque IDs (the
/// <c>entity</c> of a UI description's anchor): the toolkit never interprets them.
/// </summary>
/// <remarks>
/// Poses are in the XROrigin3D's local space, in metres. The Kotlin interface returns a <c>Flow</c> of fixes; here
/// <see cref="Locate"/> gives the current fix (read it every frame) and <see cref="FixChanged"/> fires when a fix
/// really changes. That is the only difference in behaviour. An entity that is not found is a lost fix, never null.
/// </remarks>
public interface IEntityLocator
{
    /// <summary>What kind of locator this is, for logs and audit only (for example "marker", "visual", "twin", "manual").</summary>
    string Kind { get; }

    /// <summary>The current fix of <paramref name="entity"/>: a <see cref="FixConfidence.Lost"/> one when it is not found.</summary>
    EntityFix Locate(string entity);

    /// <summary>Raised with the entity and its new fix whenever a fix changes (never for an unchanged one).</summary>
    event Action<string, EntityFix>? FixChanged;
}

/// <summary>
/// An <see cref="IEntityLocator"/> whose fixes the caller sets: for samples, tests, a simulator, or a game that knows
/// its entities' poses already (a scene node). An entity never set (or <see cref="Remove"/>d) is lost at time 0.
/// Thread-safe: <see cref="Set"/> and <see cref="Remove"/> may be called from any thread; <see cref="FixChanged"/> is
/// raised on the calling thread, outside the lock.
/// </summary>
public sealed class FixedPoseLocator : IEntityLocator
{
    private static readonly EntityFix Unknown = EntityFix.Lost(0L);
    private readonly object gate = new();
    private readonly Dictionary<string, EntityFix> fixes;

    /// <summary>A locator with the starting <paramref name="fixes"/> (copied), named <paramref name="kind"/> for logs.</summary>
    public FixedPoseLocator(IReadOnlyDictionary<string, EntityFix>? fixes = null, string kind = "fixed")
    {
        this.fixes = new Dictionary<string, EntityFix>();
        if (fixes != null) foreach (KeyValuePair<string, EntityFix> p in fixes) this.fixes[p.Key] = p.Value;
        Kind = kind;
    }

    /// <inheritdoc />
    public string Kind { get; }

    /// <inheritdoc />
    public event Action<string, EntityFix>? FixChanged;

    /// <inheritdoc />
    public EntityFix Locate(string entity)
    {
        lock (gate) return fixes.TryGetValue(entity, out EntityFix? f) ? f : Unknown;
    }

    /// <summary>The current fix of <paramref name="entity"/> (the same as <see cref="Locate"/>).</summary>
    public EntityFix Fix(string entity) => Locate(entity);

    /// <summary>Sets the fix of <paramref name="entity"/>; <see cref="FixChanged"/> fires when it differs from the last one.</summary>
    public void Set(string entity, EntityFix fix)
    {
        EntityFix old;
        lock (gate)
        {
            old = fixes.TryGetValue(entity, out EntityFix? f) ? f : Unknown;
            fixes[entity] = fix;
        }
        if (old != fix) FixChanged?.Invoke(entity, fix);
    }

    /// <summary>Forgets <paramref name="entity"/>: it is lost (at time 0) from now on.</summary>
    public void Remove(string entity)
    {
        EntityFix old;
        lock (gate)
        {
            old = fixes.TryGetValue(entity, out EntityFix? f) ? f : Unknown;
            fixes.Remove(entity);
        }
        if (old != Unknown) FixChanged?.Invoke(entity, Unknown);
    }
}
