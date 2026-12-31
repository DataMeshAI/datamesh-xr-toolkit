# Specification (version 1)

The toolkit's interaction logic has two implementations: Kotlin (the Android XR libraries) and C# (the Godot plugin).
These pages are the parts both follow, so a hand recording or a UI description means the same thing to both and gives
the same results.

| Page | Content |
|---|---|
| [Hand recording format](recording.md) | Fields, units, coordinate frame and joint order of a recording |
| [UI description format](ui.md) | The JSON format of generated views (`datamesh-xr-ui/1.0`): nodes, slots, data, actions, limits, versions, parse issues; with a [JSON Schema](ui.schema.json) |
| [Validation](validation.md) | Rule profiles (`IndustrialGlasses@1`, `ImmersiveVR@1`, `MixedRealityGame@1`, custom JSON), device profiles and how they intersect into layout limits; the validator's rules and the layout estimate |
| [Agent tool schemas](agent-tools.md) | The node catalog, registered actions and effective limits as JSON Schema tool definitions, with a `validate_ui` tool |
| [Device profiles](device-profiles.md) | What each device can do and our starting values for it, every value with its source; support tiers; detection on Android |
| [Default thresholds](thresholds.md) | The default of every tunable threshold, with a column for per-device starting values |
| [Conformance fixtures](../../conformance/README.md) | Recordings with expected results, and the exact algorithms they check |

The spec version changes when a field, unit, default or algorithm changes meaning. Additions that old readers can
ignore (a new key) keep the version.
