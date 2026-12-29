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

import com.intellij.openapi.progress.EmptyProgressIndicator
import com.intellij.openapi.progress.ProcessCanceledException
import com.intellij.openapi.progress.ProgressManager
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.parser.expression.IsPreprocessorExprValue.IntValue
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.test.IsTimedBasePlatformTestCase
import org.pcsoft.intellij.plugin.inno_setup.resources.PluginBundle

/**
 * Tests the limits that keep the recursive expression engine from overflowing the call stack. A platform test because the
 * message of the limit comes from the resource bundle.
 */
class IsPreprocessorExprLimitsTest : IsTimedBasePlatformTestCase() {

    private val limitMessage
        get() = PluginBundle.message("annotation.expression.limit", IsPreprocessorExprParser.MAX_OPERATORS)

    private fun assertGivenUp(expression: String) {
        val result = IsPreprocessorExprParser.parse(expression)
        assertEquals(listOf(limitMessage), result.errors.map { it.message })
        assertTrue(result.ast is IsPreprocessorExprErrorNode)
    }

    private fun evaluate(expression: String) =
        IsPreprocessorExprEvaluator(expression).evaluate(IsPreprocessorExprParser.parse(expression).ast)

    /**
     * Every construct that nests is repeated far beyond the limit: brackets, calls, array indexes, unary operators and the
     * branches of the ternary operator. Each must end with exactly one error instead of a stack overflow, without any
     * follow-up error about the brackets that are left open.
     */
    fun testTooDeepNestingIsGivenUp() {
        val n = 100_000
        assertGivenUp("(".repeat(n) + "1" + ")".repeat(n))
        assertGivenUp("(".repeat(n))
        assertGivenUp("f(".repeat(n) + "1" + ")".repeat(n))
        assertGivenUp("a[".repeat(n) + "1" + "]".repeat(n))
        assertGivenUp("-".repeat(n) + "1")
        assertGivenUp("1 ? ".repeat(n) + "1" + " : 1".repeat(n))
        assertGivenUp("1 ? 1 : ".repeat(n) + "1")
    }

    /** Errors found before the limit is reached are dropped, so that the user sees the one that matters. */
    fun testEarlierErrorsAreReplaced() = assertGivenUp("(1 + ) + " + "(".repeat(1_000))

    /** Nesting no real script reaches, but below the limit, must still be computed. */
    fun testDeepNestingBelowTheLimitIsEvaluated() {
        assertEquals(IntValue(7), evaluate("(".repeat(150) + "7" + ")".repeat(150)))
        assertEquals(IntValue(7), evaluate("-".repeat(150) + "7"))
    }

    /**
     * A chain with the highest allowed number of operators is computed and typed; one operator more is given up. This is
     * what separates long but valid concatenations from input that is only meant to exhaust the IDE.
     */
    fun testOperatorChainIsLimited() {
        val longest = "1" + " + 1".repeat(IsPreprocessorExprParser.MAX_OPERATORS)
        assertEquals(IntValue(IsPreprocessorExprParser.MAX_OPERATORS + 1L), evaluate(longest))
        val inference = IsPreprocessorExprTypeInference()
        assertEquals(IsPreprocessorExprType.INT, inference.infer(IsPreprocessorExprParser.parse(longest).ast))
        assertEquals(emptyList<IsPreprocessorExprError>(), inference.errors)

        assertGivenUp("$longest + 1")
    }

    /** Processing a chain in a loop must keep the operators left associative and their operands in order. */
    fun testChainIsEvaluatedFromLeftToRight() {
        assertEquals(IntValue(5), evaluate("10 - 3 - 2"))
        assertEquals(IntValue(14), evaluate("2 + 3 * 4"))
        assertEquals(IntValue(8), evaluate("100 / 5 / 5 * 2"))
    }

    /**
     * Each single expression is within the limit, but every one refers to the previous one from its innermost bracket. The
     * levels add up on the call stack, so the last one must count as not computable, while an early one still has a value.
     */
    fun testNestingAcrossDefinesIsLimited() {
        val defines = (0..150).map {
            val inner = if (it == 0) "1" else "A${it - 1}"
            IsPreprocessorExprDefineInfo("A$it", "(".repeat(150) + inner + ")".repeat(150), it)
        }
        val values = IsPreprocessorExprValueResolver(defines)
        assertNull(values.valueOfReference("A150", 1_000))
        assertEquals(IntValue(1), values.valueOfReference("A2", 1_000))

        val types = IsPreprocessorExprTypeResolver(defines)
        assertEquals(IsPreprocessorExprType.ANY, types.typeOfReference("A150", 1_000))
        assertEquals(IsPreprocessorExprType.INT, IsPreprocessorExprTypeResolver(defines).typeOfReference("A2", 1_000))
    }

    /**
     * Default values of macro parameters can call further macros without any body being involved. Such a chain must be
     * limited as well; before, it was the one path past the step budget.
     */
    fun testChainOfDefaultValuesIsLimited() {
        val macros = (0..20_000).map {
            val default = if (it == 0) "1" else "M${it - 1}()"
            IsPreprocessorExprFunctionMacroInfo(
                "M$it", listOf(IsPreprocessorMacroParameter("x", defaultValue = default)), "x", it
            )
        }
        val resolver = IsPreprocessorExprTypeResolver(
            listOf(IsPreprocessorExprDefineInfo("Last", "M20000()", 30_000)), macros
        )
        assertEquals(IsPreprocessorExprType.ANY, resolver.typeOfReference("Last", 40_000))
    }

    /**
     * The IDE cancels highlighting as soon as the user types. Computing a value or a type has to stop then with the usual
     * exception, instead of ending with "not computable" or running on in the background.
     */
    fun testCancellationIsPassedOn() {
        val defines = listOf(IsPreprocessorExprDefineInfo("A", "1", 0))
        assertCancelled { IsPreprocessorExprValueResolver(defines).valueOfReference("A", 10) }
        assertCancelled { IsPreprocessorExprTypeResolver(defines).typeOfReference("A", 10) }
    }

    private fun assertCancelled(action: () -> Unit) {
        val indicator = EmptyProgressIndicator()
        var cancelled = false
        try {
            ProgressManager.getInstance().runProcess(Runnable {
                indicator.cancel()
                action()
            }, indicator)
        } catch (_: ProcessCanceledException) {
            cancelled = true
        }
        assertTrue("The cancellation must reach the caller", cancelled)
    }
}
