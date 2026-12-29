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

package org.pcsoft.intellij.plugin.inno_setup.settings

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.SearchableConfigurable
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.ui.components.JBLabel
import com.intellij.ui.dsl.builder.Align
import com.intellij.ui.dsl.builder.panel
import org.pcsoft.intellij.plugin.inno_setup.resources.PluginBundle
import org.pcsoft.intellij.plugin.inno_setup.script.settings.IsSettingsService
import java.io.File
import javax.swing.DefaultComboBoxModel
import javax.swing.JComponent
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

/**
 * IDE-wide settings page for the Inno Setup installation and version validation. These are
 * application-level (shared across all projects); the per-project build behaviour lives on the
 * separate [IsBuildSettingsConfigurable] sub-page.
 */
class IsSettingsConfigurable : SearchableConfigurable {

    /**
     * Version-list helpers used by the settings page and unit tests.
     */
    companion object {
        /** Stable id; used as the parent for the project-level build sub-page. */
        const val ID = "org.pcsoft.intellij.plugin.inno_setup.settings"

        /**
         * Selectable minimum versions per major version. Only versions that changed the script
         * language or the compiler are listed (7.0.2 and 7.1.1 brought no such change).
         */
        private val VERSIONS_BY_MAJOR = mapOf(
            6 to listOf("6.0", "6.1", "6.2", "6.3", "6.4", "6.5", "6.6", "6.7"),
            7 to listOf("7.0", "7.0.1", "7.1")
        )
        private val ALL_VERSIONS = VERSIONS_BY_MAJOR.values.flatten()
        private const val DEFAULT_LATEST = "6.7"

        /**
         * Returns the selectable minor versions for a detected major version.
         */
        fun versionsForMajor(major: Int?): List<String> =
            if (major != null) VERSIONS_BY_MAJOR[major] ?: ALL_VERSIONS
            else ALL_VERSIONS

        /**
         * Returns the latest known minor version for a detected major version.
         */
        fun latestForMajor(major: Int?): String =
            VERSIONS_BY_MAJOR[major]?.last() ?: DEFAULT_LATEST

        /**
         * Extracts the major version number from the text returned by the installation detector.
         */
        fun extractMajorFromDetected(detectedVersion: String?): Int? =
            detectedVersion?.let { Regex("\\d+").find(it)?.value?.toIntOrNull() }

        /**
         * Extracts the major version number from a saved minimum-version restriction.
         */
        fun extractMajorFromRestriction(restriction: String?): Int? =
            restriction?.let { Regex("^(\\d+)\\.").find(it)?.groupValues?.get(1)?.toIntOrNull() }
    }

    private val service get() = IsSettingsService.getInstance()

    private var pathField: TextFieldWithBrowseButton? = null
    private var versionLabel: JBLabel? = null
    private var validationLabel: JBLabel? = null
    private var minVersionCombo: ComboBox<String>? = null

    /** Number of the latest detection; a result carrying an older number is outdated and dropped. */
    private var detectionId = 0

    /** The saved minimum version until the detection started by [reset] has filled the version list. */
    private var pendingVersion: String? = null

    /** Suppresses the detection while [reset] fills the path field. */
    private var resetting = false

    /** What was found in an installation directory. */
    private class Detection(val version: String?, val compilerMissing: Boolean)

    /**
     * Returns the stable settings page id used by IntelliJ search.
     */
    override fun getId() = ID

    /**
     * Returns the display name shown in the Settings tree.
     */
    override fun getDisplayName() = PluginBundle.message("settings.inno_setup.display_name")

