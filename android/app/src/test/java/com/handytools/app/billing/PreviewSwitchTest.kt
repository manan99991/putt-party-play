package com.handytools.app.billing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The switch that shows the Pro page as a free or a paying person is for test pictures: a build people get returns before it does anything. */
class PreviewSwitchTest {
    private val src = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }

    @Test fun theSwitchDoesNothingOutsideADebugBuild() {
        val code = File(src, "com/handytools/app/billing/BillingManager.kt").readText()
        assertTrue(code.contains("fun setPreviewPremium(v: Boolean) { if (!BuildConfig.DEBUG) return; "))
        assertEquals("nothing else sets it past the store's answer", 1, Regex("_isPremium\\.value = v \\}").findAll(code).count())
        // And every place in the app that uses it is behind the same check.
        val uses = src.walkTopDown().filter { it.extension == "kt" && it.name != "BillingManager.kt" }.flatMap { f -> f.readLines().filter { "setPreviewPremium(" in it } }.toList()
        assertTrue(uses.isNotEmpty() && uses.all { "BuildConfig.DEBUG" in it })
    }
    @Test fun releaseBuildsAreNotDebuggable() {
        val gradle = listOf(File("build.gradle.kts"), File("app/build.gradle.kts")).first { it.exists() }.readText()
        assertTrue(!gradle.contains("isDebuggable = true"))
    }
}
