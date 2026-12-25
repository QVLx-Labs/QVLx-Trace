package com.qvlx.traceevidence

import java.nio.file.Path

object TraceEvidenceVerifier {
    fun verifyFiles(
        currentPath: Path,
        baselinePath: Path? = null,
        options: TraceEvidenceVerificationOptions = TraceEvidenceVerificationOptions()
    ): TraceEvidenceVerificationResult {
        val currentLabel = currentPath.toString()
        val baselineLabel = baselinePath?.toString()
        val current = try {
            TraceEvidenceJsonReader.read(currentPath)
        } catch (exception: TraceEvidenceFormatException) {
            return invalid(currentLabel, baselineLabel, exception.message ?: "invalid current report", options)
        }

        val currentErrors = TraceEvidenceConsistency.validate(current)
        if (currentErrors.isNotEmpty()) {
            return invalid(currentLabel, baselineLabel, currentErrors, options)
        }

        val baseline = baselinePath?.let {
            try {
                TraceEvidenceJsonReader.read(it)
            } catch (exception: TraceEvidenceFormatException) {
                return invalid(
                    currentLabel,
                    baselineLabel,
                    "baseline report: ${exception.message ?: "invalid baseline report"}",
                    options
                )
            }
        }
        if (baseline != null) {
            val baselineErrors = TraceEvidenceConsistency.validate(baseline)
            if (baselineErrors.isNotEmpty()) {
                return invalid(
                    currentLabel,
                    baselineLabel,
                    baselineErrors.map { "baseline report: $it" },
                    options
                )
            }
        }

        val policyGaps = policyGaps(current)
        val diff = baseline?.let { compare(it, current) }
        val exitCode = exitCode(policyGaps, diff, options)
        return TraceEvidenceVerificationResult(
            exitCode = exitCode,
            currentPath = currentLabel,
            baselinePath = baselineLabel,
            report = current,
            diff = diff,
            policyGaps = policyGaps,
            formatErrors = emptyList()
        )
    }

    fun verify(
        current: TraceEvidenceReport,
        baseline: TraceEvidenceReport? = null,
        options: TraceEvidenceVerificationOptions = TraceEvidenceVerificationOptions()
    ): TraceEvidenceVerificationResult {
        val errors = TraceEvidenceConsistency.validate(current)
        if (errors.isNotEmpty()) {
            return invalid("<report>", null, errors, options)
        }
        if (baseline != null) {
            val baselineErrors = TraceEvidenceConsistency.validate(baseline)
            if (baselineErrors.isNotEmpty()) {
                return invalid(
                    "<report>",
                    "<baseline>",
                    baselineErrors.map { "baseline report: $it" },
                    options
                )
            }
        }
        val policyGaps = policyGaps(current)
        val diff = baseline?.let { compare(it, current) }
        return TraceEvidenceVerificationResult(
            exitCode = exitCode(policyGaps, diff, options),
            currentPath = "<report>",
            baselinePath = baseline?.let { "<baseline>" },
            report = current,
            diff = diff,
            policyGaps = policyGaps,
            formatErrors = emptyList()
        )
    }

    private fun compare(baseline: TraceEvidenceReport, current: TraceEvidenceReport): TraceEvidenceDiff {
        val old = baseline.artifacts.associateBy { it.stableId }
        val new = current.artifacts.associateBy { it.stableId }
        val oldIssues = baseline.artifacts.flatMap(::issueReferences).toSet()
        return TraceEvidenceDiff(
            newArtifacts = (new.keys - old.keys).sorted(),
            changedArtifacts = (new.keys intersect old.keys)
                .filter { withoutBaselineState(new.getValue(it)) != withoutBaselineState(old.getValue(it)) }
                .sorted(),
            removedArtifacts = (old.keys - new.keys).sorted(),
            newIssues = (current.artifacts.flatMap(::issueReferences).toSet() - oldIssues)
                .sortedWith(issueComparator)
        )
    }

    private fun policyGaps(report: TraceEvidenceReport): List<TraceEvidenceIssueReference> =
        report.artifacts.flatMap(::issueReferences)
            .sortedWith(issueComparator)

    private fun issueReferences(artifact: TraceEvidenceArtifact): List<TraceEvidenceIssueReference> =
        artifact.issues.map {
            TraceEvidenceIssueReference(artifact.stableId, it.kind, it.message, it.priority)
        }

    private fun withoutBaselineState(artifact: TraceEvidenceArtifact): TraceEvidenceArtifact =
        artifact.copy(baselineState = "NOT_CAPTURED")

    private fun exitCode(
        policyGaps: List<TraceEvidenceIssueReference>,
        diff: TraceEvidenceDiff?,
        options: TraceEvidenceVerificationOptions
    ): TraceEvidenceExitCode =
        if ((options.failOnPolicy && policyGaps.isNotEmpty()) ||
            (options.failOnDrift && diff?.hasDrift() == true)
        ) {
            TraceEvidenceExitCode.POLICY_GAPS
        } else {
            TraceEvidenceExitCode.SUCCESS
        }

