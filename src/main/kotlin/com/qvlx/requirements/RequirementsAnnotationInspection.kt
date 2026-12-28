package com.qvlx.requirements

import com.intellij.codeInspection.*
import com.intellij.openapi.project.Project
import com.intellij.psi.*

/**
 * Inspection to validate @Requirements annotations
 */
class RequirementsAnnotationInspection : AbstractBaseJavaLocalInspectionTool() {
    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor {
        return object : JavaElementVisitor() {
            override fun visitAnnotation(annotation: PsiAnnotation) {
                super.visitAnnotation(annotation)

                if (!RequirementsAnnotationApi.isRequirementsAnnotation(annotation)) {
                    return
                }

                val jiraUrls = RequirementsAnnotationValues.stringValues(annotation, "jiraUrls")
                val requirementIds = RequirementsAnnotationValues.stringValues(annotation, "value")
                val settings = RequirementsComplianceSettings.getInstance(annotation.project)
                val resolvedUrls = RequirementsLinks.resolve(annotation.project, requirementIds, jiraUrls)

                if (requirementIds.isEmpty() && jiraUrls.isEmpty()) {
                    holder.registerProblem(
                        annotation,
                        "Requirements annotation should specify at least one requirement ID or Jira URL",
                        ProblemHighlightType.WARNING,
                        SetAnnotationAttributeFix(
                            "Add requirement ID placeholder",
                            "value",
                            listOf(RequirementsAnnotationQuickFixLogic.REQUIREMENT_ID_PLACEHOLDER),
                            arrayAttribute = true
                        )
                    )
                }

                jiraUrls.forEach { url ->
                    if (!RequirementsLinks.isValidJiraUrl(url)) {
                        holder.registerProblem(
                            annotation,
                            "Invalid Jira URL format: $url",
                            ProblemHighlightType.WARNING
                        )
                    }
                }

                val classification = getAnnotationValue(annotation, "classification").trim()
                val legacyLevel = getAnnotationValue(annotation, "level").trim()
                val level = RequirementsAnnotationValues.classification(annotation).trim()
                val profile = settings.profile()
                val usesLegacyLevel = classification.isEmpty() &&
                    annotation.findDeclaredAttributeValue("level") != null
                val canonicalClassification = profile.canonicalLabel(classification)
                val canonicalLegacyLevel = profile.canonicalLabel(legacyLevel)
                if (classification.isNotEmpty() && legacyLevel.isNotEmpty() &&
                    !canonicalClassification.equals(canonicalLegacyLevel, ignoreCase = true)
                ) {
                    holder.registerProblem(
                        annotation,
                        "Use only one classification value; 'classification' and legacy 'level' conflict"
                    )
                }

                if (settings.requireClassification() && level.isEmpty()) {
                    val fixes = profile.classifications.firstOrNull()?.let { first ->
                        arrayOf<LocalQuickFix>(
                            SetAnnotationAttributeFix(
                                RequirementsAnnotationQuickFixLogic.addClassificationFixName(profile, first.label),
                                "classification",
                                listOf(first.label),
                                modernizeLegacyLevel = usesLegacyLevel
                            )
                        )
                    } ?: emptyArray()
                    holder.registerProblem(
                        annotation,
                        RequirementsAnnotationQuickFixLogic.classificationRequiredMessage(profile),
                        ProblemHighlightType.ERROR,
                        *fixes
                    )
                }

                if (level.isNotEmpty()) {
                    val canonical = profile.canonicalLabel(level)
                    if (profile.classify(level).rank == Int.MAX_VALUE) {
                        val fixes = RequirementsAnnotationQuickFixLogic.classificationFixes(profile, level)
                            .map {
                                SetAnnotationAttributeFix(
                                    "Set classification to '$it'",
                                    "classification",
                                    listOf(it),
                                    modernizeLegacyLevel = usesLegacyLevel
                                )
                            }
                            .toTypedArray()
                        holder.registerProblem(
                            annotation,
                            RequirementsAnnotationQuickFixLogic.undefinedClassificationMessage(profile, level),
                            ProblemHighlightType.ERROR,
                            *fixes
                        )
                    } else if (canonical != level) {
                        holder.registerProblem(
                            annotation,
                            RequirementsAnnotationQuickFixLogic.canonicalClassificationMessage(profile, canonical, level),
                            ProblemHighlightType.WARNING,
                            SetAnnotationAttributeFix(
                                "Canonicalize classification to '$canonical'",
                                "classification",
                                listOf(canonical),
                                modernizeLegacyLevel = usesLegacyLevel
                            )
                        )
                    }
                }

                if (settings.requireExternalLink() && resolvedUrls.isEmpty()) {
                    val externalLinkAction = RequirementsAnnotationQuickFixLogic.externalLinkAction(
                        settings.jiraBaseUrl(),
                        requirementIds
                    )
                    val externalLinkFix = when (externalLinkAction) {
                        RequirementsAnnotationQuickFixLogic.ExternalLinkAction.ADD_URL ->
                            SetAnnotationAttributeFix(
                                "Add Jira URL placeholder",
                                "jiraUrls",
                                listOf(RequirementsAnnotationQuickFixLogic.JIRA_URL_PLACEHOLDER),
                                arrayAttribute = true
                            )
                        RequirementsAnnotationQuickFixLogic.ExternalLinkAction.ADD_ISSUE_KEY ->
                            SetAnnotationAttributeFix(
                                "Add Jira issue key placeholder",
                                "value",
                                RequirementsAnnotationQuickFixLogic.withJiraIssueKey(requirementIds),
                                arrayAttribute = true
                            )
                        RequirementsAnnotationQuickFixLogic.ExternalLinkAction.VERIFY_CONFIGURATION -> null
                    }
                    val message = if (
                        externalLinkAction == RequirementsAnnotationQuickFixLogic.ExternalLinkAction.VERIFY_CONFIGURATION
                    ) {
                        "A valid external requirement link is required; verify the configured Jira base URL"
                    } else {
                        "A valid external requirement link is required by the active project evidence policy"
                    }
                    holder.registerProblem(
                        annotation,
                        message,
                        ProblemHighlightType.ERROR,
                        *listOfNotNull(externalLinkFix).toTypedArray()
                    )
                }

                if (settings.requireDescription() &&
                    getAnnotationValue(annotation, "description").trim().isEmpty()
                ) {
                    holder.registerProblem(
                        annotation,
                        "An implementation rationale is required by the active project evidence policy",
                        ProblemHighlightType.ERROR,
                        SetAnnotationAttributeFix(
                            "Add implementation rationale placeholder",
                            "description",
                            listOf(RequirementsAnnotationQuickFixLogic.RATIONALE_PLACEHOLDER)
                        )
                    )
                }
            }
        }
    }

