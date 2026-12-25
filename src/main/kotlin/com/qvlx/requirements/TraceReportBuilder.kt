package com.qvlx.requirements

data class TraceReportContext(
    val generatedAtUtc: String,
    val scanScope: String,
    val frameworkId: String,
    val frameworkName: String,
    val configuration: String
)

object TraceReportBuilder {
    const val JSON_SCHEMA_VERSION: Int = 1

    val headers: List<String> = listOf(
        "Generated UTC",
        "Scan Scope",
        "Framework ID",
        "Framework",
        "Configuration",
        "Element",
        "Type",
        "Requirement IDs",
        "External links",
        "Classification",
        "Classification meaning",
        "Classification state",
        "Traceability",
        "Attention",
        "Implementation rationale",
        "Reverse trace count",
        "Matrix state",
        "Baseline state"
    )

    fun buildCsv(
        analysis: TraceAnalysis,
        context: TraceReportContext,
        baselineStates: Map<String, TraceChangeState> = emptyMap(),
        removedArtifacts: List<TraceBaselineEntry> = emptyList(),
        includedArtifactIds: Set<String> = analysis.artifacts.map { it.stableId }.toSet()
    ): String {
        val implementationCounts = analysis.matrix.associate {
            it.requirementId to it.implementations.size
        }
        val matrixStates = analysis.matrix.associate { it.requirementId to matrixState(it) }
        val artifactRows = analysis.artifacts.filter { it.stableId in includedArtifactIds }.map { artifact ->
            val reverseCount = artifact.requirementIds.sumOf {
                implementationCounts[it] ?: 0
            }
            val matrixState = artifact.requirementIds
                .mapNotNull(matrixStates::get)
                .distinct()
                .joinToString("; ")
                .ifBlank { "No requirement identifier" }
            listOf(
                context.generatedAtUtc,
                context.scanScope,
                context.frameworkId,
                context.frameworkName,
                context.configuration,
                artifact.stableId.substringAfter(':'),
                artifact.elementType,
                artifact.requirementIds.joinToString("; "),
                artifact.externalLinks.joinToString("; "),
                artifact.classification ?: "?",
                artifact.classificationDescription,
                when {
                    artifact.classification.isNullOrBlank() -> "Missing"
                    artifact.classificationIsValid -> "Valid"
                    else -> "Invalid"
                },
                RequirementsCoverageCalculator.getCoverageDescription(artifact.coverage),
                analysis.issues[artifact.stableId]
                    .orEmpty()
                    .joinToString("; ") { it.message }
                    .ifBlank { "Ready for review" },
                artifact.rationale,
                reverseCount.toString(),
                matrixState,
                baselineStates[artifact.stableId]?.label ?: "Baseline not captured"
            )
        }
        val removedRows = removedArtifacts.map { removed ->
            listOf(
                context.generatedAtUtc,
                context.scanScope,
                context.frameworkId,
                context.frameworkName,
                context.configuration,
                removed.stableId.substringAfter(':'),
                removed.stableId.substringBefore(':'),
                "",
                "",
                "?",
                "",
                "Missing",
                "Removed from current scan",
                "Removed since baseline",
                "",
                "0",
                "Removed since baseline",
                TraceChangeState.REMOVED.label
            )
        }
        return (listOf(headers) + artifactRows + removedRows)
            .joinToString("\r\n") { RequirementsReportCsv.encodeRow(it) }
    }

