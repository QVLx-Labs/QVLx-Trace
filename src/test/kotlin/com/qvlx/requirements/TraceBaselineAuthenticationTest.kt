package com.qvlx.requirements

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TraceBaselineAuthenticationTest {
    private val key = ByteArray(32) { (it + 1).toByte() }

    @Test
    fun `signature authenticates canonical baseline and timestamp`() {
        val entries = listOf(TraceBaselineEntry("Method:example()", "a".repeat(64)))
        val signature = TraceBaseline.sign(entries.asReversed(), "2026-01-01T00:00:00Z", key)

        assertTrue(TraceBaseline.verify(
            entries,
            "2026-01-01T00:00:00Z",
            key,
            signature
        ))
        assertFalse(TraceBaseline.verify(
            entries,
            "2026-01-01T00:00:01Z",
            key,
            signature
        ))
    }

    @Test
    fun `edited baseline and different local key are untrusted`() {
        val entries = listOf(TraceBaselineEntry("Method:example()", "a".repeat(64)))
        val signature = TraceBaseline.sign(entries, "timestamp", key)
        val edited = listOf(TraceBaselineEntry("Method:example()", "b".repeat(64)))

        assertFalse(TraceBaseline.verify(edited, "timestamp", key, signature))
        assertFalse(TraceBaseline.verify(
            entries,
            "timestamp",
            ByteArray(32) { 9 },
            signature
        ))
        assertNotEquals(signature, "")
    }
}
