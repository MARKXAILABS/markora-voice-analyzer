package com.markxailabs.markora.sync

/**
 * What one COMPLETE list may do to the library (C-07, D-06, T-07). Only [Apply] changes rows, and even then
 * only the list counters (`missedListCount`, `remoteGoneAtMs`); audio is never touched by any decision.
 */
sealed interface GuardDecision {
    /** Zero items while recordings are known: nothing changes, a lasting ZERO_LIST alert names [known]. */
    data class ZeroAlert(val known: Int) : GuardDecision

    /** Zero items and Plaud has never listed anything: nothing to compare against yet. */
    data object EmptyUnconfirmed : GuardDecision

    /** The list would mark more than `max(3, ceil(20 %))` known recordings as missing: nothing changes. */
    data class DropAlert(val wouldGo: Int) : GuardDecision

    /**
     * Reset [seen], count one more miss for [unseen]. [mismatch] is set when Plaud's own count of the list
     * differs from the items it actually returned: still applied, and raised as MISMATCH beside it.
     */
    data class Apply(val seen: Set<String>, val unseen: Set<String>, val mismatch: Boolean) : GuardDecision
}

object SyncGuards {
    /** Below this many known recordings the 20 % rule would let one or two vanish unseen. */
    const val DROP_FLOOR = 3

    /** `max(3, ceil(0.2 × known))`: the most known recordings one list may mark as missing. */
    fun dropLimit(known: Int): Int = maxOf(DROP_FLOOR, (known + 4) / 5)

    /**
     * [knownIds] are the Plaud `file_id`s of this account still listed (not already "no longer listed");
     * [seenIds] every `file_id` of the complete list; [firstSync] true while Plaud has never listed anything;
     * [remoteCount] the total Plaud reported for the list, when it reports one. Pure.
     */
    fun evaluate(knownIds: Set<String>, seenIds: Set<String>, firstSync: Boolean, remoteCount: Int?): GuardDecision {
        if (seenIds.isEmpty()) {
            return when {
                knownIds.isNotEmpty() -> GuardDecision.ZeroAlert(knownIds.size)
                // Plaud's own total above zero contradicts an empty list: that is a MISMATCH alert, never "empty".
                firstSync && (remoteCount == null || remoteCount == 0) -> GuardDecision.EmptyUnconfirmed
                else -> GuardDecision.Apply(emptySet(), emptySet(), mismatch = remoteCount != null && remoteCount != 0)
            }
        }
        val unseen = knownIds - seenIds
        if (unseen.size > dropLimit(knownIds.size)) return GuardDecision.DropAlert(unseen.size)
        return GuardDecision.Apply(seenIds, unseen, mismatch = remoteCount != null && remoteCount != seenIds.size)
    }
}
