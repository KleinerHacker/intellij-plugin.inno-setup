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

package org.pcsoft.intellij.plugin.inno_setup.language.feature.version

import org.pcsoft.intellij.plugin.inno_setup.test.IsTimedBasePlatformTestCase

/** Tests how [IsPreprocessorVersionSupport.findUsages] tells calls from variables. */
class IsPreprocessorVersionSupportTest : IsTimedBasePlatformTestCase() {

    private fun names(expression: String) = IsPreprocessorVersionSupport.findUsages(expression).map { it.name }

    /**
     * `Format` is a versioned function and `SysPath` a versioned variable. A name counts as a call only when an opening
     * parenthesis follows, whether directly or after white space; at the end of the text nothing follows at all.
     */
    fun testDistinguishesCallsFromVariables() {
        assertEquals(listOf("Format"), names("Format(1)"))
        assertEquals(listOf("Format"), names("Format \t (1)"))
        assertEquals(emptyList<String>(), names("Format"))
        assertEquals(listOf("SysPath"), names("1 + SysPath"))
        assertEquals(emptyList<String>(), names("SysPath (1)"))
    }

    /**
     * A single long line used to be copied once per name, which takes quadratic time. 200,000 names must be handled in a
     * few seconds, and the versioned variable at the very end must still be found.
     */
    fun testManyNamesAreHandledQuickly() {
        val start = System.nanoTime()
        assertEquals(listOf("SysPath"), names("a ".repeat(200_000) + "SysPath"))
        val seconds = (System.nanoTime() - start) / 1_000_000_000
        assertTrue("took $seconds s", seconds < 20)
    }
}
