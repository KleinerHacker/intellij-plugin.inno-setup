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

package org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.parser

import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.util.ModificationTracker
import com.intellij.psi.PsiFile
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.feature.reference.IsPreprocessorMacroParameterReference
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.parser.expression.*
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.parser.psi.IsPreprocessorDirectiveEx
import java.util.TreeMap

/**
 * What the ISPP directives of one host file declare, collected in a single pass over the file. Annotators ask for it once
 * per directive, so collecting it each time would cost the square of the number of directives.
 *
 * Contains no PSI, only texts and the host offsets of the preprocessor lines; [directiveAt] leads back to the PSI.
 */
internal class IsPreprocessorFileData(file: PsiFile) {

    /** A name together with the host offset of the preprocessor line it is declared on. */
    class Line(val name: String, val offset: Int)

    private class ArrayText(val name: String, val size: String?, val offset: Int)

    private class ElementText(val name: String, val index: String, val expression: String, val offset: Int)

    /** Name and simple value of every `#define` apart from array elements, in document order. */
    val definedConstants: List<Pair<String, String?>>

    /** [definedConstants] for lookups by name in any case; the first one wins. */
    val definedConstantValues: Map<String, String?>

    /** The invalid conditional directives by the host offset of their line. */
    val conditionalProblems: Map<Int, IsConditionalProblem>

    /** The invalid subroutine directives by the host offset of their line. */
    val subroutineProblems: Map<Int, IsSubroutineProblem>

    /** Every `#define`, including macros and array elements. */
    val defines: IsPreprocessorNameIndex<Line>

    /** Every `#define` apart from array elements; names are case-sensitive. */
    val scalarDefines: IsPreprocessorNameIndex<Line>

    /** Like [scalarDefines], but names are found in any case. */
    private val symbols: IsPreprocessorNameIndex<Line>

    /** Every `#dim` and `#redim`. */
    val arrays: IsPreprocessorNameIndex<Line>

    /** Every `#dim`; names are case-sensitive. */
    val dims: IsPreprocessorNameIndex<Line>

    /** Every `#sub`. */
    val subroutines: IsPreprocessorNameIndex<Line>

    private val defineInfos = mutableListOf<IsPreprocessorExprDefineInfo>()
    private val macroInfos = mutableListOf<IsPreprocessorExprFunctionMacroInfo>()
    private val arrayTexts = mutableListOf<ArrayText>()
    private val elementTexts = mutableListOf<ElementText>()

    init {
        val directives = preprocessorDirectivesWithHostLine(file)
        val constants = mutableListOf<Pair<String, String?>>()
        val defineLines = mutableListOf<Line>()
        val scalarLines = mutableListOf<Line>()
        val arrayLines = mutableListOf<Line>()
        val dimLines = mutableListOf<Line>()
        val subroutineLines = mutableListOf<Line>()

        for ((directive, line) in directives) {
            ProgressManager.checkCanceled()
            val ex = directive as? IsPreprocessorDirectiveEx ?: continue
            val offset = line.textRange.startOffset
            when {
                ex.isDefine() -> {
                    val name = ex.getDefineName()
                    if (name != null) defineLines += Line(name, offset)
                    if (ex.isArrayElementDefine()) {
                        collectElement(ex, offset)
                    } else if (name != null) {
                        scalarLines += Line(name, offset)
                        if (name.isNotEmpty()) constants += name to ex.getDefineValue()
                        collectDefine(ex, name, offset)
                    }
                }

                ex.isArrayDeclaration() -> ex.getArrayName()?.let { name ->
                    arrayLines += Line(name, offset)
                    arrayTexts += ArrayText(name, ex.getArraySizeText(), offset)
                    if (ex.isDim()) {
                        dimLines += Line(name, offset)
                        collectInitializer(ex, name, offset)
                    }
                }

                ex.isSub() -> ex.getSubroutineName()?.let { subroutineLines += Line(it, offset) }
            }
        }

        definedConstants = constants
        definedConstantValues = TreeMap<String, String?>(String.CASE_INSENSITIVE_ORDER).apply {
            constants.forEach { (name, value) -> if (name !in this) put(name, value) }
        }
        defines = index(defineLines)
        scalarDefines = index(scalarLines, ignoreCase = false)
        symbols = index(scalarLines)
        arrays = index(arrayLines)
        dims = index(dimLines, ignoreCase = false)
        subroutines = index(subroutineLines)

        val offsets = directives.associate { (directive, line) -> directive to line.textRange.startOffset }
        conditionalProblems = IsPreprocessorConditionalStructure.structureOf(directives).problems
            .mapKeys { (directive, _) -> offsets.getValue(directive) }
        subroutineProblems = IsPreprocessorSubroutineStructure.structureOf(directives).problems
            .mapKeys { (directive, _) -> offsets.getValue(directive) }
    }

