package com.handytools.app.tools.power

/**
 * Quick Sort for the Cleaner: one photo at a time, swipe right to keep, left to the "to delete" pile, Undo any
 * time. Nothing is deleted until the end, then only through Android's own recoverable Trash. Immutable so every
 * operation returns a new value (drives Compose state cleanly) and it is unit-tested off-device.
 * Mirrors ios/HandyTools/Engines/QuickSort.swift.
 */
data class QuickSort(
    val cards: List<Card>,
    val position: Int = 0,
    val pile: List<String> = emptyList(),
    private val history: List<Pair<String, Boolean>> = emptyList(),   // id, wasDeleted
) {
    data class Card(val id: String, val bytes: Long)

    val current: Card? get() = cards.getOrNull(position)
    val done: Boolean get() = position >= cards.size
    val pileBytes: Long get() = cards.filter { it.id in pile }.sumOf { it.bytes }

    fun keep(): QuickSort = current?.let { copy(position = position + 1, history = history + (it.id to false)) } ?: this
    fun delete(): QuickSort = current?.let { copy(position = position + 1, pile = pile + it.id, history = history + (it.id to true)) } ?: this
    fun undo(): QuickSort {
        if (history.isEmpty()) return this
        val last = history.last()
        return copy(position = maxOf(0, position - 1), pile = if (last.second) pile - last.first else pile, history = history.dropLast(1))
    }
    /** Take one back out of the pile from the review screen. */
    fun restore(id: String): QuickSort = copy(pile = pile - id)
    fun restoreAll(): QuickSort = copy(pile = emptyList())

    companion object {
        /** "Free 1 GB": the biggest items first, just enough of them to reach the goal (or all if there isn't enough). */
        fun goal(items: List<Card>, target: Long): List<Card> {
            val out = ArrayList<Card>(); var sum = 0L
            for (c in items.sortedByDescending { it.bytes }) { if (sum >= target) break; out.add(c); sum += c.bytes }
            return out
        }
    }
}
