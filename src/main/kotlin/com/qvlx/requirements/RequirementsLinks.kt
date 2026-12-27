package com.qvlx.requirements

import com.intellij.openapi.project.Project

object RequirementsLinks {
    fun resolve(project: Project, requirementIds: List<String>, explicitUrls: List<String>): List<String> {
        val settings = RequirementsComplianceSettings.getInstance(project)
        return (
            normalizedValidJiraUrls(explicitUrls) +
                requirementIds.mapNotNull(settings::jiraUrlFor)
        ).distinct()
    }

    fun isValidJiraUrl(value: String): Boolean {
        val uri = runCatching { java.net.URI(value.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true) ||
            uri.host.isNullOrBlank() ||
            uri.rawUserInfo != null ||
            uri.rawQuery != null || uri.rawFragment != null) return false
        val issueKey = "[A-Z][A-Z0-9_]*-\\d+"
        return uri.path.matches(Regex("/browse/$issueKey/?")) ||
            uri.path.matches(Regex("/jira/software/projects/[^/]+/issues/$issueKey/?"))
    }

    internal fun normalizedValidJiraUrls(values: List<String>): List<String> =
        values.asSequence()
            .map(String::trim)
            .filter(::isValidJiraUrl)
            .distinct()
            .toList()
}