    /**
     * The declarations for the expression engine, including everything computed for them so far. Array sizes and indexes
     * are constant expressions over the plain `#define`s, so those are needed first; both share the limit of the file.
     */
    val declarations: IsPreprocessorExprDeclarations by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val limit = IsPreprocessorExprFileLimit()
        val scalars = IsPreprocessorExprValueResolver(
            IsPreprocessorExprDeclarations(defineInfos, macroInfos, limit = limit)
        )
        IsPreprocessorExprDeclarations(
            defineInfos,
            macroInfos,
            arrayTexts.map { IsPreprocessorExprArrayInfo(it.name, it.size?.let { s -> scalars.int(s, it.offset) }, it.offset) },
            elementTexts.mapNotNull {
                val index = scalars.int(it.index, it.offset) ?: return@mapNotNull null
                IsPreprocessorExprArrayElementInfo(it.name, index, it.expression, it.offset)
            },
            limit,
        )
    }

    /** Whether [name] is declared by a `#define`, `#dim` or `#redim` anywhere in the file, in any case. */
    fun declaresSymbol(name: String): Boolean = name in arrays || name in symbols

    private fun collectDefine(ex: IsPreprocessorDirectiveEx, name: String, offset: Int) {
        if (ex.isFunctionMacro()) {
            val body = ex.getMacroBody() ?: return
            macroInfos += IsPreprocessorExprFunctionMacroInfo(name, ex.getMacroParameterDeclarations(), body, offset)
        } else {
            val expression = ex.getDefineExpressionText() ?: return
            defineInfos += IsPreprocessorExprDefineInfo(name, expression, offset)
        }
    }

    private fun collectElement(ex: IsPreprocessorDirectiveEx, offset: Int) {
        val name = ex.getDefineArrayName() ?: return
        val index = ex.getDefineArrayIndexText() ?: return
        val expression = ex.getDefineExpressionText() ?: return
        elementTexts += ElementText(name, index, expression, offset)
    }

    /** Collects the values of `#dim name[…] {v0, v1, …}` as elements with ascending index. */
    private fun collectInitializer(ex: IsPreprocessorDirectiveEx, name: String, offset: Int) {
        val initializer = ex.getArrayInitializerText() ?: return
        splitTopLevelCommas(initializer).forEachIndexed { i, element ->
            if (element.isNotBlank()) elementTexts += ElementText(name, i.toString(), element.trim(), offset)
        }
    }

    private fun index(lines: List<Line>, ignoreCase: Boolean = true) =
        IsPreprocessorNameIndex(lines, ignoreCase, name = { it.name }, order = { it.offset })

    /** Evaluates [expression], as seen at the host offset [order], to a constant integer. */
    private fun IsPreprocessorExprValueResolver.int(expression: String, order: Int): Long? {
        if (expression.isBlank()) return null
        return expression.trim().toLongOrNull()
            ?: (evaluate(expression, order) as? IsPreprocessorExprValue.IntValue)?.value
    }

    /** Splits [text] at top-level commas, ignoring commas inside `()`/`[]`/`{}` and string literals. */
    private fun splitTopLevelCommas(text: String): List<String> {
        val parts = mutableListOf<String>()
        var start = 0
        var depth = 0
        var inString = false
        text.forEachIndexed { i, c ->
            when {
                inString -> if (c == '"') inString = false
                c == '"' -> inString = true
                c == '(' || c == '[' || c == '{' -> depth++
                c == ')' || c == ']' || c == '}' -> depth--
                c == ',' && depth == 0 -> {
                    parts += text.substring(start, i)
                    start = i + 1
                }
            }
        }
        parts += text.substring(start)
        return parts
    }
}

/** Where a name is used: the host offset of the first line and whether further lines use it as well. */
private data class IsPreprocessorUsage(val firstLine: Int, val onFurtherLines: Boolean = false)

/**
 * Changes exactly when the PSI of this file does. Unlike the global PSI modification count it is not affected by the ISPP
 * fragments that are injected while a highlighting pass runs, and unlike the document it never runs ahead of the PSI.
 */
val PsiFile.contentTracker: ModificationTracker
    get() {
        val provider = viewProvider
        return ModificationTracker { provider.modificationStamp }
    }

/** The declarations of this ISPP host file, collected once per content and set of external symbols. */
internal val PsiFile.preprocessorFileData: IsPreprocessorFileData
    get() = CachedValuesManager.getCachedValue(this) {
        CachedValueProvider.Result.create(
            IsPreprocessorFileData(this),
            contentTracker,
            IsPreprocessorSymbolTracker.getInstance(project),
        )
    }

/**
 * Whether a directive on another line than the one at [ownLine] refers to [name]. An `#undef` is not a real use, and a macro
 * parameter that happens to share the name is a local symbol.
 */
internal fun PsiFile.isUsedOnAnotherLine(name: String, ownLine: Int): Boolean {
    val usages = CachedValuesManager.getCachedValue(this) {
        CachedValueProvider.Result.create(collectUsages(this), contentTracker)
    }
    val usage = usages[name.lowercase()] ?: return false
    return usage.onFurtherLines || usage.firstLine != ownLine
}

private fun collectUsages(file: PsiFile): Map<String, IsPreprocessorUsage> {
    val usages = LinkedHashMap<String, IsPreprocessorUsage>()
    for ((directive, offset) in file.isppDirectivesWithHostOffset) {
        ProgressManager.checkCanceled()
        if ((directive as? IsPreprocessorDirectiveEx)?.isUndef() == true) continue
        for (reference in directive.references) {
            if (reference is IsPreprocessorMacroParameterReference) continue
            val key = reference.canonicalText.lowercase()
            val known = usages[key]
            if (known == null) usages[key] = IsPreprocessorUsage(offset)
            else if (known.firstLine != offset) usages[key] = known.copy(onFurtherLines = true)
        }
    }
    return usages
}
