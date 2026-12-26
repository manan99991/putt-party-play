package com.handytools.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What the crash "performMeasureAndLayout called during measure layout" came from (24 Dec): a page that waits for some work and goes on. In Tenzy it goes on
 * on the phone's main thread. Under Compose's test tool the same page goes on on the worker's thread, and a list moved there is measured there, while the main
 * thread may be drawing. The same page, once with the tool and once without.
 */
private val measured = java.util.Collections.synchronizedList(ArrayList<String>())
private val names = java.util.Collections.synchronizedList(ArrayList<String>())
@Composable private fun WaitsAndGoesOn(moves: Boolean) {
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { for (i in 1..60) { withContext(Dispatchers.IO) { Thread.sleep(3) }; names += Thread.currentThread().name; if (moves) list.scrollToItem(i) } }
    LazyColumn(Modifier.height(400.dp).layout { m, c -> measured += Thread.currentThread().name; val p = m.measure(c); layout(p.width, p.height) { p.place(0, 0) } }, list) { items(200) { Text("Line $it") } }
}
private fun shown(where: String, moves: Boolean = true): Set<String> { names.clear(); measured.clear()
    OffMain().use { eye -> ActivityScenario.launch(ComponentActivity::class.java).use { s -> s.onActivity { a -> a.setContentView(ComposeView(a).also { v -> v.setContent { WaitsAndGoesOn(moves) } }) }
        val end = System.currentTimeMillis() + 20_000; while (names.size < 60 && System.currentTimeMillis() < end) Thread.sleep(50) }
        eye.said(where) }
    val all = synchronized(names) { names.toList() }; android.util.Log.i("NEWWORK", "NEWWORK|goes on|$where: ${all.groupingBy { it }.eachCount()}"); android.util.Log.i("NEWWORK", "NEWWORK|measured|$where: ${synchronized(measured) { measured.toList() }.groupingBy { it }.eachCount()}"); assertTrue("it ran", all.isNotEmpty()); return all.toSet() }

@RunWith(AndroidJUnit4::class)
class ThreadsOnDeviceTest {
    /** No test tool here, as on anybody's phone. */
    @Test fun withoutTheTestToolItGoesOnOnTheMainThread() { assertEquals(setOf("main"), shown("without the test tool")); assertEquals("measured", setOf("main"), synchronized(measured) { measured.toSet() }) }
}
@RunWith(AndroidJUnit4::class)
class ThreadsWithToolOnDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    /** With it, the same page goes on somewhere else: that's how two threads come to measure one screen. The list isn't moved here: when it was, Compose itself stopped the
     *  run with "Detected multithreaded access … DefaultDispatcher-worker-2 … Make sure your measure/layout/draw is executed on the same thread" (run 51534982374). */
    @Test fun withTheTestToolItGoesOnElsewhere() { val on = shown("with Compose's test tool", moves = false); assertTrue("only on $on", on.any { it != "main" }) }
}
