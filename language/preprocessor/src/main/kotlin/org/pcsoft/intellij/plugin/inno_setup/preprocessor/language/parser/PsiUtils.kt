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

import com.intellij.lang.injection.InjectedLanguageManager
import com.intellij.openapi.components.service
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.parser.expression.*
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.parser.psi.IsPreprocessorDirective
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.parser.psi.IsPreprocessorDirectiveEx
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.services.IsPreprocessorService
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.types.IsPreprocessorVariableType

// ── ISPP host bridge (.iss/.isl script + .ist template) ──────────────────────────────

/** Whether `this` is a file ISPP directives can be injected into: a script (.iss/.isl) or template (.ist). */
fun PsiFile?.isIsppHostFile(): Boolean = this is IsPreprocessorHost

/** `this` if it is an ISPP host file (script or template), otherwise `null`. */
fun PsiFile?.asIsppHostFile(): PsiFile? = this?.takeIf { it.isIsppHostFile() }

/**
 * The direct child lines of this host file that carry an injected ISPP `#…` fragment: the section
 * preprocessor lines of a script (.iss/.isl) or the preprocessor lines of a template (.ist). A given file
 * only ever has one kind, so the children stay in document order.
 */
private val PsiFile.preprocessorHostLines: List<PsiElement>
    get() = children.filter { it is IsPreprocessorHostLine }

/**
 * Returns or performs the public behavior represented by this member.
 */
val PsiFile.isppDirectives: List<IsPreprocessorDirective>
    get() {
        val mgr = InjectedLanguageManager.getInstance(project)
        return preprocessorHostLines
            .flatMap { line ->
                val result = mutableListOf<IsPreprocessorDirective>()
                mgr.enumerate(line) { injectedPsi, _ ->
                    if (injectedPsi is IsPreprocessorFile) {
                        result.addAll(
                            PsiTreeUtil.getChildrenOfTypeAsList(
                                injectedPsi,
                                IsPreprocessorDirective::class.java
                            )
                        )
                    }
                }
                result
            }
    }

/**
 * All ISPP directives paired with the host-file offset of the line they live on.
 * Because each `#define` line is injected as its own fragment, the host offset (the start of the
 * containing preprocessor line, a direct child of this file) is the authority for declaration order.
 */
val PsiFile.isppDirectivesWithHostOffset: List<Pair<IsPreprocessorDirective, Int>>
    get() {
        val mgr = InjectedLanguageManager.getInstance(project)
        return preprocessorHostLines
            .flatMap { line ->
                val result = mutableListOf<Pair<IsPreprocessorDirective, Int>>()
                mgr.enumerate(line) { injectedPsi, _ ->
                    if (injectedPsi is IsPreprocessorFile) {
                        PsiTreeUtil.getChildrenOfTypeAsList(injectedPsi, IsPreprocessorDirective::class.java)
                            .forEach { result.add(it to line.textRange.startOffset) }
                    }
                }
                result
            }
    }

/**
 * The ISPP directive on the preprocessor line starting at the host offset [lineOffset], or `null` when there is none.
 */
internal fun PsiFile.directiveAt(lineOffset: Int): IsPreprocessorDirectiveEx? {
    val line = generateSequence(findElementAt(lineOffset)) { if (it is PsiFile) null else it.parent }
        .firstOrNull { it is IsPreprocessorHostLine } ?: return null
    var directive: IsPreprocessorDirectiveEx? = null
    InjectedLanguageManager.getInstance(project).enumerate(line) { injectedPsi, _ ->
        if (directive == null && injectedPsi is IsPreprocessorFile) {
            directive = PsiTreeUtil.getChildOfType(injectedPsi, IsPreprocessorDirective::class.java)
                    as? IsPreprocessorDirectiveEx
        }
    }
    return directive
}

/**
 * The declaration order of this directive: the host offset of its line, or `null` when it is not part of a host file.
 */
internal val IsPreprocessorDirective.hostLineOffset: Int?
    get() = InjectedLanguageManager.getInstance(project).getInjectionHost(this)?.textRange?.startOffset

