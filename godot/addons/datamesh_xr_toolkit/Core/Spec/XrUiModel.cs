// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Text;

namespace DataMesh.Xr.Spec;

/// <summary>
/// A UI description: one view, as an AI or an app writes it in the format <c>datamesh-xr-ui/1.0</c> (docs/spec/ui.md).
/// </summary>
/// <remarks>
/// Get one from <see cref="Parse(string)"/> (JSON text) or <see cref="Parse(byte[])"/> (UTF-8 bytes). Every instance
/// has passed the parser's checks: the size limits, the closed node set and where each node may appear, the syntax of
/// every ID, binding and placeholder, and the anchors that cards name. Whether its actions and data exist, and whether
/// it suits a device, is for the validator to decide.
///
/// Two descriptions are equal when their canonical JSON (<see cref="ToJson"/>) is equal. Not for per-frame use.
/// </remarks>
public sealed class XrUiDoc : IEquatable<XrUiDoc>
{
    internal XrUiDoc(XrUiVersion version, IReadOnlyList<XrUiKit> kits, string id, IReadOnlyList<XrUiAnchor> anchors, XrUiNode root,
        IReadOnlyList<XrUiVoiceAlias> voice)
    {
        Version = version;
        Kits = kits;
        Id = id;
        Anchors = anchors;
        Root = root;
        Voice = voice;
    }

    /// <summary>The format version the description declares (<c>schema</c>); its major version is always 1.</summary>
    public XrUiVersion Version { get; }

    /// <summary>The kits it uses (<c>kits</c>), in order.</summary>
    public IReadOnlyList<XrUiKit> Kits { get; }

    /// <summary>The view's ID (<c>id</c>).</summary>
    public string Id { get; }

    /// <summary>The entities it is anchored to (<c>anchors</c>), in order; empty when none.</summary>
    public IReadOnlyList<XrUiAnchor> Anchors { get; }

    /// <summary>The node tree (<c>root</c>): an <see cref="XrUiCard"/> or an <see cref="XrUiColumn"/> of cards and kit nodes.</summary>
    public XrUiNode Root { get; }

    /// <summary>Extra voice phrases for actions (<c>voice</c>), in order; empty when none.</summary>
    public IReadOnlyList<XrUiVoiceAlias> Voice { get; }

    /// <summary>The canonical JSON of this description (docs/spec/ui.md, "Canonical form"): compact, fixed key order.</summary>
    public string ToJson() => XrUiWriter.Doc(this);

    /// <summary>
    /// The action IDs the description uses, in document order without repeats: buttons, toggles, voice aliases and the
    /// <c>action</c> property of kit nodes (fallbacks included).
    /// </summary>
    public IReadOnlyList<string> ActionIds() => XrUiRefs.Actions(this);

    /// <summary>
    /// The data IDs the description uses, in document order without repeats: <c>bind</c> fields, <c>{data:&lt;id&gt;}</c>
    /// placeholders in text, and the <c>bind</c> property of kit nodes (fallbacks included).
    /// </summary>
    public IReadOnlyList<string> DataIds() => XrUiRefs.Data(this);

    /// <summary>Parses a description from JSON <paramref name="text"/>. Never throws for bad input: the result lists the problems.</summary>
    public static XrUiParseResult Parse(string text) => XrUiParser.Parse(text);

    /// <summary>Parses a description from UTF-8 <paramref name="bytes"/>, refusing malformed UTF-8. Never throws for bad input.</summary>
    public static XrUiParseResult Parse(byte[] bytes) => XrUiParser.Parse(bytes);

    /// <inheritdoc/>
    public bool Equals(XrUiDoc? other) => other != null && other.ToJson() == ToJson();

    /// <inheritdoc/>
    public override bool Equals(object? obj) => obj is XrUiDoc other && Equals(other);

    /// <inheritdoc/>
    public override int GetHashCode() => StringComparer.Ordinal.GetHashCode(ToJson());

    /// <inheritdoc/>
    public override string ToString() => ToJson();
}

