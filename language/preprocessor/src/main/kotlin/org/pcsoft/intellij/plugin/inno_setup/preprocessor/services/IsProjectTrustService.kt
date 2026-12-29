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

package org.pcsoft.intellij.plugin.inno_setup.preprocessor.services

import com.intellij.openapi.project.Project
import com.intellij.openapi.util.ModificationTracker

/**
 * Tells whether the user trusts a project, i.e. the answer given to the IDE's own "Trust and Open Project?"
 * question. The plugin never asks on its own; it only reads the state the IDE already keeps.
 *
 * An untrusted project (Safe Mode) must not make the IDE start programs or contact foreign servers merely because
 * one of its files says so. Every such place consults this service first.
 *
 * The service doubles as a [ModificationTracker], so cached analysis results that depend on the trust state can
 * list it as a dependency and are recomputed once the project becomes trusted.
 */
interface IsProjectTrustService : ModificationTracker {

    /** Whether the project is trusted by the user. */
    fun isTrusted(): Boolean

    /** Derived from the trust state itself, so it changes exactly when [isTrusted] does. */
    override fun getModificationCount(): Long = if (isTrusted()) 1L else 0L

    companion object {

        /** Returns the trust service of [project]. */
        fun getInstance(project: Project): IsProjectTrustService =
            project.getService(IsProjectTrustService::class.java)
    }
}
