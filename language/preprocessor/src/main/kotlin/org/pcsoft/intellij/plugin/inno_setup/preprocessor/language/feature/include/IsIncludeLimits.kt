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

import com.intellij.openapi.vfs.VirtualFile

/**
 * Upper bounds for everything the editor reads through `#include`. A few tiny files that include each other several
 * times expand to gigabytes, so the expansion has to stop at some point; the values are far beyond any real script.
 */
object IsIncludeLimits {

    /** Largest accepted size, in megabytes, of one included file and of a script with all its includes. */
    const val MAX_SIZE_MB: Int = 5

    /** [MAX_SIZE_MB] in bytes. */
    const val MAX_SIZE: Long = MAX_SIZE_MB * 1024L * 1024L

    /** Deepest accepted nesting of includes, counted from the script that is edited. */
    const val MAX_DEPTH: Int = 64

    /** Highest accepted number of inlined includes per script; a file included twice counts twice. */
    const val MAX_INCLUDES: Int = 1000

    /** Whether [file] on its own already exceeds [MAX_SIZE]. Only looks at the length, never at the content. */
    fun isTooLarge(file: VirtualFile): Boolean = !file.isDirectory && file.length > MAX_SIZE
}
