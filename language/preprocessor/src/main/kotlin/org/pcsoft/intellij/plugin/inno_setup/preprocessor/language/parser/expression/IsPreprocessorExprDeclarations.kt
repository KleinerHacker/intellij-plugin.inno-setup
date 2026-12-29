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

import java.util.concurrent.ConcurrentHashMap

/**
 * All declarations of one file the expression engine works with, together with the results already computed for them.
 *
 * Meant to be kept as long as the file stays unchanged and to be shared by all resolvers of that file, so that each
 * `#define` is computed once instead of once per reference. Contains no PSI and is thread-safe.
 *
 * @param defines all simple (non function-like) `#define`s of the file.
 * @param functionMacros all function-like macros of the file.
 * @param arrays all array declarations of the file.
 * @param arrayElements all array elements with a constant index.
 * @param limit the effort the whole file may cost.
 */
class IsPreprocessorExprDeclarations(
    defines: List<IsPreprocessorExprDefineInfo>,
    functionMacros: List<IsPreprocessorExprFunctionMacroInfo> = emptyList(),
    arrays: List<IsPreprocessorExprArrayInfo> = emptyList(),
    arrayElements: List<IsPreprocessorExprArrayElementInfo> = emptyList(),
    internal val limit: IsPreprocessorExprFileLimit = IsPreprocessorExprFileLimit(),
) {

    /** A computed value; `null` stands for "not computable" and is worth remembering as well. */
    internal class Value(val value: IsPreprocessorExprValue?)

    private val defineIndex = IsPreprocessorNameIndex(defines, name = { it.name }, order = { it.order })
    private val macroIndex = IsPreprocessorNameIndex(functionMacros, name = { it.name }, order = { it.order })
    private val arrayIndex = IsPreprocessorNameIndex(arrays, name = { it.name }, order = { it.order })
    private val elementIndex =
        IsPreprocessorNameIndex(arrayElements, name = { elementKey(it.name, it.index) }, order = { it.order })

    /** Values of [IsPreprocessorExprDefineInfo] and [IsPreprocessorExprArrayElementInfo] computed so far. */
    internal val values = ConcurrentHashMap<Any, Value>()

    /** Types of the `#define`s inferred so far. */
    internal val defineTypes = ConcurrentHashMap<IsPreprocessorExprDefineInfo, IsPreprocessorExprType>()

    /** Types of macro calls inferred so far, by the key of the macro and the argument types. */
    internal val callTypes = ConcurrentHashMap<Pair<String, List<IsPreprocessorExprType>>, IsPreprocessorExprType>()

    /** Parameter types of the macros determined so far, by the key of the macro. */
    internal val parameterTypes = ConcurrentHashMap<String, List<IsPreprocessorExprType>>()

    /** The `#define` of [name] in effect at [beforeOrder]. */
    fun define(name: String, beforeOrder: Int): IsPreprocessorExprDefineInfo? = defineIndex.lastBefore(name, beforeOrder)

    /** The function-like macro [name] in effect at [beforeOrder]. */
    fun macro(name: String, beforeOrder: Int): IsPreprocessorExprFunctionMacroInfo? =
        macroIndex.lastBefore(name, beforeOrder)

    /** The last function-like macro called [name] in the file. */
    fun lastMacro(name: String): IsPreprocessorExprFunctionMacroInfo? = macroIndex.last(name)

    /** The declaration of the array [name] in effect at [beforeOrder]. */
    fun array(name: String, beforeOrder: Int): IsPreprocessorExprArrayInfo? = arrayIndex.lastBefore(name, beforeOrder)

    /** The assignment to `name[index]` in effect at [beforeOrder]. */
    fun arrayElement(name: String, index: Long, beforeOrder: Int): IsPreprocessorExprArrayElementInfo? =
        elementIndex.lastBefore(elementKey(name, index), beforeOrder)

    private fun elementKey(name: String, index: Long) = "$name[$index]"
}