/** Name and simple value of every `#define` of this file in document order, apart from array elements. */
val PsiFile.definedConstants: List<Pair<String, String?>>
    get() = preprocessorFileData.definedConstants

/** The [definedConstants] for lookups by name in any case; the first of several `#define`s wins. */
val PsiFile.definedConstantValues: Map<String, String?>
    get() = preprocessorFileData.definedConstantValues

/** Whether [name], in exactly this spelling, is one of the [definedConstants]. */
fun PsiFile.isDefinedConstant(name: String): Boolean = name in preprocessorFileData.scalarDefines

// ── ISPP type / value analysis ──────────────────────────────────────────────

private fun IsPreprocessorVariableType.toExprType(): IsPreprocessorExprType = when (this) {
    IsPreprocessorVariableType.INT -> IsPreprocessorExprType.INT
    IsPreprocessorVariableType.STR -> IsPreprocessorExprType.STR
    IsPreprocessorVariableType.VOID -> IsPreprocessorExprType.VOID
}

/**
 * A type resolver over all `#define`s, function-like macros and arrays of this file plus the bundled ISPP spec.
 * [extraVariables] are additional in-scope variable types (e.g. a `#for` loop variable) that take precedence
 * over the predefined ISPP variables; matched case-insensitively.
 */
fun PsiFile.preprocessorTypeResolver(
    extraVariables: Map<String, IsPreprocessorExprType> = emptyMap(),
): IsPreprocessorExprTypeResolver {
    val preprocessorService = service<IsPreprocessorService>()
    val spec = preprocessorService.spec
    val builtinSignature: (String) -> IsPreprocessorBuiltinSignature? = { name ->
        preprocessorService.builtinSignature(name)
    }
    val builtinReturnType: (String) -> IsPreprocessorExprType = { name ->
        builtinSignature(name)?.returnType ?: IsPreprocessorExprType.ANY
    }
    // Symbols handed to ISCC from outside (`/D<name>[=<value>]`) are in scope like a #define. A numeric value
    // makes the symbol an int; anything else (including a valueless /DDEBUG) stays `any`, so it never causes
    // a type error the build would not have.
    val externalSymbols = IsPreprocessorExternalSymbols.getInstance(project).symbolsByName(externalSymbolScript())
    val variableType: (String) -> IsPreprocessorExprType? = { name ->
        spec.predefinedVariables.firstOrNull { it.name.equals(name, ignoreCase = true) }?.type?.toExprType()
            ?: if (name !in externalSymbols) null
            else if (externalSymbols[name]?.trim()?.toLongOrNull() != null) IsPreprocessorExprType.INT
            else IsPreprocessorExprType.ANY
    }
    return IsPreprocessorExprTypeResolver(
        preprocessorFileData.declarations, variableType, builtinReturnType, builtinSignature, extraVariables,
    )
}

/** A value resolver over all simple `#define`s, function-like macros and array elements of this file. */
fun PsiFile.preprocessorValueResolver(): IsPreprocessorExprValueResolver =
    IsPreprocessorExprValueResolver(preprocessorFileData.declarations)

/** The statically computed value of the array element `name[index]` as visible before host offset [beforeOffset]. */
fun PsiFile.computeArrayElementValue(
    name: String,
    index: Long,
    beforeOffset: Int = Int.MAX_VALUE
): IsPreprocessorExprValue? =
    preprocessorValueResolver().arrayElementValue(name, index, beforeOffset)

/** The statically known element count of the array [name] as visible before host offset [beforeOffset], or `null`. */
fun PsiFile.arraySize(name: String, beforeOffset: Int = Int.MAX_VALUE): Long? =
    preprocessorFileData.declarations.array(name, beforeOffset)?.size

/** The nearest `#dim`/`#redim` array named [name] declared before host offset [beforeOffset], or `null`. */
fun PsiFile.precedingArray(name: String, beforeOffset: Int): IsPreprocessorDirectiveEx? =
    preprocessorFileData.arrays.lastBefore(name, beforeOffset)?.let { directiveAt(it.offset) }