    private fun getAnnotationValue(annotation: PsiAnnotation, attributeName: String): String {
        return RequirementsAnnotationValues.stringValue(annotation, attributeName)
    }
}

internal object RequirementsAnnotationQuickFixLogic {
    const val REQUIREMENT_ID_PLACEHOLDER = "REQ-ID"
    const val JIRA_ISSUE_KEY_PLACEHOLDER = "PROJECT-123"
    const val JIRA_URL_PLACEHOLDER = "https://jira.example.com/browse/REQ-123"
    const val RATIONALE_PLACEHOLDER =
        "TODO: explain how this implementation satisfies the requirement"

    private val jiraIssueKey = Regex("[A-Z][A-Z0-9_]*-\\d+")

    enum class ExternalLinkAction {
        ADD_URL,
        ADD_ISSUE_KEY,
        VERIFY_CONFIGURATION
    }

    fun classificationFixes(profile: ComplianceFrameworks.Profile, value: String): List<String> {
        val canonical = profile.canonicalLabel(value)
        return if (canonical != value.trim() && profile.classify(canonical).rank != Int.MAX_VALUE) {
            listOf(canonical)
        } else {
            profile.classifications.map { it.label }
        }
    }

    fun classificationRequiredMessage(profile: ComplianceFrameworks.Profile): String =
        profile.classificationTermWithArticle.replaceFirstChar(Char::uppercaseChar) +
            " is required by the active project evidence policy"

