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

package org.pcsoft.intellij.plugin.inno_setup.script.language.parser.section

import com.intellij.lang.injection.InjectedLanguageManager
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFileFactory
import com.intellij.psi.impl.DebugUtil
import com.intellij.psi.util.PsiTreeUtil
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.parser.IsPreprocessorFileType
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.parser.psi.IsPreprocessorDirective
import org.pcsoft.intellij.plugin.inno_setup.script.language.file_type.IsScriptFile
import org.pcsoft.intellij.plugin.inno_setup.script.language.file_type.IsScriptFileType
import org.pcsoft.intellij.plugin.inno_setup.script.language.parser.section.psi.IsSectionConstant
import org.pcsoft.intellij.plugin.inno_setup.script.test.IsTimedBasePlatformTestCase

class IsSectionParserTest : IsTimedBasePlatformTestCase() {

    override fun getTestDataPath() = "src/test/resources"

    /** Returns the top-level IsScriptFile regardless of whether myFixture.file is injected. */
    private fun issFile(): IsScriptFile {
        val rawFile = myFixture.file
        if (rawFile is IsScriptFile) return rawFile
        return InjectedLanguageManager.getInstance(myFixture.project)
            .getTopLevelFile(rawFile) as? IsScriptFile
            ?: error("Expected IsScriptFile but got ${rawFile.javaClass.name}")
    }

    fun testSimpleIssNoParseErrors() {
        myFixture.configureByFile("default/simple.iss")
        val file = issFile()
        val errors = PsiTreeUtil.collectElementsOfType(file, PsiErrorElement::class.java)
        assertTrue(
            "Expected no parse errors but found:\n" +
                    errors.joinToString("\n") { "  '${it.errorDescription}' at offset ${it.textOffset}: '${it.text}'" },
            errors.isEmpty()
        )
    }

    fun testTwoDirectivesNoError() {
        myFixture.configureByText(IsScriptFileType.INSTANCE, "[Setup]\nAppName=My Program\nAppVersion=1.5\n")
        val errors = PsiTreeUtil.collectElementsOfType(issFile(), PsiErrorElement::class.java)
        assertTrue("Two consecutive directive entries should parse without errors", errors.isEmpty())
    }

    fun testSimpleIssSectionCount() {
        myFixture.configureByFile("default/simple.iss")
        val file = issFile()
        val sections = file.sections
        assertEquals("Expected 3 sections", 3, sections.size)
        assertEquals("Setup", sections[0].nameText)
        assertEquals("Files", sections[1].nameText)
        assertEquals("Icons", sections[2].nameText)
    }

    fun testSetupSectionDirectiveCount() {
        myFixture.configureByFile("default/simple.iss")
        val setup = issFile().findSection("Setup") ?: error("No [Setup] section")
        // AppName, AppVersion, WizardStyle, DefaultDirName, DefaultGroupName,
        // UninstallDisplayIcon, Compression  (2 commented-out lines not counted)
        assertEquals("Expected 7 directive entries", 7, setup.directiveEntryList.size)
    }

    fun testFilesSectionParameterCount() {
        myFixture.configureByFile("default/simple.iss")
        val files = issFile().findSection("Files") ?: error("No [Files] section")
        assertEquals("Expected 3 parameter entries", 3, files.parameterEntryList.size)
    }

    fun testTrailingSemicolonInParameterEntryNoParseError() {
        // Inno Setup allows a trailing ';' at the end of a parameter line.
        myFixture.configureByText(
            IsScriptFileType.INSTANCE,
            "[Setup]\nAppName=Test\nAppVersion=1.0\n\n[Files]\nSource: \"app.exe\"; DestDir: \"{app}\";\n"
        )
        val errors = PsiTreeUtil.collectElementsOfType(issFile(), PsiErrorElement::class.java)
        assertTrue(
            "Trailing ';' in parameter entry must not produce a PSI parse error, but found:\n" +
                    errors.joinToString("\n") { "  '${it.errorDescription}' at offset ${it.textOffset}" },
            errors.isEmpty()
        )
    }

