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

package org.pcsoft.intellij.plugin.inno_setup.script

import org.pcsoft.intellij.plugin.inno_setup.resources.IsIcons
import org.pcsoft.intellij.plugin.inno_setup.script.types.IsSectionType
import javax.swing.Icon

/**
 * The icon characterising a section by the entry syntax it uses: `=` for a directive section such as
 * \[Setup], `:` for a parameter section such as \[Files], and the script icon for the free-form Pascal
 * \[Code] section.
 *
 * Used wherever a section is presented before its entries are visible — the section-name completion and
 * the inlay hint inside the `[…]` header — so the syntax of the section is known before the first entry
 * is typed. An unknown [type] (a section the specification does not describe) gets no icon.
 */
fun IsIcons.forSectionType(type: IsSectionType?): Icon? = when (type) {
    IsSectionType.DIRECTIVE -> DirectiveEntry
    IsSectionType.PARAMETER -> ParameterEntry
    IsSectionType.CODE -> ScriptFile
    null -> null
}
