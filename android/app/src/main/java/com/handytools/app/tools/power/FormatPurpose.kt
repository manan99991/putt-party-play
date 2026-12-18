package com.handytools.app.tools.power

/**
 * Format Fixer's "what's it for?" — the job-worded targets from the iPhone, mapped to Android's converter
 * options so a person picks the reason, not the file extension. Pure data, so a JVM test pins the mapping.
 *
 * imgTarget indexes the screen's IMAGE_FORMATS (0 PNG, 1 JPEG, 2 WEBP) plus 3 = combine/convert to PDF.
 * vidMode matches the screen (0 MP4, 1 audio-only M4A, 2 muted MP4).
 */
object FormatPurpose {
    data class Purpose(val name: String, val imgTarget: Int, val vidMode: Int)

    val all = listOf(
        Purpose("A website, Windows or Android won't open it", 1, 0), // JPG + MP4, opens everywhere
        Purpose("Keep the see-through background", 0, 0),             // PNG keeps transparency
        Purpose("Smallest file", 2, 0),                              // WEBP, efficient on Android
        Purpose("Print or a document", 3, 0),                        // PDF page(s)
        Purpose("Just the sound", 1, 1),                             // pull the audio out as M4A
    )
}
