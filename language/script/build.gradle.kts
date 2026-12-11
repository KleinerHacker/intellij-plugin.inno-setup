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

import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.jetbrains.intellij.platform.gradle.tasks.GenerateLexerTask
import org.jetbrains.intellij.platform.gradle.tasks.GenerateParserTask
import org.pcsoft.intellij.plugin.inno_setup.gradle.InnoSetupExamplesTask

// :language:script — the Inno Setup language (section/INI grammar shared by .iss/.isl/.ist, file types,
// highlighter, folding, brace matching, basic annotator + quickfixes, references, include infrastructure,
// the ISPP injector). Depends on :language:preprocessor and is pulled in by :plugin. Carries its own
// plugin.xml fragment (META-INF/inno-setup-script.xml).
plugins {
    id("inno-setup.platform-module")
    // Grammar-Kit sub plugin of the IntelliJ Platform Gradle Plugin (on the classpath through buildSrc, so it takes
    // the same version). Replaces the archived standalone plugin org.jetbrains.grammarkit, which scanned every bundled
    // plugin of the target IDE on each configuration cache miss and stalled the build for minutes.
    id("org.jetbrains.intellij.platform.grammarkit")
    id("org.jetbrains.dokka") version "2.3.0"
    id("org.jetbrains.kotlinx.kover") version "0.9.11"
}

dependencies {
    // The preprocessor language and the shared icons / localized texts. Declared in a configuration of its own
    // which `implementation` extends, NOT in `implementation` directly: the IntelliJ Platform Gradle Plugin would
    // request a different variant of these projects than :plugin does, and the two cannot be resolved together.
    val moduleLibrary = configurations.create("moduleLibrary") {
        isCanBeConsumed = false
        isCanBeResolved = false
    }
    configurations.implementation.get().extendsFrom(moduleLibrary)
    add(moduleLibrary.name, project(":language:preprocessor"))
    add(moduleLibrary.name, project(":resources"))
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

val parsingRoot = "src/main/resources/parsing"

// Every generator exclusively owns its own output root below build/generated/sources/grammarkit, so each one may
// purge its stale files without touching the output of another. The packages come from the sources themselves: the
// package declaration of the lexer and the parserClass/psiPackage attributes of the grammar.
fun generatedRoot(taskName: String) = layout.buildDirectory.dir("generated/sources/grammarkit/$taskName")

val generators = listOf(
    tasks.register<GenerateParserTask>("generateIsSectionParser") {
        group = "grammar-kit"
        sourceFile.set(layout.projectDirectory.file("$parsingRoot/IsSectionGrammar.bnf"))
        targetRootOutputDir.set(generatedRoot(name))
    },
    tasks.register<GenerateLexerTask>("generateIsSectionLexer") {
        group = "grammar-kit"
        sourceFile.set(layout.projectDirectory.file("$parsingRoot/IsSectionLexer.flex"))
        targetRootOutputDir.set(generatedRoot(name))
    },
    tasks.register<GenerateParserTask>("generateIsTemplateParser") {
        group = "grammar-kit"
        sourceFile.set(layout.projectDirectory.file("$parsingRoot/IsTemplateGrammar.bnf"))
        targetRootOutputDir.set(generatedRoot(name))
    },
    tasks.register<GenerateLexerTask>("generateIsTemplateLexer") {
        group = "grammar-kit"
        sourceFile.set(layout.projectDirectory.file("$parsingRoot/IsTemplateLexer.flex"))
        targetRootOutputDir.set(generatedRoot(name))
    },
)

tasks {
    // ─────────────────────────────────────────────────────────────────────────────────────────
    // The official Inno Setup example corpus (IsExampleScriptsIT)
    //
    // The example scripts of jrsoftware/issrc are third-party sources and are deliberately NOT checked into
    // this repository. They are downloaded from a pinned upstream tag before the tests run, handed to the
    // tests via a system property, and deleted again afterwards — so a checkout never carries foreign
    // sources, neither locally nor on CI. Only derived, source-free fingerprints of the expected effective
    // script are committed (src/test/resources/examples).
    // ─────────────────────────────────────────────────────────────────────────────────────────
    val innoSetupExamplesDir = layout.buildDirectory.dir("inno-setup-examples")
    val innoSetupExamplesArchive = layout.buildDirectory.file("tmp/inno-setup-examples.tar.gz")

    val downloadInnoSetupExamples = register<InnoSetupExamplesTask>("downloadInnoSetupExamples") {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Downloads the official Inno Setup example scripts the integration tests validate against."
        tag.set(libs.versions.innoSetupExamples)
        examplesDir.set(innoSetupExamplesDir)
        archive.set(innoSetupExamplesArchive)
    }

    val cleanInnoSetupExamples = register<Delete>("cleanInnoSetupExamples") {
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        description = "Removes the downloaded Inno Setup example corpus again."
        delete(innoSetupExamplesDir, innoSetupExamplesArchive)
    }

    // `developerTest` is deliberately left out: it excludes *IT and must stay offline and fast.
    listOf("test", "integrationTest").forEach { taskName ->
        named<Test>(taskName) {
            dependsOn(downloadInnoSetupExamples)
            finalizedBy(cleanInnoSetupExamples)
            systemProperty("innoSetup.examples.dir", innoSetupExamplesDir.get().asFile.absolutePath)
            // The fingerprint files are generated/refreshed with
            //     ./gradlew :language:script:integrationTest -PupdateExampleFingerprints
            systemProperty(
                "innoSetup.examples.updateFingerprints",
                providers.gradleProperty("updateExampleFingerprints").isPresent.toString(),
            )
        }
    }

    compileJava { dependsOn(generators) }
    compileKotlin { dependsOn(generators) }
}

sourceSets.main {
    generators.forEach { generator -> java.srcDir(generatedRoot(generator.name)) }
}
