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

package org.pcsoft.intellij.plugin.inno_setup.script.language.feature.include

import org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.feature.include.IsIncludeLimits
import org.pcsoft.intellij.plugin.inno_setup.script.language.file_type.IsScriptFile
import org.pcsoft.intellij.plugin.inno_setup.script.language.parser.section.nameText
import org.pcsoft.intellij.plugin.inno_setup.script.language.parser.section.sections
import org.pcsoft.intellij.plugin.inno_setup.script.test.IsTimedBasePlatformTestCase

/**
 * Tests for [toEffectiveScript]: the fully `#include`-resolved view of a script.
 */
class IsEffectiveScriptTest : IsTimedBasePlatformTestCase() {

    private fun script(name: String, content: String): IsScriptFile =
        myFixture.addFileToProject(name, content) as IsScriptFile

    private fun sectionNames(file: IsScriptFile) = file.sections.map { it.nameText.lowercase() }

    fun testIncludedSectionsAreMerged() {
        script("part.iss", "[Files]\nSource: \"a\"; DestDir: \"{app}\"\n")
        val main = script("main.iss", "[Setup]\nAppName=x\n#include \"part.iss\"\n")

        val effective = main.toEffectiveScript()
        assertTrue("Effective script must contain the main [Setup]", "setup" in sectionNames(effective))
        assertTrue("Effective script must contain the included [Files]", "files" in sectionNames(effective))
    }

    fun testIstTemplateIncludeIsMerged() {
        // A .ist template is a valid include target; its sections must appear in the effective script.
        myFixture.addFileToProject("part.ist", "[Files]\nSource: \"a\"; DestDir: \"{app}\"\n")
        val main = script("main.iss", "[Setup]\nAppName=x\n#include \"part.ist\"\n")

        val names = sectionNames(main.toEffectiveScript())
        assertTrue("Effective script must contain the main [Setup]", "setup" in names)
        assertTrue("Effective script must merge the included .ist [Files]", "files" in names)
    }

    fun testTransitiveIncludesAreResolved() {
        script("c.iss", "[Tasks]\nName: t; Description: \"d\"\n")
        script("b.iss", "[Files]\nSource: \"a\"; DestDir: \"{app}\"\n#include \"c.iss\"\n")
        val main = script("a.iss", "[Setup]\nAppName=x\n#include \"b.iss\"\n")

        val names = sectionNames(main.toEffectiveScript())
        assertTrue("Transitive include must contribute [Tasks]", "tasks" in names)
        assertTrue("Direct include must contribute [Files]", "files" in names)
    }

    fun testIncludeCycleTerminates() {
        script("b.iss", "[Files]\n#include \"a.iss\"\n")
        val main = script("a.iss", "[Setup]\nAppName=x\n#include \"b.iss\"\n")

        // Must not loop forever; both sections present, cycle broken.
        val names = sectionNames(main.toEffectiveScript())
        assertTrue("setup" in names)
        assertTrue("files" in names)
    }

    fun testMissingIncludeIsLeftUntouched() {
        val main = script("main.iss", "[Setup]\nAppName=x\n#include \"does-not-exist.iss\"\n")
        // No crash, original section still present.
        assertTrue("setup" in sectionNames(main.toEffectiveScript()))
    }

    fun testSameNamedSectionsAreMergedInEffectiveView() {
        script("part.iss", "[Files]\nSource: \"b\"; DestDir: \"{app}\"\n")
        // [Files] appears in main and again (via include) — the effective view must unify them into one block.
        val main = script(
            "main.iss",
            "[Setup]\nAppName=x\n[Files]\nSource: \"a\"; DestDir: \"{app}\"\n#include \"part.iss\"\n"
        )

        val effective = main.toEffectiveScript()
        val fileBlocks = effective.sections.filter { it.nameText.equals("Files", ignoreCase = true) }
        assertEquals("All [Files] sections must be merged into one", 1, fileBlocks.size)
        val text = fileBlocks.single().text
        assertTrue("Merged [Files] must keep the main entry", text.contains("\"a\""))
        assertTrue("Merged [Files] must contain the included entry", text.contains("\"b\""))
    }

    fun testEffectiveScriptViewTintsExactlyTheIncludedText() {
        script("part.iss", "[Files]\nSource: \"a\"; DestDir: \"{app}\"\n")
        val main = script("main.iss", "[Setup]\nAppName=x\n#include \"part.iss\"\n")

        val view = main.effectiveScriptView()
        assertTrue("Effective text must contain the host [Setup]", view.text.contains("[Setup]"))
        assertTrue("Effective text must contain the included [Files]", view.text.contains("[Files]"))
        assertTrue("The included text must be tinted", view.includeRanges.isNotEmpty())

        val tinted = view.includeRanges.joinToString("") { view.text.substring(it.startOffset, it.endOffset) }
        assertTrue("Tinted ranges must cover the included [Files] block", tinted.contains("[Files]"))
        assertFalse("Host text ([Setup]) must not be tinted", tinted.contains("[Setup]"))
    }

