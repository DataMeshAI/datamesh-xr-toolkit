# AGENTS.md

Instructions for AI coding assistants that change this repository. They condense
[CONTRIBUTING.md](CONTRIBUTING.md), which wins if the two disagree. If you are building an app *with* the toolkit,
use the skill in [skills/datamesh-xr-toolkit](skills/datamesh-xr-toolkit/SKILL.md) instead.

## The project

A Kotlin library for native Android XR apps (Jetpack Compose, Jetpack XR), published as `com.datamesh.xr:<module>`.

- Modules: `toolkit-spec` ← `toolkit-core` ← `toolkit-solvers` ← `toolkit-commands` ← `toolkit-ui`, plus
  `toolkit-render` on spec and ui, the optional kits (`toolkit-kit-industrial` on render, solvers and voice,
  `toolkit-kit-game` on core), `toolkit-sim` on core, `toolkit-voice` on commands and `toolkit-voice-vosk` on
  voice. ui and render never depend on voice, and no library depends on `sample`. `toolkit-spec` (the [UI description format](docs/spec/ui.md)) is plain Kotlin/JVM:
  its tests run under `testDebugUnitTest` too. `ArchitectureTest` in toolkit-core enforces this; see
  [module rules](CONTRIBUTING.md#module-rules).
- Scope: what the Android XR system already does (ray and pinch on 2D panels, moving panels) is not re-implemented.
  See the README's [scope](README.md#scope).
- [templates/starter](templates/starter/README.md) is a separate Gradle project for new apps. CI builds it against
  the modules published by `publishToMavenLocal`:
  `cd templates/starter && ./gradlew assembleDebug testDebugUnitTest -PxrToolkitVersion=<VERSION_NAME> -PuseMavenLocal=true`.
- [examples/maintenance-app](examples/maintenance-app/README.md) and
  [examples/maintenance-app-run2](examples/maintenance-app-run2/README.md) are apps an AI coding agent generated from
  the starter with the skill, from the same prompt (at 0.8.0 and at 0.10.1). CI builds and tests them the same way. Keep it as generated: a change to it is listed in its
  README.
- [examples/pump-alarm](examples/pump-alarm/README.md) is a hand-written app that shows generated views (UI
  descriptions, the pre-display checks and `toolkit-render`) on synthetic data. CI builds and tests it the same way.

## Build and test

JDK 17 or newer (CI runs 17: use no JDK API newer than 17) and the Android SDK platform 37.1.

```bash
./gradlew :toolkit-core:testDebugUnitTest --tests '*PokeStateMachineTest'   # while iterating: one module, one class
./gradlew testDebugUnitTest lintDebug apiCheck :sample:assembleDebug publishToMavenLocal   # what CI runs
python3 scripts/check-links.py                                               # Markdown links and anchors
python3 scripts/check-snippets.py                                            # tutorial code equals its source
python3 scripts/check-skill.py                                               # skill names only existing API
```

- **Screenshots.** The sample's Robolectric tests render PNGs into `sample/build/screenshots/` (or
  `-Pscreenshots=<dir>`). Open them after any visual change. Existing shots must stay pixel-identical unless the
  change is meant to alter them; say which ones changed, and why, in the pull request.
- **Pure logic** (recognizers, solvers, state machines) is plain Kotlin with no Android types. Time is a
  caller-supplied millisecond timestamp, never a wall clock, so tests step a virtual clock.
