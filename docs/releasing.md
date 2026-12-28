# Releasing (maintainers)

Releases are published to Maven Central (`com.datamesh.xr:<module>:<version>`) by the
`Release to Maven Central` workflow, and are also available from JitPack and GitHub Releases.

The workflow needs four repository secrets: `MAVEN_CENTRAL_USERNAME` and `MAVEN_CENTRAL_PASSWORD` (a user token
from central.sonatype.com for the verified `com.datamesh` namespace), and `SIGNING_KEY` and `SIGNING_PASSWORD`
(the ASCII-armoured private signing key and its passphrase; the public key is on keyserver.ubuntu.com).

1. Update `VERSION_NAME` in `gradle.properties` and the `CHANGELOG.md` section. Set `xrToolkitVersion` in
   `templates/starter/gradle.properties` to the same version, so the starter template pins the release (CI builds the
   template against the local build whatever it pins; apps copied from the tag use the pinned version from Maven
   Central). Update `val xrToolkit = "..."` in `skills/datamesh-xr-toolkit/SKILL.md` and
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
