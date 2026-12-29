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

import com.intellij.openapi.components.State
import com.intellij.openapi.components.StoragePathMacros
import org.pcsoft.intellij.plugin.inno_setup.test.IsTimedBasePlatformTestCase

/** Tests where and how [IsBuildHashService] remembers the last builds. */
class IsBuildHashServiceTest : IsTimedBasePlatformTestCase() {

    /**
     * The hashes must only be stored in the workspace file. `inno-setup.xml` is shared with the project, so a foreign
     * project could otherwise declare an installer it brings along to be up to date.
     */
    fun testHashesAreStoredInTheWorkspaceFile() {
        val state = IsBuildHashService::class.java.getAnnotation(State::class.java)
        assertEquals(listOf(StoragePathMacros.WORKSPACE_FILE), state.storages.map { it.value })
    }

    /** A stored hash is found again through the service of the same project. */
    fun testHashIsRemembered() {
        val hashes = IsBuildHashService.getInstance(project).state.buildHashes
        try {
            hashes["key"] = "hash"
            assertEquals("hash", IsBuildHashService.getInstance(project).state.buildHashes["key"])
        } finally {
            hashes.remove("key")
        }
    }
}
