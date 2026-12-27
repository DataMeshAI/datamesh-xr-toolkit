# Specification (version 1)

The toolkit's interaction logic has two implementations: Kotlin (the Android XR libraries) and C# (the Godot plugin).
These pages are the parts both follow, so a hand recording means the same thing to both and gives the same results.

| Page | Content |
|---|---|
| [Hand recording format](recording.md) | Fields, units, coordinate frame and joint order of a recording |
| [Default thresholds](thresholds.md) | The default of every tunable threshold, with a column for per-device starting values |
| [Conformance fixtures](../../conformance/README.md) | Recordings with expected results, and the exact algorithms they check |

The spec version changes when a field, unit, default or algorithm changes meaning. Additions that old readers can
ignore (a new key) keep the version.
