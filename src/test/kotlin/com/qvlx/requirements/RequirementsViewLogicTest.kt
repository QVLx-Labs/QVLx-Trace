package com.qvlx.requirements

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RequirementsViewLogicTest {
    @Test
    fun `DAL options remain framework specific while retaining raw matching values`() {
        val options = RequirementsViewLogic.classificationOptions(
            "Design Assurance Level (DAL)",
            listOf("A", "B", "C", "D", "E")
        )

        val dalA = options.first { it.value == "A" }
        assertEquals("DAL A", dalA.toString())
        assertTrue(RequirementsViewLogic.matchesClassification(dalA, "A"))
        assertTrue(RequirementsViewLogic.matchesClassification(dalA, "a"))
        assertFalse(RequirementsViewLogic.matchesClassification(dalA, "B"))
    }

    @Test
    fun `labels that already contain acronym are not duplicated`() {
        val options = RequirementsViewLogic.classificationOptions(
            "Safety Integrity Level (SIL)",
            listOf("SIL 4", "SIL 3")
        )

        assertEquals("SIL 4", options[1].toString())
        assertEquals("SIL 3", options[2].toString())
        assertEquals(
            "AL1",
            RequirementsViewLogic.classificationOptions("Assurance level (AL)", listOf("AL1"))[1].toString()
        )
    }

    @Test
    fun `unspecified option only matches missing or placeholder classifications`() {
        val unspecified = RequirementsViewLogic.classificationOptions("Classification", emptyList()).last()

        assertTrue(RequirementsViewLogic.matchesClassification(unspecified, null))
        assertTrue(RequirementsViewLogic.matchesClassification(unspecified, ""))
        assertTrue(RequirementsViewLogic.matchesClassification(unspecified, "?"))
        assertFalse(RequirementsViewLogic.matchesClassification(unspecified, "A"))
    }

    @Test
    fun `invalid filter does not absorb missing classifications`() {
        val options = RequirementsViewLogic.classificationOptions("Software level", listOf("A"))
        val invalid = options.first { it.invalid }

        assertTrue(RequirementsViewLogic.matchesClassification(invalid, "Z", false))
        assertFalse(RequirementsViewLogic.matchesClassification(invalid, null, false))
        assertFalse(RequirementsViewLogic.matchesClassification(invalid, "A", true))
    }

    @Test
    fun `row conversion preserves sorted table navigation`() {
        assertEquals(2, RequirementsViewLogic.modelRowForView(0) { 2 - it })
        assertEquals(0, RequirementsViewLogic.viewRowForModel(2) { 2 - it })
        assertNull(RequirementsViewLogic.modelRowForView(-1) { it })
        assertNull(RequirementsViewLogic.viewRowForModel(-1) { it })
    }

    @Test
    fun `navigation chooses exact overloaded symbol instead of first display name`() {
        val stableIds = listOf(
            "com.example.alpha.Foo.run(int)",
            "com.example.beta.Foo.run(java.lang.String)"
        )
        val displayNames = listOf("Foo.run()", "Foo.run()")

        assertEquals(
            1,
            RequirementsViewLogic.findExactElementIndex(
                stableIds,
                displayNames,
                "com.example.beta.Foo.run(java.lang.String)"
            )
        )
        assertEquals(
            -1,
            RequirementsViewLogic.findExactElementIndex(
                stableIds,
                displayNames,
                "com.example.Missing.run()"
            )
        )
    }

    @Test
    fun `external source navigation preserves the existing no-op behavior`() {
        assertEquals(
            RequirementsViewLogic.NavigationDisposition.IGNORE,
            RequirementsViewLogic.navigationDisposition(
                isProjectSource = false,
                isScanned = false,
                isVisible = false,
                refreshAttempted = false
            )
        )
    }

    @Test
    fun `project navigation refreshes once before reporting a missing row`() {
        assertEquals(
            RequirementsViewLogic.NavigationDisposition.REFRESH,
            RequirementsViewLogic.navigationDisposition(
                isProjectSource = true,
                isScanned = false,
                isVisible = false,
                refreshAttempted = false
            )
        )
        assertEquals(
            RequirementsViewLogic.NavigationDisposition.NOT_FOUND,
            RequirementsViewLogic.navigationDisposition(
                isProjectSource = true,
                isScanned = false,
                isVisible = false,
                refreshAttempted = true
            )
        )
    }

    @Test
    fun `project navigation distinguishes visible and filtered rows`() {
        assertEquals(
            RequirementsViewLogic.NavigationDisposition.SELECT,
            RequirementsViewLogic.navigationDisposition(
                isProjectSource = true,
                isScanned = true,
                isVisible = true,
                refreshAttempted = false
            )
        )
        assertEquals(
            RequirementsViewLogic.NavigationDisposition.RESET_FILTERS_AND_SELECT,
            RequirementsViewLogic.navigationDisposition(
                isProjectSource = true,
                isScanned = true,
                isVisible = false,
                refreshAttempted = false
            )
        )
    }

    @Test
    fun `all published annotation package names remain supported`() {
        assertTrue(RequirementsAnnotationApi.supportedFqns.contains(
            "com.qvlx.requirements.Requirements"
        ))
        assertTrue(RequirementsAnnotationApi.supportedFqns.contains(
            "io.github.stashakkori.requirements.Requirements"
        ))
        assertTrue(RequirementsAnnotationApi.supportedFqns.contains(
            "org.example.requirements.Requirements"
        ))
    }

    @Test
    fun `snapshot actions require a completed analysis`() {
        assertFalse(RequirementsViewLogic.mayUseAnalysis(scanInProgress = true, hasAnalysis = true))
        assertFalse(RequirementsViewLogic.mayUseAnalysis(scanInProgress = false, hasAnalysis = false))
        assertTrue(RequirementsViewLogic.mayUseAnalysis(scanInProgress = false, hasAnalysis = true))
    }
}
