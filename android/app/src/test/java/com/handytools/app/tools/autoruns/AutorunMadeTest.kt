package com.handytools.app.tools.autoruns

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** What an autorun made comes back exactly as it was kept, so a tap a day later opens the same result. */
class AutorunMadeTest {
    @Test fun keptAndReadBackTheSame() {
        val now = 1_766_000_000_000L
        val all = listOf(
            AutorunMade.Made.Collage(File("/x/collage.jpg"), 7), AutorunMade.Made.Film(File("/x/week.mp4")),
            AutorunMade.Made.Cards(listOf(PaperFinds.Card("p", "Maria Lopez", "Head of Sales", "Brightwave", "+1", "m@b.example", now, null), PaperFinds.Card("q", "Al", "", "", "", "", now, "Al B"))),
            AutorunMade.Made.Notes(listOf(VoiceNotes.Note(VoiceNotes.Memo("id", "Memo", now), "About", listOf("a", "b"), listOf("do"), "t"))),
            AutorunMade.Made.Pdfs(listOf(PaperPdfs.Doc("Gas bill", listOf("1", "2"), File("/x/g.pdf"), now, 40))),
            AutorunMade.Made.Receipts(3))
        all.forEach { m -> assertEquals(m, AutorunMade.read(AutorunMade.write(m))) }
    }
}
