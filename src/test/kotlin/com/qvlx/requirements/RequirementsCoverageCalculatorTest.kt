package com.qvlx.requirements

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RequirementsCoverageCalculatorTest {
    @Test
    fun `missing valid and invalid classifications remain distinct`() {
        val profile = ComplianceFrameworks.get("DO178C")
        val missing = RequirementsCoverageCalculator.CriticalityLevel.fromString("", profile)
        val valid = RequirementsCoverageCalculator.CriticalityLevel.fromString("Level A", profile)
        val invalid = RequirementsCoverageCalculator.CriticalityLevel.fromString("Z", profile)

        assertEquals(RequirementsCoverageCalculator.ClassificationState.MISSING, missing.state)
        assertEquals(RequirementsCoverageCalculator.ClassificationState.VALID, valid.state)
        assertEquals("A", valid.label)
        assertEquals(RequirementsCoverageCalculator.ClassificationState.INVALID, invalid.state)
        assertEquals("Z", invalid.label)
        assertFalse(missing.isValid)
        assertTrue(valid.isValid)
        assertFalse(invalid.isValid)
    }

    @Test
    fun `gutter badges fit representative classification labels`() {
        val profile = ComplianceFrameworks.get("DO178C")
        val labels = listOf(
            RequirementsCoverageCalculator.CriticalityLevel.fromString("", profile),
            RequirementsCoverageCalculator.CriticalityLevel.fromString("Z", profile),
            RequirementsCoverageCalculator.CriticalityLevel.fromString("A", profile),
            RequirementsCoverageCalculator.CriticalityLevel.fromString("SIL 4", ComplianceFrameworks.get("IEC61508")),
            RequirementsCoverageCalculator.CriticalityLevel.fromString("ASIL D", ComplianceFrameworks.get("ISO26262")),
            RequirementsCoverageCalculator.CriticalityLevel.fromString("Catastrophic", ComplianceFrameworks.get("DO254"))
        )

        labels.map(RequirementsCoverageIcon::badgeLabel).forEach {
            assertTrue(it.length <= 2, "Badge '$it' is wider than the reserved slot")
        }
    }

    @Test
    fun `badges stay distinct for decomposed, numbered, and roman labels`() {
        fun badges(id: String, vararg values: String) = values.map {
            RequirementsCoverageIcon.badgeLabel(
                RequirementsCoverageCalculator.CriticalityLevel.fromString(it, ComplianceFrameworks.get(id))
            )
        }

        assertEquals(listOf("B", "QM"), badges("ISO26262", "ASIL B(D)", "QM(D)"))
        assertEquals(listOf("1", "4", "6"), badges("DO278A", "AL1", "AL4", "AL6"))
        assertEquals(listOf("1", "2", "3", "4"), badges("MIL882", "I", "II", "III", "IV"))
        assertEquals(listOf("e", "a"), badges("ISO13849", "PL e", "PL a"))
    }

    @Test
    fun `decomposed ASILs filter under their decomposed ASIL`() {
        val level = RequirementsCoverageCalculator.CriticalityLevel.fromString("ASIL B(D)", ComplianceFrameworks.get("ISO26262"))
        val options = RequirementsViewLogic.classificationOptions("ASIL", listOf("ASIL D", "ASIL B"))

        assertEquals("ASIL B(D)", level.label)
        assertTrue(RequirementsViewLogic.matchesClassification(options.first { it.value == "ASIL B" }, level.baseLabel))
        assertFalse(RequirementsViewLogic.matchesClassification(options.first { it.value == "ASIL D" }, level.baseLabel))
    }

    @Test
    fun `class aggregation includes a class level and selects highest valid level`() {
        val aggregate = RequirementsCoverageCalculator.CriticalityLevel.aggregate(
            listOf("B", "A", "Z"),
            ComplianceFrameworks.get("DO178C")
        )

        assertEquals("A", aggregate.label)
        assertTrue(aggregate.isValid)
    }

    @Test
    fun `invalid class level remains visible when no valid level exists`() {
        val aggregate = RequirementsCoverageCalculator.CriticalityLevel.aggregate(
            listOf("Z"),
            ComplianceFrameworks.get("DO178C")
        )

        assertEquals("Z", aggregate.label)
        assertEquals(RequirementsCoverageCalculator.ClassificationState.INVALID, aggregate.state)
    }
}