    fun testTrailingSemicolonDoesNotAddExtraParamPair() {
        // The trailing ';' must not appear as a phantom extra paramPair.
        myFixture.configureByText(
            IsScriptFileType.INSTANCE,
            "[Setup]\nAppName=Test\nAppVersion=1.0\n\n[Files]\nSource: \"app.exe\"; DestDir: \"{app}\";\n"
        )
        val files = issFile().findSection("Files") ?: error("No [Files] section")
        val entry = files.parameterEntryList.first()
        assertEquals("Trailing ';' must not create an extra param pair", 2, entry.paramPairList.size)
    }

    fun testLastLineWithoutNewlineNoError() {
        myFixture.configureByText(IsScriptFileType.INSTANCE, "[Setup]\nAppName=My Program")
        val errors = PsiTreeUtil.collectElementsOfType(issFile(), PsiErrorElement::class.java)
        assertTrue("Last line without trailing newline should not cause parse errors", errors.isEmpty())
    }

    fun testSlashSlashCommentRecognized() {
        myFixture.configureByText(IsScriptFileType.INSTANCE, "// comment\n[Setup]\nAppName=Test\n")
        val errors = PsiTreeUtil.collectElementsOfType(issFile(), PsiErrorElement::class.java)
        assertTrue("// comment should be recognized without parse errors", errors.isEmpty())
    }

    fun testSimpleIssPsiTree() {
        myFixture.configureByFile("structure/structure.iss")
        val actualTree = DebugUtil.psiToString(issFile(), false).trimEnd()
        assertSameLinesWithFile("$testDataPath/structure/structure.iss.tree", actualTree)
    }

    /** Constants inside constants, as Inno Setup allows them, are kept as separate elements of the tree. */
    fun testNestedConstantsAreParsed() {
        myFixture.configureByText(IsScriptFileType.INSTANCE, "[Setup]\nAppName={cm:A,{cm:B,{app}}}\n")
        val constants = PsiTreeUtil.collectElementsOfType(issFile(), IsSectionConstant::class.java)
        assertEquals(setOf("{cm:A,{cm:B,{app}}}", "{cm:B,{app}}", "{app}"), constants.map { it.text }.toSet())
    }

    /**
     * Constants nested deeper than any script needs them: the innermost ones are still recognized, the outer braces become
     * plain text, and neither causes an error.
     */
    fun testTooDeeplyNestedConstantsAreText() {
        myFixture.configureByText(
            IsScriptFileType.INSTANCE, "[Setup]\nAppName=" + "{a,".repeat(200) + "x" + "}".repeat(200) + "\nAppVersion=1\n"
        )
        val file = issFile()
        val constants = PsiTreeUtil.collectElementsOfType(file, IsSectionConstant::class.java)
        assertTrue("Unexpected number of constants: ${constants.size}", constants.size in 20..100)
        assertTrue(PsiTreeUtil.collectElementsOfType(file, PsiErrorElement::class.java).isEmpty())
        assertEquals(2, file.findSection("Setup")?.directiveEntryList?.size)
    }

    /**
     * A line of opening braces that are never closed. Each of them could start a constant, so the parser must not follow
     * all of them to the end of the line; the entry after it has to be found as usual.
     */
    fun testManyUnclosedBracesAreParsedQuickly() {
        val file = PsiFileFactory.getInstance(project).createFileFromText(
            "braces.iss", IsScriptFileType.INSTANCE, "[Setup]\nAppName=" + "{a".repeat(20_000) + "\nAppVersion=1\n"
        ) as IsScriptFile
        val start = System.nanoTime()
        assertEquals(2, file.findSection("Setup")?.directiveEntryList?.size)
        assertTrue("Parsing took too long", System.nanoTime() - start < 60_000_000_000)
    }

    /** The same for the braces inside a preprocessor line, which has a parser of its own. */
    fun testManyUnclosedBracesInDirectiveAreParsedQuickly() {
        val file = PsiFileFactory.getInstance(project).createFileFromText(
            "braces.ispp", IsPreprocessorFileType.INSTANCE, "#define X " + "{a".repeat(20_000)
        )
        val start = System.nanoTime()
        assertNotNull(PsiTreeUtil.findChildOfType(file, IsPreprocessorDirective::class.java))
        assertTrue(PsiTreeUtil.collectElementsOfType(file, PsiErrorElement::class.java).isEmpty())
        assertTrue("Parsing took too long", System.nanoTime() - start < 60_000_000_000)
    }
}
