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

/**
 * Bounds the effort of resolving one expression through other `#define`s and macros. Every reference costs one step;
 * without a bound a few dozen lines of the form `#define B A + A` need 2^n of them.
 *
 * The outermost [step] starts a new expression and therefore resets the count. Not thread-safe, like the resolvers
 * using it.
 */
class IsPreprocessorExprBudget {

    private var steps = 0
    private var depth = 0
    private var levels = 0

    /** Runs [action] as one step, or returns [whenExhausted] when [MAX_STEPS] or [MAX_DEPTH] is reached. */
    fun <T> step(whenExhausted: T, action: () -> T): T {
        if (depth == 0) steps = 0
        if (depth >= MAX_DEPTH || steps >= MAX_STEPS) return whenExhausted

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
        if (levels + expressionDepth > MAX_LEVELS) return whenExhausted

        levels += expressionDepth
        return try {
            action()
        } finally {
            levels -= expressionDepth
        }
    }

    companion object {
        /** Highest number of steps for one expression. */
        const val MAX_STEPS: Int = 10_000

        /** Longest chain of `#define`s and macros referring to each other. */
        const val MAX_DEPTH: Int = 200

        /** Highest number of nested levels of all expressions referring to each other, taken together. */
        const val MAX_LEVELS: Int = 600
    }
}
