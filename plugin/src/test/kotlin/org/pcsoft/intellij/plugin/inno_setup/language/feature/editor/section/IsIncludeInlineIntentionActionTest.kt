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

package org.pcsoft.intellij.plugin.inno_setup.language.feature.editor.section

import com.intellij.lang.injection.InjectedLanguageManager
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.ui.TestDialog
import com.intellij.openapi.ui.TestDialogManager
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import org.pcsoft.intellij.plugin.inno_setup.test.IsTimedBasePlatformTestCase

/**
 * Tests for [IsIncludeInlineIntentionAction], which replaces an `#include "file"` line with the verbatim
 * content of the referenced file (one level only) and optionally deletes the now-inlined include file.
 */
class IsIncludeInlineIntentionActionTest : IsTimedBasePlatformTestCase() {

    private val action = IsIncludeInlineIntentionAction()

    override fun setUp() {
        super.setUp()
        // Default the delete confirmation to "No" so the inline behaviour is unaffected unless a test opts in.
        TestDialogManager.setTestDialog { Messages.NO }
    }

    override fun tearDown() {
        try {
            TestDialogManager.setTestDialog(TestDialog.DEFAULT)
        } finally {
            super.tearDown()
        }
    }

    private fun isAvailable() = action.isAvailable(project, myFixture.editor, myFixture.file)

    private fun runInline() = action.invoke(project, myFixture.editor, myFixture.file)

    // ── isAvailable ───────────────────────────────────────────────────────────

    fun testAvailableOnIncludeWithExistingFile() {
        myFixture.addFileToProject("inc.iss", "[Files]\nSource: \"a.exe\"; DestDir: \"{app}\"\n")
        myFixture.configureByText("main.iss", "#inc<caret>lude \"inc.iss\"\n")
        assertTrue("Intention must be offered on an #include resolving to an existing file", isAvailable())
    }

    fun testNotAvailableWhenFileMissing() {
        myFixture.configureByText("main.iss", "#inc<caret>lude \"missing.iss\"\n")
        assertFalse("Intention must not be offered when the file does not exist", isAvailable())
    }

    fun testNotAvailableOutsideIncludeLine() {
        myFixture.addFileToProject("inc.iss", "[Files]\n")
        myFixture.configureByText("main.iss", "#include \"inc.iss\"\n[Set<caret>up]\nAppName=Test\n")
        assertFalse("Intention must not be offered outside an #include line", isAvailable())
    }

    // ── invoke ────────────────────────────────────────────────────────────────

    fun testInlineReplacesIncludeWithFileContent() {
        myFixture.addFileToProject("inc.iss", "[Files]\nSource: \"a.exe\"; DestDir: \"{app}\"")
        myFixture.configureByText("main.iss", "#inc<caret>lude \"inc.iss\"\n[Setup]\nAppName=Test\n")
        runInline()
        myFixture.checkResult("[Files]\nSource: \"a.exe\"; DestDir: \"{app}\"\n[Setup]\nAppName=Test\n")
    }

    fun testNestedIncludeStaysVerbatim() {
        myFixture.addFileToProject("inner.iss", "[Files]\n")
        myFixture.addFileToProject("outer.iss", "#include \"inner.iss\"")
        myFixture.configureByText("main.iss", "#inc<caret>lude \"outer.iss\"\n")
        runInline()
        myFixture.checkResult("#include \"inner.iss\"\n")
    }

    // ── delete-original confirmation ──────────────────────────────────────────

    fun testInlineKeepsOriginalFileWhenDeclined() {
        // Default answer is "No" (set in setUp) — the include file must be kept.
        val inc = myFixture.addFileToProject("inc.iss", "[Files]\n")
        myFixture.configureByText("main.iss", "#inc<caret>lude \"inc.iss\"\n")
        runInline()
        assertTrue("Include file must remain when the user declines deletion", inc.virtualFile.isValid)
    }

    fun testInlineDeletesOriginalFileWhenConfirmed() {
        TestDialogManager.setTestDialog { Messages.YES }
        val inc = myFixture.addFileToProject("inc.iss", "[Files]\n")
        val incVf = inc.virtualFile
        myFixture.configureByText("main.iss", "#inc<caret>lude \"inc.iss\"\n")
        runInline()
        myFixture.checkResult("[Files]\n")
        assertFalse("Include file must be deleted when the user confirms", incVf.isValid)
    }

    /** The confirmation names the full path, because files of the same name can exist in several directories. */
    fun testDeleteConfirmationShowsFullPath() {
        val messages = mutableListOf<String>()
        TestDialogManager.setTestDialog { messages += it; Messages.NO }
        val inc = myFixture.addFileToProject("sub/inc.iss", "[Files]\n").virtualFile
        myFixture.configureByText("main.iss", "#inc<caret>lude \"sub/inc.iss\"\n")
        runInline()
        assertEquals("exactly one question is expected", 1, messages.size)
        assertTrue("the path is missing: ${messages.single()}", messages.single().contains(inc.presentableUrl))
    }

    /**
     * An `#include` can point to any file on the computer. A file outside the project is inlined as usual, but its
     * deletion is not even offered — it may belong to another project.
     */
    fun testFileOutsideTheProjectIsNeverDeleted() {
        var asked = false
        TestDialogManager.setTestDialog { asked = true; Messages.YES }
        myFixture.configureByText("main.iss", "#inc<caret>lude \"../outside.iss\"\n")
        val contentRoot = InjectedLanguageManager.getInstance(project).getTopLevelFile(myFixture.file).virtualFile.parent
        val outside = WriteAction.computeAndWait<VirtualFile, Exception> {
            contentRoot.parent.createChildData(this, "outside.iss").also { VfsUtil.saveText(it, "[Files]") }
        }
        try {
            assertFalse(
                "precondition: the file must be outside the project",
                ProjectFileIndex.getInstance(project).isInContent(outside)
            )
            runInline()
            myFixture.checkResult("[Files]\n")
            assertFalse("the deletion must not be offered", asked)
            assertTrue("the file must be kept", outside.isValid)
        } finally {
            WriteAction.runAndWait<Exception> { if (outside.isValid) outside.delete(this) }
        }
    }
}
