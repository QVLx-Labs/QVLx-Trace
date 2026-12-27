package com.qvlx.traceevidence

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.nio.file.Files
import java.nio.file.Path

class TraceEvidenceFormatException(message: String, cause: Throwable? = null) :
    IllegalArgumentException(message, cause)

object TraceEvidenceJsonReader {
    const val EXPECTED_REPORT_TYPE: String = "requirements-traceability-evidence"
    const val EXPECTED_SCHEMA_VERSION: Int = 1

    private val rootFields = setOf(
        "schemaVersion",
        "reportType",
        "generatedAtUtc",
        "scanScope",
        "framework",
        "configuration",
        "summary",
        "artifacts",
        "requirementMatrix",
        "removedArtifacts"
    )
    private val optionalRootFields = setOf("artifactScope")

    fun read(path: Path): TraceEvidenceReport {
        val root = try {
            rejectDuplicateObjectFields(path)
            Files.newBufferedReader(path).use { reader ->
                val jsonReader = JsonReader(reader)
                jsonReader.setStrictness(Strictness.STRICT)
                val parsed = JsonParser.parseReader(jsonReader)
                    ?: throw TraceEvidenceFormatException("document root: empty JSON document")
                if (jsonReader.peek() != JsonToken.END_DOCUMENT) {
                    throw TraceEvidenceFormatException("document root: trailing JSON content")
                }
                parsed
            }
        } catch (exception: TraceEvidenceFormatException) {
            throw exception
        } catch (exception: Exception) {
            throw TraceEvidenceFormatException("cannot parse JSON: ${exception.message ?: exception.javaClass.simpleName}", exception)
        }

        val report = objectAt(root, "$", rootFields, optionalRootFields)
        val schemaVersion = integer(report, "schemaVersion", "$", minimum = 0)
        if (schemaVersion != EXPECTED_SCHEMA_VERSION) {
            fail("$.schemaVersion: expected $EXPECTED_SCHEMA_VERSION but found $schemaVersion")
        }
        val reportType = string(report, "reportType", "$")
        if (reportType != EXPECTED_REPORT_TYPE) {
            fail("$.reportType: expected '$EXPECTED_REPORT_TYPE' but found '$reportType'")
        }

        return TraceEvidenceReport(
            schemaVersion = schemaVersion,
            reportType = reportType,
            generatedAtUtc = string(report, "generatedAtUtc", "$"),
            scanScope = string(report, "scanScope", "$"),
            framework = parseFramework(report["framework"]),
            configuration = string(report, "configuration", "$"),
            summary = parseSummary(report["summary"]),
            artifacts = array(report, "artifacts", "$").mapIndexed(::parseArtifact),
            requirementMatrix = array(report, "requirementMatrix", "$").mapIndexed(::parseMatrixRow),
            removedArtifacts = array(report, "removedArtifacts", "$").mapIndexed(::parseRemovedArtifact),
            artifactScope = parseArtifactScope(report)
        )
    }

    private fun rejectDuplicateObjectFields(path: Path) {
        Files.newBufferedReader(path).use { reader ->
            val jsonReader = JsonReader(reader)
            jsonReader.setStrictness(Strictness.STRICT)
            scanUniqueValue(jsonReader, "$")
            if (jsonReader.peek() != JsonToken.END_DOCUMENT) {
                fail("$: trailing JSON content")
            }
        }
    }

    private fun scanUniqueValue(reader: JsonReader, path: String) {
        when (reader.peek()) {
            JsonToken.BEGIN_OBJECT -> {
                val fields = mutableSetOf<String>()
                reader.beginObject()
                while (reader.hasNext()) {
                    val field = reader.nextName()
                    if (!fields.add(field)) {
                        fail("$path: duplicate object field '$field'")
                    }
                    scanUniqueValue(reader, "$path.$field")
                }
                reader.endObject()
            }
            JsonToken.BEGIN_ARRAY -> {
                reader.beginArray()
                var index = 0
                while (reader.hasNext()) {
                    scanUniqueValue(reader, "$path[$index]")
                    index++
                }
                reader.endArray()
            }
            JsonToken.STRING -> reader.nextString()
            JsonToken.NUMBER -> reader.nextString()
            JsonToken.BOOLEAN -> reader.nextBoolean()
            JsonToken.NULL -> reader.nextNull()
            JsonToken.END_DOCUMENT -> fail("$path: empty JSON document")
            else -> fail("$path: malformed JSON value")
        }
    }

    private fun parseFramework(element: JsonElement?): TraceEvidenceFramework {
        val path = "$.framework"
        val value = objectAt(element, path, setOf("id", "name"))
        return TraceEvidenceFramework(string(value, "id", path), string(value, "name", path))
    }

