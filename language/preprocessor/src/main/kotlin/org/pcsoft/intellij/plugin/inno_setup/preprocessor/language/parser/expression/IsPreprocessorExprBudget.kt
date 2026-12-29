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

import com.intellij.openapi.progress.ProgressManager

/**
 * Bounds the effort of resolving one expression through other `#define`s and macros. Every reference costs one step;
 * without a bound a few dozen lines of the form `#define B A + A` need 2^n of them.
 *
 * The outermost [step] starts a new expression and therefore resets the count, while [fileLimit] keeps counting across
 * all expressions of the file. Not thread-safe, like the resolvers using it.
 *
 * @param fileLimit the limit shared by everything that works on the same file.
 */
class IsPreprocessorExprBudget(private val fileLimit: IsPreprocessorExprFileLimit = IsPreprocessorExprFileLimit()) {

    private var steps = 0
    private var depth = 0
    private var levels = 0
    private var gaveUp = false

    /**
     * Runs [action], which processes [characters] of source text, as one step. Returns [whenExhausted] when [MAX_STEPS],
     * [MAX_DEPTH] or the limit of the file is reached. Ends with the usual exception when the IDE cancels the work.
     */
    fun <T> step(characters: Int, whenExhausted: T, action: () -> T): T {
        ProgressManager.checkCanceled()
        if (depth == 0) steps = 0
        if (depth >= MAX_DEPTH || steps >= MAX_STEPS) return giveUp(whenExhausted)
        if (!charge(characters + STEP_COST)) return whenExhausted

        steps++
        depth++
        return try {
            action()
        } finally {
            depth--
        }
    }

    /**
     * Runs [action], which walks an expression nested [expressionDepth] levels deep, or returns [whenExhausted] when that
     * expression and those it is referenced from exceed [MAX_LEVELS] together. Keeps the call stack from overflowing.
     */
    fun <T> descend(expressionDepth: Int, whenExhausted: T, action: () -> T): T {
        if (levels + expressionDepth > MAX_LEVELS) return giveUp(whenExhausted)

        levels += expressionDepth
        return try {
            action()
        } finally {
            levels -= expressionDepth
        }
    }

    /** Accounts for processing [characters] outside of a [step]; `false` when the file has used up its share. */
    fun charge(characters: Int): Boolean {
        val accepted = fileLimit.charge(characters)
        if (!accepted) gaveUp = true
        return accepted
    }

    /** Marks the running computation as incomplete and returns [result], see [remember]. */
    fun <T> giveUp(result: T): T {
        gaveUp = true
        return result
    }

    /**
     * Runs [compute] and passes its result to [store], unless a limit was hit on the way. Such a result only holds for the
     * expression that ran into the limit; reached on a shorter path, the same `#define` may well be computable.
     */
    fun <T> remember(store: (T) -> Unit, compute: () -> T): T {
        val outerGaveUp = gaveUp
        gaveUp = false
        val result = compute()
        if (!gaveUp) store(result)
        gaveUp = gaveUp || outerGaveUp
        return result
    }

    companion object {
        /** Highest number of steps for one expression. */
        const val MAX_STEPS: Int = 10_000

        /** Longest chain of `#define`s and macros referring to each other. */
        const val MAX_DEPTH: Int = 200

        /** Highest number of nested levels of all expressions referring to each other, taken together. */
        const val MAX_LEVELS: Int = 600

        /** Characters charged for each step in addition to its text, because even the shortest expression costs time. */
        private const val STEP_COST = 50
    }
}
