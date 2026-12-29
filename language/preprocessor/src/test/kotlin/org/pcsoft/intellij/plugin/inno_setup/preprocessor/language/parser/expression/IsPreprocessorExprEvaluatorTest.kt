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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.parser.expression.IsPreprocessorExprValue.IntValue
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.parser.expression.IsPreprocessorExprValue.StrValue

/** Verifies the static value computation of [IsPreprocessorExprEvaluator] and [IsPreprocessorExprValueResolver]. */
class IsPreprocessorExprEvaluatorTest {

    private fun eval(text: String, refs: Map<String, IsPreprocessorExprValue> = emptyMap()): IsPreprocessorExprValue? {
        val ast = IsPreprocessorExprParser.parse(text).ast
        return IsPreprocessorExprEvaluator(text, referenceValue = { refs[it] }).evaluate(ast)
    }

    @Test
    fun `integer literal`() = assertEquals(IntValue(42), eval("42"))

    @Test
    fun `arithmetic respects precedence`() = assertEquals(IntValue(14), eval("2 + 3 * 4"))

    @Test
    fun `parentheses change precedence`() = assertEquals(IntValue(20), eval("(2 + 3) * 4"))

    @Test
    fun `string concatenation`() = assertEquals(StrValue("abcd"), eval("\"ab\" + \"cd\""))

    @Test
    fun `doubled quotes unescape`() = assertEquals(StrValue("a\"b"), eval("\"a\"\"b\""))

    @Test
    fun `reference is substituted`() =
        assertEquals(IntValue(10), eval("x + 1", mapOf("x" to IntValue(9))))

    @Test
    fun `comparison yields 0 or 1`() {
        assertEquals(IntValue(1), eval("3 > 2"))
        assertEquals(IntValue(0), eval("3 < 2"))
    }

    @Test
    fun `string comparison is case-insensitive`() {
        assertEquals(IntValue(1), eval("\"test\" == \"TEST\""))
        assertEquals(IntValue(0), eval("\"test\" != \"Test\""))
        assertEquals(IntValue(1), eval("\"a\" < \"b\""))
        assertEquals(IntValue(1), eval("\"b\" >= \"B\""))
    }

    @Test
    fun `string comparison through a reference`() =
        assertEquals(IntValue(1), eval("demo == \"test\"", mapOf("demo" to StrValue("test"))))

    @Test
    fun `comparing a string with an int is not computable`() = assertNull(eval("\"a\" == 1"))

    @Test
    fun `unary minus`() = assertEquals(IntValue(-5), eval("-5"))

    @Test
    fun `division by zero is not computable`() = assertNull(eval("1 / 0"))

    @Test
    fun `function call is not computable`() = assertNull(eval("Len(\"x\")"))

    @Test
    fun `brace constant is not computable`() = assertNull(eval("{app}"))

    @Test
    fun `unresolved reference is not computable`() = assertNull(eval("y + 1"))

    @Test
    fun `mixing string and int is not computable`() = assertNull(eval("\"a\" + 1"))

    // ── value resolver (references between defines) ───────────────────────────

    @Test
    fun `value resolves transitively through defines`() {
        val r = IsPreprocessorExprValueResolver(
            listOf(
                IsPreprocessorExprDefineInfo("A", "10", 0),
                IsPreprocessorExprDefineInfo("B", "A + 5", 1),
            )
        )
        assertEquals(IntValue(15), r.evaluate("B", 2))
    }

    @Test
    fun `forward reference has no value`() {
        val r = IsPreprocessorExprValueResolver(listOf(IsPreprocessorExprDefineInfo("Later", "1", 1)))
        assertNull(r.valueOfReference("Later", beforeOrder = 0))
    }

    @Test
    fun `self reference terminates without value`() {
        val r = IsPreprocessorExprValueResolver(listOf(IsPreprocessorExprDefineInfo("P", "P + 1", 0)))
        assertNull(r.valueOfReference("P", beforeOrder = 5))
    }

    @Test
    fun `function macro call is evaluated by substituting the argument`() {
        // #define f(x) "a" + x  /  f("b") = "ab"
        val r = IsPreprocessorExprValueResolver(
            emptyList(),
            listOf(IsPreprocessorExprFunctionMacroInfo.ofNames("f", listOf("x"), "\"a\" + x", 0)),
        )
        assertEquals(StrValue("ab"), r.evaluate("f(\"b\")", 1))
    }

