package com.qvlx.traceevidence

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

class TraceEvidenceVerifierTest {
    @Test
    fun `valid report passes and renders deterministically`() {
        val report = report(
            artifact(
                id = "Method:com.example.B.run()",
                requirementIds = listOf("REQ-2")
            ),
            artifact(
                id = "Method:com.example.A.run()",
                requirementIds = listOf("REQ-1"),
                baselineState = "CURRENT"
            )
        )

        val first = TraceEvidenceVerifier.verify(report)
        val second = TraceEvidenceVerifier.verify(report)

        assertEquals(TraceEvidenceExitCode.SUCCESS, first.exitCode)
        assertTrue(first.policyGaps.isEmpty())
        assertEquals(first.renderText(), second.renderText())
        assertTrue(first.renderText().contains("artifactCount=2"))
        assertFalse(first.renderText().contains("generatedAtUtc"))
    }

    @Test
    fun `current issues are policy gaps and are sorted`() {
        val report = report(
            artifact(
                id = "Method:z.run()",
                issues = listOf(TraceEvidenceIssue("MISSING_LINK", "Z issue", 70))
            ),
            artifact(
                id = "Method:a.run()",
                issues = listOf(TraceEvidenceIssue("MISSING_TRACE", "A issue", 100))
            )
        )

        val result = TraceEvidenceVerifier.verify(report)

        assertEquals(TraceEvidenceExitCode.POLICY_GAPS, result.exitCode)
        assertEquals(listOf("Method:a.run()", "Method:z.run()"), result.policyGaps.map { it.stableId })
        val text = result.renderText()
        assertTrue(text.indexOf("policyGap=Method:a.run()") < text.indexOf("policyGap=Method:z.run()"))
    }

    @Test
    fun `verifier compares new changed removed artifacts and new issues only`() {
        val baseline = report(
            artifact("Method:changed()", rationale = "old"),
            artifact("Method:removed()")
        )
        val currentIssue = TraceEvidenceIssue("MISSING_RATIONALE", "Rationale required", 60)
        val current = report(
            artifact("Method:changed()", rationale = "new", issues = listOf(currentIssue)),
            artifact("Method:new()"),
        )

        val result = TraceEvidenceVerifier.verify(current, baseline)
        val diff = requireNotNull(result.diff)

        assertEquals(listOf("Method:new()"), diff.newArtifacts)
        assertEquals(listOf("Method:changed()"), diff.changedArtifacts)
        assertEquals(listOf("Method:removed()"), diff.removedArtifacts)
        assertEquals(listOf("Method:changed()"), diff.newIssues.map { it.stableId })
        assertEquals(TraceEvidenceExitCode.POLICY_GAPS, result.exitCode)
    }

    @Test
    fun `baseline state metadata alone is not an artifact change`() {
        val baseline = report(artifact("Method:same()", baselineState = "CURRENT"))
        val current = report(artifact("Method:same()", baselineState = "CHANGED"))

        val diff = requireNotNull(TraceEvidenceVerifier.verify(current, baseline).diff)

        assertTrue(diff.changedArtifacts.isEmpty())
    }

    @Test
    fun `summary counts must match report content`() {
        val report = report(artifact("Method:a()"))
        val invalid = report.copy(
            summary = report.summary.copy(
                artifactCount = 2,
                issueCount = 1,
                requirementCount = 0,
                removedArtifactCount = 1
            )
        )

        val result = TraceEvidenceVerifier.verify(invalid)

        assertEquals(TraceEvidenceExitCode.FORMAT_ERROR, result.exitCode)
        assertEquals(4, result.formatErrors.size)
        assertTrue(result.formatErrors.all { it.contains("$.summary") })
    }

    @Test
    fun `stable ids and matrix requirement ids must be unique`() {
        val first = artifact("Method:same()")
        val report = report(first, first)
        val invalid = report.copy(
            artifacts = report.artifacts,
            requirementMatrix = report.requirementMatrix + report.requirementMatrix
        )

        val errors = TraceEvidenceConsistency.validate(invalid)

        assertTrue(errors.any { it.contains("duplicate stableId") })
        assertTrue(errors.any { it.contains("duplicate requirementId") })
    }

