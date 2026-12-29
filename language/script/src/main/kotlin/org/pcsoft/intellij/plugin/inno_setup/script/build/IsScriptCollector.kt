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

package org.pcsoft.intellij.plugin.inno_setup.script.build

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectRootManager
import com.intellij.openapi.util.Computable
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.feature.include.IsIncludePaths
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.services.IsProjectTrustService
import java.io.File

/**
 * Finds the `.iss` scripts in a project that should be compiled on build: the **top-level** scripts,
 * i.e. those not pulled in via `#include` from another `.iss`. Include fragments would fail to
 * compile standalone, so they are excluded.
 *
 * The `#include` extraction ([parseIncludes]) is a pure helper for unit testing.
 */
class IsScriptCollector(private val project: Project) {

    /**
     * Returns every `.iss` file indexed in the project.
     */
    fun allScripts(): List<VirtualFile> =
        ApplicationManager.getApplication().runReadAction(Computable {
            FilenameIndex.getAllFilesByExt(project, "iss", GlobalSearchScope.projectScope(project)).toList()
        })

    /**
     * Returns the top-level scripts (all scripts minus those included by another script).
     */
    fun collectTopLevel(): List<VirtualFile> {
        val included = includedPaths()
        return allScripts().filterNot { norm(it.path) in included }
    }

    /**
     * Returns whether [file] is pulled in via `#include` by any script in the project.
     */
    fun isIncludedByOther(file: VirtualFile): Boolean = norm(file.path) in includedPaths()

    /**
     * Canonical paths of every `.iss` referenced by a `#include` anywhere in the project. Network paths the plugin
     * must not access are left out, because canonicalising them would already contact the server.
     *
     * Reads every script, so the result is kept until a file, the content roots or the trust in the project change.
     */
    private fun includedPaths(): Set<String> {
        // The provider must not refer to this short-lived object, only to the project.
        val owner = project
        return CachedValuesManager.getManager(owner).getCachedValue(owner) {
            CachedValueProvider.Result.create(
                IsScriptCollector(owner).collectIncludedPaths(),
                VirtualFileManager.getInstance(),
                ProjectRootManager.getInstance(owner),
                DumbService.getInstance(owner).modificationTracker,
                IsProjectTrustService.getInstance(owner),
            )
        }
    }

    private fun collectIncludedPaths(): Set<String> {
        val result = HashSet<String>()
        for (script in allScripts()) {
            ProgressManager.checkCanceled()
            val baseDir = script.parent ?: continue
            val text = runCatching { VfsUtilCore.loadText(script) }.getOrNull() ?: continue
            for (raw in parseIncludes(text)) {
                if (IsIncludePaths.isBlocked(project, baseDir, raw)) continue
                result.add(resolveInclude(baseDir.path, raw))
            }
        }
        return result
    }

    private fun resolveInclude(baseDir: String, includePath: String): String {
        val file = File(includePath)
        val resolved = if (file.isAbsolute) file else File(baseDir, includePath)
        return norm(resolved.path)
    }

    private fun norm(path: String): String =
        runCatching { File(path).canonicalPath }.getOrDefault(File(path).absolutePath)

    companion object {
        private const val INCLUDE = "include"

        /**
         * Extracts the raw include paths from ISPP `#include` directives in [text]: `#include "file.iss"`,
         * `#include <file.iss>` and `#include file.iss`. Directive and path have to be on the same line.
         *
         * Looks at every character a fixed number of times, because the text may consist of incomplete directives only.
         */
        fun parseIncludes(text: String): List<String> = buildList {
            text.lineSequence().forEach { collectIncludes(it, this) }
        }

        private fun collectIncludes(line: String, paths: MutableList<String>) {
            // Once a closing delimiter is missing, it is missing for the rest of the line as well.
            var quoteMissing = false
            var bracketMissing = false
            var hash = line.indexOf('#')
            while (hash >= 0) {
                var end = hash + 1
                val start = pathStart(line, end)
                if (start != null) {
                    var close = -1
                    if (line[start] == '"' && !quoteMissing) {
                        close = line.indexOf('"', start + 1)
                        quoteMissing = close < 0
                    } else if (line[start] == '<' && !bracketMissing) {
                        close = line.indexOf('>', start + 1)
                        bracketMissing = close < 0
                    }
                    if (close > start + 1) {
                        paths += line.substring(start + 1, close)
                        end = close + 1
                    } else {
                        end = start
                        while (end < line.length && !isSpace(line[end])) end++
                        paths += line.substring(start, end)
                    }
                }
                hash = line.indexOf('#', end)
            }
        }

        /** Where the path of the directive begins whose `#` ends at [offset], or `null` when it is no `#include`. */
        private fun pathStart(line: String, offset: Int): Int? {
            val keyword = skipSpaces(line, offset)
            if (!line.startsWith(INCLUDE, keyword, ignoreCase = true)) return null
            val afterKeyword = keyword + INCLUDE.length
            return skipSpaces(line, afterKeyword).takeIf { it > afterKeyword && it < line.length }
        }

        private fun skipSpaces(line: String, offset: Int): Int {
            var i = offset
            while (i < line.length && isSpace(line[i])) i++
            return i
        }

        private fun isSpace(c: Char): Boolean = c == ' ' || c == '\t' || c == '\u000B' || c == '\u000C'
    }
}
