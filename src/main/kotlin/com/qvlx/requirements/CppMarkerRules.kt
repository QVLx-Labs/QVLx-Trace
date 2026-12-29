package com.qvlx.requirements

/** Shared Java-policy wording applied to C/C++ documentation markers. */
object CppMarkerRules {
    data class Policy(
        val profile: ComplianceFrameworks.Profile,
        val requireClassification: Boolean,
        val requireExternalLink: Boolean,
        val requireRationale: Boolean,
        val jiraBaseUrl: String
    )

    data class Finding(
        val message: String,
        val isError: Boolean,
        val fixes: List<CppMarkerFix> = emptyList()
    )

    fun findings(
        marker: CppTraceParser.Marker,
        policy: Policy,
        resolvedLinks: List<String>
    ): List<Finding> = buildList {
        if (marker.requirementIds.isEmpty() && marker.jiraUrls.isEmpty()) {
            add(
                Finding(
                    "Requirements marker should specify at least one requirement ID or Jira URL",
                    false,
                    listOf(
                        CppMarkerFix.SetArgument(
                            "Add requirement ID placeholder",
                            "value",
                            listOf(RequirementsAnnotationQuickFixLogic.REQUIREMENT_ID_PLACEHOLDER)
                        )
                    )
                )
            )
        }
        marker.jiraUrls.filterNot(RequirementsLinks::isValidJiraUrl).forEach { url ->
            add(Finding("Invalid Jira URL format: $url", false))
        }

        val classification = marker.classification
        if (policy.requireClassification && classification.isEmpty()) {
            add(
                Finding(
                    RequirementsAnnotationQuickFixLogic.classificationRequiredMessage(policy.profile),
                    true,
                    listOfNotNull(
                        policy.profile.classifications.firstOrNull()?.let { first ->
                            CppMarkerFix.SetArgument(
                                RequirementsAnnotationQuickFixLogic.addClassificationFixName(policy.profile, first.label),
                                "classification",
                                listOf(first.label)
                            )
                        }
                    )
                )
            )
        }
        if (classification.isNotEmpty()) {
            val canonical = policy.profile.canonicalLabel(classification)
            if (policy.profile.classify(classification).rank == Int.MAX_VALUE) {
                add(
                    Finding(
                        RequirementsAnnotationQuickFixLogic.undefinedClassificationMessage(
                            policy.profile,
                            classification
                        ),
                        true,
                        RequirementsAnnotationQuickFixLogic.classificationFixes(
                            policy.profile,
                            classification
                        ).map {
                            CppMarkerFix.SetArgument("Set classification to '$it'", "classification", listOf(it))
                        }
                    )
                )
            } else if (canonical != classification) {
                add(
                    Finding(
                        RequirementsAnnotationQuickFixLogic.canonicalClassificationMessage(
                            policy.profile,
                            canonical,
                            classification
                        ),
                        false,
                        listOf(
                            CppMarkerFix.SetArgument(
                                "Canonicalize classification to '$canonical'",
                                "classification",
                                listOf(canonical)
                            )
                        )
                    )
                )
            }
        }

        if (policy.requireExternalLink && resolvedLinks.isEmpty()) {
            val action = RequirementsAnnotationQuickFixLogic.externalLinkAction(
                policy.jiraBaseUrl,
                marker.requirementIds
            )
            val fix = when (action) {
                RequirementsAnnotationQuickFixLogic.ExternalLinkAction.ADD_URL ->
                    CppMarkerFix.SetArgument(
                        "Add Jira URL placeholder",
                        "jira_urls",
                        listOf(RequirementsAnnotationQuickFixLogic.JIRA_URL_PLACEHOLDER)
                    )
                RequirementsAnnotationQuickFixLogic.ExternalLinkAction.ADD_ISSUE_KEY ->
                    CppMarkerFix.AppendRequirementId(
                        "Add Jira issue key placeholder",
                        RequirementsAnnotationQuickFixLogic.JIRA_ISSUE_KEY_PLACEHOLDER
                    )
                RequirementsAnnotationQuickFixLogic.ExternalLinkAction.VERIFY_CONFIGURATION -> null
            }
            add(
                Finding(
                    if (action == RequirementsAnnotationQuickFixLogic.ExternalLinkAction.VERIFY_CONFIGURATION) {
                        "A valid external requirement link is required; verify the configured Jira base URL"
                    } else {
                        "A valid external requirement link is required by the active project evidence policy"
                    },
                    true,
                    listOfNotNull(fix)
                )
            )
        }

        if (policy.requireRationale && marker.description.isBlank()) {
            add(
                Finding(
                    "An implementation rationale is required by the active project evidence policy",
                    true,
                    listOf(
                        CppMarkerFix.SetArgument(
                            "Add implementation rationale placeholder",
                            "description",
                            listOf(RequirementsAnnotationQuickFixLogic.RATIONALE_PLACEHOLDER)
                        )
                    )
                )
            )
        }
    }
}
