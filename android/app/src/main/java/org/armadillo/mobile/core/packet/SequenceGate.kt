package org.armadillo.mobile.core.packet

data class PacketStats(
    var malformed: Long = 0,
    var duplicate: Long = 0,
    var outOfOrder: Long = 0,
    var unknownVersion: Long = 0,
    var accepted: Long = 0
)

enum class SequenceGateResult {
    ACCEPTED, DUPLICATE, OUT_OF_ORDER
}

class SequenceGate {
    val stats = PacketStats()
    private var lastSequence: Long? = null

    fun startNewSession() {
        lastSequence = null
        stats.malformed = 0
        stats.duplicate = 0
        stats.outOfOrder = 0
        stats.unknownVersion = 0
        stats.accepted = 0
    }

    fun check(sequence: Long): SequenceGateResult {
        val last = lastSequence
        if (last == null) {
            lastSequence = sequence
            stats.accepted++
            return SequenceGateResult.ACCEPTED
        }
        
        if (sequence == last) {
            stats.duplicate++
            return SequenceGateResult.DUPLICATE
        } else if (sequence < last) {
            stats.outOfOrder++
            return SequenceGateResult.OUT_OF_ORDER
        } else {
            lastSequence = sequence
            stats.accepted++
            return SequenceGateResult.ACCEPTED
        }
    }
    
    fun recordMalformed() { stats.malformed++ }
    fun recordUnknownVersion() { stats.unknownVersion++ }
}
