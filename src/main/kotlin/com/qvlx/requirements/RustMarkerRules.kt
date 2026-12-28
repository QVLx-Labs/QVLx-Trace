package com.qvlx.requirements

/**
 * Evidence rules for a Rust requirements marker. Messages and quick fixes match the
 * Java annotation inspection so reviewers see the same policy language in both IDEs.
 */
object RustMarkerRules {
    data class Policy(
        val profile: ComplianceFrameworks.Profile,
        val requireClassification: Boolean,
        val requireExternalLink: Boolean,
        val requireRationale: Boolean,
        val jiraBaseUrl: String
    )

    data class Finding(val message: String, val isError: Boolean, val fixes: List<RustMarkerFix> = emptyList())

    fun findings(
        marker: RustTraceParser.Marker,
        policy: Policy,
        resolvedLinks: List<String>
    ): List<Finding> = buildList {
        val profile = policy.profile
        if (marker.requirementIds.isEmpty() && marker.jiraUrls.isEmpty()) {
            add(
                Finding(
                    "Requirements marker should specify at least one requirement ID or Jira URL",
                    false,
                    listOf(
                        RustMarkerFix.SetArgument(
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
                    RequirementsAnnotationQuickFixLogic.classificationRequiredMessage(profile),
                    true,
                    listOfNotNull(
                        profile.classifications.firstOrNull()?.let { first ->
                            RustMarkerFix.SetArgument(
                                RequirementsAnnotationQuickFixLogic.addClassificationFixName(profile, first.label),
                                "classification",
                                listOf(first.label)
                            )
                        }
                    )
                )
            )
        }
        if (classification.isNotEmpty()) {
            val canonical = profile.canonicalLabel(classification)
            if (profile.classify(classification).rank == Int.MAX_VALUE) {
                add(
                    Finding(
                        RequirementsAnnotationQuickFixLogic.undefinedClassificationMessage(profile, classification),
                        true,
                        RequirementsAnnotationQuickFixLogic.classificationFixes(profile, classification).map {
                            RustMarkerFix.SetArgument("Set classification to '$it'", "classification", listOf(it))
                        }
                    )
                )
            } else if (canonical != classification) {
                add(
                    Finding(
                        RequirementsAnnotationQuickFixLogic.canonicalClassificationMessage(profile, canonical, classification),
                        false,
                        listOf(
                            RustMarkerFix.SetArgument(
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
            val action = RequirementsAnnotationQuickFixLogic.externalLinkAction(policy.jiraBaseUrl, marker.requirementIds)
            val fix = when (action) {
                RequirementsAnnotationQuickFixLogic.ExternalLinkAction.ADD_URL ->
                    RustMarkerFix.SetArgument(
                        "Add Jira URL placeholder",
                        "jira_urls",
                        listOf(RequirementsAnnotationQuickFixLogic.JIRA_URL_PLACEHOLDER)
                    )
                RequirementsAnnotationQuickFixLogic.ExternalLinkAction.ADD_ISSUE_KEY ->
                    RustMarkerFix.AppendRequirementId(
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
                        RustMarkerFix.SetArgument(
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
