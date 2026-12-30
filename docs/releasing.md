# Releasing (maintainers)

Releases are published to Maven Central (`com.datamesh.xr:<module>:<version>`) by the
`Release to Maven Central` workflow, and are also available from JitPack and GitHub Releases.

The workflow needs four repository secrets: `MAVEN_CENTRAL_USERNAME` and `MAVEN_CENTRAL_PASSWORD` (a user token
from central.sonatype.com for the verified `com.datamesh` namespace), and `SIGNING_KEY` and `SIGNING_PASSWORD`
(the ASCII-armoured private signing key and its passphrase; the public key is on keyserver.ubuntu.com).

CI also needs the `PRODUCT_TERMS` secret: the term list `scripts/check-terms.py` checks against (one term per line,
case-insensitive, `re:` for a regular expression; see [Contributing](../CONTRIBUTING.md#product-specific-terms)). It is
kept only in the secret and the maintainers' own copy, never in the repository. On `main` and pull requests from this
repository the check fails when the secret is empty. Pull requests from forks skip it, so run it locally before
merging one. To change the list, update the maintainers' copy and set the secret from it:
`gh secret set PRODUCT_TERMS < <list file>`.

1. Update `VERSION_NAME` in `gradle.properties` and the `CHANGELOG.md` section. Set `xrToolkitVersion` in
   `templates/starter/gradle.properties` to the same version, so the starter template pins the release (CI builds the
   template against the local build whatever it pins; apps copied from the tag use the pinned version from Maven
   Central). The maintenance example (`examples/maintenance-app`) keeps the version it was generated with; CI builds
   it against the local build too. Update `val xrToolkit = "..."` in `skills/datamesh-xr-toolkit/SKILL.md` and
   `references/project-setup.md` too: `scripts/check-skill.py` fails until the skill states `VERSION_NAME`.
   **Update README.md on every version bump**: the status line (`**Status: <major>.<minor> ...; Godot plugin <x.y>**`),
   the install snippet (`val xrToolkit = "<version>"`), a roadmap entry `**New in <major>.<minor>**`, and the Godot
   section (`currently **<x.y>**`) when the plugin version changes. `scripts/check-readme.py` fails the CI otherwise.
2. Make sure CI on `main` is green (unit tests, lint, API check, sample build, `publishToMavenLocal`).
3. Tag without a `v` prefix, so the JitPack version reads naturally:
   ```bash
   git tag -a 0.1.0 -m "DataMesh XR Toolkit 0.1.0"
   git push origin 0.1.0
   ```
4. Pushing the tag starts the `Release to Maven Central` workflow. It checks that the tag matches `VERSION_NAME`,
   runs the tests and the API check, then signs, uploads and releases every module. Artifacts usually appear on
   Maven Central within about 30 minutes; search indexes take longer.
5. Create a GitHub Release from the tag and paste the changelog section into it.
6. Open `https://jitpack.io/#DataMeshAI/datamesh-xr-toolkit/0.1.0` to trigger the build and check the log. JitPack
   runs `./gradlew publishToMavenLocal` with JDK 17 (see `jitpack.yml`) and serves each module as
   `com.github.DataMeshAI.datamesh-xr-toolkit:<module>:0.1.0`.

## Documentation site

The site at <https://datameshai.github.io/datamesh-xr-toolkit/> is built from `docs/` with MkDocs Material
(`mkdocs.yml`, versions pinned in `requirements-docs.txt`). The `Docs` workflow builds it with `--strict` on every pull
request and deploys it to GitHub Pages on every push to `main`; nothing needs to be done at release time. To preview:

```bash
python3 -m venv .venv && .venv/bin/pip install -r requirements-docs.txt
.venv/bin/mkdocs serve        # or: .venv/bin/mkdocs build --strict
```

Pages are written to be read on GitHub as well: links that leave `docs/` are turned into links to the site's own pages
or to the files on GitHub by `scripts/mkdocs_hooks.py`, which also adds the conformance fixtures' README and
CONTRIBUTING.md as pages. `scripts/check-links.py` checks the same links in the source files.

## Building-block previews

The [UX building blocks](gallery.md) clips (`docs/assets/blocks/<clip>.mp4`, `.webm`, `.poster.webp`) and the
animated WebP previews in README.md (`docs/images/blocks/<clip>.webp`) are committed assets; CI does not build them.
**Regenerate them when a component's look changes**, and commit the results:

```bash
FFMPEG=/path/to/ffmpeg GODOT=/path/to/Godot_mono scripts/record-blocks.sh   # GODOT is optional
```

- The Kotlin clips come from `sample/src/test/.../BlockFramesTest.kt`: Robolectric plays each demo (or a small
  scripted scene) on the main looper's virtual clock and writes PNG frames at 15 fps. No device or emulator is needed,
  and the frames are the same on every run. The test is skipped unless `-Pblocks=<dir>` is given, so the normal unit
  tests do not record anything.
- The Godot clips come from the demo's self-playing script on its 16 ms virtual clock (`godot/tests/Screenshots.cs
  --frames=<dir>`). Godot renders them, so this part needs a display and the .NET SDK the project targets; without
  `GODOT` it is skipped and the committed Godot clips stay as they are.
- The 3D clips (`manipulation-3d`, `placement-3d`) are glTF models that Robolectric cannot render: they are screen
  recordings from the Android XR emulator in the sample's Device mode, passed in with
  `EMULATOR="manipulation-3d=manip.mp4@2 placement-3d=place.mp4"` (`<clip>=<recording>[@<speed-up>]`). Record with
  `adb shell screenrecord /sdcard/<clip>.mp4` while the scene plays, then `adb pull` it; the script takes 15 fps frames
  from each into the work dir. Without `EMULATOR` the committed 3D clips stay as they are.
- The `CLIPS` table in the script sets each clip's crop, its poster frame and whether it also gets a README preview.
  `SKIP_RECORD=1` re-encodes the frames already recorded (to try another crop); `ONLY="hand-menu far-pinch"` limits it
  to some clips.
- ffmpeg needs libx264, libvpx-vp9 and libwebp. Keep the README previews at 1.5 MB or less each and the site's clips
  small (about 640 px wide, a few seconds); the script prints the totals.

To add a clip: add a test to `BlockFramesTest` (a demo with a time window, or a scene), a row to `CLIPS`, and a card
to `docs/gallery.md`.
