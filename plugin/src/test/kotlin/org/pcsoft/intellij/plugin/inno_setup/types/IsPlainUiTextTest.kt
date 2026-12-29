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

package org.pcsoft.intellij.plugin.inno_setup.types

import org.junit.Assert.assertEquals
import org.junit.Test

/** Tests that [IsPlainUiText] removes every HTML tag from project-controlled text and nothing else. */
class IsPlainUiTextTest {

    /**
     * A build configuration named like an HTML document must not be rendered as one: Swing switches to HTML on the
     * leading `<html>` and would load the image. Afterwards the text may not contain a single angle bracket.
     */
    @Test
    fun `html becomes plain text`() {
        assertEquals("‹html›‹img src='x'›", IsPlainUiText.of("<html><img src='x'>"))
    }

    /** Ordinary names and paths, including umlauts, ampersands and backslashes, must be shown unchanged. */
    @Test
    fun `ordinary text stays unchanged`() {
        listOf("Debug", "Größe & Co.", "C:\\Setup\\main.iss", "").forEach { assertEquals(it, IsPlainUiText.of(it)) }
    }
}
