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
import java.awt.image.BufferedImage
import javax.swing.Icon

/**
 * Developer tests for [IsIcons] and the SVG files shipped with it.
 */
class IsIconsTest : BasePlatformTestCase() {

    /**
     * Use case: file types, structure view and `plugin.xml` refer to the SVG files by path. Every one of
     * them must be part of the `:resources` module.
     */
    fun testIconFilesArePresent() {
        for (name in listOf("script", "lang", "template", "section", "parameter", "directive")) {
            val path = "/icons/inno-setup-$name-icon.svg"
            assertNotNull(path, IsIcons::class.java.getResource(path))
        }
    }

    /**
     * Use case: any part of the plugin shows one of the shared icons. Every icon must be loadable and have
     * a visible size.
     */
    fun testIconsHaveASize() {
        val icons = listOf(
            IsIcons.ScriptFile, IsIcons.LanguageFile, IsIcons.TemplateFile, IsIcons.RunConfiguration,
            IsIcons.Section, IsIcons.ParameterEntry, IsIcons.DirectiveEntry,
            IsIcons.Constant, IsIcons.Variable, IsIcons.Function,
        )

        icons.forEach(::assertHasSize)
    }

    /**
     * Use case: the run configuration list paints the script icon with the scaled "run" badge. Painting the
     * layered icon must work.
     */
    fun testRunConfigurationIconCanBePainted() {
        val icon = IsIcons.RunConfiguration
        val image = BufferedImage(icon.iconWidth * 2, icon.iconHeight * 2, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            icon.paintIcon(null, graphics, 0, 0)
        } finally {
            graphics.dispose()
        }
    }

    /**
     * Use case: the completion of language codes shows the flag of a locale. The flag file must be found by
     * its code and yield a visible icon.
     */
    fun testFlagResolvesByCode() {
        assertNotNull(IsIcons::class.java.getResource("/icons/flags/czech.svg"))
        assertHasSize(IsIcons.flag("czech"))
    }

    private fun assertHasSize(icon: Icon) {
        assertTrue(icon.toString(), icon.iconWidth > 0 && icon.iconHeight > 0)
    }
}
