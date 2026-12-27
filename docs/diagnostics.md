# Diagnostics overlay

A small readout of frame rate, frame time, memory and thermal status, to keep an eye on performance while you build
and tune on a device. Package `com.datamesh.xr.toolkit.ui.diagnostics` in toolkit-ui.

```kotlin
var expanded by rememberSaveable { mutableStateOf(false) }
val diagnostics by rememberXrDiagnostics()
XrDiagnosticsPanel(diagnostics, labels, expanded, onExpandedChange = { expanded = it })
```

Compose only what you show: `rememberXrDiagnostics` asks for every frame while it is in the composition, so the app
keeps rendering at the display rate. Put the panel behind a toggle (or a debug build flag) rather than always on.

## Parts

| Type | Use |
|---|---|
| `FrameStats(window = 120, maxGapMs = 1000)` | Pure rolling statistics from frame timestamps: `add(frameTimeNanos)`, `snapshot()` gives `FrameTimes(fps, meanFrameMs, p95FrameMs, maxFrameMs, frames)`. A gap longer than `maxGapMs` (app paused) restarts the window |
| `DiagnosticsProbe` | Where memory (`MemoryStats`) and thermal status (`ThermalLevel`) come from; `start()` / `stop()` bracket collection. Pass a fake in tests |
| `AndroidDiagnosticsProbe(context)` | The default: Java heap from `Runtime`, native heap from `Debug.getNativeHeapAllocatedSize`, thermal status from `PowerManager.currentThermalStatus` plus a status listener while started. No PSS: reading it costs milliseconds |
| `rememberXrDiagnostics(probe = null, sampleMs = 500, window = 120)` | Collects frame timestamps with `withFrameNanos` and refreshes an `XrDiagnostics` state every `sampleMs` |
| `XrDiagnosticsPanel(diagnostics, labels, expanded, onExpandedChange)` | The readout. Collapsed it shows the frame rate; tapped, every line |
| `XrDiagnosticsLabels` | The caller's words (labels, units, state descriptions, thermal level names): the library ships no user-visible strings |

## Reading it

- **FPS** is the frame clock's rate over the window: frames the app could not produce in time show up as longer
  intervals, so a busy main thread lowers it.
- **Frame / p95** are the mean and 95th-percentile frame interval (nearest rank). A p95 well above the mean means
  hitches even when the average looks fine.
- **Heap** is the Java heap in use against its limit; **Native** the native heap allocated.
- **Thermal** is the platform's thermal status. It turns the theme's warning colour from `MODERATE` and its failure
  colour from `SEVERE`; by then the system is throttling and frame times will rise.

## Look and accessibility

The panel uses the current theme's panel fill, edge and text colours with monospace digits at 14 sp, so it reads in
every preset, including Additive (light on black). It is one button for TalkBack: its label is the visible lines and
its state description is `labels.expanded` or `labels.collapsed`. It meets the 48 dp minimum target size.

## In the sample

The **Diagnostics** switch next to Simulated / Device draws the panel in the top-right corner of every tab
(`SampleDiagnosticsOverlay`); tap the panel to collapse it to the frame rate.

## See also

[Performance](performance.md): the allocation budgets of the toolkit's per-frame paths and how to measure on a device.
