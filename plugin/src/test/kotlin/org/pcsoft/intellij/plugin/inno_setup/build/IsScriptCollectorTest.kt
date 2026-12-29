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

import com.intellij.openapi.application.runWriteAction
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.testFramework.replaceService
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.services.IsProjectTrustService
import org.pcsoft.intellij.plugin.inno_setup.script.build.IsScriptCollector
import org.pcsoft.intellij.plugin.inno_setup.test.IsTimedBasePlatformTestCase

/**
 * Project-level tests for [IsScriptCollector]'s top-level detection and include graph.
 */
class IsScriptCollectorTest : IsTimedBasePlatformTestCase() {

    fun testTopLevelExcludesIncludedFragment() {
        myFixture.addFileToProject("main.iss", "[Setup]\n#include \"part.iss\"\n")
        myFixture.addFileToProject("part.iss", "[Files]\n")

        val collector = IsScriptCollector(project)
        val topLevel = collector.collectTopLevel().map { it.name }.toSet()

        assertTrue("main.iss must be top-level", "main.iss" in topLevel)
        assertFalse("part.iss is included and must be excluded", "part.iss" in topLevel)
    }

    fun testIsIncludedByOther() {
        val main = myFixture.addFileToProject("main.iss", "#include \"part.iss\"\n")
        val part = myFixture.addFileToProject("part.iss", "[Files]\n")

        val collector = IsScriptCollector(project)
        assertTrue(collector.isIncludedByOther(part.virtualFile))
        assertFalse(collector.isIncludedByOther(main.virtualFile))
    }

    fun testStandaloneScriptIsTopLevel() {
        val solo = myFixture.addFileToProject("solo.iss", "[Setup]\nAppName=x\n")
        val collector = IsScriptCollector(project)
        assertTrue("solo.iss" in collector.collectTopLevel().map { it.name })
        assertFalse(collector.isIncludedByOther(solo.virtualFile))
    }

    /** Replaces the trust state of the IDE, which always reports "trusted" in tests, for the running test. */
    private fun setTrusted(trusted: Boolean) {
        val service = object : IsProjectTrustService {
            override fun isTrusted(): Boolean = trusted
        }
        project.replaceService(IsProjectTrustService::class.java, service, testRootDisposable)
    }

    /**
     * An include on a foreign share is skipped without trust, while local includes of the same script still count.
     */
    fun testForeignNetworkIncludeDoesNotDisturbDetectionWithoutTrust() {
        setTrusted(false)
        myFixture.addFileToProject("main.iss", "#include \"//localhost/no-such-share/a.iss\"\n#include \"part.iss\"\n")
        val part = myFixture.addFileToProject("part.iss", "[Files]\n")

        val collector = IsScriptCollector(project)
        assertTrue(collector.isIncludedByOther(part.virtualFile))
        assertEquals(listOf("main.iss"), collector.collectTopLevel().map { it.name })
    }

    /**
     * The list of included scripts is kept between two calls. It has to follow when a script is added, changed or deleted,
     * otherwise the build would skip a script or compile a fragment on its own.
     */
    fun testIncludedScriptsFollowFileChanges() {
        val part = myFixture.addFileToProject("part.iss", "[Files]\n")
        val collector = IsScriptCollector(project)
        assertFalse(collector.isIncludedByOther(part.virtualFile))

        val main = myFixture.addFileToProject("main.iss", "#include \"part.iss\"\n")
        assertTrue("An added script must be noticed", collector.isIncludedByOther(part.virtualFile))

        runWriteAction { VfsUtil.saveText(main.virtualFile, "[Setup]\n") }
        assertFalse("A changed script must be noticed", collector.isIncludedByOther(part.virtualFile))

        runWriteAction { VfsUtil.saveText(main.virtualFile, "#include \"part.iss\"\n") }
        assertTrue(collector.isIncludedByOther(part.virtualFile))

        runWriteAction { main.virtualFile.delete(this) }
        assertFalse("A deleted script must be noticed", collector.isIncludedByOther(part.virtualFile))
    }
}
