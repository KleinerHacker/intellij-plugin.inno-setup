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

package org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.feature.include

import java.util.*

/**
 * Recognises network (UNC) paths written in a script and decides whether the plugin may touch them.
 *
 * Merely checking whether `\\server\share\file` exists makes Windows connect to that server and present the
 * credentials of the current user. A script therefore must not be able to trigger such an access just by being
 * opened in a project the user does not trust.
 *
 * All decisions are purely textual: nothing here accesses the file system, and the result does not depend on the
 * operating system the IDE runs on.
 */
object IsNetworkPaths {

    /** Whether [path] starts with two separators, in any mixture of `\` and `/`. */
    fun isNetworkPath(path: String): Boolean =
        path.length >= 2 && isSeparator(path[0]) && isSeparator(path[1])

    /**
     * Whether [path] is a network path that does not stay on the server and share [baseDir] lives on. A project
     * that is itself opened from a share (or from `\\wsl.localhost\…`) thus keeps access to its own files.
     *
     * Device paths (`\\?\…`, `\\.\…`) and paths climbing above their share are always foreign.
     */
    fun isForeign(path: String, baseDir: String?): Boolean {
        if (!isNetworkPath(path)) return false
        val share = shareOf(path) ?: return true
        return baseDir == null || share != shareOf(baseDir)
    }

    /** Whether the plugin must leave [path] alone: a foreign network path in a project that is not [trusted]. */
    fun isBlocked(path: String, baseDir: String?, trusted: Boolean): Boolean =
        !trusted && isForeign(path, baseDir)

    /** The case-insensitive `server/share` prefix of a network [path], or `null` when there is no usable one. */
    private fun shareOf(path: String): String? {
        if (!isNetworkPath(path)) return null
        val segments = path.split('/', '\\').filter { it.isNotEmpty() }
        if (segments.size < 2) return null
        val (server, share) = segments
        if (server == "?" || isDotSegment(server) || isDotSegment(share)) return null

        var depth = 0
        for (segment in segments.drop(2)) {
            when (segment) {
                "." -> Unit
                ".." -> if (--depth < 0) return null
                else -> depth++
            }
        }
        return "$server/$share".lowercase(Locale.ROOT)
    }

    private fun isDotSegment(segment: String): Boolean = segment == "." || segment == ".."

    private fun isSeparator(char: Char): Boolean = char == '/' || char == '\\'
}
