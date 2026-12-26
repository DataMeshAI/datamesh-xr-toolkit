// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the module graph. Library modules never depend on the sample app, and their main-scope project dependencies
 * follow the layering core <- solvers <- commands <- ui, with sim on core only, voice on commands (ui never
 * depends on voice) and voice-vosk on voice. Sources may only import toolkit packages of the modules they depend
 * on. Test-scope dependencies are not checked.
 */
class ArchitectureTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile && File(it, "toolkit-core").isDirectory }

    /** Allowed main-scope project dependencies (direct) per library module. */
    private val allowed = mapOf(
        "toolkit-core" to emptySet(),
        "toolkit-solvers" to setOf("toolkit-core"),
        "toolkit-commands" to setOf("toolkit-core", "toolkit-solvers"),
        "toolkit-ui" to setOf("toolkit-commands"),
        "toolkit-sim" to setOf("toolkit-core"),
        "toolkit-voice" to setOf("toolkit-commands"),
        "toolkit-voice-vosk" to setOf("toolkit-voice"),
    )

    /** The toolkit packages each module owns. */
    private val packages = mapOf(
        "toolkit-core" to setOf("input", "math"),
        "toolkit-solvers" to setOf("solvers", "anchors"),
        "toolkit-commands" to setOf("commands"),
        "toolkit-ui" to setOf("ui", "theme"),
        "toolkit-sim" to setOf("sim"),
        "toolkit-voice" to setOf("voice"),
        // Package voice.vosk: the check reads only the first segment after "toolkit.", so it counts as "voice".
        "toolkit-voice-vosk" to emptySet(),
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

    @Test fun sourcesImportOnlyReachableModules() {
        val ownerOf = packages.flatMap { (m, ps) -> ps.map { it to m } }.toMap()
        val ref = Regex("""com\.datamesh\.xr\.toolkit\.(\w+)""")
        for (module in allowed.keys) {
            val reachable = transitive(module) + module
            val offenders = mainSources(module).flatMap { f ->
                ref.findAll(f.readText()).map { it.groupValues[1] }.filter { ownerOf[it] != null && ownerOf[it] !in reachable }
                    .map { "${f.relativeTo(root).path} -> $it" }.toList()
            }.distinct()
            assertTrue("$module uses packages of modules it does not depend on: $offenders", offenders.isEmpty())
        }
    }
}
