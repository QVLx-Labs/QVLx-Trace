package com.qvlx.requirements

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.project.Project

@Service(Service.Level.PROJECT)
@State(name = "RequirementsComplianceSettings", storages = [Storage("requirements-traceability.xml")])
class RequirementsComplianceSettings : PersistentStateComponent<RequirementsComplianceSettings.State> {
    data class State(
        var schemaVersion: Int = 5,
        var frameworkId: String = "DO178C",
        var customLabels: String = "",
        var customLabelsByFramework: MutableMap<String, String> = mutableMapOf(),
        var jiraBaseUrl: String = "",
        var requireClassification: Boolean = false,
        var requireExternalLink: Boolean = false,
        var requireDescription: Boolean = false,
        var traceBaseline: String = "",
        var traceBaselineCapturedAt: String = "",
        var traceBaselineSignature: String = "",
        var traceBaselineContext: String = ""
    )

    private var state = State()

    override fun getState(): State = state

    override fun loadState(state: State) {
        this.state = state
        val currentProfile = ComplianceFrameworks.get(this.state.frameworkId)
        if (this.state.schemaVersion < 5 &&
            this.state.customLabels.isNotBlank() &&
            currentProfile.taxonomySource == ComplianceFrameworks.TaxonomySource.PROJECT_DEFINED
        ) {
            this.state.customLabelsByFramework[currentProfile.id] =
                normalizeCustomLabels(this.state.customLabels)
        }
        this.state.schemaVersion = 5
    }

    fun profile(): ComplianceFrameworks.Profile {
        val selected = ComplianceFrameworks.get(state.frameworkId)
        return ComplianceFrameworks.withCustomLabels(selected, customLabelsFor(selected.id))
    }

    fun frameworkId(): String = state.frameworkId
    fun customLabels(): String = state.customLabels
    fun customLabelsFor(frameworkId: String): String =
        state.customLabelsByFramework[frameworkId].orEmpty()
    fun jiraBaseUrl(): String = state.jiraBaseUrl
    fun requireClassification(): Boolean = state.requireClassification
    fun requireExternalLink(): Boolean = state.requireExternalLink
    fun requireDescription(): Boolean = state.requireDescription
    fun traceBaseline(): List<TraceBaselineEntry> = TraceBaseline.decode(state.traceBaseline)
    fun traceBaselineCapturedAt(): String = state.traceBaselineCapturedAt
    fun traceBaselineIsTrusted(): Boolean {
        val entries = traceBaseline()
        return entries.isNotEmpty() && TraceBaseline.verify(
            entries,
            "${state.traceBaselineCapturedAt}\n${state.traceBaselineContext}",
            BaselineTrustStore.key(),
            state.traceBaselineSignature
        )
    }
    fun jiraUrlFor(issueKey: String): String? {
        if (!issueKey.matches(Regex("[A-Z][A-Z0-9_]*-\\d+"))) return null
        val base = state.jiraBaseUrl.trim().trimEnd('/')
        val uri = runCatching { java.net.URI(base) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true) ||
            uri.host.isNullOrBlank() ||
            uri.rawUserInfo != null ||
            uri.rawQuery != null ||
            uri.rawFragment != null ||
            uri.path !in setOf("", "/")
        ) return null
        return "$base/browse/$issueKey".takeIf(RequirementsLinks::isValidJiraUrl)
    }

    fun update(
        frameworkId: String,
        customLabels: String,
        jiraBaseUrl: String,
        requireClassification: Boolean,
        requireExternalLink: Boolean,
        requireDescription: Boolean
    ) {
        state.schemaVersion = 5
        state.frameworkId = ComplianceFrameworks.get(frameworkId).id
        state.customLabels = normalizeCustomLabels(customLabels)
        state.customLabelsByFramework[state.frameworkId] = state.customLabels
        state.jiraBaseUrl = jiraBaseUrl.trim().trimEnd('/')
        state.requireClassification = requireClassification
        state.requireExternalLink = requireExternalLink
        state.requireDescription = requireDescription
    }

    fun baselineContextMatches(context: String): Boolean = state.traceBaselineContext == context
    fun traceBaselineContext(): String = state.traceBaselineContext

    fun captureTraceBaseline(
        entries: List<TraceBaselineEntry>,
        capturedAtUtc: String,
        context: String
    ) {
        state.schemaVersion = 5
        state.traceBaseline = TraceBaseline.encode(entries)
        state.traceBaselineCapturedAt = capturedAtUtc
        state.traceBaselineContext = context
        state.traceBaselineSignature = TraceBaseline.sign(
            entries,
            "$capturedAtUtc\n$context",
            BaselineTrustStore.key()
        )
    }

    fun clearTraceBaseline() {
        state.traceBaseline = ""
        state.traceBaselineCapturedAt = ""
        state.traceBaselineSignature = ""
        state.traceBaselineContext = ""
    }

    fun updateCustomLabelsFor(frameworkId: String, customLabels: String) {
        val selected = ComplianceFrameworks.get(frameworkId)
        if (selected.taxonomySource == ComplianceFrameworks.TaxonomySource.PROJECT_DEFINED) {
            state.customLabelsByFramework[selected.id] = normalizeCustomLabels(customLabels)
        }
    }

    fun exportMetadata(): String =
        "${QvlxBrand.PRODUCT} profile=${state.frameworkId}; schema=${state.schemaVersion}; " +
            "classificationName=${profile().classificationName}; taxonomySource=${profile().taxonomySource}; " +
            "canonicalLabels=${profile().classifications.joinToString("|") { it.label }}; " +
            "classificationRequired=${state.requireClassification}; externalLinkRequired=${state.requireExternalLink}; " +
            "descriptionRequired=${state.requireDescription}; baselineCapturedAt=${state.traceBaselineCapturedAt.ifBlank { "none" }}; " +
            "baselineTrust=${if (traceBaselineIsTrusted()) "local-authenticated" else "untrusted"}; " +
            "baselineContext=${state.traceBaselineContext.ifBlank { "none" }}"

    companion object {
        fun getInstance(project: Project): RequirementsComplianceSettings =
            project.getService(RequirementsComplianceSettings::class.java)

        fun normalizeCustomLabels(value: String): String =
            value.split(',', '\n')
                .map(String::trim)
                .filter(String::isNotEmpty)
                .fold(mutableListOf<String>()) { labels, label ->
                    if (labels.none { it.equals(label, ignoreCase = true) }) labels += label
                    labels
                }
                .joinToString(", ")
    }
}
