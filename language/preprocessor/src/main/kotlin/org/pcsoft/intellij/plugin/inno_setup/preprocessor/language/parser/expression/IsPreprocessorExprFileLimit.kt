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

package org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.parser.expression

import java.util.concurrent.atomic.AtomicLong

/**
 * Bounds the effort spent on all expressions of one file together. [IsPreprocessorExprBudget] limits a single expression,
 * but a file may contain any number of them.
 *
 * Once a limit is reached it stays reached, so everything computed afterwards counts as not computable. Thread-safe,
 * because several highlighting threads work on the same file.
 *
 * @param maxWork highest number of characters processed for the file, see [charge].
 * @param maxStored highest number of characters of all computed strings kept for the file, see [store].
 */
class IsPreprocessorExprFileLimit(
    private val maxWork: Long = MAX_WORK,
    private val maxStored: Long = MAX_STORED,
) {

    private val work = AtomicLong()
    private val stored = AtomicLong()

    /** Accounts for processing [characters]; `false` when the file has used up its share. */
    fun charge(characters: Int): Boolean = work.addAndGet(characters.toLong()) <= maxWork

    /** Accounts for keeping a string of [characters] in memory; `false` when it must not be kept. */
    fun store(characters: Int): Boolean = stored.addAndGet(characters.toLong()) <= maxStored

    companion object {
        /** Highest number of characters processed for one file. */
        const val MAX_WORK: Long = 100_000_000

        /** Highest number of characters of all computed strings of one file. */
        const val MAX_STORED: Long = 16_000_000
    }
}