    private fun parseSummary(element: JsonElement?): TraceEvidenceSummary {
        val path = "$.summary"
        val value = objectAt(
            element,
            path,
            setOf("artifactCount", "issueCount", "requirementCount", "removedArtifactCount")
        )
        return TraceEvidenceSummary(
            artifactCount = integer(value, "artifactCount", path, minimum = 0),
            issueCount = integer(value, "issueCount", path, minimum = 0),
            requirementCount = integer(value, "requirementCount", path, minimum = 0),
            removedArtifactCount = integer(value, "removedArtifactCount", path, minimum = 0)
        )
    }

    private fun parseArtifact(index: Int, element: JsonElement): TraceEvidenceArtifact {
        val path = "$.artifacts[$index]"
        val value = objectAt(
            element,
            path,
            setOf(
                "stableId",
                "displayName",
                "elementType",
                "parentClassName",
                "hasAnnotation",
                "requirementIds",
                "externalLinks",
                "requirementLinks",
                "classification",
                "rationale",
                "traceabilityState",
                "issues",
                "reverseTraceCount",
                "baselineState"
            )
        )
        val classification = parseClassification(value["classification"], "$path.classification")
        val baselineState = string(value, "baselineState", path)
        if (baselineState !in setOf("NOT_CAPTURED", "CURRENT", "NEW", "CHANGED")) {
            fail("$path.baselineState: invalid baseline state '$baselineState'")
        }
        return TraceEvidenceArtifact(
            stableId = nonBlankString(value, "stableId", path),
            displayName = string(value, "displayName", path),
            elementType = string(value, "elementType", path),
            parentClassName = nullableString(value, "parentClassName", path),
            hasAnnotation = boolean(value, "hasAnnotation", path),
            requirementIds = stringArray(value, "requirementIds", path),
            externalLinks = stringArray(value, "externalLinks", path),
            requirementLinks = stringObject(value, "requirementLinks", path),
            classification = classification,
            rationale = string(value, "rationale", path),
            traceabilityState = string(value, "traceabilityState", path),
            issues = array(value, "issues", path).mapIndexed { issueIndex, issue ->
                parseIssue(issueIndex, issue, "$path.issues")
            },
            reverseTraceCount = integer(value, "reverseTraceCount", path, minimum = 0),
            baselineState = baselineState
        )
    }

    private fun parseClassification(element: JsonElement?, path: String): TraceEvidenceClassification {
        val value = objectAt(element, path, setOf("value", "description", "state"))
        val state = string(value, "state", path)
        if (state !in setOf("MISSING", "VALID", "INVALID")) {
            fail("$path.state: invalid classification state '$state'")
        }
        return TraceEvidenceClassification(
            value = nullableString(value, "value", path),
            description = string(value, "description", path),
            state = state
        )
    }

    private fun parseIssue(index: Int, element: JsonElement, arrayPath: String): TraceEvidenceIssue {
        val path = "$arrayPath[$index]"
        val value = objectAt(element, path, setOf("kind", "message", "priority"))
        return TraceEvidenceIssue(
            kind = string(value, "kind", path),
            message = string(value, "message", path),
            priority = integer(value, "priority", path)
        )
    }

    private fun parseMatrixRow(index: Int, element: JsonElement): TraceEvidenceMatrixRow {
        val path = "$.requirementMatrix[$index]"
        val value = objectAt(
            element,
            path,
            setOf(
                "requirementId",
                "implementationIds",
                "classifications",
                "invalidClassifications",
                "externalLinks",
                "state",
                "externallyLinked",
                "classificationConflict"
            )
        )
        return TraceEvidenceMatrixRow(
            requirementId = nonBlankString(value, "requirementId", path),
            implementationIds = stringArray(value, "implementationIds", path),
            classifications = stringArray(value, "classifications", path),
            invalidClassifications = stringArray(value, "invalidClassifications", path),
            externalLinks = stringArray(value, "externalLinks", path),
            state = string(value, "state", path),
            externallyLinked = boolean(value, "externallyLinked", path),
            classificationConflict = boolean(value, "classificationConflict", path)
        )
    }

    private fun parseRemovedArtifact(index: Int, element: JsonElement): RemovedTraceEvidenceArtifact {
        val path = "$.removedArtifacts[$index]"
        val value = objectAt(element, path, setOf("stableId", "fingerprint", "baselineState"))
        val fingerprint = string(value, "fingerprint", path)
        if (!fingerprint.matches(Regex("[0-9a-f]{64}"))) {
            fail("$path.fingerprint: expected a lowercase SHA-256 digest")
        }
        val baselineState = string(value, "baselineState", path)
        if (baselineState != "REMOVED") {
            fail("$path.baselineState: expected 'REMOVED' but found '$baselineState'")
        }
        return RemovedTraceEvidenceArtifact(
            stableId = nonBlankString(value, "stableId", path),
            fingerprint = fingerprint,
            baselineState = baselineState
        )
    }

