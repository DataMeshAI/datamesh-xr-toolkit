# Releasing (maintainers)

0.x releases are distributed through JitPack and GitHub Releases.

1. Update `VERSION_NAME` in `gradle.properties` and the `CHANGELOG.md` section.
2. Make sure CI on `main` is green (unit tests, lint, API check, sample build, `publishToMavenLocal`).
3. Tag without a `v` prefix, so the JitPack version reads naturally:
   ```bash
   git tag -s 0.1.0 -m "DataMesh XR Toolkit 0.1.0"
   git push origin 0.1.0
   ```
4. Create a GitHub Release from the tag and paste the changelog section into it.
5. Open `https://jitpack.io/#DataMeshAI/datamesh-xr-toolkit/0.1.0` to trigger the build and check the log. JitPack
   runs `./gradlew publishToMavenLocal` with JDK 17 (see `jitpack.yml`) and serves each module as
   `com.github.DataMeshAI.datamesh-xr-toolkit:<module>:0.1.0`.
