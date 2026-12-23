package com.handytools.app.tools

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp

/** The answer to what was just tapped: the keyboard goes and the page moves so its first [show] is on screen, each time [key] changes. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.comeIntoView(key: Any?, show: Int = 260): Modifier = composed {
    val asker = remember { BringIntoViewRequester() }; val focus = LocalFocusManager.current; val view = LocalView.current; val px = with(LocalDensity.current) { show.dp.toPx() }
    LaunchedEffect(key) { (view.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)?.hideSoftInputFromWindow(view.windowToken, 0); focus.clearFocus(); repeat(6) { androidx.compose.runtime.withFrameNanos { } }; asker.bringIntoView(Rect(0f, 0f, 1f, px)) }
    bringIntoViewRequester(asker)
}
