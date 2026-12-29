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

import org.junit.Assert.assertEquals
import org.junit.Test

/** Tests that [IsPathConstants.strip] removes exactly the `{…}` constants of a path value, in linear time. */
class IsPathConstantsTest {

    /**
     * Covers the shapes a path value can take: no constant, constants at any position, a constant with a character that is
     * invalid in paths, an escaped brace and braces without a counterpart, which stay ordinary text.
     */
    @Test
    fun `removes constants and keeps everything else`() {
        mapOf(
            "" to "",
            "C:\\App" to "C:\\App",
            "{app}\\bin" to "\\bin",
            "a{x}b{y}c" to "abc",
            "{code:Foo|bar}" to "",
            "{{literal}" to "",
            "a{}b" to "ab",
            "a}b" to "a}b",
            "{app}\\a{b" to "\\a{b",
        ).forEach { (path, expected) -> assertEquals(path, expected, IsPathConstants.strip(path)) }
    }

    /**
     * A value of one million opening braces made the previous pattern search the whole rest of the text for every single
     * brace, which blocked the editor for minutes. The timeout is far above the linear run time.
     */
    @Test(timeout = 20_000)
    fun `many unclosed braces are handled quickly`() {
        val path = "{".repeat(1_000_000)
        assertEquals(path, IsPathConstants.strip(path))
    }
}