    private fun invalid(
        currentPath: String,
        baselinePath: String?,
        error: String,
        options: TraceEvidenceVerificationOptions = TraceEvidenceVerificationOptions()
    ): TraceEvidenceVerificationResult = invalid(currentPath, baselinePath, listOf(error), options)

    private fun invalid(
        currentPath: String,
        baselinePath: String?,
        errors: List<String>,
        options: TraceEvidenceVerificationOptions = TraceEvidenceVerificationOptions()
    ): TraceEvidenceVerificationResult = TraceEvidenceVerificationResult(
        exitCode = if (options.failOnFormat) {
            TraceEvidenceExitCode.FORMAT_ERROR
        } else {
            TraceEvidenceExitCode.SUCCESS
        },
        currentPath = currentPath,
        baselinePath = baselinePath,
        report = null,
        diff = null,
        policyGaps = emptyList(),
        formatErrors = errors,
    )

    private val issueComparator =
        compareBy<TraceEvidenceIssueReference>({ it.stableId }, { it.kind }, { it.message }, { it.priority })

    private fun TraceEvidenceDiff.hasDrift(): Boolean =
        newArtifacts.isNotEmpty() ||
            changedArtifacts.isNotEmpty() ||
            removedArtifacts.isNotEmpty() ||
            newIssues.isNotEmpty()
}

