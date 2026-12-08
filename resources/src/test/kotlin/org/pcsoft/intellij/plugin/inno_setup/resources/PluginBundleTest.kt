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

package org.pcsoft.intellij.plugin.inno_setup.resources

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.util.Properties

/**
 * Developer tests for [PluginBundle] and the message files shipped with it.
 */
class PluginBundleTest : BasePlatformTestCase() {

    /**
     * Use case: code asks for a plain UI text. The bundle must be found in the `:resources` module and the
     * key must resolve to its text instead of the `!key!` placeholder for unknown keys.
     */
    fun testMessageResolvesKey() {
        assertEquals("Inno Setup", PluginBundle.message("settings.inno_setup.display_name"))
    }

    /**
     * Use case: a message with a placeholder, such as the error for a missing script file. The parameter
     * must be substituted into the text.
     */
    fun testMessageSubstitutesParameters() {
        val message = PluginBundle.message("run.config.error.script_missing", "setup.iss")

        assertTrue(message, message.contains("setup.iss"))
        assertFalse(message, message.contains("{0}"))
    }

    /**
     * Use case: the IDE runs with a localized language pack. Every translation must declare exactly the keys
     * of the default bundle, so that no text falls back to English and no obsolete key remains.
     */
    fun testTranslationsDeclareTheKeysOfTheDefaultBundle() {
        val defaultKeys = keysOf("")

        assertFalse(defaultKeys.isEmpty())
        for (suffix in listOf("_ja", "_ko", "_zh_CN")) {
            assertEquals("Keys of PluginBundle$suffix", defaultKeys, keysOf(suffix))
        }
    }

    private fun keysOf(suffix: String): Set<String> {
        val path = "/messages/PluginBundle$suffix.properties"
        val stream = PluginBundle::class.java.getResourceAsStream(path) ?: error("$path not found")
        return stream.reader(Charsets.UTF_8).use { reader -> Properties().apply { load(reader) }.stringPropertyNames() }
    }
}
