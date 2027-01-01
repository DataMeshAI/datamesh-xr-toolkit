# Contributing to DataMesh XR Toolkit

Thanks for your interest! Bug reports, device test results, documentation fixes and code are all welcome.

## Ground rules

- **Scope.** The toolkit targets native Android XR apps (Kotlin, Jetpack Compose, Jetpack XR). Unity, Godot and
  non-Android-XR devices are out of scope. Input the Android XR system already provides (for example ray and pinch on
  2D panels) is not re-implemented.
- **Be kind.** Everyone taking part follows the [Code of Conduct](CODE_OF_CONDUCT.md).
- **Security issues** go through [private reporting](SECURITY.md), never public issues.

## Before you start

For anything bigger than a small fix, open an issue first so we can agree on the approach. Maintainers look at new
issues and pull requests on working days, and aim to give a first response within a few days.

## Development

Requirements: JDK 17 or newer, and the Android SDK (API 37.1; the build downloads it if your SDK licences are
accepted). Then:

```bash
./gradlew testDebugUnitTest      # unit tests (pure Kotlin: recognizers, solvers, simulator) + gallery screenshots
./gradlew lintDebug              # Android lint
./gradlew apiCheck               # public API compatibility
./gradlew :sample:assembleDebug  # the sample app
```

Gallery screenshots are rendered on the JVM by Robolectric into `sample/build/screenshots/`.

### Public API

The library modules use Kotlin's explicit API mode and the binary-compatibility validator's API dumps (the root
`build.gradle.kts` runs its dump on each library's release classes, since the validator plugin does not see the Android
Gradle Plugin's built-in Kotlin).

- Every public declaration needs an explicit visibility and KDoc. Keep implementation details `internal`.
- If you change the public API on purpose, run `./gradlew apiDump` and commit the updated `api/*.api` files.
  Reviewers read that diff.
- Until 1.0 the API may change between minor versions. Breaking changes are listed in the [changelog](CHANGELOG.md).
- `python3 scripts/check-api-additive.py` (run in CI) compares the dumps with those of the last release tag and fails
  when a released signature is gone: a property added to a released data class changes its constructor, `copy` and
  `componentN`; a default parameter added to a released function changes its signature. Add an overload instead. A
  removal that is meant goes in `scripts/api-removals-allowed.txt`, with its changelog entry.

### Tuning values

Thresholds for hand input (palm up, pinch, poke, hand constraint, smoothing) live in public config classes
(`PalmUpConfig`, `PinchConfig`, `PokeConfig`, `HandConstraintConfig`, `SimHandConfig`). Changing a default changes
behaviour for every app, so a PR that does so should say which device it was tested on and why.

### Module rules

The dependency graph is spec ← core ← solvers ← commands ← ui, plus render on spec and ui, the industrial kit on render,
solvers and voice, the game kit on core, sim on core, voice on commands and voice-vosk on voice. ui and render never depend on voice. spec is plain Kotlin/JVM and depends on no other module or library. Library modules never depend on the sample. `ArchitectureTest` in toolkit-core enforces this.

### Style

Kotlin official code style, 120 columns. Every source file starts with the licence header:

```kotlin
// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
```

If you port or adapt code from another project, keep its licence and attribution. Add the file to [NOTICE](NOTICE) and
add a header line, for example `// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.`

### AI coding assistants

[AGENTS.md](AGENTS.md) condenses these rules for AI coding assistants working on the repository. App developers'
assistants use the skill in [skills/datamesh-xr-toolkit](skills/datamesh-xr-toolkit/SKILL.md). Check links with
`python3 scripts/check-links.py` after editing Markdown, and run `python3 scripts/check-skill.py` after renaming
public API or changing the skill: it checks that every API name, import and module the skill mentions exists and that
its toolkit version equals `VERSION_NAME`.

### Product-specific terms

The toolkit is a general-purpose library, so names that belong to one product, deployment or organisation stay out
of it. CI runs `scripts/check-terms.py` on every push to `main` and every pull request from this repository: it fails
when a committed text file or a new commit message contains a term from a list the maintainers keep outside the
repository (the `PRODUCT_TERMS` secret). It prints the file, the line and the term's number in the list, never the
term. Pull requests from forks have no access to the secret, so the check is skipped there and a maintainer runs it
before merging. Maintainers run it locally with `PRODUCT_TERMS_FILE=<path to the list> python3 scripts/check-terms.py`;
without a list it prints a notice and passes. `python3 scripts/check-terms.py --self-test` checks the script itself
with made-up terms.

## Developer Certificate of Origin (DCO)

Every commit must be signed off. Signing off certifies that you wrote the change, or otherwise have the right to submit
it under the project's licence, as set out in the [Developer Certificate of Origin 1.1](https://developercertificate.org/).
Add the sign-off with `git commit -s`, which appends:

```
Signed-off-by: Your Name <your.email@example.com>
```

The name and email must match the commit author. A GitHub noreply address is fine. To fix the last commit, run
`git commit --amend -s`. For a branch, run `git rebase --signoff main`.

## Pull requests

- Keep PRs focused, and include tests for behaviour changes. The pure logic is meant to be unit-tested.
- Update the docs and `CHANGELOG.md` (under "Unreleased") when users would notice the change.
- CI must pass: unit tests, lint, API check and the sample build.
