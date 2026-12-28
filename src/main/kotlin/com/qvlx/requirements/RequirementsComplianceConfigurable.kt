package com.qvlx.requirements

import com.intellij.openapi.options.Configurable
import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.text.StringUtil
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.FormBuilder
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JCheckBox
import javax.swing.JPanel
import javax.swing.JTextField

class RequirementsComplianceConfigurable(private val project: Project) : Configurable {
    private val framework = JComboBox(ComplianceFrameworks.profiles.toTypedArray())
    private val customLabels = JTextField()
    private val jiraBaseUrl = JTextField()
    private val requireClassification =
        JCheckBox("Require a classification on every @Requirements annotation and #[requirements] marker")
    private val requireExternalLink = JCheckBox("Require at least one valid Jira issue link")
    private val requireDescription = JCheckBox("Require an implementation-rationale description")
    private val note = JBLabel()
    private var panel: JPanel? = null
    private val pendingCustomLabels = mutableMapOf<String, String>()
    private var displayedFrameworkId: String? = null
    private var resetting = false

    init {
        framework.addActionListener {
            if (!resetting) saveDisplayedLabels()
            updateDisplayedLabels()
            updateHelp()
        }
    }

    override fun getDisplayName(): String = "QVLx Trace"

    override fun createComponent(): JComponent {
        panel = FormBuilder.createFormBuilder()
            .addLabeledComponent("Compliance framework:", framework)
            .addLabeledComponent("Custom classifications (most critical first; comma-separated):", customLabels)
            .addLabeledComponent("Jira base URL (optional, e.g. https://company.atlassian.net):", jiraBaseUrl)
            .addComponent(requireClassification)
            .addComponent(requireExternalLink)
            .addComponent(requireDescription)
            .addComponent(note)
            .addComponent(JBLabel("This profile controls labels and ordering only. It does not determine compliance or replace an approved safety assessment."))
            .panel
        reset()
        return panel!!
    }

    override fun isModified(): Boolean {
        val settings = RequirementsComplianceSettings.getInstance(project)
        val selected = framework.selectedItem as? ComplianceFrameworks.Profile
        val currentProfileModified = selected?.let {
            customLabels.text != settings.customLabelsFor(it.id)
        } ?: false
        val otherProfilesModified = pendingCustomLabels.any { (id, labels) ->
            labels != settings.customLabelsFor(id)
        }
        return selected?.id != settings.frameworkId() || currentProfileModified || otherProfilesModified ||
            jiraBaseUrl.text.trim().trimEnd('/') != settings.jiraBaseUrl() ||
            requireClassification.isSelected != settings.requireClassification() ||
            requireExternalLink.isSelected != settings.requireExternalLink() ||
            requireDescription.isSelected != settings.requireDescription()
    }

    override fun apply() {
        val selected = framework.selectedItem as? ComplianceFrameworks.Profile ?: return
        saveDisplayedLabels()
        val settings = RequirementsComplianceSettings.getInstance(project)
        pendingCustomLabels.forEach(settings::updateCustomLabelsFor)
        settings.update(
            selected.id,
            customLabels.text,
            jiraBaseUrl.text,
            requireClassification.isSelected,
            requireExternalLink.isSelected,
            requireDescription.isSelected
        )
        customLabels.text = RequirementsComplianceSettings.normalizeCustomLabels(customLabels.text)
        DaemonCodeAnalyzer.getInstance(project).restart()
        RequirementsToolWindowFactory.getInstance(project)?.refresh()
    }

    override fun reset() {
        resetting = true
        val settings = RequirementsComplianceSettings.getInstance(project)
        val selected = ComplianceFrameworks.get(settings.frameworkId())
        pendingCustomLabels.clear()
        ComplianceFrameworks.profiles.forEach {
            pendingCustomLabels[it.id] = settings.customLabelsFor(it.id)
        }
        framework.selectedItem = selected
        displayedFrameworkId = selected.id
        customLabels.text = settings.customLabelsFor(selected.id)
        jiraBaseUrl.text = settings.jiraBaseUrl()
        requireClassification.isSelected = settings.requireClassification()
        requireExternalLink.isSelected = settings.requireExternalLink()
        requireDescription.isSelected = settings.requireDescription()
        updateHelp()
        resetting = false
    }

    override fun disposeUIResources() {
        panel = null
    }

    private fun updateHelp() {
        val selected = framework.selectedItem as? ComplianceFrameworks.Profile
        note.text = selected?.let {
            "<html>${StringUtil.escapeXmlEntities("${it.classificationName}: ${it.note}")}<br>" +
                "${StringUtil.escapeXmlEntities(ComplianceFrameworks.labelGuide(it))}</html>"
        } ?: ""
        customLabels.isEnabled =
            selected?.taxonomySource == ComplianceFrameworks.TaxonomySource.PROJECT_DEFINED
    }

    private fun saveDisplayedLabels() {
        displayedFrameworkId?.let { pendingCustomLabels[it] = customLabels.text }
    }

    private fun updateDisplayedLabels() {
        if (resetting) return
        val selected = framework.selectedItem as? ComplianceFrameworks.Profile ?: return
        displayedFrameworkId = selected.id
        customLabels.text = pendingCustomLabels[selected.id].orEmpty()
    }
}
