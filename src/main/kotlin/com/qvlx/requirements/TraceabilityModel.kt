package com.qvlx.requirements

data class TraceEvidencePolicy(
    val requireClassification: Boolean = false,
    val requireExternalLink: Boolean = false,
    val requireRationale: Boolean = false
)

enum class TraceIssueKind(val priority: Int, val label: String) {
    MISSING_TRACE(100, "Missing trace annotation"),
    MISSING_IDENTIFIER(90, "Missing requirement identifier"),
    INVALID_CLASSIFICATION(85, "Invalid classification"),
    MISSING_CLASSIFICATION(80, "Missing required classification"),
    MISSING_EXTERNAL_LINK(70, "Missing required external link"),
    MISSING_RATIONALE(60, "Missing required rationale"),
    UNLINKED_IDENTIFIER(50, "Identifier not externally linked"),
    CONFLICTING_CLASSIFICATION(40, "Conflicting classifications")
}

data class TraceIssue(
    val kind: TraceIssueKind,
    val message: String
)

data class TraceArtifact(
    val stableId: String,
    val displayName: String,
    val elementType: String,
    val requirementIds: List<String>,
    val externalLinks: List<String>,
    val requirementLinks: Map<String, List<String>> = emptyMap(),
    val classification: String?,
    val classificationDescription: String = "",
    val classificationIsValid: Boolean,
    val rationale: String,
    val hasAnnotation: Boolean,
    val parentClassName: String?,
    val coverage: RequirementsCoverageCalculator.CoverageLevel
)

data class TraceMatrixRow(
    val requirementId: String,
    val implementations: List<TraceArtifact>
) {
    val classifications: List<String>
        get() = implementations.filter { it.classificationIsValid }
            .mapNotNull { it.classification?.takeIf(String::isNotBlank) }
            .groupBy(String::lowercase)
            .map { (_, values) -> values.first() }
            .sorted()

    val invalidClassifications: List<String>
        get() = implementations.filterNot { it.classificationIsValid }
            .mapNotNull { it.classification?.takeIf(String::isNotBlank) }
            .distinct()
            .sorted()

    val externalLinks: List<String>
        get() = implementations.flatMap { artifact ->
            artifact.requirementLinks[requirementId].orEmpty().ifEmpty {
                if (artifact.requirementIds.size == 1) artifact.externalLinks else emptyList()
            }
        }
            .distinct().sorted()

    val hasConflict: Boolean
        get() = classifications.size > 1

    val isExternallyLinked: Boolean
        get() = externalLinks.isNotEmpty()
}

data class TraceAnalysis(
    val artifacts: List<TraceArtifact>,
    val matrix: List<TraceMatrixRow>,
    val issues: Map<String, List<TraceIssue>>
) {
    val orphanArtifacts: List<TraceArtifact>
        get() = artifacts.filter { it.requirementIds.isEmpty() }

    val unlinkedRequirements: List<TraceMatrixRow>
        get() = matrix.filterNot { it.isExternallyLinked }

    val conflictingRequirements: List<TraceMatrixRow>
        get() = matrix.filter { it.hasConflict }

    val reviewQueue: List<Pair<TraceArtifact, TraceIssue>>
        get() = artifacts.flatMap { artifact ->
            issues[artifact.stableId].orEmpty().map { artifact to it }
        }.sortedWith(
            compareByDescending<Pair<TraceArtifact, TraceIssue>> { it.second.kind.priority }
                .thenBy { it.first.stableId }
        )
}

object TraceabilityAnalysis {
    fun evaluateArtifacts(
        artifacts: List<TraceArtifact>,
        policy: TraceEvidencePolicy
    ): TraceAnalysis {
        val issues = artifacts.associate { artifact ->
            artifact.stableId to issuesFor(artifact, policy)
        }.toMutableMap()
        val matrix = artifacts.asSequence()
            .flatMap { artifact -> artifact.requirementIds.asSequence().map { it.trim() to artifact } }
            .filter { it.first.isNotEmpty() }
            .groupBy({ it.first }) { it.second }
            .toSortedMap()
            .map { (requirementId, implementations) ->
                TraceMatrixRow(
                    requirementId,
                    implementations.distinctBy { it.stableId }
                        .sortedBy { it.stableId }
                )
            }
        matrix.filter { it.hasConflict }.forEach { row ->
            row.implementations.forEach { artifact ->
                issues[artifact.stableId] = issues[artifact.stableId].orEmpty() +
                    issue(TraceIssueKind.CONFLICTING_CLASSIFICATION)
            }
        }
        return TraceAnalysis(
            artifacts.sortedBy { it.stableId },
            matrix,
            issues.mapValues { (_, values) ->
                values.distinctBy { it.kind }
                    .sortedByDescending { it.kind.priority }
            }
        )
    }

    fun issuesFor(
        artifact: TraceArtifact,
        policy: TraceEvidencePolicy
    ): List<TraceIssue> {
        val classification = artifact.classification?.trim().orEmpty()
        return buildList {
            if (!artifact.hasAnnotation) {
                add(issue(TraceIssueKind.MISSING_TRACE))
            } else {
                if (artifact.requirementIds.none { it.isNotBlank() }) {
                    add(issue(TraceIssueKind.MISSING_IDENTIFIER))
                }
                if (classification.isNotEmpty() && !artifact.classificationIsValid) {
                    add(issue(TraceIssueKind.INVALID_CLASSIFICATION))
                }
                if (policy.requireClassification && classification.isEmpty()) {
                    add(issue(TraceIssueKind.MISSING_CLASSIFICATION))
                }
                if (policy.requireExternalLink && artifact.externalLinks.isEmpty()) {
                    add(issue(TraceIssueKind.MISSING_EXTERNAL_LINK))
                }
                if (policy.requireRationale && artifact.rationale.isBlank()) {
                    add(issue(TraceIssueKind.MISSING_RATIONALE))
                }
                if (artifact.requirementIds.any { it.isNotBlank() } &&
                    artifact.externalLinks.isEmpty()
                ) {
                    add(issue(TraceIssueKind.UNLINKED_IDENTIFIER))
                }
            }
        }
    }

    private fun issue(kind: TraceIssueKind) =
        TraceIssue(kind, kind.label)
}
