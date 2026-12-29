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

package org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.parser.expression

import org.junit.Assert.*
import org.junit.Test

/** Verifies that [IsPreprocessorNameIndex] finds the declaration in effect at a position. */
class IsPreprocessorNameIndexTest {

    private val items = listOf("B" to 5, "a" to 30, "A" to 10, "A" to 20)

    private fun index(ignoreCase: Boolean = true) =
        IsPreprocessorNameIndex(items, ignoreCase, name = { it.first }, order = { it.second })

    /** A name declared several times has a different declaration before, between and after its lines. */
    @Test
    fun `nearest preceding declaration is found`() {
        val index = index()
        assertNull(index.lastBefore("A", 10))
        assertEquals(10, index.lastBefore("A", 11)?.second)
        assertEquals(10, index.lastBefore("A", 20)?.second)
        assertEquals(20, index.lastBefore("A", 30)?.second)
        assertEquals(30, index.lastBefore("A", Int.MAX_VALUE)?.second)
    }

    /** The order of the items passed in does not matter for the first and the last declaration. */
    @Test
    fun `first and last declaration are found`() {
        assertEquals(10, index().first("a")?.second)
        assertEquals(30, index().last("a")?.second)
    }

    /** A name that is never declared has no declaration at any position. */
    @Test
    fun `unknown name is not found`() {
        val index = index()
        assertFalse("C" in index)
        assertNull(index.first("C"))
        assertNull(index.last("C"))
        assertNull(index.lastBefore("C", 100))
    }

    /** With case-sensitive names `a` and `A` are two different symbols. */
    @Test
    fun `case can be respected`() {
        val index = index(ignoreCase = false)
        assertEquals(20, index.last("A")?.second)
        assertEquals(30, index.last("a")?.second)
        assertFalse("b" in index)
    }
}