    @Test
    fun `value flows through references and a macro call`() {
        // #define demo "test" / #define lang "demo.isl" / #define anyany(x) lang + x
        // #define hello demo + anyany("y")  →  "test" + ("demo.isl" + "y") = "testdemo.isly"
        val r = IsPreprocessorExprValueResolver(
            listOf(
                IsPreprocessorExprDefineInfo("demo", "\"test\"", 0),
                IsPreprocessorExprDefineInfo("lang", "\"demo.isl\"", 1),
                IsPreprocessorExprDefineInfo("hello", "demo + anyany(\"y\")", 3),
            ),
            listOf(IsPreprocessorExprFunctionMacroInfo.ofNames("anyany", listOf("x"), "lang + x", 2)),
        )
        assertEquals(StrValue("testdemo.isly"), r.valueOfReference("hello", beforeOrder = 4))
    }

    @Test
    fun `macro call with a non-computable argument has no value`() {
        val r = IsPreprocessorExprValueResolver(
            emptyList(),
            listOf(IsPreprocessorExprFunctionMacroInfo.ofNames("f", listOf("x"), "\"a\" + x", 0)),
        )
        assertNull(r.evaluate("f(Unknown)", 1))
    }

    // ── limits ────────────────────────────────────────────────────────────────

    /**
     * A string may grow up to the limit by concatenation; one character more and the expression has no value. The
     * limit applies to a single literal as well.
     */
    @Test
    fun `strings beyond the limit are not computable`() {
        val longest = "x".repeat(IsPreprocessorExprEvaluator.MAX_STRING_LENGTH)
        assertEquals(StrValue(longest), eval("\"${longest.dropLast(1)}\" + \"x\""))
        assertNull(eval("\"$longest\" + \"x\""))
        assertNull(eval("\"${longest}x\""))
    }

    /**
     * Each `#define` doubles the string of the previous one, so 60 short lines describe a string of 2^60 characters.
     * The evaluation must give up instead of running out of memory, while the first links still have their value.
     */
    @Test(timeout = 30_000)
    fun `doubling strings end without a value`() {
        val r = IsPreprocessorExprValueResolver(doublingDefines("\"x\"", 60))
        assertEquals(StrValue("xxxx"), r.valueOfReference("A2", beforeOrder = 100))
        assertNull(r.valueOfReference("A60", beforeOrder = 100))
    }

    /**
     * With numbers the values stay small but the number of references doubles with every line. As each `#define` is computed
     * only once, even the last of them has its value.
     */
    @Test(timeout = 30_000)
    fun `doubling references are computed once per define`() {
        val r = IsPreprocessorExprValueResolver(doublingDefines("1", 60))
        assertEquals(IntValue(1L shl 60), r.valueOfReference("A60", beforeOrder = 100))
        assertEquals(IntValue(8), r.valueOfReference("A3", beforeOrder = 100))
    }

    /**
     * The value of a macro depends on its arguments and is therefore not remembered. Macros that call each other twice must
     * end after the maximum number of steps, and the resolver must stay usable for other expressions afterwards.
     */
    @Test(timeout = 30_000)
    fun `doubling macro calls end without a value`() {
        val macros = (0..60).map {
            val body = if (it == 0) "x" else "M${it - 1}(x) + M${it - 1}(x)"
            IsPreprocessorExprFunctionMacroInfo("M$it", listOf(IsPreprocessorMacroParameter("x")), body, it)
        }
        val r = IsPreprocessorExprValueResolver(emptyList(), macros)
        assertNull(r.evaluate("M60(1)", 100))
        assertEquals(IntValue(8), r.evaluate("M3(1)", 100))
    }

    /** A name defined again refers to its earlier value, so the later `#define` can build on the previous one. */
    @Test
    fun `redefinition uses the previous value`() {
        val r = IsPreprocessorExprValueResolver(
            listOf(IsPreprocessorExprDefineInfo("A", "1", 0), IsPreprocessorExprDefineInfo("a", "A + 1", 10))
        )
        assertEquals(IntValue(1), r.valueOfReference("A", beforeOrder = 10))
        assertEquals(IntValue(2), r.valueOfReference("A", beforeOrder = 11))
    }