    fun buildJson(
        analysis: TraceAnalysis,
        context: TraceReportContext,
        baselineStates: Map<String, TraceChangeState> = emptyMap(),
        removedArtifacts: List<TraceBaselineEntry> = emptyList(),
        includedArtifactIds: Set<String> = analysis.artifacts.map { it.stableId }.toSet()
    ): String {
        val allArtifactIds = analysis.artifacts.map { it.stableId }.toSet()
        val includedArtifacts = analysis.artifacts.filter { it.stableId in includedArtifactIds }
        val artifactScope = if (includedArtifacts.map { it.stableId }.toSet() == allArtifactIds) {
            "ARTIFACTS_ONLY"
        } else {
            "FULL_PROJECT_MATRIX"
        }
        val implementationCounts = analysis.matrix.associate {
            it.requirementId to it.implementations.size
        }
        val artifacts = includedArtifacts
            .asSequence()
            .sortedBy { it.stableId }
            .map { artifact ->
                Json.objectValue(
                    "stableId" to Json.string(artifact.stableId),
                    "displayName" to Json.string(artifact.displayName),
                    "elementType" to Json.string(artifact.elementType),
                    "parentClassName" to Json.nullableString(artifact.parentClassName),
                    "hasAnnotation" to Json.boolean(artifact.hasAnnotation),
                    "requirementIds" to Json.array(artifact.requirementIds.map(Json::string)),
                    "externalLinks" to Json.array(artifact.externalLinks.sorted().map(Json::string)),
                    "requirementLinks" to Json.objectValue(
                        artifact.requirementLinks.toSortedMap().map { (id, links) ->
                            id to Json.array(links.sorted().map(Json::string))
                        }
                    ),
                    "classification" to Json.objectValue(
                        "value" to Json.nullableString(artifact.classification),
                        "description" to Json.string(artifact.classificationDescription),
                        "state" to Json.string(
                            when {
                                artifact.classification.isNullOrBlank() -> "MISSING"
                                artifact.classificationIsValid -> "VALID"
                                else -> "INVALID"
                            }
                        )
                    ),
                    "rationale" to Json.string(artifact.rationale),
                    "traceabilityState" to Json.string(
                        RequirementsCoverageCalculator.getCoverageDescription(artifact.coverage)
                    ),
                    "issues" to Json.array(
                        analysis.issues[artifact.stableId].orEmpty().sortedByDescending { it.kind.priority }.map { issue ->
                            Json.objectValue(
                                "kind" to Json.string(issue.kind.name),
                                "message" to Json.string(issue.message),
                                "priority" to Json.number(issue.kind.priority)
                            )
                        }
                    ),
                    "reverseTraceCount" to Json.number(
                        artifact.requirementIds.sumOf { implementationCounts[it] ?: 0 }
                    ),
                    "baselineState" to Json.string(
                        baselineStates[artifact.stableId]?.name ?: "NOT_CAPTURED"
                    )
                )
            }
            .toList()
        val matrix = analysis.matrix.sortedBy { it.requirementId }.map { row ->
            Json.objectValue(
                "requirementId" to Json.string(row.requirementId),
                "implementationIds" to Json.array(row.implementations.map { it.stableId }.sorted().map(Json::string)),
                "classifications" to Json.array(row.classifications.map(Json::string)),
                "invalidClassifications" to Json.array(row.invalidClassifications.map(Json::string)),
                "externalLinks" to Json.array(row.externalLinks.map(Json::string)),
                "state" to Json.string(matrixState(row)),
                "externallyLinked" to Json.boolean(row.isExternallyLinked),
                "classificationConflict" to Json.boolean(row.hasConflict)
            )
        }
        val removed = removedArtifacts.sortedBy { it.stableId }.map { entry ->
            Json.objectValue(
                "stableId" to Json.string(entry.stableId),
                "fingerprint" to Json.string(entry.fingerprint),
                "baselineState" to Json.string(TraceChangeState.REMOVED.name)
            )
        }

        return Json.render(
            Json.objectValue(
                "schemaVersion" to Json.number(JSON_SCHEMA_VERSION),
                "reportType" to Json.string("requirements-traceability-evidence"),
                "artifactScope" to Json.string(artifactScope),
                "generatedAtUtc" to Json.string(context.generatedAtUtc),
                "scanScope" to Json.string(context.scanScope),
                "framework" to Json.objectValue(
                    "id" to Json.string(context.frameworkId),
                    "name" to Json.string(context.frameworkName)
                ),
                "configuration" to Json.string(context.configuration),
                "summary" to Json.objectValue(
                    "artifactCount" to Json.number(artifacts.size),
                    "issueCount" to Json.number(
                        analysis.artifacts.filter { it.stableId in includedArtifactIds }
                            .sumOf { analysis.issues[it.stableId].orEmpty().size }
                    ),
                    "requirementCount" to Json.number(analysis.matrix.size),
                    "removedArtifactCount" to Json.number(removed.size)
                ),
                "artifacts" to Json.array(artifacts),
                "requirementMatrix" to Json.array(matrix),
                "removedArtifacts" to Json.array(removed)
            )
        ) + "\n"
    }

    private fun matrixState(row: TraceMatrixRow): String = when {
        row.hasConflict -> "Conflicting classifications"
        row.invalidClassifications.isNotEmpty() -> "Invalid classification requires review"
        !row.isExternallyLinked -> "External link needed"
        else -> "Linked for review"
    }

    private object Json {
        private sealed interface Value
        private data class RawValue(val text: String) : Value

        fun string(value: String): Value = RawValue("\"${escape(value)}\"")

        fun nullableString(value: String?): Value =
            value?.let(::string) ?: RawValue("null")

        fun number(value: Int): Value = RawValue(value.toString())

        fun boolean(value: Boolean): Value = RawValue(value.toString())

        fun array(values: Iterable<Value>): Value =
            RawValue(values.joinToString(",", "[", "]") { it.text() })

        fun objectValue(vararg entries: Pair<String, Value>): Value =
            objectValue(entries.asIterable())

        fun objectValue(entries: Iterable<Pair<String, Value>>): Value =
            RawValue(entries.joinToString(",", "{", "}") { (key, value) ->
                "\"${escape(key)}\":${value.text()}"
            })

        fun render(value: Value): String = value.text()

        private fun Value.text(): String = (this as RawValue).text

        private fun escape(value: String): String = buildString {
            value.forEach { character ->
                when (character) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\b' -> append("\\b")
                    '\u000C' -> append("\\f")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (character.code < 0x20) {
                        append("\\u")
                        append(character.code.toString(16).padStart(4, '0'))
                    } else {
                        append(character)
                    }
                }
            }
        }
    }
}