    private fun parseArtifactScope(report: JsonObject): TraceEvidenceArtifactScope? {
        if (!report.has("artifactScope")) {
            return null
        }
        val value = string(report, "artifactScope", "$")
        return TraceEvidenceArtifactScope.entries.find { it.value == value }
            ?: fail("$.artifactScope: unsupported artifact scope '$value'")
    }

    private fun objectAt(
        element: JsonElement?,
        path: String,
        fields: Set<String>,
        optionalFields: Set<String> = emptySet()
    ): JsonObject {
        if (element == null || element.isJsonNull) {
            fail("$path: expected an object")
        }
        if (!element!!.isJsonObject) {
            fail("$path: expected an object")
        }
        val value = element.asJsonObject
        val actual = value.keySet()
        val missing = fields - actual
        if (missing.isNotEmpty()) {
            fail("$path: missing required field(s) ${missing.sorted().joinToString(", ")}")
        }
        val extra = actual - fields - optionalFields
        if (extra.isNotEmpty()) {
            fail("$path: unknown field(s) ${extra.sorted().joinToString(", ")}")
        }
        return value
    }

    private fun array(parent: JsonObject, field: String, parentPath: String): JsonArray {
        val element = parent[field]
        if (element == null || !element.isJsonArray) {
            fail("$parentPath.$field: expected an array")
        }
        return element.asJsonArray
    }

    private fun stringArray(parent: JsonObject, field: String, parentPath: String): List<String> =
        array(parent, field, parentPath).mapIndexed { index, value ->
            primitiveString(value, "$parentPath.$field[$index]")
        }

    private fun stringObject(parent: JsonObject, field: String, parentPath: String): Map<String, List<String>> {
        val path = "$parentPath.$field"
        val element = parent[field]
        if (element == null || !element.isJsonObject) {
            fail("$path: expected an object")
        }
        return element.asJsonObject.entrySet().associate { (key, value) ->
            if (!value.isJsonArray) {
                fail("$path.$key: expected an array")
            }
            key to value.asJsonArray.mapIndexed { index, item ->
                primitiveString(item, "$path.$key[$index]")
            }
        }
    }

    private fun string(parent: JsonObject, field: String, parentPath: String): String =
        primitiveString(parent[field], "$parentPath.$field")

    private fun nonBlankString(parent: JsonObject, field: String, parentPath: String): String {
        val value = string(parent, field, parentPath)
        if (value.isBlank()) {
            fail("$parentPath.$field: expected a non-blank string")
        }
        return value
    }

    private fun nullableString(parent: JsonObject, field: String, parentPath: String): String? {
        val value = parent[field]
        if (value != null && value.isJsonNull) {
            return null
        }
        return primitiveString(value, "$parentPath.$field")
    }

    private fun primitiveString(element: JsonElement?, path: String): String {
        if (element == null || !element.isJsonPrimitive || !element.asJsonPrimitive.isString) {
            fail("$path: expected a string")
        }
        return element.asString
    }

    private fun boolean(parent: JsonObject, field: String, parentPath: String): Boolean {
        val element = parent[field]
        if (element == null || !element.isJsonPrimitive || !element.asJsonPrimitive.isBoolean) {
            fail("$parentPath.$field: expected a boolean")
        }
        return element.asBoolean
    }

    private fun integer(
        parent: JsonObject,
        field: String,
        parentPath: String,
        minimum: Int? = null
    ): Int {
        val element = parent[field]
        if (element == null || !isInteger(element)) {
            fail("$parentPath.$field: expected an integer")
        }
        val value = try {
            element.asBigDecimal.toBigIntegerExact().intValueExact()
        } catch (exception: ArithmeticException) {
            fail("$parentPath.$field: integer is outside the supported range", exception)
        }
        if (minimum != null && value < minimum) {
            fail("$parentPath.$field: expected a value greater than or equal to $minimum")
        }
        return value
    }

    private fun isInteger(element: JsonElement): Boolean {
        if (!element.isJsonPrimitive) return false
        val primitive: JsonPrimitive = element.asJsonPrimitive
        if (!primitive.isNumber) return false
        return try {
            primitive.asBigDecimal.toBigIntegerExact()
            true
        } catch (_: ArithmeticException) {
            false
        }
    }

    private fun fail(message: String, cause: Throwable? = null): Nothing =
        throw TraceEvidenceFormatException(message, cause)
}
