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

import java.util.TreeMap

/**
 * A `#define Name Expression` declaration as seen by the resolver, ordered by [order] (declaration order).
 */
data class IsPreprocessorExprDefineInfo(val name: String, val expression: String, val order: Int)

/**
 * A function-like macro `#define Name(params…) body` as seen by the resolver, ordered by [order].
 *
 * [parameters] carries the full ISPP declaration of each parameter — type, by-reference marker and default
 * value — so a call can be validated against it the same way a built-in call is.
 */
data class IsPreprocessorExprFunctionMacroInfo(
    val name: String,
    val parameters: List<IsPreprocessorMacroParameter>,
    val body: String,
    val order: Int,
) {

    /** The declared parameter names, in order. */
    val parameterNames: List<String> get() = parameters.map { it.name }

    companion object {

        /** A macro whose parameters are only known by name — untyped, mandatory and by value. */
        fun ofNames(
            name: String,
            parameterNames: List<String>,
            body: String,
            order: Int,
        ): IsPreprocessorExprFunctionMacroInfo =
            IsPreprocessorExprFunctionMacroInfo(
                name,
                parameterNames.map { IsPreprocessorMacroParameter(it) },
                body,
                order,
            )
    }
}

/**
 * An array declaration `#dim Name\[Size]` (or `#redim`) as seen by the resolver, ordered by [order].
 * [size] is the statically known element count, or `null` when the size expression is not constant.
 */
data class IsPreprocessorExprArrayInfo(val name: String, val size: Long?, val order: Int)

/**
 * An array element assignment `#define Name\[Index] Expression` (or a positional inline-initialiser element of a
 * `#dim`), ordered by \[order]. \[index] is the resolved constant index.
 */
data class IsPreprocessorExprArrayElementInfo(
    val name: String,
    val index: Long,
    val expression: String,
    val order: Int,
)

/**
 * Resolves the [IsPreprocessorExprType] of a referenced identifier by recursively inferring the type of the
 * `#define` it points at — so a type error like `str * int` is detected even when the operands are
 * themselves other `#define`s (e.g. `#define A "x"` / `#define B 5` / `#define C A * B`).
 *
 * Function-like macros are resolved the same way: a call's result type is the type of the macro body with the
 * parameters bound to the inferred argument types. So `#define func(x) "abc" + x` called as `func("x")` yields
 * `str`, which lets `#define myVar func("x") + intVar` flag the `str + int` mix.
 *
 * Two safeguards prevent infinite recursion:
 *  1. **Declaration order** — a reference only resolves to a `#define`/macro declared *before* the referencing line. A
 *     well-formed script can therefore never form a reference ring.
 *  2. **Cycle guard** — determining the parameter types of a macro looks at its body wherever the macro is declared, which
 *     may lead back to the `#define` being inferred. `visiting` breaks that by yielding [IsPreprocessorExprType.ANY].
 *
 * An expression that exceeds the [IsPreprocessorExprBudget] is of type [IsPreprocessorExprType.ANY] as well.
 *
 * Every `#define` and macro call is inferred once per [IsPreprocessorExprDeclarations].
 *
 * @param declarations the declarations of the file, which also hold the types inferred so far. All resolvers sharing them
 *   must agree on [variableType], [builtinReturnType] and [builtinSignature].
 * @param variableType resolves a predefined variable name to its type, or `null` if it is not one.
 * @param builtinReturnType resolves a built-in function name to its return type.
 * @param builtinSignature resolves a built-in function name to its structured signature, or `null` when the
 *   name is not a built-in. Enables the argument count / argument type checks on built-in calls.
 * @param extraVariables names known only to the expression checked with [inferenceAt], such as the variable of a `#for`
 *   loop or the parameters of a macro. Other `#define`s do not see them.
 */
