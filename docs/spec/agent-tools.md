# Agent tool schemas

A program that generates views (a model in an agent loop, a generation pipeline, an AI coding assistant) needs to
know which nodes it may use, which actions this app registered and how much fits on this device. `XrToolSchema`
exports that as one JSON document of plain [JSON Schema](https://json-schema.org/) (draft 2020-12), with a
`validate_ui` tool definition the program calls to check a view before it is submitted. The loop is: generate a view,
call `validate_ui`, fix what the findings say, call it again until `ok` is true.

The toolkit calls no model and has no dependency on any model SDK or vendor tool-call format. The tool definitions
are plain `name`, `description`, `inputSchema` and `outputSchema`; an app maps them to the format of whatever
generates its views.

The Kotlin implementation is in `toolkit-spec` (package `com.datamesh.xr.toolkit.spec`, plain Kotlin/JVM), so it runs
in an app, on the command line and on a server. The Godot plugin has a C# port that writes the same text: see
[Godot](#godot).

**Status: released in 0.12.0.**

## Exporting

```kotlin
// The app's actions, as plain data: toolkit-spec does not depend on the renderer.
// An action with a registered name (XrAction.name) exports it too, so the model can label its button to match.
val actions = registry.ids.map { id ->
    val name = registry.nameOf(id)
    if (name != null) XrToolAction(id, registry.consequenceOf(id)!!, describe(id), name)
    else XrToolAction(id, registry.consequenceOf(id)!!, describe(id))
}
val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, device).orThrow()
val tools: String = XrToolSchema.export(actions, XrNodeCatalog.core, limits)
```

| Type | What it is |
|---|---|
| `XrToolAction(id, consequence, description)`, `XrToolAction(id, consequence, description, name)` | One registered action: its ID, its registered consequence (`NONE`, `CONFIRM`, `HOLD`), a sentence for the model and the wearer-facing name the app registered |
| `XrNodeCatalog.core`, `catalog.plus(kit)`, `catalog.kitIds` | The nodes a view may use: the twelve core nodes, plus the nodes of installed kits |
| `XrToolKit(kit, nodes)`, `XrToolKitNode(type, description, schema)` | The extension point for a kit: its `<kit>/<major>.<minor>` and, for each node, a description and a JSON Schema of its own properties |
| `XrToolSchema.export(actions, catalog, limits)` | The export document as JSON. The same inputs always give the same text |
| `XrToolSchema.validateUi(validator, arguments)` | Runs a `validate_ui` call (its JSON arguments) with an `XrUiValidator` and returns the result as JSON |
| `XrToolSchema.result(report)` | A `ValidationReport` as a `validate_ui` result |

Build the validator from the same inputs as the export: the same limits, the actions' consequences, and
`catalog.kitIds` as its `kits`. The export is generated, never edited by hand: [agent-tools.example.json](agent-tools.example.json)
is the export for the [pump example's](../examples.md#pump-alarm) actions under `IndustrialGlasses` on the XREAL Aura.

## The document

| Key | Value |
|---|---|
| `schema` | `"datamesh-xr-tools/1.0"` |
| `format` | The UI description format, `"datamesh-xr-ui/1.0"` |
| `nodes` | The catalog: each node's `type`, its `kit` for a kit node, and a `description` |
| `actions` | Each action's `id`, `description`, `registered` consequence and the `confirmation` the renderer will use (`LayoutLimits.confirmationFor`: under `IndustrialGlasses` a `confirm` action is held), and its `name` when the app registered one: what the renderer shows beside the button and in every confirmation prompt, whatever the label says ([names](../render.md#names)) |
| `kits` | The catalog's kits, `<kit>/<major>.<minor>` |
| `limits` | The effective limits: rule and device profile, `maxCards`, `defaultSlot`, the allowed `slots`, the switches, the view budget, the central keep-out and the `below` band (degrees), the smallest text, target and gap, `fontScale`, `consequentialConfirm`, the limits whose values are `unverified` starting points, every rule's level, and the format's size, depth, node, text and ID limits |
| `tools` | The tool definitions: `validate_ui` |

### `validate_ui`

The input is `{"view": <a UI description>}`. Its `inputSchema` holds the whole [description schema](ui.schema.json),
narrowed to this app: the `action` of a button, a toggle, a voice alias or a kit node is one of the registered IDs; a
kit node is one of the catalog's, or a node of another kit with a `fallback` (a kit that is not installed shows its
fallback, and a node without one is refused, `V-KIT-001`). The input schema carries its own `$defs`, so a tool
definition can be taken out of the document as it is.

The schema checks structure only. Limits on depth, node count and size, declared anchors and kits, data IDs, layout,
text size and targets are the [validator's](validation.md); a view that matches the schema can still have findings.

The result follows `outputSchema`:

```json
{
  "ok": false,
  "hash": "3f1c...",
  "findings": [
    {"rule": "V-LAYOUT-002", "severity": "error", "path": "root", "message": "..."}
  ]
}
```

`findings` are sorted as the validator sorts them, errors first. Arguments that are not `{"view": ...}` give one
`V-SCHEMA-001` error at the empty path and an empty `hash`. The view may also be given as a JSON string holding the
description.

## Actions are never tools

No action is exported as a tool a model can call. A model can only put a registered action in a view, where a person
invokes it, and confirms it when it needs a confirmation (`HOLD` is held to confirm). This applies to every action,
also one registered as `NONE`. What the wearer is told they confirm is the app's registered name, not the model's
label, so a model that labels a held submit "View" cannot make the wearer confirm it as something else.

## Kits

A kit describes its nodes with `XrToolKit`. The node's `schema` is applied together with the format's rules for kit
nodes (`type`, `bind`, `action`, `fallback`) and must be self-contained (no `$ref`). It must not set
`additionalProperties: false`: applied alongside the format's rules, that would refuse `type`, `bind` and `fallback`.

```kotlin
val catalog = XrNodeCatalog.core.plus(
    XrToolKit("industrial/1.0", listOf(
        XrToolKitNode("industrial.trend", "A trend line of a time series",
            """{"properties": {"window": {"type": "string"}}, "required": ["window"]}"""),
    )),
)
```

The [industrial kit](../kit-industrial.md) describes its five nodes this way: `XrNodeCatalog.core.plus(IndustrialToolKit.kit)`.

A view that uses a kit node still lists its kit in `kits`; the schema cannot check that, the parser does
(`kit.undeclared`).

## Godot

The Godot plugin's pure C# core has the same types in `DataMesh.Xr.Spec`, with C# casing: `XrToolAction`,
`XrNodeCatalog.Core`, `catalog.Plus(kit)`, `catalog.KitIds`, `XrToolKit`, `XrToolKitNode`, `XrToolSchema.Export`,
`XrToolSchema.ValidateUi` and `XrToolSchema.Result`. For the same inputs the export is the Kotlin text, byte for byte,
and a `validate_ui` call gets the same result (findings, messages and hash), so a model sees the same catalog and the
same findings on both.

```csharp
using DataMesh.Xr.Spec;

var actions = new[]
{
    new XrToolAction("view.sensor", XrUiConfirm.None, "Shows where the temperature sensor is"),
    new XrToolAction("record.submit", XrUiConfirm.Hold, "Submits the record; refuses an empty one", "Submit record"),
};
LayoutLimits limits = LayoutLimits.Of(RuleProfiles.IndustrialGlasses, device).OrThrow();
string tools = XrToolSchema.Export(actions, XrNodeCatalog.Core, limits);

var validator = new XrUiValidator(limits, actions.ToDictionary(a => a.Id, a => a.Consequence),
    actions.Where(a => a.Name != null).ToDictionary(a => a.Id, a => a.Name!), data.Contains,
    audit: true, kits: XrNodeCatalog.Core.KitIds);
string result = XrToolSchema.ValidateUi(validator, toolCallArgumentsJson); // on a validate_ui call
```

The industrial kit's `IndustrialToolKit` is Kotlin only: a Godot app that uses kit nodes describes them with its own
`XrToolKit`. As on Kotlin, no action is exported as a tool.

## Checks

- `XrToolSchemaTest` keeps the published [ui.schema.json](ui.schema.json) equal to the schema the export narrows (it
  is generated from the format's enums, icon set and limits) and keeps the example export up to date:
  `./gradlew :toolkit-spec:test --tests '*XrToolSchemaTest*' -Pconformance.write=true` rewrites both.
- `scripts/check-ui-schema.py` validates every example of the [format](ui.md#examples) as the example export's
  `view`, and every parse fixture (with its own actions registered): accepted fixtures validate, refused ones and a
  view with an unregistered action are refused.
- The Godot plugin's `XrToolSchemaTest` (in `dotnet test`) checks that the C# port writes ui.schema.json and the
  example export byte for byte, and that `validate_ui` gives the Kotlin result and findings on every `ui-validate`
  case in `conformance/ui`.

## Not yet

- The toolkit does not let a model invoke actions: the app does that, behind its own confirmation.
