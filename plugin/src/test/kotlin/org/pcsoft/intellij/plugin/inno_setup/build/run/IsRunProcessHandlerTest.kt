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

package org.pcsoft.intellij.plugin.inno_setup.build.run

import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.process.ProcessListener
import com.intellij.openapi.util.Key
import com.intellij.testFramework.replaceService
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.services.IsProjectTrustService
import org.pcsoft.intellij.plugin.inno_setup.resources.PluginBundle
import org.pcsoft.intellij.plugin.inno_setup.test.IsTimedBasePlatformTestCase

/** Tests the parts of [IsRunProcessHandler] that do not need a real ISCC process. */
class IsRunProcessHandlerTest : IsTimedBasePlatformTestCase() {

    /** Replaces the trust state of the IDE, which always reports "trusted" in tests, for the running test. */
    private fun setTrusted(trusted: Boolean) {
        val service = object : IsProjectTrustService {
            override fun isTrusted(): Boolean = trusted
        }
        project.replaceService(IsProjectTrustService::class.java, service, testRootDisposable)
    }

    /** In an untrusted project the run ends right away with exit code 1 and only prints the reason. */
    fun testUntrustedProjectIsNotRun() {
        setTrusted(false)
        val config = IsRunConfiguration(project, IsRunConfigurationType().configurationFactories.first(), "test")
        config.scriptPath = "setup.iss"

        val output = StringBuffer()
        val handler = IsRunProcessHandler(project, config)
        handler.addProcessListener(object : ProcessListener {
            override fun onTextAvailable(event: ProcessEvent, outputType: Key<*>) {
                output.append(event.text)
            }
        })
        handler.startNotify()

        assertTrue("the run must end on its own", handler.waitFor(10_000))
        assertEquals(1, handler.exitCode)
        assertEquals(PluginBundle.message("build.untrusted"), output.toString().trim())
    }
}
