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

import com.intellij.lang.PsiBuilder
import com.intellij.lang.parser.GeneratedParserUtilBase

/** The functions called by the generated parsers of the plugin, see `parserUtilClass` in the grammars. */
object IsParserUtil : GeneratedParserUtilBase() {

    /**
     * Deepest call level at which a `{…}` constant is still parsed as such. Three levels belong to each constant inside
     * another one, so this allows about 50 of them; a constant inside a string takes twice as many.
     */
    private const val MAX_CONSTANT_LEVEL = 160

    /**
     * Whether a `{…}` constant may continue at the call [level] of the parser. When the closing brace is missing, everything
     * read so far is parsed once more for each enclosing constant. The platform only stops that after several hundred levels
     * and reports an error then, while a script never nests more than a handful of constants.
     */
    @JvmStatic
    @Suppress("UNUSED_PARAMETER") // the signature is given by the generated parser
    fun constantAllowed(builder: PsiBuilder, level: Int): Boolean = level <= MAX_CONSTANT_LEVEL
}
