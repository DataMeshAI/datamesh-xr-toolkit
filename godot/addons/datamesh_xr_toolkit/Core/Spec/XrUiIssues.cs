// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;

// The UI description format datamesh-xr-ui/1.0 (docs/spec/ui.md): the C# port of the Kotlin toolkit-spec module, with
// the same names, the same checks and the same issue codes and paths. The shared conformance/ui fixtures keep the two
// in step.
namespace DataMesh.Xr.Spec;

/// <summary>How bad an <see cref="XrUiIssue"/> is.</summary>
public enum XrUiSeverity
{
    /// <summary>The description is refused.</summary>
    Error,

    /// <summary>The description is accepted; the problem is worth logging.</summary>
    Warning,
}

/// <summary>One problem the parser found, written for a person or an AI to fix the description.</summary>
public sealed class XrUiIssue : IEquatable<XrUiIssue>
{
    /// <summary>An issue.</summary>
    /// <param name="severity">Whether the description is refused.</param>
    /// <param name="code">The stable code of the problem.</param>
    /// <param name="path">Where it is; the empty string for the document as a whole.</param>
    /// <param name="message">What is wrong, in English.</param>
    /// <param name="line">The line where the value at <paramref name="path"/> starts (1-based), or 0 when unknown.</param>
    /// <param name="column">The column (1-based, in code points), or 0 when unknown.</param>
    public XrUiIssue(XrUiSeverity severity, string code, string path, string message, int line, int column)
    {
        Severity = severity;
        Code = code;
        Path = path;
        Message = message;
        Line = line;
        Column = column;
    }

    /// <summary>Whether the description is refused.</summary>
    public XrUiSeverity Severity { get; }

    /// <summary>
    /// The stable code of the problem, for example <c>limit.text</c> (the table in docs/spec/ui.md). Tests and the
    /// conformance fixtures compare codes, never messages.
    /// </summary>
    public string Code { get; }

    /// <summary>
    /// Where it is, as in docs/spec/ui.md: <c>root.children[3].label</c>, <c>anchors[0].entity</c>; the empty string for
    /// the document as a whole.
    /// </summary>
    public string Path { get; }

    /// <summary>What is wrong, in English.</summary>
    public string Message { get; }

    /// <summary>The line where the value at <see cref="Path"/> starts (1-based), or 0 when unknown.</summary>
    public int Line { get; }

    /// <summary>The column (1-based, in code points), or 0 when unknown.</summary>
    public int Column { get; }

    /// <inheritdoc/>
    public bool Equals(XrUiIssue? other) =>
        other != null && other.Severity == Severity && other.Code == Code && other.Path == Path && other.Message == Message &&
        other.Line == Line && other.Column == Column;

    /// <inheritdoc/>
    public override bool Equals(object? obj) => obj is XrUiIssue other && Equals(other);

    /// <inheritdoc/>
    public override int GetHashCode() => HashCode.Combine(Severity, Code, Path);

    /// <summary>For example <c>error limit.text at root.children[0].text (3:20): text longer than 200 characters</c>.</summary>
    public override string ToString()
    {
        string where = Path.Length == 0 ? "the document" : Path;
        string at = Line > 0 ? $" ({Line}:{Column})" : "";
        return $"{(Severity == XrUiSeverity.Error ? "error" : "warning")} {Code} at {where}{at}: {Message}";
    }
}

/// <summary>
/// What <see cref="XrUiDoc.Parse(string)"/> found: the description when it has no errors, and every error and warning
/// in a fixed order (errors first, then by path, then by code).
/// </summary>
public sealed class XrUiParseResult
{
    internal XrUiParseResult(XrUiDoc? doc, IReadOnlyList<XrUiIssue> issues)
    {
        Doc = doc;
        Issues = issues;
    }

    /// <summary>The description, or null when there is at least one error.</summary>
    public XrUiDoc? Doc { get; }

    /// <summary>Every problem found.</summary>
    public IReadOnlyList<XrUiIssue> Issues { get; }

