package com.qvlx.requirements

import com.qvlx.traceevidence.TraceEvidenceDiff
import com.qvlx.traceevidence.TraceEvidenceExitCode
import com.qvlx.traceevidence.TraceEvidenceIssueReference
import com.qvlx.traceevidence.TraceEvidenceMatrixRow
import com.qvlx.traceevidence.TraceEvidenceVerificationResult
import com.qvlx.traceevidence.TraceEvidenceVerifier
import java.nio.file.InvalidPathException
import java.nio.file.Path

object CiEvidenceLogic {
    fun verify(currentPath: String, baselinePath: String?): TraceEvidenceVerificationResult {
        val current = try {
            Path.of(currentPath)
        } catch (exception: InvalidPathException) {
            return formatError(
                "Invalid current report path: ${exception.message ?: currentPath}",
                currentPath,
                baselinePath
            )
        }
        val baseline = if (baselinePath.isNullOrBlank()) {
            null
        } else {
            try {
                Path.of(baselinePath)
            } catch (exception: InvalidPathException) {
                return formatError(
                    "Invalid baseline report path: ${exception.message ?: baselinePath}",
                    currentPath,
                    baselinePath
                )
            }
        }
        return TraceEvidenceVerifier.verifyFiles(current, baseline)
    }

    fun renderGradleCommand(
        currentPath: String,
        baselinePath: String?,
        windows: Boolean = true
    ): String {
        val wrapper = if (windows) ".\\gradlew.bat" else "./gradlew"
        return buildString {
            append(wrapper)
            append(" verifyTraceEvidence ")
            append(gradleProperty("traceEvidence", currentPath))
            if (!baselinePath.isNullOrBlank()) {
                append(' ')
                append(gradleProperty("traceBaselineEvidence", baselinePath))
            }
        }
    }

    fun present(result: TraceEvidenceVerificationResult): String = buildString {
        appendLine("Status: ${status(result.exitCode)}")
        appendLine("Exit code: ${result.exitCode.code}")
        appendLine("Current report: ${result.currentPath}")
        result.baselinePath?.let { appendLine("Baseline report: $it") }

        appendLine()
        appendLine("Format errors (${result.formatErrors.size})")
        result.formatErrors.sorted().forEach { appendLine("- $it") }

        appendLine()
        appendLine("Policy gaps (${result.policyGaps.size})")
        result.policyGaps.sortedWith(issueComparator).forEach {
            appendLine("- ${it.stableId} | ${it.kind} | priority ${it.priority} | ${singleLine(it.message)}")
        }

        appendLine()
        appendLine("Diff")
        result.diff?.let { appendDiff(it) } ?: appendLine("- No baseline diff requested or no valid current report")

        result.report?.let { report ->
            appendLine()
            appendLine("Report")
            appendLine("- schemaVersion: ${report.schemaVersion}")
            appendLine("- reportType: ${report.reportType}")
            appendLine("- artifacts: ${report.summary.artifactCount}")
            appendLine("- requirements: ${report.summary.requirementCount}")
            appendLine("- issues: ${report.summary.issueCount}")
            appendLine("- removed artifacts: ${report.summary.removedArtifactCount}")

            appendLine()
            append(renderRequirementMatrix(report.requirementMatrix))
        }
    }.trimEnd()

    fun renderRequirementMatrix(rows: List<TraceEvidenceMatrixRow>): String = buildString {
        appendLine("Requirement matrix (${rows.size})")
        rows.sortedWith(compareBy<TraceEvidenceMatrixRow>(
            { it.requirementId },
            { it.implementationIds.joinToString("\u0000") }
        )).forEach { row ->
            val links = row.externalLinks.map(::singleLine).sorted().ifEmpty { listOf("None") }
            val implementations = row.implementationIds.map(::singleLine).sorted().ifEmpty { listOf("None") }
            appendLine(
                "- ${singleLine(row.requirementId)} | " +
                    "external links: ${links.joinToString(", ")} | " +
                    "implementation IDs: ${implementations.joinToString(", ")}"
            )
        }
    }.trimEnd()

    fun failureResult(
        currentPath: String,
        baselinePath: String?,
        message: String
    ): TraceEvidenceVerificationResult = formatError(message, currentPath, baselinePath)

    private fun status(exitCode: TraceEvidenceExitCode): String = when (exitCode) {
        TraceEvidenceExitCode.SUCCESS -> "PASS"
        TraceEvidenceExitCode.POLICY_GAPS -> "POLICY_GAPS"
        TraceEvidenceExitCode.FORMAT_ERROR -> "FORMAT_ERROR"
    }

    private fun StringBuilder.appendDiff(diff: TraceEvidenceDiff) {
        appendItems("New artifacts", diff.newArtifacts)
        appendItems("Changed artifacts", diff.changedArtifacts)
        appendItems("Removed artifacts", diff.removedArtifacts)
        appendLine("- New issues (${diff.newIssues.size})")
        diff.newIssues.sortedWith(issueComparator).forEach {
            appendLine("  - ${it.stableId} | ${it.kind} | priority ${it.priority} | ${singleLine(it.message)}")
        }
    }

    private fun StringBuilder.appendItems(label: String, values: List<String>) {
        appendLine("- $label (${values.size})")
        values.sorted().forEach { appendLine("  - $it") }
    }

    private fun gradleProperty(name: String, value: String): String {
        require(value.isNotBlank()) { "$name path must not be blank" }
        require('\n' !in value && '\r' !in value && '"' !in value) {
            "$name path contains a character that cannot be safely copied to a shell command"
        }
        return "\"-P$name=$value\""
    }

    private fun formatError(
        message: String,
        currentPath: String,
        baselinePath: String?
    ): TraceEvidenceVerificationResult = TraceEvidenceVerificationResult(
        exitCode = TraceEvidenceExitCode.FORMAT_ERROR,
        currentPath = currentPath,
        baselinePath = baselinePath,
        report = null,
        diff = null,
        policyGaps = emptyList(),
        formatErrors = listOf(message)
    )

    private fun singleLine(value: String): String =
        value.replace('\r', ' ').replace('\n', ' ')

    private val issueComparator =
        compareBy<TraceEvidenceIssueReference>({ it.stableId }, { it.kind }, { it.message }, { it.priority })
}
