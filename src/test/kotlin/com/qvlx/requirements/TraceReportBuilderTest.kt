package com.qvlx.requirements

import com.qvlx.traceevidence.TraceEvidenceExitCode
import com.qvlx.traceevidence.TraceEvidenceVerifier
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

class TraceReportBuilderTest {
    @Test
    fun `report is deterministic and includes reverse trace state`() {
        val artifact = TraceArtifact(
            stableId = "Method:com.example.Controller.run()",
            displayName = "Controller.run()",
            elementType = "Method",
            requirementIds = listOf("REQ-1"),
            externalLinks = listOf("https://example.test/REQ-1"),
            classification = "A",
            classificationDescription = "Catastrophic",
            classificationIsValid = true,
            rationale = "Implements, reviewed behavior",
            hasAnnotation = true,
            parentClassName = "com.example.Controller",
            coverage = RequirementsCoverageCalculator.CoverageLevel.FULL
        )
        val analysis = TraceabilityAnalysis.evaluateArtifacts(
            listOf(artifact),
            TraceEvidencePolicy()
        )
        val context = TraceReportContext(
            generatedAtUtc = "2026-01-01T00:00:00Z",
            scanScope = "tests=false",
            frameworkId = "DO178C",
            frameworkName = "RTCA DO-178C",
            configuration = "schema=2"
        )

        val first = TraceReportBuilder.buildCsv(analysis, context)
        val second = TraceReportBuilder.buildCsv(analysis, context)

        assertEquals(first, second)
        assertTrue(first.contains("\"REQ-1\""))
        assertTrue(first.contains("\"Linked for review\""))
        assertTrue(first.contains("\"Implements, reviewed behavior\""))
        assertEquals(2, first.lineSequence().count())
        assertEquals(TraceReportBuilder.headers.size, parseCsvRow(first.lineSequence().last()).size)
    }

    @Test
    fun `report neutralizes formula-like content`() {
        val artifact = TraceArtifact(
            stableId = "Method:formula()",
            displayName = "formula()",
            elementType = "Method",
            requirementIds = listOf("=HYPERLINK(\"bad\")"),
            externalLinks = emptyList(),
            classification = null,
            classificationDescription = "",
            classificationIsValid = true,
            rationale = "+formula",
            hasAnnotation = true,
            parentClassName = null,
            coverage = RequirementsCoverageCalculator.CoverageLevel.PARTIAL
        )
        val analysis = TraceabilityAnalysis.evaluateArtifacts(
            listOf(artifact),
            TraceEvidencePolicy()
        )

        val csv = TraceReportBuilder.buildCsv(
            analysis,
            TraceReportContext("now", "all", "DO178C", "DO-178C", "schema=2")
        )

        assertTrue(csv.contains("\"'=HYPERLINK(\"\"bad\"\")\""))
        assertTrue(csv.contains("\"'+formula\""))
    }

    @Test
    fun `CSV cells neutralize formulas hidden by leading whitespace`() {
        assertEquals("\"'  =1+1\"", RequirementsReportCsv.encodeCell("  =1+1"))
        assertEquals("\"'\t@command\"", RequirementsReportCsv.encodeCell("\t@command"))
        assertEquals("\"'\n-1+2\"", RequirementsReportCsv.encodeCell("\n-1+2"))
        assertEquals("\"ordinary text\"", RequirementsReportCsv.encodeCell("ordinary text"))
    }

    @Test
    fun `report emits removed baseline artifacts explicitly`() {
        val analysis = TraceabilityAnalysis.evaluateArtifacts(
            emptyList(),
            TraceEvidencePolicy()
        )
        val removed = TraceBaselineEntry("Method:com.example.Removed.run()", "a".repeat(64))

        val csv = TraceReportBuilder.buildCsv(
            analysis,
            TraceReportContext("now", "all", "DO178C", "DO-178C", "schema=3"),
            removedArtifacts = listOf(removed)
        )

        assertTrue(csv.contains("\"com.example.Removed.run()\""))
        assertTrue(csv.contains("\"Removed from current scan\""))
        assertTrue(csv.contains("\"Removed since baseline\""))
    }

    @Test
    fun `filtered report retains full project reverse counts`() {
        val first = reportArtifact("Method:first()", listOf("REQ-1"))
        val second = reportArtifact("Method:second()", listOf("REQ-1"))
        val analysis = TraceabilityAnalysis.evaluateArtifacts(
            listOf(first, second),
            TraceEvidencePolicy()
        )

        val csv = TraceReportBuilder.buildCsv(
            analysis,
            TraceReportContext("now", "all", "DO178C", "DO-178C", "schema=4"),
            includedArtifactIds = setOf(first.stableId)
        )
        val dataRow = csv.lineSequence().last()

        assertFalse(dataRow.contains("second()"))
        assertTrue(dataRow.contains("\",\"2\",\"Linked for review\""))
    }