    @Test
    fun `matrix references and reverse counts must be consistent`() {
        val report = report(artifact("Method:a()"))
        val matrix = report.requirementMatrix.single().copy(
            implementationIds = emptyList()
        )
        val invalid = report.copy(
            artifacts = report.artifacts.map { it.copy(reverseTraceCount = 4) },
            requirementMatrix = listOf(matrix)
        )

        val errors = TraceEvidenceConsistency.validate(invalid)

        assertTrue(errors.any { it.contains("missing referenced artifact") })
        assertTrue(errors.any { it.contains("reverseTraceCount") })
    }

    @Test
    fun `artifact-only scope rejects unknown and unanchored matrix entries`() {
        val report = report(artifact("Method:a()"))
        val unknownImplementation = report.copy(
            requirementMatrix = listOf(
                report.requirementMatrix.single().copy(
                    implementationIds = listOf("Method:a()", "Method:unknown()")
                )
            )
        )
        val unanchored = report.copy(
            requirementMatrix = report.requirementMatrix + TraceEvidenceMatrixRow(
                requirementId = "REQ-EXTRA",
                implementationIds = emptyList(),
                classifications = emptyList(),
                invalidClassifications = emptyList(),
                externalLinks = emptyList(),
                state = "External link needed",
                externallyLinked = false,
                classificationConflict = false
            ),
            summary = report.summary.copy(requirementCount = 2)
        )

        assertTrue(TraceEvidenceConsistency.validate(unknownImplementation)
            .any { it.contains("unknown artifact 'Method:unknown()'") })
        assertTrue(TraceEvidenceConsistency.validate(unanchored)
            .any { it.contains("unanchored requirement 'REQ-EXTRA'") })
    }

    @Test
    fun `artifact-only matrix implementations exactly match artifact requirements`() {
        val report = report(
            artifact("Method:a()", requirementIds = listOf("REQ-1")),
            artifact("Method:b()", requirementIds = listOf("REQ-2"))
        )
        val req1 = report.requirementMatrix.single { it.requirementId == "REQ-1" }
        val invalid = report.copy(
            requirementMatrix = report.requirementMatrix.map {
                if (it.requirementId == "REQ-1") {
                    req1.copy(implementationIds = listOf("Method:a()", "Method:b()"))
                } else {
                    it
                }
            },
            artifacts = report.artifacts.map {
                if (it.stableId == "Method:b()") it.copy(reverseTraceCount = 2) else it
            }
        )

        val errors = TraceEvidenceConsistency.validate(invalid)

        assertTrue(errors.any { it.contains("artifact 'Method:b()' is not linked to 'REQ-1'") })
        assertTrue(errors.any { it.contains("does not contain the requirement") })
    }

    @Test
    fun `explicit full project matrix may reference artifacts omitted by a filtered report`() {
        val complete = report(
            artifact("Method:a()", requirementIds = listOf("REQ-1")),
            artifact("Method:b()", requirementIds = listOf("REQ-1"))
        )
        val included = complete.artifacts.single { it.stableId == "Method:a()" }
        val filtered = complete.copy(
            summary = complete.summary.copy(artifactCount = 1),
            artifacts = listOf(included),
            artifactScope = TraceEvidenceArtifactScope.FULL_PROJECT_MATRIX
        )

        assertEquals(TraceEvidenceExitCode.SUCCESS, TraceEvidenceVerifier.verify(filtered).exitCode)
    }

    @Test
    fun `legacy report without scope remains artifact-only for hardening`() {
        val legacy = report(artifact("Method:a()")).copy(artifactScope = null)
        val invalid = legacy.copy(
            requirementMatrix = legacy.requirementMatrix.map {
                it.copy(implementationIds = it.implementationIds + "Method:not-in-report()")
            }
        )

        assertEquals(TraceEvidenceExitCode.FORMAT_ERROR, TraceEvidenceVerifier.verify(invalid).exitCode)
    }

