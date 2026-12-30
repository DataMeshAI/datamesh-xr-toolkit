// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

// The UI description format (docs/spec/ui.md): its model, a strict JSON parser and writer, and a builder. Plain
// Kotlin/JVM with the standard library only, so it runs in CI, on the command line and on a server as well as in an app.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.dokka)
    alias(libs.plugins.maven.publish)
}

dependencies {
    testImplementation(libs.junit)
}

tasks.test {
    // The parse fixtures in conformance/ui and the examples in docs/spec/ui.md are test inputs: editing them re-runs
    // the tests. -Pconformance.write=true makes UiConformanceTest rewrite the expected files instead.
    inputs.dir(rootProject.file("conformance/ui")).withPropertyName("uiFixtures")
    inputs.file(rootProject.file("docs/spec/ui.md")).withPropertyName("uiSpec")
    // XrToolSchemaTest keeps the published schema and the example agent tool export equal to what the code writes.
    inputs.file(rootProject.file("docs/spec/ui.schema.json")).withPropertyName("uiSchema")
    inputs.file(rootProject.file("docs/spec/agent-tools.example.json")).withPropertyName("agentToolsExample")
    systemProperty("conformance.write", project.findProperty("conformance.write")?.toString() ?: "false")
}