    @Test
    fun `json report is versioned deterministic and portable`() {
        val first = reportArtifact(
            "Method:com.example.First.run()",
            listOf("REQ-1", "REQ-2")
        ).copy(rationale = "Implements \"quoted\" behavior\nsafely")
        val second = reportArtifact(
            "Method:com.example.Second.run()",
            listOf("REQ-1")
        )
        val analysis = TraceabilityAnalysis.evaluateArtifacts(
            listOf(second, first),
            TraceEvidencePolicy()
        )
        val context = TraceReportContext(
            generatedAtUtc = "2026-01-01T00:00:00Z",
            scanScope = "tests=false",
            frameworkId = "DO178C",
            frameworkName = "RTCA DO-178C",
            configuration = "schema=5"
        )

        val json = TraceReportBuilder.buildJson(
            analysis,
            context,
            baselineStates = mapOf(first.stableId to TraceChangeState.CHANGED)
        )

        assertEquals(json, TraceReportBuilder.buildJson(
            analysis,
            context,
            baselineStates = mapOf(first.stableId to TraceChangeState.CHANGED)
        ))
        assertTrue(json.contains("\"schemaVersion\":1"))
        assertTrue(json.contains("\"reportType\":\"requirements-traceability-evidence\""))
        assertTrue(json.contains("\"artifactScope\":\"ARTIFACTS_ONLY\""))
        assertTrue(json.contains("\"reverseTraceCount\":2"))
        assertTrue(json.contains("\"baselineState\":\"CHANGED\""))
        assertTrue(json.contains("Implements \\\"quoted\\\" behavior\\nsafely"))
        assertTrue(json.indexOf(first.stableId) < json.indexOf(second.stableId))
    }

    @Test
    fun `json report retains full matrix counts and explicit removals when filtered`() {
        val first = reportArtifact("Method:first()", listOf("REQ-1"))
        val second = reportArtifact("Method:second()", listOf("REQ-1"))
        val analysis = TraceabilityAnalysis.evaluateArtifacts(
            listOf(first, second),
            TraceEvidencePolicy()
        )

        val json = TraceReportBuilder.buildJson(
            analysis,
            TraceReportContext("now", "all", "DO178C", "DO-178C", "schema=5"),
            removedArtifacts = listOf(TraceBaselineEntry("Method:removed()", "a".repeat(64))),
            includedArtifactIds = setOf(first.stableId)
        )

        assertTrue(json.contains("\"artifactCount\":1"))
        assertTrue(json.contains("\"artifactScope\":\"FULL_PROJECT_MATRIX\""))
        assertTrue(json.contains("\"reverseTraceCount\":2"))
        assertTrue(json.contains("\"removedArtifactCount\":1"))
        assertFalse(json.contains("\"stableId\":\"Method:second()\""))
        assertTrue(json.contains("\"stableId\":\"Method:removed()\""))

        val directory = Path.of("build", "trace-evidence-test")
        Files.createDirectories(directory)
        val report = directory.resolve("filtered-generated-report.json")
        Files.writeString(report, json)
        assertEquals(TraceEvidenceExitCode.SUCCESS, TraceEvidenceVerifier.verifyFiles(report).exitCode)
    }

    @Test
    fun `generated json is accepted by headless verifier`() {
        val artifact = reportArtifact("Method:com.example.Verified.run()", listOf("REQ-1"))
        val analysis = TraceabilityAnalysis.evaluateArtifacts(
            listOf(artifact),
            TraceEvidencePolicy()
        )
        val directory = Path.of("build", "trace-evidence-test")
        Files.createDirectories(directory)
        val report = directory.resolve("generated-report.json")
        Files.writeString(
            report,
            TraceReportBuilder.buildJson(
                analysis,
                TraceReportContext(
                    "2026-01-01T00:00:00Z",
                    "all",
                    "DO178C",
                    "DO-178C",
                    "test"
                )
            )
        )

        assertEquals(TraceEvidenceExitCode.SUCCESS, TraceEvidenceVerifier.verifyFiles(report).exitCode)
    }

    private fun reportArtifact(id: String, requirements: List<String>) = TraceArtifact(
        stableId = id,
        displayName = id,
        elementType = "Method",
        requirementIds = requirements,
        externalLinks = listOf("https://example.test/REQ-1"),
        requirementLinks = mapOf("REQ-1" to listOf("https://example.test/REQ-1")),
        classification = "A",
        classificationDescription = "Test",
        classificationIsValid = true,
        rationale = "Reviewed",
        hasAnnotation = true,
        parentClassName = null,
        coverage = RequirementsCoverageCalculator.CoverageLevel.FULL
    )

    private fun parseCsvRow(row: String): List<String> {
        val cells = mutableListOf<String>()
        var value = StringBuilder()
        var quoted = false
        var index = 0
        while (index < row.length) {
            val character = row[index]
            when {
                character == '"' && quoted && index + 1 < row.length && row[index + 1] == '"' -> {
                    value.append('"')
                    index++
                }
                character == '"' -> quoted = !quoted
                character == ',' && !quoted -> {
                    cells += value.toString()
                    value = StringBuilder()
                }
                else -> value.append(character)
            }
            index++
        }
        cells += value.toString()
        return cells
    }
}