    @Test
    fun `removed rows cannot duplicate or overlap active artifacts`() {
        val report = report(artifact("Method:a()"))
        val removed = RemovedTraceEvidenceArtifact(
            "Method:a()",
            "a".repeat(64),
            "REMOVED"
        )
        val invalid = report.copy(
            summary = report.summary.copy(removedArtifactCount = 2),
            removedArtifacts = listOf(removed, removed)
        )

        val errors = TraceEvidenceConsistency.validate(invalid)

        assertTrue(errors.any { it.contains("duplicate stableId") })
        assertTrue(errors.any { it.contains("also present as an active artifact") })
    }

    @Test
    fun `strict reader accepts schema one and rejects format failures distinctly`() {
        val valid = evidenceJson()
        val validPath = writeEvidence("valid.json", valid)
        val wrongTypePath = writeEvidence(
            "wrong-type.json",
            valid.replace(
                "\"reportType\":\"requirements-traceability-evidence\"",
                "\"reportType\":\"different-type\""
            )
        )
        val wrongVersionPath = writeEvidence(
            "wrong-version.json",
            valid.replace("\"schemaVersion\":1", "\"schemaVersion\":2")
        )
        val malformedPath = writeEvidence("malformed.json", """{"schemaVersion":1""")
        val trailingPath = writeEvidence("trailing.json", "$valid {}")
        val duplicatePath = writeEvidence(
            "duplicate-field.json",
            valid.replace(
                "\"artifactCount\":1",
                "\"artifactCount\":2,\"artifactCount\":1"
            )
        )
        val wrongIntegerPath = writeEvidence(
            "wrong-integer.json",
            valid.replace("\"artifactCount\":1", "\"artifactCount\":\"1\"")
        )

        assertEquals(TraceEvidenceExitCode.SUCCESS, TraceEvidenceVerifier.verifyFiles(validPath).exitCode)
        assertEquals(
            TraceEvidenceExitCode.FORMAT_ERROR,
            TraceEvidenceVerifier.verifyFiles(wrongTypePath).exitCode
        )
        assertEquals(
            TraceEvidenceExitCode.FORMAT_ERROR,
            TraceEvidenceVerifier.verifyFiles(wrongVersionPath).exitCode
        )
        assertEquals(
            TraceEvidenceExitCode.FORMAT_ERROR,
            TraceEvidenceVerifier.verifyFiles(malformedPath).exitCode
        )
        assertEquals(
            TraceEvidenceExitCode.FORMAT_ERROR,
            TraceEvidenceVerifier.verifyFiles(trailingPath).exitCode
        )
        val duplicateResult = TraceEvidenceVerifier.verifyFiles(duplicatePath)
        assertEquals(TraceEvidenceExitCode.FORMAT_ERROR, duplicateResult.exitCode)
        assertTrue(duplicateResult.formatErrors.single().contains("duplicate object field 'artifactCount'"))
        assertEquals(
            TraceEvidenceExitCode.FORMAT_ERROR,
            TraceEvidenceVerifier.verifyFiles(wrongIntegerPath).exitCode
        )
    }

    @Test
    fun `baseline format failures are distinct from policy gaps`() {
        val current = writeEvidence("current.json", evidenceJson())
        val baseline = writeEvidence("bad-baseline.json", "[]")

        val result = TraceEvidenceVerifier.verifyFiles(current, baseline)

        assertEquals(TraceEvidenceExitCode.FORMAT_ERROR, result.exitCode)
        assertTrue(result.formatErrors.single().startsWith("baseline report:"))
    }

