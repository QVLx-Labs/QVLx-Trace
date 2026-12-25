package com.qvlx.requirements

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

enum class TraceChangeState(val label: String) {
    CURRENT("Current"),
    NEW("New since baseline"),
    CHANGED("Changed since baseline"),
    REMOVED("Removed since baseline")
}

data class TraceBaselineEntry(
    val stableId: String,
    val fingerprint: String
)

data class TraceBaselineDiff(
    val states: Map<String, TraceChangeState>,
    val removed: List<TraceBaselineEntry>
)

object TraceBaseline {
    fun capture(artifacts: List<TraceArtifact>): List<TraceBaselineEntry> =
        artifacts.map { TraceBaselineEntry(it.stableId, fingerprint(it)) }
            .sortedBy { it.stableId }

    fun compare(
        artifacts: List<TraceArtifact>,
        baseline: List<TraceBaselineEntry>
    ): TraceBaselineDiff {
        val baselineById = baseline.associateBy { it.stableId }
        val current = artifacts.map { it.stableId to fingerprint(it) }.toMap()
        val states = artifacts.associate { artifact ->
            val previous = baselineById[artifact.stableId]
            artifact.stableId to when (previous?.fingerprint) {
                null -> TraceChangeState.NEW
                fingerprint(artifact) -> TraceChangeState.CURRENT
                else -> TraceChangeState.CHANGED
            }
        }
        return TraceBaselineDiff(
            states,
            baseline.filterNot { it.stableId in current }
        )
    }

    fun fingerprint(artifact: TraceArtifact): String {
        val digest = MessageDigest.getInstance("SHA-256")
        listOf(
            artifact.stableId,
            artifact.elementType,
            artifact.hasAnnotation.toString(),
            artifact.classification.orEmpty(),
            artifact.classificationIsValid.toString(),
            artifact.rationale,
            artifact.requirementIds.joinToString("\u0000"),
            artifact.externalLinks.joinToString("\u0000"),
            artifact.requirementLinks.toSortedMap().entries.joinToString("\u0000") {
                "${it.key}:${it.value.sorted().joinToString(",")}"
            }
        ).forEach { value ->
            val bytes = value.toByteArray(StandardCharsets.UTF_8)
            digest.update(bytes.size.toString().toByteArray(StandardCharsets.US_ASCII))
            digest.update(0)
            digest.update(bytes)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun encode(entries: List<TraceBaselineEntry>): String =
        entries.sortedBy { it.stableId }.joinToString("\n") { entry ->
            "${Base64.getUrlEncoder().withoutPadding().encodeToString(
                entry.stableId.toByteArray(StandardCharsets.UTF_8)
            )}:${entry.fingerprint}"
        }

    fun decode(value: String): List<TraceBaselineEntry> {
        if (value.isBlank()) return emptyList()
        return value.lineSequence().mapNotNull { line ->
            val separator = line.indexOf(':')
            if (separator <= 0) return@mapNotNull null
            runCatching {
                TraceBaselineEntry(
                    Base64.getUrlDecoder()
                        .decode(line.substring(0, separator))
                        .toString(StandardCharsets.UTF_8),
                    line.substring(separator + 1)
                )
            }.getOrNull()
        }.toList()
    }

    fun sign(
        entries: List<TraceBaselineEntry>,
        capturedAtUtc: String,
        key: ByteArray
    ): String {
        require(key.size >= 32) { "Baseline authentication key must contain at least 32 bytes" }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        mac.update(encode(entries).toByteArray(StandardCharsets.UTF_8))
        mac.update(0)
        mac.update(capturedAtUtc.toByteArray(StandardCharsets.UTF_8))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal())
    }

    fun verify(
        entries: List<TraceBaselineEntry>,
        capturedAtUtc: String,
        key: ByteArray,
        signature: String
    ): Boolean {
        if (signature.isBlank()) return false
        val expected = runCatching { Base64.getUrlDecoder().decode(signature) }.getOrNull()
            ?: return false
        val actual = runCatching {
            Base64.getUrlDecoder().decode(sign(entries, capturedAtUtc, key))
        }.getOrNull() ?: return false
        return MessageDigest.isEqual(expected, actual)
    }
}