/// <summary>
/// A format or kit version, <c>major.minor</c>. A reader accepts a newer minor version of its major version (it
/// ignores the fields it does not know, with a warning) and refuses a different major version.
/// </summary>
public sealed class XrUiVersion : IEquatable<XrUiVersion>
{
    /// <summary>A version; neither part may be negative.</summary>
    /// <param name="major">The major version.</param>
    /// <param name="minor">The minor version.</param>
    public XrUiVersion(int major, int minor)
    {
        if (major < 0 || minor < 0) throw new ArgumentException("versions are not negative");
        Major = major;
        Minor = minor;
    }

    /// <summary>The major version.</summary>
    public int Major { get; }

    /// <summary>The minor version.</summary>
    public int Minor { get; }

    /// <inheritdoc/>
    public bool Equals(XrUiVersion? other) => other != null && other.Major == Major && other.Minor == Minor;

    /// <inheritdoc/>
    public override bool Equals(object? obj) => obj is XrUiVersion other && Equals(other);

    /// <inheritdoc/>
    public override int GetHashCode() => Major * 31 + Minor;

    /// <summary><c>major.minor</c>, for example <c>1.0</c>.</summary>
    public override string ToString() => $"{Major}.{Minor}";
}

/// <summary>
/// A kit the description uses, written <c>"&lt;name&gt;/&lt;major&gt;.&lt;minor&gt;"</c> in <c>kits</c>. Nodes of the kit
/// have types <c>&lt;name&gt;.&lt;node&gt;</c>.
/// </summary>
public sealed class XrUiKit : IEquatable<XrUiKit>
{
    internal XrUiKit(string name, XrUiVersion version)
    {
        Name = name;
        Version = version;
    }

    /// <summary>The kit's name, for example <c>industrial</c>.</summary>
    public string Name { get; }

    /// <summary>The kit version the description was written for.</summary>
    public XrUiVersion Version { get; }

    /// <inheritdoc/>
    public bool Equals(XrUiKit? other) => other != null && other.Name == Name && other.Version.Equals(Version);

    /// <inheritdoc/>
    public override bool Equals(object? obj) => obj is XrUiKit other && Equals(other);

    /// <inheritdoc/>
    public override int GetHashCode() => HashCode.Combine(Name, Version);

    /// <summary><c>name/major.minor</c>, as in the JSON.</summary>
    public override string ToString() => $"{Name}/{Version}";
}

/// <summary>An entity the view is anchored to: the app's locator turns <see cref="EntityId"/> into a pose. Cards name an anchor by <see cref="Id"/>.</summary>
public sealed class XrUiAnchor : IEquatable<XrUiAnchor>
{
    internal XrUiAnchor(string id, string entityId, XrUiHighlight highlight, XrUiOffscreen offscreen)
    {
        Id = id;
        EntityId = entityId;
        Highlight = highlight;
        Offscreen = offscreen;
    }

    /// <summary>The anchor's ID within the description.</summary>
    public string Id { get; }

    /// <summary>The opaque entity ID, without the <c>entity:</c> prefix it has in the JSON.</summary>
    public string EntityId { get; }

    /// <summary>How the entity itself is marked.</summary>
    public XrUiHighlight Highlight { get; }

    /// <summary>What shows the way when the entity is out of view.</summary>
    public XrUiOffscreen Offscreen { get; }

    /// <inheritdoc/>
    public bool Equals(XrUiAnchor? other) =>
        other != null && other.Id == Id && other.EntityId == EntityId && other.Highlight == Highlight && other.Offscreen == Offscreen;

    /// <inheritdoc/>
    public override bool Equals(object? obj) => obj is XrUiAnchor other && Equals(other);

    /// <inheritdoc/>
    public override int GetHashCode() => HashCode.Combine(Id, EntityId);

    /// <inheritdoc/>
    public override string ToString() => $"XrUiAnchor({Id}, entity:{EntityId})";
}

