package com.qvlx.requirements

/**
 * Pure state transitions for coalescing scan requests and rejecting stale results.
 */
internal object RequirementsScanLifecycle {
    data class State(
        val latestRequestGeneration: Long = 0,
        val completedGeneration: Long = 0,
        val activeGeneration: Long? = null,
        val hasCompletedScan: Boolean = false
    )

    data class Started(
        val state: State,
        val generation: Long?
    )

    fun request(state: State): State =
        state.copy(latestRequestGeneration = state.latestRequestGeneration + 1)

    fun start(state: State): Started {
        if (state.activeGeneration != null ||
            state.latestRequestGeneration <= state.completedGeneration
        ) {
            return Started(state, null)
        }
        return Started(
            state.copy(activeGeneration = state.latestRequestGeneration),
            state.latestRequestGeneration
        )
    }

    fun shouldAccept(state: State, generation: Long): Boolean =
        state.activeGeneration == generation &&
            state.latestRequestGeneration == generation

    fun finish(state: State, generation: Long, accepted: Boolean): State {
        if (state.activeGeneration != generation) return state
        return state.copy(
            activeGeneration = null,
            completedGeneration = if (accepted) generation else state.completedGeneration,
            hasCompletedScan = state.hasCompletedScan || accepted
        )
    }

    fun isPending(state: State): Boolean =
        state.latestRequestGeneration > state.completedGeneration
}
