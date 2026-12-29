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

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.ide.trustedProjects.TrustedProjectsListener
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project

/**
 * Re-runs the editor analysis when the trust state of a project changes, so paths that were skipped in Safe Mode are
 * resolved — or no longer accessed after the trust was withdrawn — without the file having to be edited. The cached
 * results themselves are invalidated through [IsProjectTrustService], which they list as a dependency.
 */
class IsProjectTrustListener : TrustedProjectsListener {

    override fun onProjectTrusted(project: Project) = restartAnalysis(project)

    override fun onProjectUntrusted(project: Project) = restartAnalysis(project)

    private fun restartAnalysis(project: Project) {
        ApplicationManager.getApplication().invokeLater {
            if (project.isDisposed) return@invokeLater
            DaemonCodeAnalyzer.getInstance(project).restart(RESTART_REASON)
        }
    }

    private companion object {
        /** Diagnostic reason shown in the daemon's restart log. */
        const val RESTART_REASON = "Project trust state changed"
    }
}
