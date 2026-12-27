package com.qvlx.requirements

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RequirementsComplianceSettingsTest {
    @Test
    fun `custom taxonomies remain isolated by framework`() {
        val settings = RequirementsComplianceSettings()
        settings.update("ISO14971", "Low, High", "", false, false, false)
        settings.updateCustomLabelsFor("ISO8800", "AI-Guardrail, AI-Critical")
        settings.update("ISO8800", settings.customLabelsFor("ISO8800"), "", false, false, false)

        assertEquals("AI-Guardrail", settings.profile().classifications.first().label)
        settings.update("ISO14971", settings.customLabelsFor("ISO14971"), "", false, false, false)
        assertEquals(listOf("Low", "High"), settings.profile().classifications.map { it.label })
        assertEquals("AI-Guardrail, AI-Critical", settings.customLabelsFor("ISO8800"))
    }

    @Test
    fun `schema four custom labels migrate only into their active profile`() {
        val settings = RequirementsComplianceSettings()
        settings.loadState(
            RequirementsComplianceSettings.State(
                schemaVersion = 4,
                frameworkId = "ISO14971",
                customLabels = "Low, Medium, High"
            )
        )

        assertEquals(5, settings.getState().schemaVersion)
        assertEquals("Low, Medium, High", settings.customLabelsFor("ISO14971"))
        assertTrue(settings.customLabelsFor("ISO8800").isEmpty())
    }

    @Test
    fun `export metadata records the complete active taxonomy`() {
        val settings = RequirementsComplianceSettings()
        settings.update(
            "ISO14971",
            "Low, Medium, High",
            "",
            requireClassification = true,
            requireExternalLink = true,
            requireDescription = true
        )

        val metadata = settings.exportMetadata()

        assertTrue(metadata.contains("classificationName=Risk classification"))
        assertTrue(metadata.contains("taxonomySource=PROJECT_DEFINED"))
        assertTrue(metadata.contains("canonicalLabels=Low|Medium|High"))
        assertTrue(metadata.contains("schema=5"))
    }

    @Test
    fun `Jira base URL derives only supported root browse links`() {
        val settings = RequirementsComplianceSettings()
        settings.update("DO178C", "", "HTTPS://jira.example.com/", false, false, false)

        assertEquals(
            "HTTPS://jira.example.com/browse/REQ-123",
            settings.jiraUrlFor("REQ-123")
        )

        settings.update("DO178C", "", "https://jira.example.com/subpath", false, false, false)
        assertNull(settings.jiraUrlFor("REQ-123"))
        settings.update("DO178C", "", "https://user@jira.example.com", false, false, false)
        assertNull(settings.jiraUrlFor("REQ-123"))
    }
}
