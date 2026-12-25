package com.qvlx.requirements

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

class ComplianceFrameworksTest {
    @Test
    fun `every standard-defined label round trips through classification`() {
        ComplianceFrameworks.profiles
            .filter { it.classifications.isNotEmpty() }
            .forEach { profile ->
                profile.classifications.forEach { classification ->
                    val resolved = profile.classify(classification.label)
                    assertEquals(
                        classification.label,
                        resolved.label,
                        "${profile.id} could not resolve ${classification.label}"
                    )
                    assertNotEquals(Int.MAX_VALUE, resolved.rank)
                }
            }
    }

    @Test
    fun `common assurance aliases canonicalize to profile labels`() {
        val do178c = ComplianceFrameworks.get("DO178C")
        val do254 = ComplianceFrameworks.get("DO254")
        val iso26262 = ComplianceFrameworks.get("ISO26262")
        val sil = ComplianceFrameworks.get("IEC61508")

        assertEquals("A", do178c.classify("Level A").label)
        assertEquals("A", do178c.classify("Software Level A").label)
        assertEquals("A", do254.classify("DAL A").label)
        assertEquals("ASIL D", iso26262.classify("D").label)
        assertEquals("SIL 4", sil.classify("4").label)
    }

    @Test
    fun `invalid values remain unspecified and do not become another framework level`() {
        val do178c = ComplianceFrameworks.get("DO178C")

        assertEquals(Int.MAX_VALUE, do178c.classify("SIL 4").rank)
        assertEquals(Int.MAX_VALUE, do178c.classify("ASIL D").rank)
        assertEquals(Int.MAX_VALUE, do178c.classify("Z").rank)
    }

    @Test
    fun `aliases are constrained to their owning framework`() {
        assertEquals(Int.MAX_VALUE, ComplianceFrameworks.get("DO254").classify("Software Level A").rank)
        assertEquals(Int.MAX_VALUE, ComplianceFrameworks.get("DO178C").classify("DAL A").rank)
        assertEquals(Int.MAX_VALUE, ComplianceFrameworks.get("DO178C").classify("Class A").rank)
        assertEquals(Int.MAX_VALUE, ComplianceFrameworks.get("ISO14971").classify("Level A").rank)
    }
}