    fun addClassificationFixName(profile: ComplianceFrameworks.Profile, label: String): String =
        "Add ${profile.classificationTerm} '$label'"

    fun canonicalClassificationMessage(profile: ComplianceFrameworks.Profile, canonical: String, value: String): String =
        "Use the canonical ${profile.classificationTerm} '$canonical' instead of '$value'"

    fun undefinedClassificationMessage(profile: ComplianceFrameworks.Profile, value: String): String {
        val settingsPath = "Settings | Tools | ${QvlxBrand.PRODUCT}"
        val valid = profile.classifications.joinToString { it.label }
            .ifBlank { "configure custom classifications in $settingsPath" } +
            if (profile.asilDecomposition) ", or a decomposition such as ASIL B(D) or QM(D)" else ""
        val others = ComplianceFrameworks.frameworksDefining(value, profile).map { it.displayName }
        val hint = when (others.size) {
            0 -> ""
            1 -> ". '$value' is defined by ${others.single()}; if that framework applies, select it in $settingsPath"
            else -> ". '$value' is defined by ${others.dropLast(1).joinToString()} and ${others.last()}; " +
                "if one of them applies, select it in $settingsPath"
        }
        return "Classification '$value' is not defined for ${profile.displayName}. Valid values: $valid$hint"
    }

    fun hasJiraIssueKey(requirementIds: List<String>): Boolean =
        requirementIds.any { it.matches(jiraIssueKey) }

    fun withJiraIssueKey(requirementIds: List<String>): List<String> =
        if (hasJiraIssueKey(requirementIds)) requirementIds
        else requirementIds + JIRA_ISSUE_KEY_PLACEHOLDER

    fun externalLinkAction(jiraBaseUrl: String, requirementIds: List<String>): ExternalLinkAction =
        when {
            jiraBaseUrl.isBlank() -> ExternalLinkAction.ADD_URL
            !hasJiraIssueKey(requirementIds) -> ExternalLinkAction.ADD_ISSUE_KEY
            else -> ExternalLinkAction.VERIFY_CONFIGURATION
        }

    fun annotationLiteral(value: String): String =
        buildString {
            append('"')
            value.forEach { character ->
                when (character) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    '\b' -> append("\\b")
                    '\u000c' -> append("\\f")
                    else -> if (character.code < 0x20) {
                        append("\\u%04x".format(character.code))
                    } else {
                        append(character)
                    }
                }
            }
            append('"')
        }
}

private class SetAnnotationAttributeFix(
    private val fixName: String,
    private val attributeName: String,
    private val values: List<String>,
    private val arrayAttribute: Boolean = false,
    private val modernizeLegacyLevel: Boolean = false
) : LocalQuickFix {
    override fun getName(): String = fixName

    override fun getFamilyName(): String = "Fix requirements annotation"

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val annotation = descriptor.psiElement as? PsiAnnotation ?: return
        if (!annotation.isValid) return

        val memberValue = createMemberValue(annotation, project)
        annotation.setDeclaredAttributeValue(attributeName, memberValue)
        if (modernizeLegacyLevel) {
            annotation.parameterList.attributes
                .firstOrNull { it.name == "level" }
                ?.delete()
        }
    }

    private fun createMemberValue(annotation: PsiAnnotation, project: Project): PsiAnnotationMemberValue {
        require(values.isNotEmpty())
        val expression = if (arrayAttribute && values.size > 1) {
            values.joinToString(prefix = "{ ", postfix = " }") {
                RequirementsAnnotationQuickFixLogic.annotationLiteral(it)
            }
        } else {
            RequirementsAnnotationQuickFixLogic.annotationLiteral(values.first())
        }
        val temporary = JavaPsiFacade.getElementFactory(project)
            .createAnnotationFromText("@__RequirementsQuickFix($attributeName = $expression)", annotation)
        return requireNotNull(temporary.findDeclaredAttributeValue(attributeName))
    }
}
