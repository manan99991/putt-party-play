package com.handytools.app.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** Provided by MainActivity so any screen can open the Tenzy Pro page. */
val LocalOpenPaywall = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Keeps the last row of a page clear of the phone's own navigation bar. */
@Composable
fun NavBarSpace() { Spacer(Modifier.fillMaxWidth().navigationBarsPadding()) }
