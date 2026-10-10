package org.armadillo.mobile.core.transport

data class FaultSimulationConfig(
    val dropIndices: Set<Int> = emptySet(),
    val duplicateIndices: Set<Int> = emptySet(),
    val reorderedPairs: List<Pair<Int, Int>> = emptyList(),
    val malformedInjections: Map<Int, String> = emptyMap(),
    val linkDropIndices: Set<Int> = emptySet(),
    val reconnectDelayMs: Long? = null,
    val stallAtIndex: Int? = null
)
