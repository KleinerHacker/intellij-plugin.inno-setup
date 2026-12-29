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

package org.pcsoft.intellij.plugin.inno_setup.script.language.file_type

import com.intellij.extapi.psi.PsiFileBase
import com.intellij.openapi.fileTypes.FileType
import com.intellij.psi.FileViewProvider
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiTreeUtil
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.parser.IsPreprocessorHost
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.parser.IsPreprocessorIncludeProblem
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.parser.contentTracker
import org.pcsoft.intellij.plugin.inno_setup.preprocessor.language.parser.psi.IsPreprocessorDirective
import org.pcsoft.intellij.plugin.inno_setup.script.language.feature.include.IsEffectiveScriptProblems
import org.pcsoft.intellij.plugin.inno_setup.script.language.parser.section.findSections
import org.pcsoft.intellij.plugin.inno_setup.script.language.parser.section.psi.IsSectionConstant
import org.pcsoft.intellij.plugin.inno_setup.script.language.parser.section.valueText

/**
 * PSI file for Inno Setup script files (`.iss`). Implements [IsPreprocessorHost] so the (lower-layer) ISPP
 * preprocessor module can ask the script for its two host-aware behaviours without depending on section PSI.
 */
open class IsScriptFile(viewProvider: FileViewProvider) : PsiFileBase(viewProvider, IsScriptLanguage),
    IsPreprocessorHost {

    override fun getFileType(): FileType = viewProvider.fileType

    /** A `#define`/`#dim` name is "used" when referenced as a `{#Name}` constant anywhere in this script. */
    override fun isPreprocessorNameReferencedAsConstant(name: String): Boolean =
        name.lowercase() in CachedValuesManager.getCachedValue(this) {
            CachedValueProvider.Result.create(collectPreprocessorConstants(this), contentTracker)
        }

    /** Problems an `#include` introduces into the combined effective script (flag conflicts, missing files, …). */
    override fun includeProblems(directive: IsPreprocessorDirective): List<IsPreprocessorIncludeProblem> =
        IsEffectiveScriptProblems.forHost(this)[directive]
            ?.map { IsPreprocessorIncludeProblem(it.severity, it.message) }
            ?: emptyList()
}

/** The lower-case names of all `{#Name}` constants in [file]. */
private fun collectPreprocessorConstants(file: IsScriptFile): Set<String> =
    PsiTreeUtil.findChildrenOfType(file, IsSectionConstant::class.java)
        .map { it.constantBody.text.trim() }
        .filter { it.startsWith("#") }
        .mapTo(LinkedHashSet()) { it.trimStart('#').trim().lowercase() }

/**
 * The texts of all `\[CustomMessages]` entries by message name without its language prefix, collected once per content. Of
 * several languages the last one wins.
 */
internal val IsScriptFile.customMessageTexts: Map<String, String?>
    get() = CachedValuesManager.getCachedValue(this) {
        CachedValueProvider.Result.create(
            findSections("CustomMessages")
                .flatMap { it.directiveEntryList }
                .associate { it.keyText().substringAfterLast('.') to it.valueText },
            contentTracker,
        )
    }
