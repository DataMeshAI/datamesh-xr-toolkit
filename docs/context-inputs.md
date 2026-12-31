# Context inputs

A generated view is more useful when it knows the wearer's context: **which** entity they look at, **which** part
they are dealing with, and **which** step of a task they are on. Working that out is your app's job (or a
connector's): a hit test of the head or a pointer, eye tracking, a recogniser, a work order. The toolkit defines
three small interfaces that carry the answers, so the rest of an app (a view's `{data:<id>}` placeholders, an export
to an agent) can read them without knowing where they come from. It implements one of them itself, from head gaze
([`HeadGazeTargetSource`](#head-gaze)).

!!! warning "No recognition in the toolkit"
    The toolkit ships no recognition and no eye-gaze target source. It never interprets the IDs and never checks a
    score. A part guess's confidence is its source's own score, not a probability or a measurement.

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
val gaze = FixedGazeTargetSource(kind = "pointer")
val step = FixedTaskStepSource("step:check-seal")

gaze.set("entity:unit-3")       // what your app knows is pointed at
val target by gaze.target.collectAsState()
```

To write your own source, implement the interface with a `MutableStateFlow` and expose it read-only.

## Head gaze

`HeadGazeTargetSource` (kind `"head"`) is a `GazeTargetSource` from head gaze: which entity the head's forward ray is
on. It does no hit test of its own. Each frame, give it the hit you already have, from
[`HeadGazeDwell`](dwell.md) (`DwellResult.hit`) or from `FarPointer.hitTest` with `HeadGazeDwell.ray(head)`, and the
entity of each target:

```kotlin
val gaze = HeadGazeTargetSource(dwellConfig)            // the same DwellConfig as your HeadGazeDwell

// Each frame. entities[i] is the entity of targets[i]; null for a target that is no entity (a menu).
val result = dwell.update(head, targets, timeMs)
gaze.update(result.hit, entities, timeMs)

val target by gaze.target.collectAsState()
```

- **Targets to entities.** A `FarHit` names its target by index. `FarHit.entityIn(entities)` maps it to the entity
  ID, from a list aligned with the targets passed to the hit test; a null entry or an index past the end is no
  entity. `update` uses it, so the list and the hit come from the same frame. An entity's `FarTarget` needs `bounds`
  (its face), or the hit test reports only its buttons.
- **No flicker.** A new entity, or none, replaces the target only after the look has stayed on it for
  `DwellConfig.graceMs` (150 ms by default). A glance across an entity, head jitter on the edge between two entities,
  or a short gap in tracking leaves the target as it is; leaving every entity sets it to null after the same time.
  The other `DwellConfig` values are not used here. Tune `graceMs` on your device.
- **Approximate.** Head gaze is where the head points, not where the eyes look: the wearer can look at something
  without turning to it. Treat the target as a hint for what "this" means in a view, not as a measurement.
- `update` allocates nothing ([performance](performance.md#allocation-budgets)). Call it from the frame loop, on one
  thread; collect `target` anywhere. `reset()` sets the target to null at once, for example when the entities hide.

### Eye gaze

An eye-gaze `GazeTargetSource` is not available yet: it needs a device with eye tracking to be built and tried on,
and comes later. Dwell can already take an eye ray (the `EyeGazeSource` interface in [dwell](dwell.md#eye-gaze)), but
that drives dwell selection only, not a gaze target.

## Godot

The Godot plugin's C# core has the same types, with C# casing, in `DataMesh.Xr.Context`: `IGazeTargetSource`,
`IRecognisedPartSource`, `ITaskStepSource`, `PartGuess`, `FixedGazeTargetSource`, `FixedRecognisedPartSource` and
`FixedTaskStepSource`. In place of Kotlin's `StateFlow`, each interface has the current value as a property (`Target`,
`Part`, `Step`; read it every frame) and an event that fires when it changes (`TargetChanged`, `PartChanged`,
`StepChanged`), as `IEntityLocator` does.

```csharp
var gaze = new FixedGazeTargetSource(kind: "pointer");
gaze.TargetChanged += entity => GD.Print($"looking at {entity ?? "nothing"}");
gaze.Set("entity:unit-3");
```

`HeadGazeTargetSource` and `FarHit.EntityIn` are ported too, with `HeadGazeDwell` (in `DataMesh.Xr.Input`), and
behave as in Kotlin: the same `DwellConfig.GraceMs` hysteresis, and `Update` allocates nothing. Feed it the hit you
already have each frame, from `HeadGazeDwell.Update(...).Hit` or `FarPointer.HitTest(HeadGazeDwell.Ray(head), ...)`,
with the entity IDs aligned with the targets (null for a target that is no entity):

```csharp
var gaze = new HeadGazeTargetSource();            // DwellConfig.GraceMs = 150 ms by default
gaze.TargetChanged += entity => GD.Print($"looking at {entity ?? "nothing"}");
// Each frame, with the targets of your hit test and their entities (an entity's target needs Bounds):
FarHit? hit = FarPointer.HitTest(HeadGazeDwell.Ray(head), targets);
gaze.Update(hit, entities, timeMs);
```

## Tests

`ContextSourcesTest` in toolkit-core and its C# twin in `godot/dotnet/DataMesh.Xr.Core.Tests` check `PartGuess` and
the settable sources on a plain JVM and in `dotnet test`. `HeadGazeTargetSourceTest` (toolkit-core) simulates a head
turning across three entities and off them all (the target ends null), jitter on the edge between two entities, a
short gap, a fast glance, and the mapping of `FarHit.entityIn`; `AllocationBudgetTest` holds `update` to 0 B/frame.
Its C# twin runs the same cases in `dotnet test`, and `AllocationTest` holds the C# `Update` to 0 B/frame on the same
workload.
The head-gaze source is expected to work on Android XR devices; it has not been tried on one yet.
