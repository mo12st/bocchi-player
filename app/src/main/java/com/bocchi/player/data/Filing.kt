package com.bocchi.player.data

import java.util.Locale

/**
 * How a title is filed in an alphabetical list, shared by the sort and by the
 * letter strip so the two can never disagree.
 *
 * The definite article "ال" is dropped when a letter follows it ("القمر" files
 * under ق, not ا), the alef forms أ إ آ ٱ count as ا, and a title that does not
 * open with a letter sorts ahead of every letter, together, so the strip's "#"
 * is one run. Case is ignored.
 */
fun String.filingKey(): String {
    val title = trim()
    if (title.isEmpty()) return "\u0000"
    val start = if (title.length > 2 && title.startsWith("ال") && title[2].isLetter()) 2 else 0
    val rest = title.substring(start)
    val first = rest.first()
    if (!first.isLetter()) return "\u0000" + rest.lowercase(Locale.ROOT)
    val head = when (first) {
        'أ', 'إ', 'آ', 'ٱ' -> 'ا'
        else -> first
    }
    return head.toString().lowercase(Locale.ROOT) + rest.substring(1).lowercase(Locale.ROOT)
}

/** The strip's letter for this title: the first letter of its filing key, or "#". */
fun String.filingLetter(): String {
    val key = filingKey()
    val first = key.first()
    return if (first.isLetter()) first.uppercaseChar().toString() else "#"
}
