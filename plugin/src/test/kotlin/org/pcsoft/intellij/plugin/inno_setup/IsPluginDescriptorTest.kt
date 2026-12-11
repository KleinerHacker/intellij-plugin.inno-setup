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

package org.pcsoft.intellij.plugin.inno_setup

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Developer tests for the plugin descriptor `META-INF/plugin.xml`.
 */
class IsPluginDescriptorTest : BasePlatformTestCase() {

    /**
     * Use case: a user installs, updates or uninstalls the plugin. The plugin is dynamic, so the IDE applies the
     * change without a restart; the descriptor therefore MUST NOT carry the `require-restart` attribute, which would
     * force a restart on every update.
     */
    fun testPluginDoesNotRequireRestart() {
        assertFalse(descriptorRoot().hasAttribute("require-restart"))
    }

    private fun descriptorRoot(): Element {
        // The platform ships descriptors of the same name, so the one of this plugin is selected by its id.
        val descriptor = javaClass.classLoader.getResources("META-INF/plugin.xml").asSequence()
            .map { it.readText() }
            .first { it.contains("<id>org.pcsoft.ij.plugin.inno-setup</id>") }
        return DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(descriptor.byteInputStream())
            .documentElement
    }
}
