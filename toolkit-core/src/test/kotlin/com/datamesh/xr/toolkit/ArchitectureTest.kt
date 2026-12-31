// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the module graph. Library modules never depend on the sample app, and their main-scope project dependencies
 * follow the layering spec <- core <- solvers <- commands <- ui, with spec on nothing, the industrial kit on render, solvers
 * and voice, the game kit on core, sim on core only, voice on
 * commands (ui never depends on voice) and voice-vosk on voice. Sources may only import toolkit packages of the modules
 * they depend on. Test-scope dependencies are not checked.
 *
 * toolkit-spec (the UI description format) is plain Kotlin/JVM with no Android at all. The pure modules (core, solvers,
 * commands) keep their logic free of Android, so it can be ported (the Godot plugin's C# core follows it) and tested on
 * a plain JVM: only the adapter files listed in [androidAdapters] may import `android.*` or `androidx.*`.
 */
class ArchitectureTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile && File(it, "toolkit-core").isDirectory }

    /** Allowed main-scope project dependencies (direct) per library module. */
    private val allowed = mapOf(
        "toolkit-spec" to emptySet(),
        "toolkit-core" to setOf("toolkit-spec"),
        "toolkit-solvers" to setOf("toolkit-core"),
        "toolkit-commands" to setOf("toolkit-core", "toolkit-solvers"),
        "toolkit-ui" to setOf("toolkit-commands"),
        "toolkit-render" to setOf("toolkit-spec", "toolkit-ui"),
        // The optional industrial kit: a kit renderer for toolkit-render, with solvers' highlights and voice's read-backs.
        "toolkit-kit-industrial" to setOf("toolkit-render", "toolkit-solvers", "toolkit-voice"),
        // The optional game kit: plain stick logic on core's PinchDragStick for now.
        "toolkit-kit-game" to setOf("toolkit-core"),
        "toolkit-sim" to setOf("toolkit-core"),
        "toolkit-voice" to setOf("toolkit-commands"),
        "toolkit-voice-vosk" to setOf("toolkit-voice"),
    )

    /** The toolkit packages each module owns. */
    private val packages = mapOf(
        "toolkit-spec" to setOf("spec"),
        "toolkit-core" to setOf("input", "interaction", "math", "device", "entity", "context"),
        "toolkit-solvers" to setOf("solvers", "anchors"),
        "toolkit-commands" to setOf("commands"),
        "toolkit-ui" to setOf("ui", "theme"),
        "toolkit-render" to setOf("render"),
        // The kits share the package kit: the check reads kit.<name> as one segment.
        "toolkit-kit-industrial" to setOf("kit.industrial"),
        "toolkit-kit-game" to setOf("kit.game"),
        "toolkit-sim" to setOf("sim"),
        "toolkit-voice" to setOf("voice"),
        // Package voice.vosk: the check reads only the first segment after "toolkit.", so it counts as "voice".
        "toolkit-voice-vosk" to emptySet(),
    )

    /**
     * The files of the pure modules that may import Android: each adapts a Jetpack XR or Compose type and keeps it out of
     * the rest of its module.
     */
    private val androidAdapters = mapOf(
        // No Android at all: the format's tools run in CI, on the command line and on servers.
        "toolkit-spec" to emptySet(),
        // Reads hands and the head from a Jetpack XR Session (ARCore for Jetpack XR).
        "toolkit-core" to setOf(
            "src/main/kotlin/com/datamesh/xr/toolkit/input/ArCoreHandSource.kt",
            // Reads Build, the spatial feature and the Jetpack XR runtime's display and field of view (device profiles).
            "src/main/kotlin/com/datamesh/xr/toolkit/device/AndroidDeviceSignals.kt",
        ),
        "toolkit-solvers" to setOf(
            // Writes manipulation results to (and reads them from) a SceneCore entity.
            "src/main/kotlin/com/datamesh/xr/toolkit/solvers/manipulation/EntityManipulation.kt",
            // Feeds a SceneCore InteractableComponent's input events to a SystemRayInput.
            "src/main/kotlin/com/datamesh/xr/toolkit/solvers/manipulation/SystemRaySceneCore.kt",
            // Anchors through ARCore for Jetpack XR.
            "src/main/kotlin/com/datamesh/xr/toolkit/anchors/ArCoreWorldAnchors.kt",
            // Maps a SceneCore input event's source to an input modality.
            "src/main/kotlin/com/datamesh/xr/toolkit/solvers/InputSourceModality.kt",
            // Reads a panel's frame as drawn through a child entity of a SceneCore PanelEntity.
            "src/main/kotlin/com/datamesh/xr/toolkit/solvers/RenderedPanelProbe.kt",
        ),
        // Plain stick logic: no Android at all.
        "toolkit-kit-game" to emptySet(),
        // XrCommand.icon is a Compose ImageVector.
        "toolkit-commands" to setOf("src/main/kotlin/com/datamesh/xr/toolkit/commands/Commands.kt"),
    )

    private fun buildFile(module: String) = File(root, "$module/build.gradle.kts")

    private fun mainDeps(module: String): Set<String> {
        val build = buildFile(module).readLines().filterNot { it.trimStart().startsWith("//") }
        val dep = Regex("""^\s*(api|implementation|compileOnly|runtimeOnly)\(project\(":([\w-]+)"\)\)""")
        return build.mapNotNull { dep.find(it)?.groupValues?.get(2) }.toSet()
    }

    private fun transitive(module: String): Set<String> =
        mainDeps(module).flatMap { setOf(it) + transitive(it) }.toSet()

    private fun mainSources(module: String): List<File> =
        listOf("src/main", "src/debug", "src/release").map { File(root, "$module/$it") }.filter { it.isDirectory }
            .flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java", "xml") }.toList() }

    @Test fun everyLibraryModuleIsCovered() {
        val modules = root.listFiles()!!.filter { it.isDirectory && it.name.startsWith("toolkit-") }.map { it.name }.toSet()
        assertEquals("update ArchitectureTest when adding a module", allowed.keys, modules)
    }

    @Test fun noLibraryDependsOnTheSample() {
        for (module in allowed.keys) {
            val build = buildFile(module).readText()
            assertTrue("$module must not depend on :sample", !Regex("""project\(\s*":sample"\s*\)""").containsMatchIn(build))
            val offenders = mainSources(module).filter { "com.datamesh.xr.toolkit.sample" in it.readText() }.map { it.relativeTo(root).path }
            assertTrue("$module must not reference the sample: $offenders", offenders.isEmpty())
        }
    }

    @Test fun mainDependenciesFollowTheLayering() {
        for ((module, ok) in allowed) {
            val extra = mainDeps(module) - ok
            assertTrue("$module may depend only on $ok, found also $extra", extra.isEmpty())
        }
    }

    /**
     * Simulated hands never ship in a release build (the skill's hard rule 6): no library depends on toolkit-sim in
     * any configuration but tests and debug builds, directly or through another library.
     */
    @Test fun simulatedHandsShipInNoLibrary() {
        val ok = Regex("""^\s*(test\w*|androidTest\w*|debug\w*)\(""")
        for (module in allowed.keys - "toolkit-sim") {
            assertTrue("$module reaches toolkit-sim in its main scope", "toolkit-sim" !in transitive(module))
            val offenders = buildFile(module).readLines().filterNot { it.trimStart().startsWith("//") }
                .filter { ":toolkit-sim\"" in it && !ok.containsMatchIn(it) }
            assertTrue("$module: toolkit-sim only in test or debug configurations: $offenders", offenders.isEmpty())
        }
    }

    @Test fun sourcesImportOnlyReachableModules() {
        val ownerOf = packages.flatMap { (m, ps) -> ps.map { it to m } }.toMap()
        val ref = Regex("""com\.datamesh\.xr\.toolkit\.(kit\.\w+|\w+)""")
        for (module in allowed.keys) {
            val reachable = transitive(module) + module
            val offenders = mainSources(module).flatMap { f ->
                ref.findAll(f.readText()).map { it.groupValues[1] }.filter { ownerOf[it] != null && ownerOf[it] !in reachable }
                    .map { "${f.relativeTo(root).path} -> $it" }.toList()
            }.distinct()
            assertTrue("$module uses packages of modules it does not depend on: $offenders", offenders.isEmpty())
        }
    }

    @Test fun onlyAdapterFilesImportAndroid() {
        val import = Regex("""^\s*import\s+androidx?\.""", RegexOption.MULTILINE)
        for ((module, adapters) in androidAdapters) {
            val offenders = mainSources(module).filter { it.extension == "kt" || it.extension == "java" }
                .filter { import.containsMatchIn(it.readText()) }
                .map { it.relativeTo(File(root, module)).path }
                .filter { it !in adapters }
            assertTrue("$module: only adapter files may import android.* / androidx.* (see androidAdapters): $offenders", offenders.isEmpty())
            val stale = adapters.filterNot { File(root, "$module/$it").isFile }
            assertTrue("$module: listed adapters that no longer exist: $stale", stale.isEmpty())
        }
    }
}
