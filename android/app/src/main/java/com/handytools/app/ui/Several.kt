package com.handytools.app.ui

import com.handytools.app.tools.builder.Kind

/** How a tool takes several files: all [together] in one result, or one after another ([inTurn], "2 of 5 · Next one"). */
class Several(val together: Set<Kind> = emptySet(), val inTurn: Set<Kind> = emptySet())

private val I = setOf(Kind.IMAGE)
private val V = setOf(Kind.VIDEO)
private val A = setOf(Kind.AUDIO)
private val P = setOf(Kind.PDF)

/** The fact for each tool that has a picker. SeveralTest reads the tools' own pages and fails when one is missing here. */
private val SEVERAL: Map<String, Several> = mapOf(
    // Photos, all together
    "collage" to Several(I), "animate" to Several(I), "sticker" to Several(I), "comicstrip" to Several(I), "stitch" to Several(I),
    "scrubber" to Several(I, V), "docs" to Several(I), "cards" to Several(I), "inventory" to Several(I), "menu" to Several(I, P),
    "terms" to Several(I), "subfinder" to Several(I), "accident" to Several(I),
    "converter" to Several(I + V, P + A), "zipmaker" to Several(I + V + A + P), "vault" to Several(I + V + P),
    // Clips
    "beatreel" to Several(I + V), "trailer" to Several(I + V), "media" to Several(V, I),
    // Sounds
    "audiomix" to Several(A + V), "audioconvert" to Several(A + V),
    // PDFs
    "pdfpages" to Several(P),
    // One after another
    "lens" to Several(inTurn = I + P), "translate" to Several(inTurn = I), "faceemoji" to Several(inTurn = I), "meme" to Several(inTurn = I),
    "scenes" to Several(inTurn = I), "scancsv" to Several(inTurn = I), "receipts" to Several(inTurn = I), "sorted" to Several(inTurn = I),
    "billsplit" to Several(inTurn = I), "pricecheck" to Several(inTurn = I), "parksign" to Several(inTurn = I), "fixit" to Several(inTurn = I),
    "identify" to Several(inTurn = I), "colorvision" to Several(inTurn = I), "codes" to Several(inTurn = I), "safety" to Several(inTurn = I),
    "planner" to Several(inTurn = I), "untangle" to Several(inTurn = I), "seeread" to Several(inTurn = I), "fitit" to Several(inTurn = I + V + P),
    "share" to Several(inTurn = I + V + A + P), "video" to Several(inTurn = V), "videofx" to Several(inTurn = I + V), "funny" to Several(inTurn = V),
    "gifmaker" to Several(inTurn = V), "post" to Several(inTurn = V), "voice" to Several(inTurn = A),
    "audioedit" to Several(inTurn = A + V), "ringtone" to Several(inTurn = A + V), "audioclean" to Several(inTurn = A + V), "audiocompress" to Several(inTurn = A + V),
    "audiotags" to Several(inTurn = A + V), "soundboard" to Several(inTurn = A + V), "meetingnotes" to Several(inTurn = A + V),
    "pdfsign" to Several(inTurn = P), "pdfform" to Several(inTurn = P), "pdfredact" to Several(inTurn = P), "pdfannotate" to Several(inTurn = P),
    "pdfsearchable" to Several(inTurn = P), "pdfprotect" to Several(inTurn = P), "pdfconvert" to Several(inTurn = P),
    // Only in a build with the health tools
    "medreminder" to Several(inTurn = I),
)

/** How this tool takes several files; null when it has nothing to pick. */
val HTool.several: Several? get() = SEVERAL[route]
