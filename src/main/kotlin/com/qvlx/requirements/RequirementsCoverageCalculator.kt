package com.qvlx.requirements

import java.awt.Color

/**
 * Calculates requirement coverage metrics and provides FIXED color schemes
 * Colors are NOT user-customizable - they are set by the plugin
 */
object RequirementsCoverageCalculator {

    // Coverage levels - FIXED COLORS (not theme-dependent)
    enum class CoverageLevel(val percentage: Int, val color: Color) {
        NONE(0, Color(220, 50, 47)),           // Red - no coverage
        PARTIAL(50, Color(255, 193, 7)),       // Yellow/Amber - partial coverage
        FULL(100, Color(76, 175, 80))          // Green - full coverage
    }

    data class CriticalityLevel(
        val label: String,
        val color: Color,
        val description: String,
        val rank: Int,
        val state: ClassificationState = ClassificationState.VALID,
        val baseLabel: String = label
    ) {
        val isValid: Boolean
            get() = state == ClassificationState.VALID

        companion object {
            val NONE = CriticalityLevel(
                "?",
                Color(158, 158, 158),
                "Unspecified classification",
                Int.MAX_VALUE,
                ClassificationState.MISSING
            )

            fun fromString(level: String?, profile: ComplianceFrameworks.Profile = ComplianceFrameworks.get("DO178C")): CriticalityLevel {
                val raw = level?.trim().orEmpty()
                if (raw.isEmpty()) return NONE
                val classification = profile.classify(raw)
                return if (classification.rank == Int.MAX_VALUE) {
                    CriticalityLevel(
                        raw,
                        Color(180, 45, 45),
                        "Invalid classification for ${profile.displayName}",
                        Int.MAX_VALUE,
                        ClassificationState.INVALID
                    )
                } else {
                    CriticalityLevel(
                        classification.label,
                        classification.color,
                        classification.description,
                        classification.rank,
                        ClassificationState.VALID,
                        classification.baseLabel
                    )
                }
            }

            fun aggregate(
                levels: Iterable<String>,
                profile: ComplianceFrameworks.Profile
            ): CriticalityLevel {
                var highest = NONE
                var firstInvalid: CriticalityLevel? = null
                levels.forEach { level ->
                    val candidate = fromString(level, profile)
                    if (candidate.state == ClassificationState.INVALID) {
                        firstInvalid = firstInvalid ?: candidate
                    } else if (candidate.isValid &&
                        (highest.state != ClassificationState.VALID || candidate.rank < highest.rank)
                    ) {
                        highest = candidate
                    }
                }
                return if (highest.isValid) highest else firstInvalid ?: highest
            }
        }
    }

    enum class ClassificationState { MISSING, VALID, INVALID }

    /**
     * Calculate coverage percentage for an element
     * - 0% = No requirement ID or Jira link
     * - 50% = Has a requirement ID but no valid Jira link
     * - 100% = Has a valid Jira link (with or without a separate ID)
     */
    fun calculateCoverage(hasRequirements: Boolean, hasJiraLinks: Boolean): CoverageLevel {
        return when {
            !hasRequirements && !hasJiraLinks -> CoverageLevel.NONE
            hasJiraLinks -> CoverageLevel.FULL
            hasRequirements -> CoverageLevel.PARTIAL
            else -> CoverageLevel.NONE
        }
    }

    /**
     * Calculate coverage from annotation
     */
    fun calculateCoverageFromAnnotation(
        requirementIds: List<String>,
        jiraUrls: List<String>
    ): CoverageLevel {
        val hasRequirements = requirementIds.isNotEmpty()
        val hasJiraLinks = jiraUrls.isNotEmpty()
        return calculateCoverage(hasRequirements, hasJiraLinks)
    }

    /**
     * Get human-readable coverage description
     */
    fun getCoverageDescription(coverage: CoverageLevel): String {
        return when (coverage) {
            CoverageLevel.NONE -> "No trace reference"
            CoverageLevel.PARTIAL -> "Requirement identifier only"
            CoverageLevel.FULL -> "Requirement linked externally"
        }
    }

    /**
     * Calculate project-wide coverage statistics
     */
    data class CoverageStats(
        val totalElements: Int,
        val noCoverage: Int,
        val partialCoverage: Int,
        val fullCoverage: Int
    ) {
        val overallPercentage: Double
            get() = if (totalElements == 0) 0.0
            else ((fullCoverage * 100.0 + partialCoverage * 50.0) / totalElements)

        val fullCoveragePercentage: Double
            get() = if (totalElements == 0) 0.0 else (fullCoverage * 100.0 / totalElements)
    }
}
