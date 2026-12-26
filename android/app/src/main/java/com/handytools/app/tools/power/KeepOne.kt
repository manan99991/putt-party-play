package com.handytools.app.tools.power

/**
 * The one rule behind everything that deletes copies: one of each set stays. Tenzy only ever suggests the extra copies
 * (the iPhone's "copies · keep one"); a set may go whole only when the person ticked every copy and then said so.
 * Pure and generic, so a unit test holds it.
 */
internal object KeepOne {
    /** The one of a set that stays: the biggest, and of equal ones the oldest ([set] is newest first). */
    fun <T> best(set: List<T>, size: (T) -> Long): T? = set.maxOfOrNull(size)?.let { top -> set.last { size(it) == top } }

    /** What Tenzy suggests deleting: every copy but the best of each set. */
    fun <T> extras(sets: Collection<List<T>>, size: (T) -> Long): List<T> = sets.flatMap { s -> val b = best(s, size); s.filter { it != b } }

    /** The sets [chosen] would leave with no copy at all. */
    fun <T> wiped(sets: Collection<List<T>>, chosen: Collection<T>): List<List<T>> { val c = chosen.toHashSet(); return sets.filter { s -> s.isNotEmpty() && s.all { it in c } } }

    /** [chosen], with the best copy taken back out of every set that would have been wiped. */
    fun <T> spare(sets: Collection<List<T>>, chosen: List<T>, size: (T) -> Long): List<T> { val keep = wiped(sets, chosen).mapNotNull { best(it, size) }.toSet(); return chosen.filter { it !in keep } }
}