/// <summary>An extra voice phrase for an action, besides the labels of the buttons and toggles that use it.</summary>
public sealed class XrUiVoiceAlias : IEquatable<XrUiVoiceAlias>
{
    internal XrUiVoiceAlias(string phrase, string actionId)
    {
        Phrase = phrase;
        ActionId = actionId;
    }

    /// <summary>What the wearer says.</summary>
    public string Phrase { get; }

    /// <summary>The action it invokes.</summary>
    public string ActionId { get; }

    /// <inheritdoc/>
    public bool Equals(XrUiVoiceAlias? other) => other != null && other.Phrase == Phrase && other.ActionId == ActionId;

    /// <inheritdoc/>
    public override bool Equals(object? obj) => obj is XrUiVoiceAlias other && Equals(other);

    /// <inheritdoc/>
    public override int GetHashCode() => HashCode.Combine(Phrase, ActionId);

    /// <inheritdoc/>
    public override string ToString() => $"XrUiVoiceAlias(\"{Phrase}\" -> {ActionId})";
}

/// <summary>How an anchored entity itself is marked (<c>anchors[].highlight</c>). The default is <see cref="None"/>.</summary>
public enum XrUiHighlight
{
    /// <summary>Not marked (<c>none</c>).</summary>
    None,

    /// <summary>An outline around the entity (<c>outline</c>).</summary>
    Outline,

    /// <summary>A glow on the entity (<c>glow</c>).</summary>
    Glow,
}

/// <summary>What shows the way to an anchored entity out of view (<c>anchors[].offscreen</c>). The default is <see cref="None"/>.</summary>
public enum XrUiOffscreen
{
    /// <summary>Nothing (<c>none</c>).</summary>
    None,

    /// <summary>An arrow at the edge of the view (<c>arrow</c>).</summary>
    Arrow,
}

/// <summary>
/// Where a card goes (<c>card.slot</c>). The renderer works out the pose from the effective layout limits: a
/// description never holds coordinates, distances or angles. A card without a slot goes to the rule profile's default
/// slot.
/// </summary>
public enum XrUiSlot
{
    /// <summary>A band below the centre of view (<c>below</c>).</summary>
    Below,

    /// <summary>Beside the card's anchored entity; the card must name an <c>anchor</c> (<c>beside-anchor</c>).</summary>
    BesideAnchor,

    /// <summary>The hand menu (<c>hand</c>).</summary>
    Hand,

    /// <summary>The fixed command bar (<c>dock</c>).</summary>
    Dock,

    /// <summary>In the scene, where the rule profile allows it (<c>world</c>).</summary>
    World,
}

/// <summary>The role of an <see cref="XrUiText"/>: the theme and the profile set the size, a description cannot. The default is <see cref="Body"/>.</summary>
public enum XrUiTextRole
{
    /// <summary>A card's title (<c>title</c>).</summary>
    Title,

    /// <summary>Body text (<c>body</c>).</summary>
    Body,

    /// <summary>A small note (<c>caption</c>).</summary>
    Caption,
}

/// <summary>A status level (<see cref="XrUiStatus.Level"/>).</summary>
public enum XrUiLevel
{
    /// <summary>Normal (<c>normal</c>).</summary>
    Normal,

    /// <summary>Needs attention (<c>warning</c>).</summary>
    Warning,

    /// <summary>An alarm (<c>alarm</c>).</summary>
    Alarm,
}

/// <summary>
/// The confirmation a button asks for (<c>button.confirm</c>). The app registers each action with its own level; a
/// description may ask for a stronger one, never a weaker one (the validator checks this).
/// </summary>
public enum XrUiConfirm
{
    /// <summary>No confirmation (<c>none</c>).</summary>
    None,

    /// <summary>A confirmation step, a dialog or a spoken "yes" (<c>confirm</c>).</summary>
    Confirm,

    /// <summary>Hold to confirm (<c>hold</c>).</summary>
    Hold,
}