class IsPreprocessorExprTypeResolver(
    private val declarations: IsPreprocessorExprDeclarations,
    private val variableType: (String) -> IsPreprocessorExprType? = { null },
    private val builtinReturnType: (String) -> IsPreprocessorExprType = { IsPreprocessorExprType.ANY },
    private val builtinSignature: (String) -> IsPreprocessorBuiltinSignature? = { null },
    extraVariables: Map<String, IsPreprocessorExprType> = emptyMap(),
) {

    /** A resolver over the given declarations that shares its results with no other one. */
    constructor(
        defines: List<IsPreprocessorExprDefineInfo>,
        functionMacros: List<IsPreprocessorExprFunctionMacroInfo> = emptyList(),
        variableType: (String) -> IsPreprocessorExprType? = { null },
        builtinReturnType: (String) -> IsPreprocessorExprType = { IsPreprocessorExprType.ANY },
        arrays: List<IsPreprocessorExprArrayInfo> = emptyList(),
        builtinSignature: (String) -> IsPreprocessorBuiltinSignature? = { null },
    ) : this(
        IsPreprocessorExprDeclarations(defines, functionMacros, arrays),
        variableType, builtinReturnType, builtinSignature,
    )

    private val extraVariables = TreeMap<String, IsPreprocessorExprType>(String.CASE_INSENSITIVE_ORDER).apply {
        extraVariables.forEach { (name, type) -> putIfAbsent(name, type) }
    }
    private val visiting = HashSet<IsPreprocessorExprDefineInfo>()
    private val budget = IsPreprocessorExprBudget(declarations.limit)

    /**
     * Whether an array named [name] is declared before [beforeOrder] (declaration-order aware).
     *
     * [PREDEFINED_ARRAYS] are always arrays — they need no declaration.
     */
    fun isArray(name: String, beforeOrder: Int): Boolean =
        PREDEFINED_ARRAYS.any { it.equals(name, ignoreCase = true) } || declarations.array(name, beforeOrder) != null

    /**
     * Type of the identifier [name] referenced from a line at position [beforeOrder].
     *
     * Predefined variables resolve to their declared type; otherwise the latest `#define` of that name
     * declared before [beforeOrder] is inferred recursively. Unknown identifiers yield
     * [IsPreprocessorExprType.ANY].
     */
    fun typeOfReference(name: String, beforeOrder: Int): IsPreprocessorExprType {
        variableType(name)?.let { return it }

        val target = declarations.define(name, beforeOrder) ?: return IsPreprocessorExprType.ANY
        declarations.defineTypes[target]?.let { return it }
        if (!visiting.add(target)) return budget.giveUp(IsPreprocessorExprType.ANY)

        return try {
            budget.remember({ declarations.defineTypes[target] = it }) {
                inferWithin(target.expression, inferenceOf(target.order))
            }
        } finally {
            visiting -= target
        }
    }

    /** Declared parameter count of the latest function-like macro named [name], or `null` if there is none. */
    fun arityOf(name: String): Int? = latestMacro(name)?.parameters?.size

    private fun latestMacro(name: String): IsPreprocessorExprFunctionMacroInfo? = declarations.lastMacro(name)

    /** Identifies [macro] within the file; cheaper to compare than the macro with its body and parameters. */
    private fun keyOf(macro: IsPreprocessorExprFunctionMacroInfo): String = "${macro.name.lowercase()}@${macro.order}"

    /** The declared parameters of the latest function-like macro named [name], or an empty list. */
    fun macroParametersOf(name: String): List<IsPreprocessorMacroParameter> =
        latestMacro(name)?.parameters ?: emptyList()

    /**
     * The signature of [name] when it is a function-like macro, else `null`. Parameter types come from the
     * declaration where one is written and from probing the body otherwise.
     */
    fun macroSignatureOrNull(name: String): IsPreprocessorBuiltinSignature? {
        val macro = latestMacro(name) ?: return null
        return macroSignatureOf(macro.name, macro.parameters, probedTypes = probableMacroParameterTypes(name))
    }

    /**
     * Signature of [name] with every parameter type widened to `ANY` — keeps the arity, by-reference and
     * bare-reference checks while disabling the type checks (used while probing, where the parameter types are
     * exactly what is being determined).
     */
    private fun anyMacroSignatureOrNull(name: String): IsPreprocessorBuiltinSignature? {
        val macro = latestMacro(name) ?: return null
        return macroSignatureOf(macro.name, macro.parameters.map { it.copy(declaredType = null) })
    }

    /**
     * Probable parameter types of the function-like macro [name], in order. A declared type
     * (`#define M(int A) …`) is used as-is; otherwise the type is determined by probing: if binding the
     * parameter to `str` makes the body ill-typed while `int` does not, it must be `int` (and vice versa);
     * otherwise it is [IsPreprocessorExprType.ANY] (unconstrained). Empty when [name] is not a function-like
     * macro.
     */
    fun probableMacroParameterTypes(name: String): List<IsPreprocessorExprType> {
        val macro = latestMacro(name) ?: return emptyList()
        val key = keyOf(macro)
        declarations.parameterTypes[key]?.let { return it }
        return budget.remember({ declarations.parameterTypes[key] = it }) {
            macro.parameters.mapIndexed { index, parameter ->
                parameter.declaredType ?: probeParameterType(macro, index)
            }
        }
    }

    /**
     * Probable return type of the function-like macro [name]: the type of its body with the parameters bound
     * to their [probableMacroParameterTypes]. [IsPreprocessorExprType.ANY] when it cannot be determined.
     */
    fun probableMacroReturnType(name: String): IsPreprocessorExprType {
        val macro = latestMacro(name) ?: return IsPreprocessorExprType.ANY
        val paramTypes = probableMacroParameterTypes(name)
        val bound = macro.parameters
            .mapIndexed { i, p -> p.name to (paramTypes.getOrNull(i) ?: IsPreprocessorExprType.ANY) }
            .toMap()
        return inferMacroBodyType(macro, bound)
    }

    private fun probeParameterType(
        macro: IsPreprocessorExprFunctionMacroInfo,
        index: Int,
    ): IsPreprocessorExprType {
        val errorAsInt = bodyHasErrorWith(macro, index, IsPreprocessorExprType.INT)
        val errorAsStr = bodyHasErrorWith(macro, index, IsPreprocessorExprType.STR)
        return when {
            errorAsStr && !errorAsInt -> IsPreprocessorExprType.INT
            errorAsInt && !errorAsStr -> IsPreprocessorExprType.STR
            else -> IsPreprocessorExprType.ANY
        }
    }

    /**
     * Whether the macro body is ill-typed when parameter [index] is bound to [probe]. The other parameters
     * keep their declared type where one is written and are otherwise unconstrained (`ANY`), so a declaration
     * like `#define M(int A, B) A + B` narrows the probe of `B` instead of hiding it behind `ANY`.
     */
    private fun bodyHasErrorWith(
        macro: IsPreprocessorExprFunctionMacroInfo,
        index: Int,
        probe: IsPreprocessorExprType,
    ): Boolean {
        if (!budget.charge(macro.parameters.size)) return false

        val bound = macro.parameters.mapIndexed { i, p ->
            p.name to if (i == index) probe else (p.declaredType ?: IsPreprocessorExprType.ANY)
        }.toMap()
        val inference = IsPreprocessorExprTypeInference(
            referenceType = { bound[it] ?: typeOfReference(it, macro.order) },
            functionCallType = { name, argTypes -> functionCallType(name, argTypes, macro.order) },
            functionMacroSignature = { anyMacroSignatureOrNull(it) },
            isArray = { it !in bound && isArray(it, macro.order) },
            builtinSignature = { builtinSignature(it) },
        )
        inferWithin(macro.body, inference)
        return inference.errors.isNotEmpty()
    }

    /** Builds an inference whose references and calls are resolved against this resolver at [order]. */
    fun inferenceAt(order: Int): IsPreprocessorExprTypeInference =
        IsPreprocessorExprTypeInference(
            referenceType = { extraVariables[it] ?: typeOfReference(it, order) },
            functionCallType = { name, argTypes -> functionCallType(name, argTypes, order) },
            functionMacroSignature = { macroSignatureOrNull(it) },
            isArray = { isArray(it, order) },
            builtinSignature = { builtinSignature(it) },
        )

    /** Like [inferenceAt] for the expression of another `#define` at [order], which does not see [extraVariables]. */
    private fun inferenceOf(order: Int): IsPreprocessorExprTypeInference =
        IsPreprocessorExprTypeInference(
            referenceType = { typeOfReference(it, order) },
            functionCallType = { name, argTypes -> functionCallType(name, argTypes, order) },
            functionMacroSignature = { macroSignatureOrNull(it) },
            isArray = { isArray(it, order) },
            builtinSignature = { builtinSignature(it) },
        )

    /**
     * Result type of calling [name] with the given [argTypes] from a line at [beforeOrder]. A user function-
     * like macro declared earlier is inferred from its body with parameters bound to [argTypes]; otherwise the
     * built-in return type is used.
     */
    private fun functionCallType(
        name: String,
        argTypes: List<IsPreprocessorExprType>,
        beforeOrder: Int,
    ): IsPreprocessorExprType {
        val macro = declarations.macro(name, beforeOrder) ?: return builtinReturnType(name)

        val key = keyOf(macro) to argTypes.take(macro.parameters.size)
        declarations.callTypes[key]?.let { return it }
        if (!budget.charge(macro.parameters.size)) return IsPreprocessorExprType.ANY

        return budget.remember({ declarations.callTypes[key] = it }) {
            // An omitted argument falls back to the parameter's declared type resp. its default expression,
            // so `#define M(A, str B = "") …` called as `M(1)` still infers `B` as a string.
            val bound = macro.parameters.mapIndexedNotNull { i, parameter ->
                val type = argTypes.getOrNull(i)
                    ?: parameter.declaredType
                    ?: parameter.defaultValue?.let { defaultType(it, macro.order) }
                type?.let { parameter.name to it }
            }.toMap()
            inferMacroBodyType(macro, bound)
        }
    }

    /** Type of [macro]'s body with its parameters bound to [bound]; inner errors are intentionally discarded. */
    private fun inferMacroBodyType(
        macro: IsPreprocessorExprFunctionMacroInfo,
        bound: Map<String, IsPreprocessorExprType>,
    ): IsPreprocessorExprType {
        val inference = IsPreprocessorExprTypeInference(
            referenceType = { bound[it] ?: typeOfReference(it, macro.order) },
            functionCallType = { name, argTypes -> functionCallType(name, argTypes, macro.order) },
            functionMacroSignature = { anyMacroSignatureOrNull(it) },
            isArray = { it !in bound && isArray(it, macro.order) },
            builtinSignature = { builtinSignature(it) },
        )
        return inferWithin(macro.body, inference)
    }

    /** Type of a parameter's default expression as seen from the macro's own declaration line. */
    private fun defaultType(expression: String, order: Int): IsPreprocessorExprType {
        val inference = IsPreprocessorExprTypeInference(
            referenceType = { typeOfReference(it, order) },
            functionCallType = { name, argTypes -> functionCallType(name, argTypes, order) },
            isArray = { isArray(it, order) },
            builtinSignature = { builtinSignature(it) },
        )
        return inferWithin(expression, inference)
    }

    /** Type of [expression] according to [inference], as one step of the [budget]. */
    private fun inferWithin(expression: String, inference: IsPreprocessorExprTypeInference): IsPreprocessorExprType =
        budget.step(expression.length, IsPreprocessorExprType.ANY) {
            val parsed = IsPreprocessorExprParser.parse(expression)
            budget.descend(parsed.depth, IsPreprocessorExprType.ANY) { inference.infer(parsed.ast) }
        }
}

/**
 * Array variables ISPP predefines. `Local` is the scratch array available inside a macro body — it is never
 * declared with `#dim`, so it must be known as an array up front (see the `ExecPowerShell` macro of the
 * official `PowerShell.iss` example).
 */
private val PREDEFINED_ARRAYS = listOf("Local")