    /// <summary>True when the description was accepted (<see cref="Doc"/> is not null). Warnings do not count.</summary>
    public bool Ok => Doc != null;

    /// <summary>The errors among <see cref="Issues"/>.</summary>
    public IReadOnlyList<XrUiIssue> Errors => Issues.Where(i => i.Severity == XrUiSeverity.Error).ToArray();

    /// <summary>The warnings among <see cref="Issues"/>.</summary>
    public IReadOnlyList<XrUiIssue> Warnings => Issues.Where(i => i.Severity == XrUiSeverity.Warning).ToArray();

    /// <summary>The description, or throws <see cref="XrUiException"/> with the errors.</summary>
    public XrUiDoc OrThrow() => Doc ?? throw new XrUiException(Errors);

    /// <inheritdoc/>
    public override string ToString() => Issues.Count == 0 ? "ok" : string.Join("\n", Issues);
}

/// <summary>Thrown by <see cref="XrUiParseResult.OrThrow"/> for a description with errors.</summary>
public sealed class XrUiException : ArgumentException
{
    /// <summary>An exception for <paramref name="issues"/>.</summary>
    /// <param name="issues">The errors.</param>
    public XrUiException(IReadOnlyList<XrUiIssue> issues) : base("invalid UI description:\n" + string.Join("\n", issues)) => Issues = issues;

    /// <summary>The errors.</summary>
    public IReadOnlyList<XrUiIssue> Issues { get; }
}

/// <summary>The fixed limits and names of the format <c>datamesh-xr-ui/1.0</c> (docs/spec/ui.md, "Limits").</summary>
public static class XrUiFormat
{
    /// <summary>The format's name, before the slash of <c>schema</c>.</summary>
    public const string Name = "datamesh-xr-ui";

    /// <summary>The major version this library reads.</summary>
    public const int Major = 1;

    /// <summary>The minor version this library knows. A newer minor version is read with warnings.</summary>
    public const int Minor = 0;

    /// <summary>The <c>schema</c> value this library writes.</summary>
    public const string Schema = "datamesh-xr-ui/1.0";

    /// <summary>The largest description, in bytes of UTF-8.</summary>
    public const int MaxBytes = 65_536;

    /// <summary>The deepest node tree: the root is at depth 1, and a fallback is at the depth of the node it replaces.</summary>
    public const int MaxDepth = 8;

    /// <summary>The most nodes in a description, fallbacks included.</summary>
    public const int MaxNodes = 64;

    /// <summary>The longest string value anywhere in a description, in Unicode code points.</summary>
    public const int MaxText = 200;

    /// <summary>The longest ID (view, anchor, entity, data or action), in characters.</summary>
    public const int MaxId = 128;

    /// <summary>The deepest JSON nesting of objects and arrays, kit properties included.</summary>
    public const int MaxNesting = 32;
}

/// <summary>
/// The closed icon set of <c>icon.name</c> and <c>button.icon</c>: generic names that renderers map to their own
/// glyphs. A newer minor version of the format may add names; a reader that does not know a name in such a
/// description warns and shows no icon.
/// </summary>
public static class XrUiIcons
{
    private static readonly string[] All =
    {
        "add", "remove", "close", "check", "back", "forward", "up", "down", "refresh", "search",
        "settings", "info", "help", "warning", "error", "success", "home", "menu", "more", "play",
        "pause", "stop", "mic", "mic-off", "volume", "mute", "visible", "hidden", "lock", "unlock",
        "location", "flag", "time", "history", "list", "note", "send", "save", "edit", "delete",
    };

    private static readonly HashSet<string> Set = new(All, StringComparer.Ordinal);

    /// <summary>Every icon name of format 1.0, in a fixed order.</summary>
    public static IReadOnlyList<string> Names { get; } = Array.AsReadOnly(All);

    /// <summary>True when <paramref name="name"/> is in <see cref="Names"/>.</summary>
    public static bool Contains(string name) => Set.Contains(name);
}
