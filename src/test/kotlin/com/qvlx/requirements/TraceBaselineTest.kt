package com.qvlx.requirements

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TraceBaselineTest {
    @Test
    fun `baseline detects new changed current and removed artifacts`() {
        val baselineCurrent = artifact("Method:current()", "same")
        val baselineChanged = artifact("Method:changed()", "before")
        val baselineRemoved = artifact("Method:removed()", "gone")
        val baseline = TraceBaseline.capture(listOf(baselineCurrent, baselineChanged, baselineRemoved))
        val current = artifact("Method:current()", "same")
        val changed = artifact("Method:changed()", "after")
        val added = artifact("Method:new()", "new")

        val diff = TraceBaseline.compare(listOf(current, changed, added), baseline)

        assertEquals(TraceChangeState.CURRENT, diff.states[current.stableId])
        assertEquals(TraceChangeState.CHANGED, diff.states[changed.stableId])
        assertEquals(TraceChangeState.NEW, diff.states[added.stableId])
        assertEquals(listOf("Method:removed()"), diff.removed.map { it.stableId })
    }

    @Test
    fun `fingerprints are deterministic and baseline encoding round trips`() {
        val artifacts = listOf(
            artifact("Method:com.example.Foo.run(int,String)", "body"),
            artifact("Class:com.example.Foo", "class")
        )
        val captured = TraceBaseline.capture(artifacts)

        assertEquals(captured, TraceBaseline.capture(artifacts.asReversed()))
        assertEquals(captured, TraceBaseline.decode(TraceBaseline.encode(captured)))
        assertTrue(captured.all { it.fingerprint.length == 64 })
    }

    private fun artifact(stableId: String, rationale: String) = TraceArtifact(
        stableId = stableId,
        displayName = stableId,
        elementType = stableId.substringBefore(':'),
        requirementIds = listOf("REQ-1"),
        externalLinks = listOf("https://example.test/REQ-1"),
        classification = "A",
        classificationDescription = "Test",
        classificationIsValid = true,
        rationale = rationale,
        hasAnnotation = true,
        parentClassName = "com.example.Foo",
        coverage = RequirementsCoverageCalculator.CoverageLevel.FULL
    )
}