    fun testEffectiveScriptViewWithoutIncludeHasNoTint() {
        val main = script("main.iss", "[Setup]\nAppName=x\n")
        val view = main.effectiveScriptView()
        assertEquals("Without #include the effective text equals the original", main.text, view.text)
        assertTrue("Without #include nothing is tinted", view.includeRanges.isEmpty())
    }

    fun testExpressionIncludeIsNotResolved() {
        script("part.iss", "[Files]\nSource: \"a\"; DestDir: \"{app}\"\n")
        // An expression-based include is not a literal string → not inlined.
        val main = script("main.iss", "#define P \"part.iss\"\n[Setup]\nAppName=x\n#include P\n")
        assertFalse("Expression include must not be inlined", "files" in sectionNames(main.toEffectiveScript()))
    }

    // ── limits ────────────────────────────────────────────────────────────────

    /** Number of [LEAF_LINE]s in the effective text of [file], i.e. how often the innermost include was inlined. */
    private fun leafCount(file: IsScriptFile) = Regex(Regex.escape(LEAF_LINE)).findAll(file.text).count()

    /**
     * Every file includes the next one twice, so 20 tiny files describe more than a million inlined copies. Both
     * variants of the effective script must stop at the limit, keep the remaining `#include` lines and — the
     * attributed one — name the directive of the main file that is affected.
     */
    fun testDoublingIncludesStopAtTheLimit() {
        script("d0.iss", "$LEAF_LINE\n")
        for (i in 1..20) script("d$i.iss", "#include \"d${i - 1}.iss\"\n#include \"d${i - 1}.iss\"\n")
        val main = script("main.iss", "[Setup]\nAppName=x\n#include \"d20.iss\"\n")

        val effective = main.toEffectiveScript()
        assertTrue("some copies must be inlined", leafCount(effective) > 0)
        assertTrue("the limit must hold", leafCount(effective) <= IsIncludeLimits.MAX_INCLUDES)
        assertTrue("left-out includes must stay in the text", effective.text.contains("#include"))

        val attributed = main.toAttributedEffectiveScript()!!
        assertTrue("the limit must hold", leafCount(attributed.file) <= IsIncludeLimits.MAX_INCLUDES)
        assertEquals("the include of the main file must be named", 1, attributed.limitedIncludes.size)
    }

    /**
     * A chain of includes is followed down to the maximum nesting depth: the file on the last accepted level is
     * inlined, the one below it is not.
     */
    fun testNestingDepthIsLimited() {
        val tooDeep = IsIncludeLimits.MAX_DEPTH + 1
        script("n$tooDeep.iss", "; level $tooDeep.\n")
        for (i in 1..IsIncludeLimits.MAX_DEPTH) script("n$i.iss", "; level $i.\n#include \"n${i + 1}.iss\"\n")
        val main = script("main.iss", "#include \"n1.iss\"\n[Setup]\nAppName=x\n")

        val text = main.toEffectiveScript().text
        assertTrue("the last accepted level must be inlined", text.contains("; level ${IsIncludeLimits.MAX_DEPTH}."))
        assertFalse("a deeper level must be left out", text.contains("; level $tooDeep."))
        assertTrue("its #include must stay in the text", text.contains("#include \"n$tooDeep.iss\""))
    }

    /** A single file above the size limit is not read; the script around it is still resolved. */
    fun testTooLargeFileIsNotInlined() {
        myFixture.addFileToProject("large.txt", "; x\n".repeat((IsIncludeLimits.MAX_SIZE / 4).toInt() + 1))
        script("part.iss", "[Files]\nSource: \"a\"; DestDir: \"{app}\"\n")
        val main = script("main.iss", "[Setup]\nAppName=x\n#include \"large.txt\"\n#include \"part.iss\"\n")

        val effective = main.toEffectiveScript()
        assertTrue("the #include must stay in the text", effective.text.contains("#include \"large.txt\""))
        assertTrue("other includes must still be inlined", "files" in sectionNames(effective))
        assertEquals(1, main.toAttributedEffectiveScript()!!.limitedIncludes.size)
    }

    /** A script within the limits is complete, also when it includes the same file twice. */
    fun testOrdinaryScriptIsNotLimited() {
        script("part.iss", "$LEAF_LINE\n")
        val main = script("main.iss", "[Setup]\nAppName=x\n#include \"part.iss\"\n#include \"part.iss\"\n")

        assertEquals(2, leafCount(main.toEffectiveScript()))
        assertTrue(main.toAttributedEffectiveScript()!!.limitedIncludes.isEmpty())
    }

    private companion object {
        /** Content of the innermost file in the limit tests. */
        const val LEAF_LINE = "; leaf"
    }
}
