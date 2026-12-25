package com.qvlx.requirements

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TraceabilityModelTest {
    private val strictPolicy = TraceEvidencePolicy(
        requireClassification = true,
        requireExternalLink = true,
        requireRationale = true
    )

    @Test
    fun `builds reverse requirement matrix deterministically`() {
        val first = artifact("A:com.example.First()", listOf("REQ-2", "REQ-1"))
        val second = artifact("A:com.example.Second()", listOf("REQ-2"))

        val analysis = TraceabilityAnalysis.evaluateArtifacts(
            listOf(second, first),
            TraceEvidencePolicy()
        )

        assertEquals(listOf("REQ-1", "REQ-2"), analysis.matrix.map { it.requirementId })
        assertEquals(listOf(first.stableId, second.stableId), analysis.matrix[1].implementations.map { it.stableId })
    }

    @Test
    fun `detects orphan unlinked and conflicting evidence`() {
        val dalA = artifact("Method:one()", listOf("REQ-1"), links = emptyList(), classification = "A")
        val dalB = artifact("Method:two()", listOf("REQ-1"), links = emptyList(), classification = "B")
        val orphan = artifact("Method:orphan()", emptyList(), links = emptyList())

        val analysis = TraceabilityAnalysis.evaluateArtifacts(
            listOf(dalA, dalB, orphan),
            TraceEvidencePolicy()
        )

        assertEquals(listOf(orphan.stableId), analysis.orphanArtifacts.map { it.stableId })
        assertEquals(1, analysis.conflictingRequirements.size)
        assertEquals(listOf("REQ-1"), analysis.unlinkedRequirements.map { it.requirementId })
        assertTrue(analysis.issues[dalA.stableId]!!.any {
            it.kind == TraceIssueKind.CONFLICTING_CLASSIFICATION
        })
    }

    @Test
    fun `strict policy reports every missing evidence field once`() {
        val incomplete = artifact(
            stableId = "Method:incomplete()",
            requirementIds = listOf("REQ-1"),
            links = emptyList(),
            classification = null,
            rationale = "",
            validClassification = true
        )

        val issues = TraceabilityAnalysis.issuesFor(incomplete, strictPolicy)

        assertEquals(
            listOf(
                TraceIssueKind.MISSING_CLASSIFICATION,
                TraceIssueKind.MISSING_EXTERNAL_LINK,
                TraceIssueKind.MISSING_RATIONALE,
                TraceIssueKind.UNLINKED_IDENTIFIER
            ),
            issues.map { it.kind }.sortedByDescending { it.priority }
        )
    }

    @Test
    fun `invalid nonblank classification is distinct from absent classification`() {
        val invalid = artifact("Method:invalid()", listOf("REQ-1"), classification = "ZZ", validClassification = false)
        val absent = artifact("Method:absent()", listOf("REQ-1"), classification = null)

        assertTrue(TraceabilityAnalysis.issuesFor(invalid, strictPolicy).any {
            it.kind == TraceIssueKind.INVALID_CLASSIFICATION
        })
        assertFalse(TraceabilityAnalysis.issuesFor(absent, strictPolicy).any {
            it.kind == TraceIssueKind.INVALID_CLASSIFICATION
        })
        assertTrue(TraceabilityAnalysis.issuesFor(absent, strictPolicy).any {
            it.kind == TraceIssueKind.MISSING_CLASSIFICATION
        })
    }

    @Test
    fun `external links are not assigned to every requirement on an artifact`() {
        val ambiguous = artifact(
            "Method:ambiguous()",
            listOf("REQ-1", "REQ-2"),
            links = listOf("https://example.test/REQ-1")
        ).copy(requirementLinks = mapOf(
            "REQ-1" to listOf("https://example.test/REQ-1"),
            "REQ-2" to emptyList()
        ))

        val analysis = TraceabilityAnalysis.evaluateArtifacts(
            listOf(ambiguous),
            TraceEvidencePolicy()
        )

        assertTrue(analysis.matrix.first { it.requirementId == "REQ-1" }.isExternallyLinked)
        assertFalse(analysis.matrix.first { it.requirementId == "REQ-2" }.isExternallyLinked)
    }

    @Test
    fun `classification casing does not create a false conflict`() {
        val upper = artifact("Method:upper()", listOf("REQ-1"), classification = "A")
        val lower = artifact("Method:lower()", listOf("REQ-1"), classification = "a")

        val analysis = TraceabilityAnalysis.evaluateArtifacts(
            listOf(upper, lower),
            TraceEvidencePolicy()
        )

        assertFalse(analysis.conflictingRequirements.isNotEmpty())
    }

    @Test
    fun `invalid value is diagnostic but not a valid conflict`() {
        val valid = artifact("Method:valid()", listOf("REQ-1"), classification = "A")
        val invalid = artifact(
            "Method:invalid()",
            listOf("REQ-1"),
            classification = "Z",
            validClassification = false
        )

        val analysis = TraceabilityAnalysis.evaluateArtifacts(
            listOf(valid, invalid),
            TraceEvidencePolicy()
        )

        assertFalse(analysis.matrix.single().hasConflict)
        assertEquals(listOf("Z"), analysis.matrix.single().invalidClassifications)
    }

    private fun artifact(
        stableId: String,
        requirementIds: List<String>,
        links: List<String> = listOf("https://example.test/REQ-1"),
        classification: String? = "A",
        rationale: String = "Reviewed implementation rationale",
        validClassification: Boolean = true
    ) = TraceArtifact(
        stableId = stableId,
        displayName = stableId.substringAfter(':'),
        elementType = "Method",
        requirementIds = requirementIds,
        externalLinks = links,
        classification = classification,
        classificationDescription = "Test classification",
        classificationIsValid = validClassification,
        rationale = rationale,
        hasAnnotation = true,
        parentClassName = "com.example.Example",
        coverage = if (links.isEmpty()) {
            RequirementsCoverageCalculator.CoverageLevel.PARTIAL
        } else {
            RequirementsCoverageCalculator.CoverageLevel.FULL
        }
    )
}
