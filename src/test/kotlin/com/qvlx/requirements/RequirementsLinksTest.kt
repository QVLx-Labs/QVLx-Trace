package com.qvlx.requirements

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RequirementsLinksTest {
    @Test
    fun `valid explicit Jira URLs are trimmed normalized and deduplicated`() {
        val valid = "https://jira.example.com/browse/REQ-123"

        assertEquals(
            listOf(valid),
            RequirementsLinks.normalizedValidJiraUrls(
                listOf(
                    "  $valid  ",
                    valid,
                    "http://jira.example.com/browse/REQ-123",
                    "https://user@jira.example.com/browse/REQ-123"
                )
            )
        )
    }

    @Test
    fun `Jira URL validation accepts only supported HTTPS browse paths`() {
        assertTrue(RequirementsLinks.isValidJiraUrl("HTTPS://jira.example.com/browse/REQ-123"))
        assertTrue(
            RequirementsLinks.isValidJiraUrl(
                "https://jira.example.com/jira/software/projects/SPACE/issues/SPACE-7/"
            )
        )
        assertFalse(RequirementsLinks.isValidJiraUrl("https://jira.example.com/browse/req-123"))
        assertFalse(
            RequirementsLinks.isValidJiraUrl("https://jira.example.com/browse/REQ-123?expanded=true")
        )
        assertFalse(
            RequirementsLinks.isValidJiraUrl("https://jira.example.com/browse/REQ-123#comment-1")
        )
    }
}
