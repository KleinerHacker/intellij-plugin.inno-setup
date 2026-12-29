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

import com.intellij.openapi.components.*
import com.intellij.openapi.project.Project

/**
 * Remembers which scripts are already built. Stored in the workspace file, which stays on this computer: in a file that
 * is shared with the project, a foreign project could claim that an installer it brings along is up to date, and a run
 * would launch it without compiling the script.
 */
@State(name = "IssBuildHashes", storages = [Storage(StoragePathMacros.WORKSPACE_FILE)])
@Service(Service.Level.PROJECT)
class IsBuildHashService : SimplePersistentStateComponent<IsBuildHashState>(IsBuildHashState()) {

    companion object {
        /**
         * Returns the build-hash service for [project].
         */
        @JvmStatic
        fun getInstance(project: Project): IsBuildHashService = project.service()
    }
}
