package com.qvlx.requirements

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RequirementsScanLifecycleTest {
    @Test
    fun `rapid changes coalesce into one scan request`() {
        var state = RequirementsScanLifecycle.request(RequirementsScanLifecycle.State())
        state = RequirementsScanLifecycle.request(state)
        state = RequirementsScanLifecycle.request(state)

        val started = RequirementsScanLifecycle.start(state)

        assertEquals(3, started.generation)
        assertEquals(3, started.state.activeGeneration)
        assertNull(RequirementsScanLifecycle.start(started.state).generation)
    }

    @Test
    fun `changes during a scan make its result stale and schedule one follow-up`() {
        val started = RequirementsScanLifecycle.start(
            RequirementsScanLifecycle.request(RequirementsScanLifecycle.State())
        )
        var state = RequirementsScanLifecycle.request(started.state)
        state = RequirementsScanLifecycle.request(state)

        assertFalse(RequirementsScanLifecycle.shouldAccept(state, started.generation!!))
        assertNull(RequirementsScanLifecycle.start(state).generation)

        state = RequirementsScanLifecycle.finish(state, started.generation, false)
        val followUp = RequirementsScanLifecycle.start(state)

        assertEquals(3, followUp.generation)
    }

    @Test
    fun `current completion becomes reusable without duplicate scans`() {
        val started = RequirementsScanLifecycle.start(
            RequirementsScanLifecycle.request(RequirementsScanLifecycle.State())
        )

        assertTrue(RequirementsScanLifecycle.shouldAccept(started.state, started.generation!!))

        val finished = RequirementsScanLifecycle.finish(started.state, started.generation, true)

        assertTrue(finished.hasCompletedScan)
        assertEquals(1, finished.completedGeneration)
        assertFalse(RequirementsScanLifecycle.isPending(finished))
        assertNull(RequirementsScanLifecycle.start(finished).generation)
    }

    @Test
    fun `an old completion cannot clear the active scan`() {
        val first = RequirementsScanLifecycle.start(
            RequirementsScanLifecycle.request(RequirementsScanLifecycle.State())
        ).state

        val afterOldResult = RequirementsScanLifecycle.finish(first, 99, true)

        assertEquals(1, afterOldResult.activeGeneration)
        assertEquals(0, afterOldResult.completedGeneration)
    }
}
