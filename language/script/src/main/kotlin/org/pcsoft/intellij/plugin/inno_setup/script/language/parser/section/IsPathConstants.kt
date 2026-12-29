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

package org.pcsoft.intellij.plugin.inno_setup.script.language.parser.section

/** Text level handling of the `{…}` constants inside a path value. */
internal object IsPathConstants {

    /**
     * [path] without its `{…}` constants and ISPP emissions. A constant reaches from a `{` to the next `}`; a `{` that is
     * never closed is ordinary text. Runs in linear time even for a value that consists of opening braces only.
     */
    fun strip(path: String): String = buildString(path.length) {
        var position = 0
        while (true) {
            val open = path.indexOf('{', position)
            val close = if (open < 0) -1 else path.indexOf('}', open + 1)
            if (close < 0) break
            append(path, position, open)
            position = close + 1
        }
        append(path, position, path.length)
    }
}
