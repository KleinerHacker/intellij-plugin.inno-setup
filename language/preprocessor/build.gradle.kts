/*
 * Copyright (c) KleinerHacker alias Pfeiffer C Soft 2026.
 * This work is licensed under the Apache License, Version 2.0.
 * You may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, this software is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and limitations.
 */

import org.jetbrains.intellij.platform.gradle.tasks.GenerateLexerTask
import org.jetbrains.intellij.platform.gradle.tasks.GenerateParserTask

// :language:preprocessor — the ISPP preprocessor language (lexer/parser/PSI, highlighter, basic annotator,
// brace matcher, references, expression engine). The lowest language layer: it depends only on :resources and
// is pulled in by :language:script. Carries its own plugin.xml fragment (META-INF/inno-setup-preprocessor.xml).
plugins {
    id("inno-setup.platform-module")
    // Grammar-Kit sub plugin of the IntelliJ Platform Gradle Plugin (on the classpath through buildSrc, so it takes
    // the same version). Replaces the archived standalone plugin org.jetbrains.grammarkit, which scanned every bundled
    // plugin of the target IDE on each configuration cache miss and stalled the build for minutes.
    id("org.jetbrains.intellij.platform.grammarkit")
    id("org.jetbrains.dokka") version "2.3.0"
    id("org.jetbrains.kotlinx.kover") version "0.9.11"
}

// Coverage is measured from `test`, which runs everything. Without this Kover's report tasks — and through
// `koverVerify` the whole `check`/`build` lifecycle — would additionally pull in developerTest and
// integrationTest, running every test three times concurrently. See inno-setup.platform-module.gradle.kts.
kover {
    currentProject {
        instrumentation {
            disabledForTestTasks.addAll("developerTest", "integrationTest")
        }
    }
}

dependencies {
    // Icons and localized texts, shared with :plugin. Declared in a configuration of its own which
    // `implementation` extends, NOT in `implementation` directly: the IntelliJ Platform Gradle Plugin would request
    // a different variant of the project than :plugin does, and the two cannot be resolved together.
    val resourcesLibrary = configurations.create("resourcesLibrary") {
        isCanBeConsumed = false
        isCanBeResolved = false
    }
    configurations.implementation.get().extendsFrom(resourcesLibrary)
    add(resourcesLibrary.name, project(":resources"))
}

val parsingRoot = "src/main/resources/parsing"

// Every generator exclusively owns its own output root below build/generated/sources/grammarkit, so each one may
// purge its stale files without touching the output of another. The packages come from the sources themselves: the
// package declaration of the lexer and the parserClass/psiPackage attributes of the grammar.
fun generatedRoot(taskName: String) = layout.buildDirectory.dir("generated/sources/grammarkit/$taskName")

val generators = listOf(
    tasks.register<GenerateParserTask>("generateIsPreprocessorParser") {
        group = "grammar-kit"
        sourceFile.set(layout.projectDirectory.file("$parsingRoot/IsPreprocessorGrammar.bnf"))
        targetRootOutputDir.set(generatedRoot(name))
    },
    tasks.register<GenerateLexerTask>("generateIsPreprocessorLexer") {
        group = "grammar-kit"
        sourceFile.set(layout.projectDirectory.file("$parsingRoot/IsPreprocessorLexer.flex"))
        targetRootOutputDir.set(generatedRoot(name))
    },
)

tasks {
    compileJava { dependsOn(generators) }
    compileKotlin { dependsOn(generators) }
}

sourceSets.main {
    generators.forEach { generator -> java.srcDir(generatedRoot(generator.name)) }
}
