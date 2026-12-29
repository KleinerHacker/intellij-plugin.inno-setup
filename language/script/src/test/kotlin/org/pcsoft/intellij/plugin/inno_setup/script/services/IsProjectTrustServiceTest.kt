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

package org.pcsoft.intellij.plugin.inno_setup.script.services

import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.replaceService
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.services.IsProjectTrustListener
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.services.IsProjectTrustService
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.services.IsProjectTrustServiceImpl
import org.pcsoft.intellij.plugin.inno_setup.script.language.file_type.IsScriptFileType
import org.pcsoft.intellij.plugin.inno_setup.script.test.IsTimedBasePlatformTestCase

/** Tests the wiring of [IsProjectTrustService] and the reaction to a project becoming trusted. */
class IsProjectTrustServiceTest : IsTimedBasePlatformTestCase() {

    /** Replaces the trust state of the IDE, which always reports "trusted" in tests, for the running test. */
    private fun setTrusted(trusted: Boolean) {
        val service = object : IsProjectTrustService {
            override fun isTrusted(): Boolean = trusted
        }
        project.replaceService(IsProjectTrustService::class.java, service, testRootDisposable)
    }

    /** The service is registered by the preprocessor module and delegates to the IDE, which trusts test projects. */
    fun testRegisteredServiceReadsTheIdeState() {
        val service = IsProjectTrustService.getInstance(project)
        assertTrue(service is IsProjectTrustServiceImpl)
        assertTrue(service.isTrusted())
    }

    /** Caches depend on the modification count, so it has to differ between the two trust states. */
    fun testModificationCountFollowsTheTrustState() {
        setTrusted(false)
        val untrusted = IsProjectTrustService.getInstance(project).modificationCount
        setTrusted(true)
        assertFalse(untrusted == IsProjectTrustService.getInstance(project).modificationCount)
    }

    /**
     * Trusting the project afterwards re-evaluates an open, unmodified script: the skipped network path is looked
     * up from then on and reported as missing instead of as "not checked".
     */
    fun testTrustingTheProjectRefreshesTheEditor() {
        setTrusted(false)
        myFixture.configureByText(IsScriptFileType.INSTANCE, "#include \"//localhost/no-such-share/a.iss\"\n")
        assertTrue(descriptions().any { it.startsWith("Not checked because") })

        setTrusted(true)
        IsProjectTrustListener().onProjectTrusted(project)
        PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue()

        val after = descriptions()
        assertTrue(after.any { it.startsWith("Included file not found") })
        assertFalse(after.any { it.startsWith("Not checked because") })
    }

    private fun descriptions(): List<String> = myFixture.doHighlighting().mapNotNull { it.description }
}