object TraceEvidenceConsistency {
    fun validate(report: TraceEvidenceReport): List<String> {
        val errors = mutableListOf<String>()
        if (report.reportType != TraceEvidenceJsonReader.EXPECTED_REPORT_TYPE) {
            errors += "$.reportType: unsupported report type '${report.reportType}'"
        }
        if (report.schemaVersion != TraceEvidenceJsonReader.EXPECTED_SCHEMA_VERSION) {
            errors += "$.schemaVersion: unsupported schema version ${report.schemaVersion}"
        }

        val artifactIds = report.artifacts.map { it.stableId }
        duplicateValues(artifactIds).forEach { errors += "$.artifacts: duplicate stableId '$it'" }
        val removedIds = report.removedArtifacts.map { it.stableId }
        duplicateValues(removedIds).forEach { errors += "$.removedArtifacts: duplicate stableId '$it'" }
        (artifactIds.toSet() intersect removedIds.toSet()).forEach {
            errors += "$.removedArtifacts: '$it' is also present as an active artifact"
        }

        if (report.summary.artifactCount != report.artifacts.size) {
            errors += "$.summary.artifactCount: expected ${report.artifacts.size} but found ${report.summary.artifactCount}"
        }
        if (report.summary.issueCount != report.artifacts.sumOf { it.issues.size }) {
            errors += "$.summary.issueCount: does not equal the number of artifact issues"
        }
        if (report.summary.requirementCount != report.requirementMatrix.size) {
            errors +=
                "$.summary.requirementCount: expected ${report.requirementMatrix.size} but found ${report.summary.requirementCount}"
        }
        if (report.summary.removedArtifactCount != report.removedArtifacts.size) {
            errors +=
                "$.summary.removedArtifactCount: expected ${report.removedArtifacts.size} " +
                "but found ${report.summary.removedArtifactCount}"
        }

        val artifactsById = report.artifacts.groupBy { it.stableId }
        val fullProjectMatrix = report.artifactScope == TraceEvidenceArtifactScope.FULL_PROJECT_MATRIX
        val matrixIds = report.requirementMatrix.map { it.requirementId }
        duplicateValues(matrixIds).forEach { errors += "$.requirementMatrix: duplicate requirementId '$it'" }
        val expectedMatrix = report.artifacts
            .flatMap { artifact -> artifact.requirementIds.map { it to artifact } }
            .groupBy({ it.first }, { it.second })
        val rowsById = report.requirementMatrix.groupBy { it.requirementId }

        (expectedMatrix.keys - rowsById.keys).sorted().forEach {
            errors += "$.requirementMatrix: missing row for requirement '$it'"
        }
        if (!fullProjectMatrix) {
            (rowsById.keys - expectedMatrix.keys).sorted().forEach {
                errors += "$.requirementMatrix: unanchored requirement '$it' has no artifact implementation"
            }
        }

        report.requirementMatrix.forEachIndexed { index, row ->
            val path = "$.requirementMatrix[$index]"
            duplicateValues(row.implementationIds).forEach {
                errors += "$path.implementationIds: duplicate artifact '$it'"
            }
            duplicateValues(row.classifications.map(String::lowercase)).forEach {
                errors += "$path.classifications: duplicate classification '$it' (case-insensitive)"
            }
            duplicateValues(row.invalidClassifications).forEach {
                errors += "$path.invalidClassifications: duplicate classification '$it'"
            }
            duplicateValues(row.externalLinks).forEach {
                errors += "$path.externalLinks: duplicate link '$it'"
            }
            val implementationIdSet = row.implementationIds.toSet()
            val expectedImplementations = expectedMatrix[row.requirementId].orEmpty().map { it.stableId }.toSet()
            val knownImplementationIds = if (fullProjectMatrix) {
                implementationIdSet intersect artifactIds.toSet()
            } else {
                implementationIdSet
            }
            if (!fullProjectMatrix) {
                (implementationIdSet - artifactIds.toSet()).sorted().forEach {
                    errors += "$path.implementationIds: unknown artifact '$it'"
                }
            }
            (expectedImplementations - implementationIdSet).sorted().forEach {
                errors += "$path.implementationIds: missing referenced artifact '$it'"
            }
            (knownImplementationIds - expectedImplementations).sorted().forEach {
                errors += "$path.implementationIds: artifact '$it' is not linked to '${row.requirementId}'"
            }
            row.implementationIds.mapNotNull(artifactsById::get).forEach { matchingArtifacts ->
                matchingArtifacts.forEach { artifact ->
                    if (row.requirementId !in artifact.requirementIds) {
                        errors += "$path.implementationIds: '${artifact.stableId}' does not contain the requirement"
                    }
                }
            }
            expectedMatrix[row.requirementId].orEmpty().forEach { artifact ->
                val value = artifact.classification.value?.takeIf(String::isNotBlank)
                if (artifact.classification.state == "VALID" && value != null &&
                    row.classifications.none { it.equals(value, ignoreCase = true) }
                ) {
                    errors += "$path.classifications: missing classification for '${artifact.stableId}'"
                }
                if (artifact.classification.state == "INVALID" && value != null &&
                    value !in row.invalidClassifications
                ) {
                    errors += "$path.invalidClassifications: missing classification for '${artifact.stableId}'"
                }
                val links = artifact.requirementLinks[row.requirementId].orEmpty().ifEmpty {
                    if (artifact.requirementIds.size == 1) artifact.externalLinks else emptyList()
                }
                (links - row.externalLinks.toSet()).sorted().forEach { link ->
                    errors += "$path.externalLinks: missing link '$link' for '${artifact.stableId}'"
                }
            }
            if (row.externallyLinked != row.externalLinks.isNotEmpty()) {
                errors += "$path.externallyLinked: inconsistent with externalLinks"
            }
            val expectedConflict = row.classifications.map(String::lowercase).distinct().size > 1
            if (row.classificationConflict != expectedConflict) {
                errors += "$path.classificationConflict: inconsistent with classifications"
            }
            val expectedState = when {
                expectedConflict -> "Conflicting classifications"
                row.invalidClassifications.isNotEmpty() -> "Invalid classification requires review"
                row.externalLinks.isEmpty() -> "External link needed"
                else -> "Linked for review"
            }
            if (row.state != expectedState) {
                errors += "$path.state: expected '$expectedState'"
            }
        }

        report.artifacts.forEachIndexed { index, artifact ->
            val path = "$.artifacts[$index]"
            duplicateValues(artifact.requirementIds).forEach {
                errors += "$path.requirementIds: duplicate requirement '$it'"
            }
            artifact.requirementIds.filter(String::isBlank).forEach {
                errors += "$path.requirementIds: requirement identifiers must not be blank"
            }
            (artifact.requirementLinks.keys - artifact.requirementIds.toSet()).sorted().forEach {
                errors += "$path.requirementLinks: key '$it' is not present in requirementIds"
            }
            if (artifact.classification.state == "MISSING" &&
                !artifact.classification.value.isNullOrBlank()
            ) {
                errors += "$path.classification.state: MISSING requires a null or blank value"
            }
            if (artifact.classification.state != "MISSING" &&
                artifact.classification.value.isNullOrBlank()
            ) {
                errors += "$path.classification.state: non-MISSING requires a value"
            }
            val reverseCount = artifact.requirementIds.sumOf { requirementId ->
                rowsById[requirementId]?.firstOrNull()?.implementationIds?.size ?: 0
            }
            if (artifact.reverseTraceCount != reverseCount) {
                errors += "$path.reverseTraceCount: expected $reverseCount but found ${artifact.reverseTraceCount}"
            }
            duplicateIssues(artifact.issues).forEach {
                errors += "$path.issues: duplicate issue '${it.kind}|${it.message}|${it.priority}'"
            }
        }
        return errors.sorted()
    }

    private fun duplicateValues(values: List<String>): List<String> =
        values.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.sorted()

    private fun duplicateIssues(issues: List<TraceEvidenceIssue>): List<TraceEvidenceIssue> =
        issues.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            .sortedWith(compareBy({ it.kind }, { it.message }, { it.priority }))
}
