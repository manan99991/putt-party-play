package com.handytools.app.tools.power

/** Which screenshots the Cleaner shows: all of them, only those without a person in them, or only those with one. */
internal enum class ShotView { ALL, NO_PEOPLE, PEOPLE }

/** The pure rules behind the screenshot tabs and the "keep the newest N" preselection (same as the iPhone). */
internal object ShotSelection {
    /** [items] newest first; [hasPeople] is null while a picture hasn't been checked yet (it then shows only under All). */
    fun <T> shown(items: List<T>, view: ShotView, hasPeople: (T) -> Boolean?): List<T> = when (view) {
        ShotView.ALL -> items
        ShotView.NO_PEOPLE -> items.filter { hasPeople(it) == false }
        ShotView.PEOPLE -> items.filter { hasPeople(it) == true }
    }

    /** Everything older than the newest [keep] of [shown] — the ones ready to delete with one button. */
    fun <T> olderThanNewest(shown: List<T>, keep: Int): List<T> = shown.drop(keep.coerceAtLeast(0))

    /** Only what was really looked at may be ticked: a picture that couldn't be opened could be anything. */
    fun <T> looked(items: List<T>, hasPeople: (T) -> Boolean?): List<T> = items.filter { hasPeople(it) != null }

    /** Parses the custom box: digits only, 0..99999; blank or junk means "no custom number". */
    fun parseKeep(text: String): Int? = text.trim().takeIf { it.isNotEmpty() && it.all(Char::isDigit) && it.length <= 5 }?.toInt()
}
