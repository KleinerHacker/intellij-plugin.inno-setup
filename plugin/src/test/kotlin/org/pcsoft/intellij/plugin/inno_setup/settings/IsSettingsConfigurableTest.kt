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

package org.pcsoft.intellij.plugin.inno_setup.settings

import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.openapi.util.io.FileUtil
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.ui.components.JBLabel
import org.pcsoft.intellij.plugin.inno_setup.script.settings.IsSettingsService
import org.pcsoft.intellij.plugin.inno_setup.test.IsTimedBasePlatformTestCase
import java.io.File

/**
 * Tests the installation page [IsSettingsConfigurable], which looks for the compiler in the background and shows the
 * result later.
 */
class IsSettingsConfigurableTest : IsTimedBasePlatformTestCase() {

    private lateinit var configurable: IsSettingsConfigurable
    private lateinit var directory: File
    private var previousPath: String? = null
    private var previousVersion: String? = null

    private val state get() = IsSettingsService.getInstance().state

    override fun setUp() {
        super.setUp()
        previousPath = state.installationPath
        previousVersion = state.minInnoVersion
        directory = FileUtil.createTempDirectory("inno-installation", null)
        configurable = IsSettingsConfigurable()
        configurable.createComponent()
    }

    override fun tearDown() {
        try {
            configurable.disposeUIResources()
            state.installationPath = previousPath
            state.minInnoVersion = previousVersion
            FileUtil.delete(directory)
        } finally {
            super.tearDown()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> field(name: String): T {
        val f = IsSettingsConfigurable::class.java.getDeclaredField(name).apply { isAccessible = true }
        return f.get(configurable) as T
    }

    private val path get() = field<TextFieldWithBrowseButton>("pathField")
    private val validation get() = field<JBLabel>("validationLabel")
    private val combo get() = field<ComboBox<String>>("minVersionCombo")

    /** Processes events until the running detection has delivered its result, which unlocks the version list. */
    private fun waitForDetection() {
        val deadline = System.currentTimeMillis() + 10_000
        while (!combo.isEnabled) {
            assertTrue("the detection did not finish", System.currentTimeMillis() < deadline)
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue()
            Thread.sleep(10)
        }
    }

    /**
     * A directory without compiler is reported once the background check is done. Changing the path to a directory
     * that has one removes the message again.
     */
    fun testMissingCompilerIsReported() {
        path.text = directory.path
        waitForDetection()
        assertTrue("the message must be visible", validation.isVisible)
        assertTrue(validation.text.contains("ISCC.exe"))

        val installation = File(directory, "installed").apply { assertTrue(mkdir()) }
        assertTrue(File(installation, "ISCC.exe").createNewFile())
        path.text = installation.path
        waitForDetection()
        assertFalse("the message must be gone", validation.isVisible)
    }

    /**
     * While the detection runs, the version list is not filled yet. The page must neither look modified nor lose the
     * saved minimum version when it is applied in that moment.
     */
    fun testSavedVersionSurvivesTheDetection() {
        state.installationPath = directory.path
        state.minInnoVersion = "6.3"
        configurable.reset()
        assertFalse("the page must not be modified during the detection", configurable.isModified)
        configurable.apply()
        assertEquals("6.3", state.minInnoVersion)

        waitForDetection()
        assertEquals("6.3", combo.selectedItem)
        assertFalse("the page must not be modified after the detection", configurable.isModified)
    }

    /** Without an installation directory nothing is searched; the page offers all versions right away. */
    fun testEmptyPathNeedsNoDetection() {
        state.installationPath = null
        state.minInnoVersion = "7.0"
        configurable.reset()
        assertTrue("the version list must not be locked", combo.isEnabled)
        assertEquals("7.0", combo.selectedItem)
        assertFalse("nothing is missing without a path", validation.isVisible)
    }

    /** A result that arrives after the dialog was closed is dropped without an error. */
    fun testResultAfterClosingIsIgnored() {
        path.text = directory.path
        configurable.disposeUIResources()
        repeat(20) {
            Thread.sleep(10)
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue()
        }
        assertNull("the closed page must stay released", field<Any?>("pathField"))
    }
}