- **Per-frame code** uses index loops (no `map`, `filter`, `any {}` or iterators) and no new collections per frame.
  A new per-frame API adds an allocation budget test ([performance](docs/performance.md#writing-a-budget-test)).
- **Simulated hands** drive end-to-end tests without a headset: see [docs/sim.md](docs/sim.md) and
  [docs/recording.md](docs/recording.md#in-unit-tests).

- **Tutorials** in [docs/tutorials](docs/tutorials/README.md) copy their code from regions of the starter, the
  sample and the Godot project marked `tutorial:<id> begin` / `end`. When you change marked code, update the
  tutorial's block too; `check-snippets.py` fails on any difference.
- **The skill** in [skills/datamesh-xr-toolkit](skills/datamesh-xr-toolkit/SKILL.md) may name only public API:
  `check-skill.py` fails on a name, import or artifact it cannot find in `*/api/*.api` (or the Godot C# sources) and
  on a toolkit version other than `VERSION_NAME`. After renaming a public symbol, update the skill too; a release
  that changes `VERSION_NAME` updates the version stated in SKILL.md and references/project-setup.md.

## Public API

Read [Public API](CONTRIBUTING.md#public-api) before changing anything public.

- Explicit API mode: every public declaration has an explicit visibility and KDoc (`@property` for the properties of
  a data class). Keep details `internal`.
- After an intended change, run `./gradlew apiDump` and commit `*/api/*.api`; reviewers read that diff.
- Additive only. Do not change or remove a public signature. Do not add a property to an existing data class (it
  changes its constructor and `copy`). Do not add a default parameter to an existing function: add an overload. A new
  enum constant breaks exhaustive `when` in apps, so the changelog must say so.
- Thresholds go in public config classes, with defaults documented as starting points to tune on a device
  ([tuning values](CONTRIBUTING.md#tuning-values)).

## Commits and pull requests

- Sign off every commit for the [DCO](CONTRIBUTING.md#developer-certificate-of-origin-dco): `git commit -s`. The
  sign-off name and email match the commit author.
- Commits and pull requests carry the contributor's name only. Do not add co-author trailers, "generated with" lines
  or other attribution for an assistant or tool, in commits, pull request descriptions or comments.
- Every new source file starts with the licence header in [Style](CONTRIBUTING.md#style). Ported code keeps its
  licence: add a header line and a [NOTICE](NOTICE) entry.
- No binary assets in the libraries: icons are vectors, sounds are synthesised at run time, hand recordings are text.
  The exceptions are the Gradle wrapper jars, the documentation previews (`docs/assets`, `docs/images`) and the
  sample's one 3D model (`sample/src/main/assets/models`, CC0, recorded in [NOTICE](NOTICE), kept under 2 MB;
  `SampleModelTest` checks the size) and the same model's copies in the maintenance examples
  (`examples/maintenance-app/app/src/main/assets/models` and `examples/maintenance-app-run2/app/src/main/assets/models`,
  also in NOTICE), and the pump example's models (`examples/pump-alarm/app/src/main/assets/models`: the pump, its
  cutaway and the pad, built by the scripts in `examples/pump-alarm/model` from CC0 textures recorded in NOTICE, the
  pump kept under 2 MB and the cutaway under 3 MB; `PumpModelTest` checks the sizes). Make other 3D shapes in code, as the sample's `OutlineGlb` does.
- Add user-visible changes to [CHANGELOG.md](CHANGELOG.md) under "Unreleased", under the module's bold heading, and
  update the module's page in `docs/`.

## Cheap checks before each commit

Run these before the full CI line; they take seconds to a minute:

1. `python3 scripts/check-links.py`, `python3 scripts/check-snippets.py` and `python3 scripts/check-skill.py`; and
   `python3 scripts/check-terms.py`, which needs the maintainers' term list (`PRODUCT_TERMS_FILE`) and skips without it
2. `./gradlew apiCheck` (after `apiDump` if you meant to change the API), then `python3 scripts/check-api-additive.py`,
   which fails when a signature of the last release's dumps is gone (a property added to a released data class, a
   default parameter added to a released function)
3. The unit tests of the modules you touched, for example `./gradlew :toolkit-commands:testDebugUnitTest`
4. `git diff --check` for whitespace errors, and `git log -1 --format='%an <%ae>%n%b'` for the sign-off

## Where things live

| What | Where |
|---|---|
| Overview, install, component table, roadmap | [README.md](README.md) |
| One page per module or topic | [docs/](docs/) |
| Step-by-step tutorials | [docs/tutorials/](docs/tutorials/README.md) |
| Release notes | [CHANGELOG.md](CHANGELOG.md) |
| Allocation budgets, baseline, recomposition counts | [docs/performance.md](docs/performance.md) |
| Releasing (maintainers) | [docs/releasing.md](docs/releasing.md) |
| Demos of every feature, screenshot tests | `sample/` |
| Starter template for new apps | [templates/starter/](templates/starter/README.md) |
| Apps generated by an AI coding agent with the skill | [examples/maintenance-app/](examples/maintenance-app/README.md), [examples/maintenance-app-run2/](examples/maintenance-app-run2/README.md) |
| Generated views on synthetic data | [examples/pump-alarm/](examples/pump-alarm/README.md) |
| Skill for app developers' assistants | [skills/datamesh-xr-toolkit/](skills/datamesh-xr-toolkit/SKILL.md) |
| Third-party attributions | [NOTICE](NOTICE) |
