package com.handytools.app.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BytesTest {
    @Test fun aKilobyteIsAThousand() { assertEquals(200_000L, Bytes.of(0.2)); assertEquals(8_000_000L, Bytes.of(8.0)); assertEquals("200 KB", Bytes.said(200_000)); assertEquals("8.8 MB", Bytes.said(8_800_000)); assertEquals("1 MB", Bytes.said(1_000_000)); assertEquals("512 B", Bytes.said(512)) }
    /** Over a limit is never shown as the limit. */
    @Test fun nothingOverALimitLooksUnderIt() { assertEquals("201 KB", Bytes.said(200_001)); assertEquals("1 MB", Bytes.said(999_999)); assertEquals("1.1 MB", Bytes.said(1_000_001)); assertEquals("8.1 MB", Bytes.said(8_000_001)) }
    /** Nobody works a promised size out for themselves with 1,024 any more. */
    @Test fun noPageCountsInItsOwnKilobytes() {
        val own = java.io.File("src/main/java").walkTopDown().filter { it.extension == "kt" && it.path.contains("/tools/") }.flatMap { f -> f.readLines().filter { l -> Regex("""(?:mb|MB|limit|Limit|budget).{0,40}(?:1_048_576|1024 \* 1024)""").containsMatchIn(l) }.map { f.name + ": " + it.trim().take(120) } }.toList()
        assertTrue(own.toString(), own.none { "PhoneRoom" !in it && "BuilderInputs" !in it && "FileViewerEngine" !in it && "ArrivalsKept" !in it && "MyPhone" !in it })
    }
}
