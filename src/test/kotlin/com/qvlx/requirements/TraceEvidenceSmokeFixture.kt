package com.qvlx.requirements

import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

object TraceEvidenceSmokeFixture {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 1) { "Usage: TraceEvidenceSmokeFixture <output-report.json>" }
        val artifact = TraceArtifact(
            stableId = "Method:com.qvlx.fixture.VerificationFixture.verify()",
            displayName = "VerificationFixture.verify()",
            elementType = "Method",
            requirementIds = listOf("REQ-SMOKE-1"),
            externalLinks = listOf("https://example.test/REQ-SMOKE-1"),
            requirementLinks = mapOf(
                "REQ-SMOKE-1" to listOf("https://example.test/REQ-SMOKE-1")
            ),
            classification = "A",
            classificationDescription = "Smoke fixture",
            classificationIsValid = true,
            rationale = "Generated for end-to-end CI verifier coverage",
            hasAnnotation = true,
            parentClassName = "com.qvlx.fixture.VerificationFixture",
            coverage = RequirementsCoverageCalculator.CoverageLevel.FULL
        )
        val analysis = TraceabilityAnalysis.evaluateArtifacts(
            listOf(artifact),
            TraceEvidencePolicy()
        )
        val report = TraceReportBuilder.buildJson(
            analysis,
            TraceReportContext(
                generatedAtUtc = Instant.now().toString(),
                scanScope = "fixture=verification-smoke",
                frameworkId = "CI",
                frameworkName = "CI verification fixture",
                configuration = "generated-by=TraceEvidenceSmokeFixture"
            )
        )
        val output = Path.of(args.single())
        output.parent?.let(Files::createDirectories)
        Files.writeString(output, report)
    }
}
