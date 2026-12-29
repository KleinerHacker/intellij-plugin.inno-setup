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
 * Finds the declaration of a name that is in effect at a given position, without searching through all declarations.
 *
 * @param items the declarations, in any order.
 * @param ignoreCase whether names differing only in case are the same, as they are for ISPP.
 * @param name the name an item declares.
 * @param order the position of an item; the greater one was declared later.
 */
class IsPreprocessorNameIndex<T : Any>(
    items: List<T>,
    private val ignoreCase: Boolean = true,
    name: (T) -> String,
    private val order: (T) -> Int,
) {

    private val byName: Map<String, List<T>> =
        items.groupBy { keyOf(name(it)) }.mapValues { (_, declarations) -> declarations.sortedBy(order) }

    /** The first declaration of [name], or `null` when there is none. */
    fun first(name: String): T? = byName[keyOf(name)]?.first()

    /** The last declaration of [name], or `null` when there is none. */
    fun last(name: String): T? = byName[keyOf(name)]?.last()

    /** The last declaration of [name] placed before [beforeOrder], or `null` when there is none. */
    fun lastBefore(name: String, beforeOrder: Int): T? {
        val declarations = byName[keyOf(name)] ?: return null
        var low = 0
        var high = declarations.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (order(declarations[middle]) < beforeOrder) low = middle + 1 else high = middle
        }
        return declarations.getOrNull(low - 1)
    }

    /** Whether [name] is declared anywhere. */
    operator fun contains(name: String): Boolean = keyOf(name) in byName

    private fun keyOf(name: String): String = if (ignoreCase) name.lowercase() else name
}
