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

import com.intellij.task.ModuleBuildTask
import com.intellij.task.ProjectTask
import com.intellij.testFramework.replaceService
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.services.IsProjectTrustService
import org.pcsoft.intellij.plugin.inno_setup.script.settings.IsSettingsService
import org.pcsoft.intellij.plugin.inno_setup.settings.IsBuildSettingsService
import org.pcsoft.intellij.plugin.inno_setup.test.IsTimedBasePlatformTestCase
import java.lang.reflect.Proxy

/** Tests when [IsBuildProjectTaskRunner] takes part in *Build Project*. */
class IsBuildProjectTaskRunnerTest : IsTimedBasePlatformTestCase() {

    private val runner = IsBuildProjectTaskRunner()
    private var previousPath: String? = null
    private var previousCompileOnBuild = false

    override fun setUp() {
        super.setUp()
        previousPath = IsSettingsService.getInstance().state.installationPath
        previousCompileOnBuild = IsBuildSettingsService.getInstance(project).state.compileOnBuild
        IsSettingsService.getInstance().state.installationPath = "C:\\InnoSetup"
        IsBuildSettingsService.getInstance(project).state.compileOnBuild = true
    }

    override fun tearDown() {
        try {
            IsSettingsService.getInstance().state.installationPath = previousPath
            IsBuildSettingsService.getInstance(project).state.compileOnBuild = previousCompileOnBuild
        } finally {
            super.tearDown()
        }
    }

    /** Replaces the trust state of the IDE, which always reports "trusted" in tests, for the running test. */
    private fun setTrusted(trusted: Boolean) {
        val service = object : IsProjectTrustService {
            override fun isTrusted(): Boolean = trusted
        }
        project.replaceService(IsProjectTrustService::class.java, service, testRootDisposable)
    }

    /** A module build task; the runner only looks at its type. */
    private fun moduleBuildTask(): ProjectTask = Proxy.newProxyInstance(
        ModuleBuildTask::class.java.classLoader, arrayOf(ModuleBuildTask::class.java)
    ) { _, _, _ -> null } as ProjectTask

    /** A trusted project with compilation on build and a configured installation is built as before. */
    fun testRunsForTrustedProject() {
        setTrusted(true)
        assertTrue(runner.canRun(project, moduleBuildTask(), null))
    }

    /** The otherwise identical, but untrusted project is left alone, so *Build Project* never starts ISCC. */
    fun testStaysOutForUntrustedProject() {
        setTrusted(false)
        assertFalse(runner.canRun(project, moduleBuildTask(), null))
    }
}
