// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

import com.github.gradle.node.npm.task.NpmTask

plugins {
    java
    id("org.jetbrains.intellij.platform") version "2.20.0"
    id("com.github.node-gradle.node") version "7.1.0"
}

group = "com.prituladima.plugin"
version = providers.gradleProperty("pluginVersion").get()

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(providers.gradleProperty("javaVersion").get())
    }
}

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        intellijIdea(providers.gradleProperty("platformVersion"))
        bundledPlugins("com.intellij.modules.jcef", "org.intellij.plugins.markdown")
        plugin("intellij.jupyter", providers.gradleProperty("jupyterPluginVersion").get())
        plugin("com.intellij.notebooks.core", providers.gradleProperty("notebooksPluginVersion").get())
    }
    testImplementation("org.junit.jupiter:junit-jupiter:5.13.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

intellijPlatform {
    // Both start a headless IDE during the build, and the plugin has no settings to search for.
    buildSearchableOptions = false
    instrumentCode = false

    pluginConfiguration {
        version = providers.gradleProperty("pluginVersion")
        ideaVersion {
            sinceBuild = providers.gradleProperty("pluginSinceBuild")
            untilBuild = providers.gradleProperty("pluginUntilBuild")
        }
    }
}

// ---- web/: the formula editor and the graphs, bundled into the plugin so that it works offline ---------

node {
    version = providers.gradleProperty("nodeVersion")
    download = true
    nodeProjectDir = layout.projectDirectory.dir("web")
}

val bundleWeb by tasks.registering(NpmTask::class) {
    description = "Bundles MathLive and web/src into the plugin's resources"
    dependsOn(tasks.npmInstall)
    val output = layout.buildDirectory.dir("web")
    inputs.dir("web/src")
    inputs.dir("web/licenses")
    inputs.files("web/package.json", "web/package-lock.json", "web/build.mjs")
    outputs.dir(output)
    npmCommand = listOf("run", "build")
    args = listOf("--", output.get().dir("math").asFile.path)
}

val testWeb by tasks.registering(NpmTask::class) {
    description = "Tests the calculations in web/src"
    dependsOn(tasks.npmInstall)
    inputs.dir("web/src")
    inputs.dir("web/test")
    val report = layout.buildDirectory.file("web-tests.txt")
    outputs.file(report)
    npmCommand = listOf("test")
    val file = report.get().asFile
    doLast { file.writeText("passed\n") }
}

tasks.check {
    dependsOn(testWeb)
}

sourceSets.main {
    resources.srcDir(bundleWeb)
}

tasks.processResources {
    from("LICENSE") { into("META-INF") }
}

tasks.test {
    useJUnitPlatform()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:deprecation", "-Xlint:unchecked"))
}
