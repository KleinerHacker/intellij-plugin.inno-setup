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

package org.pcsoft.intellij.plugin.inno_setup.build.action

import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.impl.SimpleDataContext
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.testFramework.TestActionEvent
import com.intellij.testFramework.replaceService
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.services.IsProjectTrustService
import org.pcsoft.intellij.plugin.inno_setup.resources.PluginBundle
import org.pcsoft.intellij.plugin.inno_setup.test.IsTimedBasePlatformTestCase

/**
 * Tests the visibility/enabled state computed by [IsScriptBuildAction.update].
 */
class IsScriptBuildActionTest : IsTimedBasePlatformTestCase() {

    private val action = IsScriptBuildAction("Debug")

    private fun update(vararg files: VirtualFile): AnActionEvent {
        val builder = SimpleDataContext.builder().add(CommonDataKeys.PROJECT, project)
        files.firstOrNull()?.let { builder.add(CommonDataKeys.VIRTUAL_FILE, it) }
        builder.add(CommonDataKeys.VIRTUAL_FILE_ARRAY, arrayOf(*files))
        val event = TestActionEvent.createTestEvent(action, builder.build())
        action.update(event)
        return event
    }

    fun testHiddenForNonScript() {
        val txt = myFixture.addFileToProject("readme.txt", "hi").virtualFile
        assertFalse(update(txt).presentation.isVisible)
    }

    fun testEnabledForTopLevelScript() {
        val main = myFixture.addFileToProject("main.iss", "[Setup]\nAppName=x\n").virtualFile
        val p = update(main).presentation
        assertTrue(p.isVisible)
        assertTrue(p.isEnabled)
    }

    fun testDisabledWithReasonForIncludedScript() {
        myFixture.addFileToProject("main.iss", "#include \"part.iss\"\n")
        val part = myFixture.addFileToProject("part.iss", "[Files]\n").virtualFile
        val p = update(part).presentation
        assertTrue(p.isVisible)
        assertFalse(p.isEnabled)
        assertNotNull(p.description)
        assertTrue(p.description!!.contains("Included by another script"))
    }

    fun testHiddenForMultiSelection() {
        val a = myFixture.addFileToProject("a.iss", "[Setup]\n").virtualFile
        val b = myFixture.addFileToProject("b.iss", "[Setup]\n").virtualFile
        assertFalse(update(a, b).presentation.isVisible)
    }

    /** Replaces the trust state of the IDE, which always reports "trusted" in tests, for the running test. */
    private fun setTrusted(trusted: Boolean) {
        val service = object : IsProjectTrustService {
            override fun isTrusted(): Boolean = trusted
        }
        project.replaceService(IsProjectTrustService::class.java, service, testRootDisposable)
    }

    /** In an untrusted project the entry stays visible but is disabled and explains why. */
    fun testDisabledWithReasonForUntrustedProject() {
        setTrusted(false)
        val main = myFixture.addFileToProject("main.iss", "[Setup]\nAppName=x\n").virtualFile
        val p = update(main).presentation
        assertTrue(p.isVisible)
        assertFalse(p.isEnabled)
        assertEquals(PluginBundle.message("build.untrusted"), p.description)
    }

    /**
     * The menu entry shows the name of a build configuration, which is read from a file of the project. Swing would render
     * a name starting with `<html>` as HTML, so the entry must show it as plain text.
     */
    fun testMenuTextContainsNoHtml() {
        assertEquals("‹html›‹img src='x'›", IsScriptBuildAction("<html><img src='x'>").templatePresentation.text)
    }
}
