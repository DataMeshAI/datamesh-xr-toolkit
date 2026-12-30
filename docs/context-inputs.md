# Context inputs

!!! note "0.12 preview"
    These types are on `main` ahead of the 0.12 release and may still change before it.

A generated view is more useful when it knows the wearer's context: **which** entity they look at, **which** part
they are dealing with, and **which** step of a task they are on. Working that out is your app's job (or a
connector's): a hit test of the head or a pointer, eye tracking, a recogniser, a work order. The toolkit only
defines three small interfaces that carry the answers, so the rest of an app (a view's `{data:<id>}` placeholders,
an export to an agent) can read them without knowing where they come from.

!!! warning "No recognition in the toolkit"
    The toolkit ships no recognition and no eye tracking. It never interprets the IDs and never checks a score. A
    part guess's confidence is its source's own score, not a probability or a measurement.

## The interfaces

All three are in toolkit-core, package `com.datamesh.xr.toolkit.context`, next to the
[entity locators](entity-anchoring.md#locators). Each holds its current value in a `StateFlow`; null means "nothing
now". `kind` names the source for logs and audit only.

```kotlin
public interface GazeTargetSource {
    public val kind: String                          // "head", "eye", "pointer"...
    public val target: StateFlow<String?>            // the entity looked at, or null
}

public interface RecognisedPartSource {
    public val kind: String                          // "visual", "barcode", "manual"...
    public val part: StateFlow<PartGuess?>           // the latest guess, or null
}

public interface TaskStepSource {
    public val kind: String                          // "checklist", "work-order"...
    public val step: StateFlow<String?>              // the current step, or null when no task runs
}
```

Entities, parts and steps are opaque IDs. Use the same entity IDs as your `EntityLocator` and the anchors of your UI
descriptions, so a gaze target can be located and highlighted.

`PartGuess` is a plain class (fields can be added later) with value equality:

| Field | Meaning |
|---|---|
| `part` | The part's opaque ID. Not empty |
| `confidence` | The source's own score, from 0 to 1. Not calibrated: compare it only with scores from the same source |
| `timeMs` | When the source made the guess, on the caller's clock (milliseconds) |

## Settable sources

The toolkit ships one settable source for each interface, for samples, tests, the emulator, or an app that already
knows the answer (a game knows what its ray hits; a checklist knows its step). They recognise nothing. `set` may be
called from any thread, and an unchanged value does not emit again.

| Source | Set with |
|---|---|
| `FixedGazeTargetSource(target, kind)` | `set(entity)`, `set(null)` |
| `FixedRecognisedPartSource(part, kind)` | `set(PartGuess(part, confidence, timeMs))`, `set(null)` |
| `FixedTaskStepSource(step, kind)` | `set(step)`, `set(null)` |

```kotlin
val gaze = FixedGazeTargetSource(kind = "head")
val step = FixedTaskStepSource("step:check-seal")

// For example, from your own hit test each frame: which of your targets is under the head ray.
val hit = FarPointer.hitTest(HeadGazeDwell.ray(head), targets)
gaze.set(hit?.let { entityOfTarget[it.target] })

val target by gaze.target.collectAsState()
```

To write your own source, implement the interface with a `MutableStateFlow` and expose it read-only.

## Godot

The Godot plugin's C# core has the same types, with C# casing, in `DataMesh.Xr.Context`: `IGazeTargetSource`,
`IRecognisedPartSource`, `ITaskStepSource`, `PartGuess`, `FixedGazeTargetSource`, `FixedRecognisedPartSource` and
`FixedTaskStepSource`. In place of Kotlin's `StateFlow`, each interface has the current value as a property (`Target`,
`Part`, `Step`; read it every frame) and an event that fires when it changes (`TargetChanged`, `PartChanged`,
`StepChanged`), as `IEntityLocator` does.

```csharp
var gaze = new FixedGazeTargetSource(kind: "head");
gaze.TargetChanged += entity => GD.Print($"looking at {entity ?? "nothing"}");
gaze.Set("entity:unit-3");
```

## Tests

`ContextSourcesTest` in toolkit-core and its C# twin in `godot/dotnet/DataMesh.Xr.Core.Tests` check `PartGuess` and
the settable sources on a plain JVM and in `dotnet test`. There is nothing to check on a device: the toolkit reads no
sensor here.