    @Test
    fun `CLI contract returns zero one and two`() {
        val clean = writeEvidence("cli-clean.json", evidenceJson())
        val policy = writeEvidence(
            "cli-policy.json",
            evidenceJson().replace(
                "\"issues\":[]",
                "\"issues\":[{\"kind\":\"MISSING_LINK\",\"message\":\"Required\",\"priority\":70}]"
            ).replace("\"issueCount\":0", "\"issueCount\":1")
        )
        val malformed = writeEvidence("cli-malformed.json", "{")

        assertEquals(0, TraceEvidenceVerifyCli.run(arrayOf(clean.toString()), StringBuilder(), StringBuilder()))
        assertEquals(1, TraceEvidenceVerifyCli.run(arrayOf(policy.toString()), StringBuilder(), StringBuilder()))
        assertEquals(2, TraceEvidenceVerifyCli.run(arrayOf(malformed.toString()), StringBuilder(), StringBuilder()))
        assertEquals(2, TraceEvidenceVerifyCli.run(emptyArray(), StringBuilder(), StringBuilder()))
        assertEquals(2, TraceEvidenceVerifyCli.run(arrayOf("\u0000"), StringBuilder(), StringBuilder()))
    }

    @Test
    fun `verification options independently configure drift policy and format failures`() {
        val baseline = report(artifact("Method:a()", rationale = "before"))
        val cleanDrift = report(artifact("Method:a()", rationale = "after"))
        val policyGap = report(
            artifact(
                "Method:a()",
                issues = listOf(TraceEvidenceIssue("MISSING_LINK", "Required", 70))
            )
        )
        val malformed = writeEvidence("configured-malformed.json", "{")

        assertEquals(
            TraceEvidenceExitCode.SUCCESS,
            TraceEvidenceVerifier.verify(cleanDrift, baseline).exitCode
        )
        assertEquals(
            TraceEvidenceExitCode.POLICY_GAPS,
            TraceEvidenceVerifier.verify(
                cleanDrift,
                baseline,
                TraceEvidenceVerificationOptions(failOnDrift = true)
            ).exitCode
        )
        assertEquals(
            TraceEvidenceExitCode.SUCCESS,
            TraceEvidenceVerifier.verify(
                policyGap,
                options = TraceEvidenceVerificationOptions(failOnPolicy = false)
            ).exitCode
        )
        assertEquals(
            TraceEvidenceExitCode.SUCCESS,
            TraceEvidenceVerifier.verifyFiles(
                malformed,
                options = TraceEvidenceVerificationOptions(failOnFormat = false)
            ).exitCode
        )
        assertEquals(
            0,
            TraceEvidenceVerifyCli.run(
                arrayOf("--fail-on-format=false", malformed.toString()),
                StringBuilder(),
                StringBuilder()
            )
        )
    }

    @Test
    fun `reader accepts explicit scope and rejects unsupported scope values`() {
        val valid = evidenceJson().replace(
            "\"generatedAtUtc\"",
            "\"artifactScope\":\"ARTIFACTS_ONLY\",\"generatedAtUtc\""
        )
        val validPath = writeEvidence("explicit-scope.json", valid)
        val invalidPath = writeEvidence(
            "invalid-scope.json",
            valid.replace("\"artifactScope\":\"ARTIFACTS_ONLY\"", "\"artifactScope\":\"UNKNOWN\"")
        )

        assertEquals(TraceEvidenceArtifactScope.ARTIFACTS_ONLY, TraceEvidenceJsonReader.read(validPath).artifactScope)
        assertEquals(TraceEvidenceExitCode.FORMAT_ERROR, TraceEvidenceVerifier.verifyFiles(invalidPath).exitCode)
    }