/** The nearest `#define` named [name] declared before host offset [beforeOffset], or `null`. */
fun PsiFile.precedingDefine(name: String, beforeOffset: Int): IsPreprocessorDirectiveEx? =
    preprocessorFileData.defines.lastBefore(name, beforeOffset)?.let { directiveAt(it.offset) }

/** The nearest `#sub` named [name] declared before host offset [beforeOffset], or `null`. */
fun PsiFile.precedingSub(name: String, beforeOffset: Int): IsPreprocessorDirectiveEx? =
    preprocessorFileData.subroutines.lastBefore(name, beforeOffset)?.let { directiveAt(it.offset) }

/** This directive's host file (script or template) together with its declaration order (host offset), or `null`. */
private fun IsPreprocessorDirectiveEx.hostContext(): Pair<PsiFile, Int>? {
    val host = InjectedLanguageManager.getInstance(project).getTopLevelFile(containingFile).asIsppHostFile()
        ?: return null
    val order = (this as? IsPreprocessorDirective)?.hostLineOffset ?: return null
    return host to order
}

/**
 * The inferred type of this `#define`: for a simple macro the type of its value expression, for a function-
 * like macro its probable return type. [IsPreprocessorExprType.VOID] for a value-less `#define`,
 * [IsPreprocessorExprType.ANY] when it cannot be determined.
 */
fun IsPreprocessorDirectiveEx.inferType(): IsPreprocessorExprType {
    if (!isDefine()) return IsPreprocessorExprType.ANY
    val name = getDefineName() ?: return IsPreprocessorExprType.ANY
    val (host, order) = hostContext() ?: return IsPreprocessorExprType.ANY
    if (isFunctionMacro()) return host.preprocessorTypeResolver().probableMacroReturnType(name)
    val expr = getDefineExpressionText() ?: return IsPreprocessorExprType.VOID
    return host.preprocessorTypeResolver().inferenceAt(order).infer(IsPreprocessorExprParser.parse(expr).ast)
}

/** The statically computed value of a simple `#define`, or `null` (function-like macro / not computable). */
fun IsPreprocessorDirectiveEx.computeValue(): IsPreprocessorExprValue? {
    if (!isDefine() || isFunctionMacro()) return null
    val expr = getDefineExpressionText() ?: return null
    val (host, order) = hostContext() ?: return null
    return host.preprocessorValueResolver().evaluate(expr, order)
}

/**
 * The probable return type of this `#define`: for a function-like macro the type of its body with the
 * parameters bound to their probable types; for a simple `#define` the same as [inferType].
 * [IsPreprocessorExprType.ANY] when it cannot be determined.
 */
fun IsPreprocessorDirectiveEx.inferReturnType(): IsPreprocessorExprType {
    if (!isFunctionMacro()) return inferType()
    val name = getDefineName() ?: return IsPreprocessorExprType.ANY
    val host = hostContext()?.first ?: return IsPreprocessorExprType.ANY
    return host.preprocessorTypeResolver().probableMacroReturnType(name)
}

/** Probable parameter types of a function-like macro, paired with their names; empty for a simple `#define`. */
fun IsPreprocessorDirectiveEx.inferParameterTypes(): List<Pair<String, IsPreprocessorExprType>> {
    if (!isFunctionMacro()) return emptyList()
    val params = getMacroParameters()
    val name = getDefineName() ?: return params.map { it to IsPreprocessorExprType.ANY }
    val host = hostContext()?.first ?: return params.map { it to IsPreprocessorExprType.ANY }
    val types = host.preprocessorTypeResolver().probableMacroParameterTypes(name)
    return params.mapIndexed { i, p -> p to (types.getOrNull(i) ?: IsPreprocessorExprType.ANY) }
}

/** Probable type of the parameter named [parameterName] of a function-like macro, or [IsPreprocessorExprType.ANY]. */
fun IsPreprocessorDirectiveEx.inferParameterType(parameterName: String): IsPreprocessorExprType =
    inferParameterTypes().firstOrNull { it.first == parameterName }?.second ?: IsPreprocessorExprType.ANY
