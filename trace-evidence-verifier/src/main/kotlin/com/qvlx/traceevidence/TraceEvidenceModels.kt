package com.qvlx.traceevidence

data class TraceEvidenceFramework(
    val id: String,
    val name: String
)

data class TraceEvidenceSummary(
    val artifactCount: Int,
    val issueCount: Int,
    val requirementCount: Int,
    val removedArtifactCount: Int
)

data class TraceEvidenceClassification(
    val value: String?,
    val description: String,
    val state: String
)

data class TraceEvidenceIssue(
    val kind: String,
    val message: String,
    val priority: Int
)

data class TraceEvidenceArtifact(
    val stableId: String,
    val displayName: String,
    val elementType: String,
    val parentClassName: String?,
    val hasAnnotation: Boolean,
    val requirementIds: List<String>,
    val externalLinks: List<String>,
    val requirementLinks: Map<String, List<String>>,
    val classification: TraceEvidenceClassification,
    val rationale: String,
    val traceabilityState: String,
    val issues: List<TraceEvidenceIssue>,
    val reverseTraceCount: Int,
    val baselineState: String
)

data class TraceEvidenceMatrixRow(
    val requirementId: String,
    val implementationIds: List<String>,
    val classifications: List<String>,
    val invalidClassifications: List<String>,
    val externalLinks: List<String>,
    val state: String,
    val externallyLinked: Boolean,
    val classificationConflict: Boolean
)

data class RemovedTraceEvidenceArtifact(
    val stableId: String,
    val fingerprint: String,
    val baselineState: String
)

enum class TraceEvidenceArtifactScope(val value: String) {
    ARTIFACTS_ONLY("ARTIFACTS_ONLY"),
    FULL_PROJECT_MATRIX("FULL_PROJECT_MATRIX")
}

data class TraceEvidenceReport(
    val schemaVersion: Int,
    val reportType: String,
    val generatedAtUtc: String,
    val scanScope: String,
    val framework: TraceEvidenceFramework,
    val configuration: String,
    val summary: TraceEvidenceSummary,
    val artifacts: List<TraceEvidenceArtifact>,
    val requirementMatrix: List<TraceEvidenceMatrixRow>,
    val removedArtifacts: List<RemovedTraceEvidenceArtifact>,
    val artifactScope: TraceEvidenceArtifactScope? = null
)

enum class TraceEvidenceExitCode(val code: Int) {
    SUCCESS(0),
    POLICY_GAPS(1),
    FORMAT_ERROR(2)
}

data class TraceEvidenceVerificationOptions(
    val failOnDrift: Boolean = false,
    val failOnFormat: Boolean = true,
    val failOnPolicy: Boolean = true
)

data class TraceEvidenceIssueReference(
    val stableId: String,
    val kind: String,
    val message: String,
    val priority: Int
)

data class TraceEvidenceDiff(
    val newArtifacts: List<String>,
    val changedArtifacts: List<String>,
    val removedArtifacts: List<String>,
    val newIssues: List<TraceEvidenceIssueReference>
)

data class TraceEvidenceVerificationResult(
    val exitCode: TraceEvidenceExitCode,
    val currentPath: String,
    val baselinePath: String?,
    val report: TraceEvidenceReport?,
    val diff: TraceEvidenceDiff?,
    val policyGaps: List<TraceEvidenceIssueReference>,
    val formatErrors: List<String>
) {
    fun renderText(): String = buildString {
        appendLine("traceEvidenceVerification")
        appendLine("status=${if (exitCode == TraceEvidenceExitCode.SUCCESS) "PASS" else exitCode.name}")
        appendLine("current=$currentPath")
        baselinePath?.let { appendLine("baseline=$it") }

        if (report == null) {
            appendList("formatErrors", formatErrors)
        } else {
            appendLine("schemaVersion=${report.schemaVersion}")
            appendLine("reportType=${report.reportType}")
            appendLine("artifactCount=${report.summary.artifactCount}")
            appendLine("issueCount=${report.summary.issueCount}")
            appendLine("requirementCount=${report.summary.requirementCount}")
            appendLine("removedArtifactCount=${report.summary.removedArtifactCount}")
            appendLine("artifactScope=${report.artifactScope?.value ?: "ARTIFACTS_ONLY (legacy)"}")
            appendLine("policyGapCount=${policyGaps.size}")
            policyGaps.forEach {
                appendLine("policyGap=${it.stableId}|${it.kind}|${it.priority}|${it.message.replace('\n', ' ')}")
            }
            diff?.let {
                appendLine("newArtifactCount=${it.newArtifacts.size}")
                it.newArtifacts.forEach { id -> appendLine("newArtifact=$id") }
                appendLine("changedArtifactCount=${it.changedArtifacts.size}")
                it.changedArtifacts.forEach { id -> appendLine("changedArtifact=$id") }
                appendLine("removedArtifactDiffCount=${it.removedArtifacts.size}")
                it.removedArtifacts.forEach { id -> appendLine("removedArtifact=$id") }
                appendLine("newIssueCount=${it.newIssues.size}")
                it.newIssues.forEach { issue ->
                    appendLine(
                        "newIssue=${issue.stableId}|${issue.kind}|${issue.priority}|" +
                            issue.message.replace('\n', ' ')
                    )
                }
            }
        }
    }.trimEnd()

    private fun StringBuilder.appendList(label: String, values: List<String>) {
        appendLine("$label=${values.size}")
        values.forEach { appendLine("$label=$it") }
    }
}