    private fun report(
        vararg artifacts: TraceEvidenceArtifact
    ): TraceEvidenceReport {
        val matrix = artifacts.flatMap { artifact ->
            artifact.requirementIds.map { requirementId -> requirementId to artifact }
        }.groupBy({ it.first }, { it.second }).toSortedMap().map { (requirementId, implementations) ->
            val valid = implementations.mapNotNull {
                it.classification.value.takeIf { value -> it.classification.state == "VALID" && !value.isNullOrBlank() }
            }.distinct().sorted()
            TraceEvidenceMatrixRow(
                requirementId = requirementId,
                implementationIds = implementations.map { it.stableId }.distinct().sorted(),
                classifications = valid,
                invalidClassifications = emptyList(),
                externalLinks = implementations.flatMap {
                    it.requirementLinks[requirementId].orEmpty()
                }.distinct().sorted(),
                state = if (implementations.all { it.requirementLinks[requirementId].orEmpty().isNotEmpty() }) {
                    "Linked for review"
                } else {
                    "External link needed"
                },
                externallyLinked = implementations.any {
                    it.requirementLinks[requirementId].orEmpty().isNotEmpty()
                },
                classificationConflict = valid.size > 1
            )
        }
        val withReverseCounts = artifacts.map { source ->
            source.copy(
                reverseTraceCount = source.requirementIds.sumOf { requirementId ->
                    matrix.single { it.requirementId == requirementId }.implementationIds.size
                }
            )
        }
        val counts = mapOf(
            "issueCount" to withReverseCounts.sumOf { it.issues.size },
            "artifactCount" to withReverseCounts.size,
            "requirementCount" to matrix.size,
        )
        return TraceEvidenceReport(
            schemaVersion = 1,
            reportType = TraceEvidenceJsonReader.EXPECTED_REPORT_TYPE,
            generatedAtUtc = "2026-01-01T00:00:00Z",
            scanScope = "all",
            framework = TraceEvidenceFramework("DO178C", "DO-178C"),
            configuration = "test",
            summary = TraceEvidenceSummary(
                artifactCount = counts.getValue("artifactCount"),
                issueCount = counts.getValue("issueCount"),
                requirementCount = counts.getValue("requirementCount"),
                removedArtifactCount = 0
            ),
            artifacts = withReverseCounts.toList(),
            requirementMatrix = matrix,
            removedArtifacts = emptyList(),
            artifactScope = TraceEvidenceArtifactScope.ARTIFACTS_ONLY
        )
    }

    private fun artifact(
        id: String,
        requirementIds: List<String> = listOf("REQ-1"),
        rationale: String = "Reviewed",
        issues: List<TraceEvidenceIssue> = emptyList(),
        baselineState: String = "NOT_CAPTURED"
    ) = TraceEvidenceArtifact(
        stableId = id,
        displayName = id,
        elementType = "Method",
        parentClassName = null,
        hasAnnotation = true,
        requirementIds = requirementIds,
        externalLinks = listOf("https://example.test/REQ-1"),
        requirementLinks = requirementIds.associateWith {
            listOf("https://example.test/$it")
        },
        classification = TraceEvidenceClassification("A", "Level A", "VALID"),
        rationale = rationale,
        traceabilityState = "Full traceability",
        issues = issues,
        reverseTraceCount = 0,
        baselineState = baselineState
    )

    private fun writeEvidence(name: String, content: String): Path {
        val directory = Path.of("build", "trace-evidence-test")
        Files.createDirectories(directory)
        val path = directory.resolve(name)
        Files.writeString(path, content)
        return path
    }

    private fun evidenceJson(): String = """
        {
          "schemaVersion":1,
          "reportType":"requirements-traceability-evidence",
          "generatedAtUtc":"2026-01-01T00:00:00Z",
          "scanScope":"all",
          "framework":{"id":"DO178C","name":"DO-178C"},
          "configuration":"test",
          "summary":{"artifactCount":1,"issueCount":0,"requirementCount":1,"removedArtifactCount":0},
          "artifacts":[{
            "stableId":"Method:a()",
            "displayName":"a()",
            "elementType":"Method",
            "parentClassName":null,
            "hasAnnotation":true,
            "requirementIds":["REQ-1"],
            "externalLinks":["https://example.test/REQ-1"],
            "requirementLinks":{"REQ-1":["https://example.test/REQ-1"]},
            "classification":{"value":"A","description":"Level A","state":"VALID"},
            "rationale":"Reviewed",
            "traceabilityState":"Full traceability",
            "issues":[],
            "reverseTraceCount":1,
            "baselineState":"NOT_CAPTURED"
          }],
          "requirementMatrix":[{
            "requirementId":"REQ-1",
            "implementationIds":["Method:a()"],
            "classifications":["A"],
            "invalidClassifications":[],
            "externalLinks":["https://example.test/REQ-1"],
            "state":"Linked for review",
            "externallyLinked":true,
            "classificationConflict":false
          }],
          "removedArtifacts":[]
        }
    """.trimIndent()
}
