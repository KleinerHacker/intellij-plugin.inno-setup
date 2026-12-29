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
 * Computes the static value of a `#define` expression, resolving references to other simple `#define`s and
 * calls to function-like macros recursively — so `#define A 10` / `#define B A + 5` lets `B` evaluate to `15`,
 * and `#define f(x) "a" + x` / `#define C f("b")` lets `C` evaluate to `"ab"`.
 *
 * Mirrors [IsPreprocessorExprTypeResolver]: a reference/call only resolves to a `#define`/macro declared
 * *before* the referencing line (declaration order), so following references always ends. An expression that
 * exceeds the [IsPreprocessorExprBudget] has no computable value.
 *
 * Every `#define` and array element is computed once per [IsPreprocessorExprDeclarations].
 *
 * @param declarations the declarations of the file, which also hold the results computed so far.
 */
class IsPreprocessorExprValueResolver(private val declarations: IsPreprocessorExprDeclarations) {

    /** A resolver over [defines], [functionMacros] and [arrayElements] that shares its results with no other one. */
    constructor(
        defines: List<IsPreprocessorExprDefineInfo>,
        functionMacros: List<IsPreprocessorExprFunctionMacroInfo> = emptyList(),
        arrayElements: List<IsPreprocessorExprArrayElementInfo> = emptyList(),
    ) : this(IsPreprocessorExprDeclarations(defines, functionMacros, arrayElements = arrayElements))

    private val budget = IsPreprocessorExprBudget(declarations.limit)

    /** Value of [expression] evaluated as if it appeared on a line at position [order]. */
    fun evaluate(expression: String, order: Int): IsPreprocessorExprValue? =
        evaluateWithin(expression, evaluatorFor(expression, order))

    /** Evaluates [expression] with [evaluator] as one step of the [budget]. */
    private fun evaluateWithin(expression: String, evaluator: IsPreprocessorExprEvaluator): IsPreprocessorExprValue? =
        budget.step(expression.length, null) {
            val parsed = IsPreprocessorExprParser.parse(expression)
            budget.descend(parsed.depth, null) { evaluator.evaluate(parsed.ast) }
        }

    /** Value of the identifier [name] referenced from a line at [beforeOrder], or `null` when not computable. */
    fun valueOfReference(name: String, beforeOrder: Int): IsPreprocessorExprValue? {
        val target = declarations.define(name, beforeOrder) ?: return null
        return valueOf(target, target.expression, target.order)
    }

    /**
     * Value of the array element `name[index]` read from a line at [beforeOrder]: the nearest preceding
     * `#define name[index]` (or inline-initialiser element) of that exact index is evaluated. `null` when there
     * is no such assignment or the value is not computable.
     */
    fun arrayElementValue(name: String, index: Long, beforeOrder: Int): IsPreprocessorExprValue? {
        val target = declarations.arrayElement(name, index, beforeOrder) ?: return null
        return valueOf(target, target.expression, target.order)
    }

    /**
     * The value of [declaration], which assigns [expression] at [order], computed at most once. A string for which the
     * file has no memory left counts as not computable.
     */
    private fun valueOf(declaration: Any, expression: String, order: Int): IsPreprocessorExprValue? {
        declarations.values[declaration]?.let { return it.value }
        return budget.remember({ declarations.values[declaration] = IsPreprocessorExprDeclarations.Value(it) }) {
            val value = evaluate(expression, order)
            value.takeUnless { it is IsPreprocessorExprValue.StrValue && !declarations.limit.store(it.value.length) }
        }
    }

    /**
     * Value of calling the function-like macro [name] with the evaluated [argValues], from a line at
     * [beforeOrder]. The macro body is evaluated with its parameters bound to the argument values; `null`
     * when the macro is unknown or an argument is not computable.
     */
    private fun callValue(
        name: String,
        argValues: List<IsPreprocessorExprValue?>,
        beforeOrder: Int,
    ): IsPreprocessorExprValue? {
        val macro = declarations.macro(name, beforeOrder) ?: return null
        if (!budget.charge(macro.parameters.size)) return null

        // An omitted argument falls back to the parameter's default expression, evaluated where the macro was
        // declared — exactly what ISPP does for `#define M(A, B = 10) …` called as `M(1)`.
        val bound = macro.parameters.mapIndexedNotNull { i, parameter ->
            val value = argValues.getOrNull(i)
                ?: parameter.defaultValue?.let { evaluate(it, macro.order) }
            value?.let { parameter.name to it }
        }.toMap()
        if (bound.size != macro.parameters.size) return null // an argument was not computable / wrong arity

        return evaluateWithin(macro.body, evaluatorFor(macro.body, macro.order, boundParams = bound))
    }

    /**
     * An evaluator over [text] for a line at [order]; references resolve to [boundParams] first (macro
     * parameters) then to other `#define`s declared before [order], and calls are dispatched to [callValue].
     */
    private fun evaluatorFor(
        text: String,
        order: Int,
        boundParams: Map<String, IsPreprocessorExprValue> = emptyMap(),
    ): IsPreprocessorExprEvaluator =
        IsPreprocessorExprEvaluator(
            text = text,
            referenceValue = { name -> boundParams[name] ?: valueOfReference(name, order) },
            callValue = { name, args -> callValue(name, args, order) },
            arrayElementValue = { name, index -> arrayElementValue(name, index, order) },
            charge = budget::charge,
        )
}