    /**
     * Builds the Swing component for the settings page.
     */
    override fun createComponent(): JComponent {
        val picker = TextFieldWithBrowseButton()
        pathField = picker
        versionLabel = JBLabel("–")
        validationLabel = JBLabel("")
        val combo = ComboBox<String>()
        minVersionCombo = combo

        picker.addBrowseFolderListener(
            null,
            FileChooserDescriptorFactory.createSingleFolderDescriptor()
                .withTitle("Select Inno Setup Installation Directory")
                .withDescription("Choose the folder containing ISCC.exe")
        )

        picker.textField.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent?) = refresh()
            override fun removeUpdate(e: DocumentEvent?) = refresh()
            override fun changedUpdate(e: DocumentEvent?) = refresh()
            private fun refresh() {
                if (!resetting) detect(picker.text.trim())
            }
        })

        return panel {
            group("Inno Setup Installation") {
                row("Installation directory:") { cell(picker).align(Align.FILL) }
                row("Detected version:") { cell(versionLabel!!) }
                row { cell(validationLabel!!) }
                row { comment("The directory must contain <b>ISCC.exe</b>.") }
            }
            group("Version Validation") {
                row("Minimum Inno Setup version:") { cell(combo) }
                row {
                    comment(
                        "Limits available version options to the detected major version. " +
                                "Used for version-aware warnings in <code>.iss</code> files."
                    )
                }
            }
        }
    }

    /**
     * Checks whether the current UI values differ from the persisted settings.
     */
    override fun isModified(): Boolean {
        // Treat a null/empty installation path equivalently: BaseState.string() collapses "" to null,
        // so a freshly cleared field would otherwise always read as modified.
        if ((pathField?.text?.trim() ?: "") != (service.state.installationPath ?: "")) return true
        return selectedVersion() != service.state.minInnoVersion
    }

    /**
     * Stores the current UI values in the persistent settings state.
     */
    override fun apply() {
        service.state.installationPath = pathField?.text?.trim() ?: ""
        service.state.minInnoVersion = selectedVersion()
    }

    /** The minimum version the page stands for: the saved one as long as the version list is not filled yet. */
    private fun selectedVersion(): String? = pendingVersion ?: minVersionCombo?.selectedItem?.toString()

    /**
     * Restores UI values from the persistent settings state.
     */
    override fun reset() {
        val path = service.state.installationPath ?: ""
        resetting = true
        try {
            pathField?.text = path
        } finally {
            resetting = false
        }
        // The detection rebuilds the combo for the detected major version and then restores the saved selection
        // if it is still valid for that major.
        pendingVersion = service.state.minInnoVersion
        detect(path.trim())
    }

    /**
     * Releases Swing component references owned by this configurable.
     */
    override fun disposeUIResources() {
        detectionId++
        pendingVersion = null
        pathField = null
        versionLabel = null
        validationLabel = null
        minVersionCombo = null
    }

    /**
     * Looks for an installation in [path] and shows the result. This starts `ISCC.exe` and may access a slow drive, so
     * it runs in the background; the version list is locked meanwhile.
     */
    private fun detect(path: String) {
        val id = ++detectionId
        if (path.isEmpty()) {
            show(Detection(version = null, compilerMissing = false))
            return
        }

        minVersionCombo?.isEnabled = false
        val settings = service
        val application = ApplicationManager.getApplication()
        application.executeOnPooledThread {
            val detection = Detection(settings.detectVersion(path), !File(path, "ISCC.exe").exists())
            // The settings dialog is modal; only Swing components are touched, so any modality state will do.
            application.invokeLater(
                { if (id == detectionId && pathField != null) show(detection) },
                ModalityState.any()
            )
        }
    }

    /** Shows [detection] in the labels and adapts the version list to it. */
    private fun show(detection: Detection) {
        val detected = detection.version
        versionLabel?.text = detected ?: "–"

        val detectedMajor = extractMajorFromDetected(detected)
        val newVersions = versionsForMajor(detectedMajor)

        minVersionCombo?.let { combo ->
            val currentItems = (0 until combo.itemCount).map { combo.getItemAt(it) }
            if (currentItems != newVersions) {
                // Major changed (or first population) — rebuild and default to latest minor
                val prevSelection = combo.selectedItem?.toString()
                val prevMajor = extractMajorFromRestriction(prevSelection)
                combo.model = DefaultComboBoxModel(newVersions.toTypedArray())
                // Keep selection only when the major version matches; otherwise pick latest
                combo.selectedItem =
                    if (prevMajor == detectedMajor && prevSelection in newVersions) prevSelection
                    else latestForMajor(detectedMajor)
            }
            // If items didn't change (same major), leave the current selection untouched
            pendingVersion?.takeIf { it in newVersions }?.let { combo.selectedItem = it }
            combo.isEnabled = true
        }
        pendingVersion = null

        validationLabel?.apply {
            text = if (detection.compilerMissing) "<html><font color='red'>Missing: ISCC.exe</font></html>" else ""
            isVisible = detection.compilerMissing
        }
    }
}
