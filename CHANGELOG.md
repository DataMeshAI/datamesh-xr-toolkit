# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the project uses [Semantic Versioning](https://semver.org/).
Before 1.0, minor versions may contain breaking API changes.

## [Unreleased]

### Added

- **toolkit-core**
  - `Ray3`: a ray with plane intersection and conversion into a local frame.
- **toolkit-ui**
  - `XrTargetSize.Minimum` (48 dp) and `Modifier.xrMinTargetSize()`, the minimum size for interactive targets.
  - TalkBack semantics on `PressableButton`, `DockButton`, `CommandDock`, `HandMenu`, `XrDialog` (pane title,
    heading), `XrSlate` (heading), `XrTooltip` and `XrPageDots` (new `stateDescription` parameter).
  - `PressableButton` and `DockButton` never draw below `XrTargetSize.Minimum`.
  - Theme presets `XrThemes.HighContrast` (WCAG AAA text) and `XrThemes.Passthrough` (video see-through), and
    `XrThemes.all`.
  - `XrTheme.withAccent(color)` and `contrastRatio(foreground, background, behind)` for custom themes.
  - Token fields with defaults: `XrColors.tonalFill`, `XrColors.buttonBase`, `XrShapes.edgeWidth`,
    `XrButtonTokens.edgeScale`; `Modifier.xrGlass` takes an `edgeWidth`.
- **toolkit-voice** (new module)
  - `SpeechEngine`, a pluggable recognizer interface (`SpeechState`, `SpeechResult`, `SpeechAlternative`).
  - `SystemSpeechEngine`, the platform `SpeechRecognizer` behind that interface.
  - `CommandMatcher`: exact, then contains (longest phrase), with aliases and locale-aware normalisation that works
    for scripts written without spaces.
  - `VoiceCommands`: runs matched commands and marks them heard.
- **toolkit-voice-vosk** (new module)
  - `VoskSpeechEngine`: Vosk offline recognition, with an optional grammar of command phrases (`voskGrammar`).
- **sample**
  - A Themes tab with every preset on black, grey or a stand-in room; the Voice tab uses toolkit-voice.

## [0.1.0] - unreleased

First public version.

### Added

- **toolkit-core**
  - Hand input: the `HandSource` interface, `ArCoreHandSource` (ARCore for Jetpack XR) and `NoHandSource`.
  - Recognizers: `PalmUpRecognizer`, `PinchRecognizer` and `PokeStateMachine`, each with a public config class.
  - Small vector maths (`Vec3`, `Quat`, `Pose3`, `RectDp`).
- **toolkit-solvers**
  - `HandConstraintSolver`: a menu beside the palm.
  - `CardPlacement` and `OffViewWatch`: yaw-only head follow and out-of-view hints.
  - `OrbiterSolver`, `PanelFrame` and `ArPlacement`.
- **toolkit-commands**
  - Commands defined once (`XrCommand`) and shown by any presenter.
  - `HandMenuEngine` (palm up, placement and poke in one place), `HandMenuLayout`, `PresenterPolicy` and `CommandBar`
    layout rules.
- **toolkit-ui**
  - Components: `PressableButton`, `HandMenu`, `NearMenu`, `XrDialog`, `XrSlate`, `XrTooltip`, `XrPageDots`,
    `CommandDock`, `Dock` and `DockButton`.
  - Theming: `XrTheme`, with the Additive (optical see-through) and MRTK3-style presets.
- **toolkit-sim**
  - `SimulatedHandSource`, a procedural 26-joint hand model.
  - Text commands (`SimCommand`), keyboard control (`SimKeyboard`) and a debug overlay.
- **sample**
  - A component gallery, a hand-menu demo driven by the simulated hand and a voice-command demo.
- Explicit API mode and binary-compatibility validation for every library module.

[Unreleased]: https://github.com/DataMeshAI/datamesh-xr-toolkit/compare/0.1.0...HEAD
[0.1.0]: https://github.com/DataMeshAI/datamesh-xr-toolkit/releases/tag/0.1.0