/// <summary>The JSON values of the format's enums, as <c>json</c> is on the Kotlin enums.</summary>
public static class XrUiEnums
{
    internal static readonly string[] HighlightJson = { "none", "outline", "glow" };
    internal static readonly string[] OffscreenJson = { "none", "arrow" };
    internal static readonly string[] SlotJson = { "below", "beside-anchor", "hand", "dock", "world" };
    internal static readonly string[] TextRoleJson = { "title", "body", "caption" };
    internal static readonly string[] LevelJson = { "normal", "warning", "alarm" };
    internal static readonly string[] ConfirmJson = { "none", "confirm", "hold" };

    /// <summary>The value in the JSON, for example <c>outline</c>.</summary>
    public static string ToJson(this XrUiHighlight v) => HighlightJson[(int)v];

    /// <summary>The value in the JSON, for example <c>arrow</c>.</summary>
    public static string ToJson(this XrUiOffscreen v) => OffscreenJson[(int)v];

    /// <summary>The value in the JSON, for example <c>beside-anchor</c>.</summary>
    public static string ToJson(this XrUiSlot v) => SlotJson[(int)v];

    /// <summary>The value in the JSON, for example <c>caption</c>.</summary>
    public static string ToJson(this XrUiTextRole v) => TextRoleJson[(int)v];

    /// <summary>The value in the JSON, for example <c>alarm</c>.</summary>
    public static string ToJson(this XrUiLevel v) => LevelJson[(int)v];

    /// <summary>The value in the JSON, for example <c>hold</c>.</summary>
    public static string ToJson(this XrUiConfirm v) => ConfirmJson[(int)v];
}

/// <summary>
/// A node of the tree. The core node set is closed: <see cref="XrUiCard"/>, <see cref="XrUiRow"/>,
/// <see cref="XrUiColumn"/>, <see cref="XrUiText"/>, <see cref="XrUiValue"/>, <see cref="XrUiStatus"/>,
/// <see cref="XrUiIcon"/>, <see cref="XrUiButton"/>, <see cref="XrUiToggle"/>, <see cref="XrUiList"/>,
/// <see cref="XrUiHint"/> and <see cref="XrUiDivider"/>. Any other type is an <see cref="XrUiKitNode"/>: a node of a
/// kit, or a core node of a newer format version, which carries a <see cref="Fallback"/> for renderers that do not
/// know it. Equal when the canonical JSON is equal.
/// </summary>
public abstract class XrUiNode : IEquatable<XrUiNode>
{
    private static readonly IReadOnlyList<XrUiNode> None = Array.Empty<XrUiNode>();

    private protected XrUiNode()
    {
    }

    /// <summary>The node's <c>type</c>.</summary>
    public abstract string Type { get; }

    /// <summary>The child nodes, in order; empty for leaves.</summary>
    public virtual IReadOnlyList<XrUiNode> Children => None;

    /// <summary>A core node to show instead, for a renderer that does not know <see cref="Type"/>; null when none.</summary>
    public virtual XrUiNode? Fallback => null;

    /// <summary>The canonical JSON of this node.</summary>
    public string ToJson()
    {
        var b = new StringBuilder();
        XrUiWriter.Node(b, this);
        return b.ToString();
    }

    /// <inheritdoc/>
    public bool Equals(XrUiNode? other) => other != null && other.ToJson() == ToJson();

    /// <inheritdoc/>
    public override bool Equals(object? obj) => obj is XrUiNode other && Equals(other);

    /// <inheritdoc/>
    public override int GetHashCode() => StringComparer.Ordinal.GetHashCode(ToJson());

    /// <inheritdoc/>
    public override string ToString() => ToJson();
}

/// <summary>A small card: everything visible sits on a card.</summary>
public sealed class XrUiCard : XrUiNode
{
    internal XrUiCard(XrUiSlot? slot, string? anchorId, IReadOnlyList<XrUiNode> children)
    {
        Slot = slot;
        AnchorId = anchorId;
        Children = children;
    }

    /// <inheritdoc/>
    public override string Type => "card";

    /// <summary>Where the card goes; null for the rule profile's default slot.</summary>
    public XrUiSlot? Slot { get; }