    /**
     * A file with thousands of `#define`s, each referring to the one before it, asked for from top to bottom as the inlay
     * hints do. Every one must have its value, and searching for the names must not cost the square of their number.
     */
    @Test(timeout = 30_000)
    fun `thousands of chained defines are computed quickly`() {
        val count = 20_000
        val r = IsPreprocessorExprValueResolver(
            (0..count).map { IsPreprocessorExprDefineInfo("A$it", if (it == 0) "1" else "A${it - 1} + 1", it) }
        )
        for (i in 0..count) assertEquals(IntValue(i + 1L), r.valueOfReference("A$i", beforeOrder = i + 1))
    }

    /**
     * The strings kept for one file are limited in total. A string that no longer fits has no value, while the ones computed
     * before keep theirs and numbers are not affected.
     */
    @Test
    fun `strings beyond the limit of the file are not kept`() {
        val r = IsPreprocessorExprValueResolver(
            IsPreprocessorExprDeclarations(
                listOf(
                    IsPreprocessorExprDefineInfo("A", "\"123456\"", 0),
                    IsPreprocessorExprDefineInfo("B", "\"123456\"", 1),
                    IsPreprocessorExprDefineInfo("C", "7", 2),
                ),
                limit = IsPreprocessorExprFileLimit(maxStored = 10),
            )
        )
        assertEquals(StrValue("123456"), r.valueOfReference("A", beforeOrder = 10))
        assertNull(r.valueOfReference("B", beforeOrder = 10))
        assertEquals(StrValue("123456"), r.valueOfReference("A", beforeOrder = 10))
        assertEquals(IntValue(7), r.valueOfReference("C", beforeOrder = 10))
    }

    /**
     * Once a file has used up its share of work, nothing new is computed for it. Results found before are still available,
     * because looking them up costs nothing.
     */
    @Test
    fun `nothing is computed beyond the work limit of the file`() {
        val declarations = IsPreprocessorExprDeclarations(
            (0..100).map { IsPreprocessorExprDefineInfo("A$it", "$it", it) },
            limit = IsPreprocessorExprFileLimit(maxWork = 1_000),
        )
        assertEquals(IntValue(0), IsPreprocessorExprValueResolver(declarations).valueOfReference("A0", 1_000))
        val values = (1..100).map { IsPreprocessorExprValueResolver(declarations).valueOfReference("A$it", 1_000) }
        assertNull(values.last())
        assertEquals(IntValue(0), IsPreprocessorExprValueResolver(declarations).valueOfReference("A0", 1_000))
        assertEquals(IsPreprocessorExprType.ANY, IsPreprocessorExprTypeResolver(declarations).typeOfReference("A100", 1_000))
    }

    /** Joining and comparing long strings is work as well and counts towards the limit of the file. */
    @Test
    fun `processing strings counts as work`() {
        val text = "\"${"x".repeat(100)}\""
        val declarations = IsPreprocessorExprDeclarations(
            listOf(IsPreprocessorExprDefineInfo("A", text, 0), IsPreprocessorExprDefineInfo("B", text, 1)),
            limit = IsPreprocessorExprFileLimit(maxWork = 600),
        )
        val r = IsPreprocessorExprValueResolver(declarations)
        assertEquals(IntValue(1), r.evaluate("A == B", 10))
        assertNull(r.evaluate("A == B", 10))
    }

    /** A chain of `#define`s that is longer than the accepted depth has no value instead of overflowing the stack. */
    @Test(timeout = 30_000)
    fun `very long reference chain ends without a value`() {
        val length = 50_000
        val defines = (0..length).map {
            IsPreprocessorExprDefineInfo("A$it", if (it == 0) "1" else "A${it - 1}", it)
        }
        val r = IsPreprocessorExprValueResolver(defines)
        assertNull(r.valueOfReference("A$length", beforeOrder = length + 1))
        assertEquals(IntValue(1), r.valueOfReference("A100", beforeOrder = length + 1))
    }

    /** `#define A0 [start]`, followed by [count] lines of the form `#define A2 A1 + A1`. */
    private fun doublingDefines(start: String, count: Int): List<IsPreprocessorExprDefineInfo> =
        (0..count).map {
            IsPreprocessorExprDefineInfo("A$it", if (it == 0) start else "A${it - 1} + A${it - 1}", it)
        }
}
