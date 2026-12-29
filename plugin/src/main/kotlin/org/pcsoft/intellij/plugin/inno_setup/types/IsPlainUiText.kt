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

package org.pcsoft.intellij.plugin.inno_setup.types

/**
 * Makes names and paths taken from the project safe to show in the UI.
 *
 * Swing renders the text of labels and menu entries as HTML as soon as it starts with `<html>`, and several platform
 * components always do. Such HTML can load images, which would contact a server chosen by whoever wrote the project.
 */
object IsPlainUiText {

    /**
     * [text] with its angle brackets replaced by the similar looking `‹` and `›`, so it cannot contain any HTML tag. It
     * reads the same in plain and in HTML components, unlike escaped text. Only meant for display: the result is not
     * a valid name or path anymore.
     */
    fun of(text: String): String = text.replace('<', '‹').replace('>', '›')
}
