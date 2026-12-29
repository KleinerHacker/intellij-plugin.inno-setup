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

package org.pcsoft.intellij.plugin.inno_setup.build

import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.components.service
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.task.TaskRunnerResults
import com.intellij.testFramework.replaceService
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.services.IsProjectTrustService
import org.pcsoft.intellij.plugin.inno_setup.script.settings.IsSettingsService
import org.pcsoft.intellij.plugin.inno_setup.test.IsTimedBasePlatformTestCase
import java.io.File

/**
 * Tests [IsCompilerService] behaviour that does not require a real ISCC process: command-line
 * assembly, document saving, and graceful failure when unconfigured.
 */
class IsCompilerServiceTest : IsTimedBasePlatformTestCase() {

    // ── command line ─────────────────────────────────────────────────────────────

    fun testCommandLineWithoutOutputArg() {
        val cmd = IsCompilerService.buildCommandLine(File("ISCC.exe"), "C:\\proj\\setup.iss", "C:\\proj", null)
        assertEquals(listOf("C:\\proj\\setup.iss"), cmd.parametersList.parameters)
        assertEquals("C:\\proj", cmd.workDirectory?.path)
    }

    fun testCommandLineWithOutputArgComesFirst() {
        val cmd = IsCompilerService.buildCommandLine(File("ISCC.exe"), "setup.iss", null, "/O-")
        assertEquals(listOf("/O-", "setup.iss"), cmd.parametersList.parameters)
    }

    /** All options of a build configuration precede the script name, as ISCC requires. */
    fun testCommandLineWithDefinesAndExtraOptions() {
        val cmd = IsCompilerService.buildCommandLine(
            File("ISCC.exe"), "setup.iss", null, "/O-",
            defines = listOf("/DDEBUG"),
            extraOptions = listOf("/Q")
        )
        assertEquals(listOf("/O-", "/DDEBUG", "/Q", "setup.iss"), cmd.parametersList.parameters)
    }

    /** Without a build configuration the command line is exactly what it was before. */
    fun testCommandLineWithoutBuildConfigurationOptions() {
        val cmd = IsCompilerService.buildCommandLine(File("ISCC.exe"), "setup.iss", null, null)
        assertEquals(listOf("setup.iss"), cmd.parametersList.parameters)
    }

    // ── document saving & graceful failure ───────────────────────────────────────

    fun testNoInstallationFailsGracefully() {
        val state = IsSettingsService.getInstance().state
        val previous = state.installationPath
        try {
            state.installationPath = null
            myFixture.addFileToProject("setup.iss", "[Setup]\nAppName=x\n")
            assertNull(project.service<IsCompilerService>().isccExecutable())
            assertEquals(TaskRunnerResults.FAILURE, project.service<IsCompilerService>().compileProject())
        } finally {
            state.installationPath = previous
        }
    }

    fun testCompileSavesUnsavedDocuments() {
        val state = IsSettingsService.getInstance().state
        val previous = state.installationPath
        try {
            state.installationPath = null // avoid launching a real ISCC; saving happens beforehand
            val file = myFixture.addFileToProject("setup.iss", "[Setup]\nAppName=x\n").virtualFile
            val doc = FileDocumentManager.getInstance().getDocument(file)!!
            WriteCommandAction.runWriteCommandAction(project) { doc.setText("[Setup]\nAppName=changed\n") }
            assertTrue("precondition: document is unsaved", doc in FileDocumentManager.getInstance().unsavedDocuments)

            project.service<IsCompilerService>().compileProject()

            assertFalse("build must flush documents", doc in FileDocumentManager.getInstance().unsavedDocuments)
        } finally {
            state.installationPath = previous
        }
    }

    /** Replaces the trust state of the IDE, which always reports "trusted" in tests, for the running test. */
    private fun setTrusted(trusted: Boolean) {
        val service = object : IsProjectTrustService {
            override fun isTrusted(): Boolean = trusted
        }
        project.replaceService(IsProjectTrustService::class.java, service, testRootDisposable)
    }

    // ── trust ────────────────────────────────────────────────────────────────────

    /**
     * Without trust the build stops before doing anything: it fails and does not even save the open documents, which
     * is the first step of every build.
     */
    fun testUntrustedProjectIsNotBuilt() {
        setTrusted(false)
        val file = myFixture.addFileToProject("setup.iss", "[Setup]\nAppName=x\n").virtualFile
        val doc = FileDocumentManager.getInstance().getDocument(file)!!
        WriteCommandAction.runWriteCommandAction(project) { doc.setText("[Setup]\nAppName=changed\n") }

        assertEquals(TaskRunnerResults.FAILURE, project.service<IsCompilerService>().compileProject())
        assertEquals(
            TaskRunnerResults.FAILURE,
            project.service<IsCompilerService>().compileScriptForRun(file, "/O-", hasArtifact = false)
        )
        assertTrue("an untrusted build must not save", doc in FileDocumentManager.getInstance().unsavedDocuments)
    }
}
