package com.handytools.app.tools

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.handytools.app.ui.Look
import com.handytools.app.ui.isAurora

/** What a list that drops down, or a note laid over a page, is drawn on: Aurora's cards are glass, and the page's own words showed between the choices. */
@Composable
fun menuGround(): Color = if (isAurora()) MaterialTheme.colorScheme.surfaceContainerHigh.compositeOver(Look.Navy) else MaterialTheme.colorScheme.run { surfaceContainer.compositeOver(background.copy(alpha = 1f)) }