    /// <summary>The anchor (an <see cref="XrUiAnchor.Id"/>) the card belongs to; required for <see cref="XrUiSlot.BesideAnchor"/>.</summary>
    public string? AnchorId { get; }

    /// <inheritdoc/>
    public override IReadOnlyList<XrUiNode> Children { get; }
}

/// <summary>Children side by side.</summary>
public sealed class XrUiRow : XrUiNode
{
    internal XrUiRow(IReadOnlyList<XrUiNode> children) => Children = children;

    /// <inheritdoc/>
    public override string Type => "row";

    /// <inheritdoc/>
    public override IReadOnlyList<XrUiNode> Children { get; }
}

/// <summary>
/// Children one above the other. As the root, a column holds cards and kit nodes (for example 3D content); each child
/// that is not a card is shown as a card in the default slot.
/// </summary>
public sealed class XrUiColumn : XrUiNode
{
    internal XrUiColumn(IReadOnlyList<XrUiNode> children) => Children = children;

    /// <inheritdoc/>
    public override string Type => "column";

    /// <inheritdoc/>
    public override IReadOnlyList<XrUiNode> Children { get; }
}

/// <summary>Plain text, never Markdown or HTML. It may hold <c>{data:&lt;id&gt;}</c> placeholders.</summary>
public sealed class XrUiText : XrUiNode
{
    internal XrUiText(XrUiTextRole role, string text)
    {
        Role = role;
        Text = text;
    }

    /// <inheritdoc/>
    public override string Type => "text";

    /// <summary>The text's role.</summary>
    public XrUiTextRole Role { get; }

    /// <summary>The text.</summary>
    public string Text { get; }
}

/// <summary>A label with a bound value and an optional unit. The value, and its status level, come from the app's data source.</summary>
public sealed class XrUiValue : XrUiNode
{
    internal XrUiValue(string label, string dataId, string? unit)
    {
        Label = label;
        DataId = dataId;
        Unit = unit;
    }

    /// <inheritdoc/>
    public override string Type => "value";

    /// <summary>The label.</summary>
    public string Label { get; }

    /// <summary>The bound data ID, without the <c>data:</c> prefix it has in the JSON (<c>bind</c>).</summary>
    public string DataId { get; }

    /// <summary>The unit, for example <c>°C</c>; null when none.</summary>
    public string? Unit { get; }
}

/// <summary>A status dot with a line of text (an alarm, connected, ...). The text may hold <c>{data:&lt;id&gt;}</c> placeholders.</summary>
public sealed class XrUiStatus : XrUiNode
{
    internal XrUiStatus(XrUiLevel level, string text)
    {
        Level = level;
        Text = text;
    }

    /// <inheritdoc/>
    public override string Type => "status";

    /// <summary>The status level.</summary>
    public XrUiLevel Level { get; }

    /// <summary>The text.</summary>
    public string Text { get; }
}

/// <summary>An icon from the closed set <see cref="XrUiIcons.Names"/>.</summary>
public sealed class XrUiIcon : XrUiNode
{
    internal XrUiIcon(string name, string? label)
    {
        Name = name;
        Label = label;
    }

    /// <inheritdoc/>
    public override string Type => "icon";

    /// <summary>
    /// The icon's name: one of <see cref="XrUiIcons.Names"/>, or, in a description of a newer minor version, a name this
    /// library does not know (a renderer shows no glyph for it).
    /// </summary>
    public string Name { get; }

    /// <summary>What a screen reader says; null when the icon is decoration.</summary>
    public string? Label { get; }
}

/// <summary>A button for a registered action. Its label is also its voice phrase.</summary>
public sealed class XrUiButton : XrUiNode
{
    internal XrUiButton(string label, string actionId, XrUiConfirm? confirm, string? icon)
    {
        Label = label;
        ActionId = actionId;
        Confirm = confirm;
        Icon = icon;
    }

    /// <inheritdoc/>
    public override string Type => "button";

