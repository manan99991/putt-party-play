package com.handytools.app.tools

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.handytools.app.I18n
import com.handytools.app.ui.HandyColors

/** Back or Close on a page with [unsaved] work asks first, instead of throwing the work away without a word. */
@Composable
fun AskBeforeLeaving(unsaved: Boolean) {
    var asking by remember { mutableStateOf(false) }; var leaving by remember { mutableStateOf(false) }
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    BackHandler(unsaved && !leaving) { asking = true }
    LaunchedEffect(leaving) { if (leaving) back?.onBackPressed() }
    if (asking) AlertDialog(onDismissRequest = { asking = false }, modifier = Modifier.testTag("ask-leave"),
        title = { Text(I18n.t("Leave without saving?")) }, text = { Text(I18n.t("What you did on this page will be lost.")) },
        confirmButton = { TextButton({ asking = false }) { Text(I18n.t("Keep editing"), color = HandyColors.Accent) } },
        dismissButton = { TextButton({ asking = false; leaving = true }) { Text(I18n.t("Leave"), color = HandyColors.Danger) } })
}
