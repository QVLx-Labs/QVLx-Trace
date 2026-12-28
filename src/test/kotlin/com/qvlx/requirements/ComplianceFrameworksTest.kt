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
        assertEquals(Int.MAX_VALUE, ComplianceFrameworks.get("DO178C").classify("FDAL A").rank)
        assertEquals(Int.MAX_VALUE, ComplianceFrameworks.get("DO178C").classify("Class A").rank)
        assertEquals(Int.MAX_VALUE, ComplianceFrameworks.get("ISO14971").classify("Level A").rank)
        assertEquals(Int.MAX_VALUE, ComplianceFrameworks.get("IEC62061").classify("SIL 4").rank)
    }

    @Test
    fun `industry spellings resolve within each framework regardless of case and separators`() {
        fun resolves(id: String, vararg written: Pair<String, String>) = written.forEach { (value, label) ->
            assertEquals(label, ComplianceFrameworks.get(id).classify(value).label, "$id '$value'")
        }
        resolves("DO178C", "DAL A" to "A", "IDAL-b" to "B", "level_c" to "C", "SW Level D" to "D")
        resolves("DO178B", "dal e" to "E")
        resolves("DO278A", "AL-1" to "AL1", "al 4" to "AL4", "Assurance Level 6" to "AL6")
        resolves("ISO26262", "ASIL-D" to "ASIL D", "asilc" to "ASIL C", "ASIL QM" to "QM", "a" to "ASIL A")
        resolves("IEC62304", "Class-C" to "C", "Software Safety Class B" to "B")
        resolves("IEC61508", "SIL3" to "SIL 3", "sil_2" to "SIL 2", "Safety Integrity Level 4" to "SIL 4")
        resolves("EN50716", "Basic Integrity" to "SIL 0")
        resolves("ARP4754", "FDAL A" to "A", "IDAL B" to "B")
        resolves("ARP4761", "HAZ" to "Hazardous", "Hazardous/Severe-Major" to "Hazardous", "NSE" to "No Effect")
        resolves("ISO13849", "PLe" to "PL e", "PL-d" to "PL d", "c" to "PL c")
        resolves("MIL882", "Cat I" to "I", "Category 2" to "II", "Marginal" to "III", "4" to "IV")
    }

    @Test
    fun `labels and aliases never collide inside a framework`() {
        ComplianceFrameworks.profiles.forEach { profile ->
            profile.classifications.forEach { classification ->
                (listOf(classification.label) + profile.aliases[classification.label].orEmpty()).forEach {
                    assertEquals(classification.label, profile.classify(it).label, "${profile.id} '$it'")
                }
            }
        }
    }

    @Test
    fun `ISO 26262 decomposition keeps its notation and ranks by the decomposed ASIL`() {
        val iso = ComplianceFrameworks.get("ISO26262")
        val decomposed = iso.classify("asil b (d)")

        assertEquals("ASIL B(D)", decomposed.label)
        assertEquals("ASIL B", decomposed.baseLabel)
        assertEquals(iso.classify("ASIL B").rank, decomposed.rank)
        assertEquals("ASIL B(D)", iso.canonicalLabel("B(D)"))
        assertEquals("QM(D)", iso.canonicalLabel("QM(ASIL D)"))
        assertEquals("ASIL D(D)", iso.canonicalLabel("ASIL D(D)"))
        assertEquals(Int.MAX_VALUE, iso.classify("ASIL D(B)").rank)
        assertEquals(Int.MAX_VALUE, iso.classify("ASIL B(QM)").rank)
        assertEquals(Int.MAX_VALUE, ComplianceFrameworks.get("DO178C").classify("ASIL B(D)").rank)
    }

    @Test
    fun `invalid values name the framework that defines them unless they are ambiguous`() {
        val do178c = ComplianceFrameworks.get("DO178C")
        fun definers(value: String, profile: ComplianceFrameworks.Profile = do178c) =
            ComplianceFrameworks.frameworksDefining(value, profile).map { it.id }

        assertEquals(listOf("ISO26262"), definers("ASIL D"))
        assertEquals(listOf("ISO26262"), definers("ASIL B(D)"))
        assertEquals(listOf("IEC61508", "IEC61511", "EN50128", "EN50129", "EN50716"), definers("SIL 4"))
        assertEquals(emptyList<String>(), definers("4"))
        assertEquals(emptyList<String>(), definers("IV"))
        assertEquals(emptyList<String>(), definers("D", ComplianceFrameworks.get("IEC61508")))
        assertEquals(emptyList<String>(), definers("Z"))
    }
}