    /// <summary>The label and voice phrase.</summary>
    public string Label { get; }

    /// <summary>The action it invokes.</summary>
    public string ActionId { get; }

    /// <summary>The confirmation it asks for; null for the action's registered level.</summary>
    public XrUiConfirm? Confirm { get; }

    /// <summary>An icon name from <see cref="XrUiIcons.Names"/>; null for none.</summary>
    public string? Icon { get; }
}

/// <summary>A switch for a registered on/off action. Its label is also its voice phrase.</summary>
public sealed class XrUiToggle : XrUiNode
{
    internal XrUiToggle(string label, string actionId, string? dataId)
    {
        Label = label;
        ActionId = actionId;
        DataId = dataId;
    }

    /// <inheritdoc/>
    public override string Type => "toggle";

    /// <summary>The label and voice phrase.</summary>
    public string Label { get; }

    /// <summary>The action it invokes with the new state.</summary>
    public string ActionId { get; }

    /// <summary>The data ID of the current state (<c>bind</c>, without <c>data:</c>); null when the app keeps it.</summary>
    public string? DataId { get; }
}

/// <summary>A scrolling, focusable list. Its items (<see cref="Children"/>) are <see cref="XrUiText"/>, <see cref="XrUiValue"/> or <see cref="XrUiButton"/> nodes.</summary>
public sealed class XrUiList : XrUiNode
{
    internal XrUiList(IReadOnlyList<XrUiNode> children) => Children = children;

    /// <inheritdoc/>
    public override string Type => "list";

    /// <inheritdoc/>
    public override IReadOnlyList<XrUiNode> Children { get; }
}

/// <summary>A "say X" hint.</summary>
public sealed class XrUiHint : XrUiNode
{
    internal XrUiHint(string text) => Text = text;

    /// <inheritdoc/>
    public override string Type => "hint";

    /// <summary>The hint.</summary>
    public string Text { get; }
}

/// <summary>A divider line.</summary>
public sealed class XrUiDivider : XrUiNode
{
    internal XrUiDivider()
    {
    }

    /// <inheritdoc/>
    public override string Type => "divider";
}

/// <summary>
/// A node the core format does not define: a kit's node (type <c>&lt;kit&gt;.&lt;node&gt;</c>, the kit listed in
/// <c>kits</c>) or a core node of a newer format version. Its properties are kept as they are, for the kit's renderer;
/// a renderer without the kit shows the <see cref="Fallback"/>.
/// </summary>
/// <remarks>
/// The properties <c>bind</c> and <c>action</c>, when present, mean what they mean on core nodes: a
/// <c>data:&lt;id&gt;</c> binding and an action ID. They are checked and counted in <see cref="XrUiDoc.DataIds"/> and
/// <see cref="XrUiDoc.ActionIds"/>.
/// </remarks>
public sealed class XrUiKitNode : XrUiNode
{
    private readonly XrUiNode? fallback;

    internal XrUiKitNode(string type, IReadOnlyDictionary<string, object?> properties, XrUiNode? fallback)
    {
        Type = type;
        Properties = properties;
        this.fallback = fallback;
    }

    /// <inheritdoc/>
    public override string Type { get; }

    /// <summary>
    /// Every property except <c>type</c> and <c>fallback</c>, in key order. Values are <see cref="string"/>,
    /// <see cref="double"/>, <see cref="bool"/>, null, <c>IReadOnlyList&lt;object?&gt;</c> or
    /// <c>IReadOnlyDictionary&lt;string, object?&gt;</c>, as in the JSON.
    /// </summary>
    public IReadOnlyDictionary<string, object?> Properties { get; }

    /// <inheritdoc/>
    public override XrUiNode? Fallback => fallback;

    /// <summary>The kit's name (the part of <see cref="Type"/> before the dot), or null for a core node of a newer version.</summary>
    public string? Kit
    {
        get
        {
            int dot = Type.IndexOf('.');
            return dot <= 0 ? null : Type.Substring(0, dot);
        }
    }
}
