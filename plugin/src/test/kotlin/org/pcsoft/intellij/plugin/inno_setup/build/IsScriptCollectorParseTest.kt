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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.pcsoft.intellij.plugin.inno_setup.script.build.IsScriptCollector

/**
 * Tests the pure `#include` extraction of [IsScriptCollector].
 */
class IsScriptCollectorParseTest {

    @Test
    fun `quoted include is extracted`() {
        assertEquals(listOf("common.iss"), IsScriptCollector.parseIncludes("""#include "common.iss" """))
    }

    @Test
    fun `angle bracket include is extracted`() {
        assertEquals(listOf("shared\\base.iss"), IsScriptCollector.parseIncludes("#include <shared\\base.iss>"))
    }

    @Test
    fun `unquoted include is extracted`() {
        assertEquals(listOf("fragment.iss"), IsScriptCollector.parseIncludes("#include fragment.iss"))
    }

    @Test
    fun `spacing variants and multiple includes`() {
        val text = """
            [Setup]
            #  include "a.iss"
            ; comment
            #include "b.iss"
        """.trimIndent()
        assertEquals(listOf("a.iss", "b.iss"), IsScriptCollector.parseIncludes(text))
    }

    @Test
    fun `no includes returns empty`() {
        assertTrue(IsScriptCollector.parseIncludes("[Setup]\nAppName=x").isEmpty())
    }

    /**
     * An `#include` is found anywhere in a line, several times if need be. A path without its closing quote or bracket is
     * taken up to the next space, and one that is empty counts as unquoted text.
     */
    @Test
    fun `unusual includes are extracted`() {
        assertEquals(listOf("a.iss", "b.iss"), IsScriptCollector.parseIncludes("x #INCLUDE \"a.iss\" #include\t<b.iss>"))
        assertEquals(listOf("\"a.iss"), IsScriptCollector.parseIncludes("#include \"a.iss"))
        assertEquals(listOf("<a", "b"), IsScriptCollector.parseIncludes("#include <a #include b"))
        assertEquals(listOf("\"\""), IsScriptCollector.parseIncludes("#include \"\""))
        assertEquals(emptyList<String>(), IsScriptCollector.parseIncludes("#include\n# includes x\n#include   "))
    }

    /** Directive and path belong on one line, so a quote on a later line does not close the path. */
    @Test
    fun `path ends with its line`() {
        assertEquals(
            listOf("\"a.iss", "b.iss"), IsScriptCollector.parseIncludes("#include \"a.iss\r\n#include \"b.iss\"\r\n")
        )
    }

    /** Large files made of incomplete directives only must not take longer than ordinary ones of that size. */
    @Test(timeout = 30_000)
    fun `large files of incomplete includes are searched quickly`() {
        val count = 200_000
        assertEquals(count / 2, IsScriptCollector.parseIncludes("#include <".repeat(count)).size)
        assertEquals(count / 2, IsScriptCollector.parseIncludes("#include \"" + "#include ".repeat(count)).size)
        assertTrue(IsScriptCollector.parseIncludes("#".repeat(count) + " ".repeat(count)).isEmpty())
    }
}
