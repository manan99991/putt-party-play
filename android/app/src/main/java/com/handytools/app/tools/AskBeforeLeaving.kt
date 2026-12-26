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
fun AskBeforeLeaving(unsaved: Boolean, /** Where leaving goes, when it is not off the page. */ onLeave: (() -> Unit)? = null) {
    var asking by remember { mutableStateOf(false) }; var leaving by remember { mutableStateOf(false) }
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    BackHandler(unsaved && !leaving) { asking = true }
    LaunchedEffect(leaving) { if (leaving) back?.onBackPressed() }
    if (asking) LeaveQuestion({ asking = false }) { asking = false; if (onLeave != null) onLeave() else leaving = true }
}

@Composable
fun LeaveQuestion(onStay: () -> Unit, onLeave: () -> Unit) = AlertDialog(onDismissRequest = onStay, modifier = Modifier.testTag("ask-leave"),
    title = { Text(I18n.t("Leave without saving?")) }, text = { Text(I18n.t("What you did on this page will be lost.")) },
    confirmButton = { TextButton(onStay) { Text(I18n.t("Keep editing"), color = HandyColors.Accent) } },
    dismissButton = { TextButton(onLeave) { Text(I18n.t("Leave"), color = HandyColors.Danger) } })

/** Counts every time something was saved or handed on, whichever page did it. */
object Handed { var times by mutableStateOf(0); private set; fun over() { times++ } }

/**
 * Asks before [work] is left behind. [work] is what the person read in, typed, marked or photographed, as a value that changes when they change it;
 * null while there is none. Once it was saved or shared ([Handed]) it can go without a question, until it changes again.
 */
@Composable
fun AskForWork(work: Any?, onLeave: (() -> Unit)? = null) {
    var known by remember { mutableStateOf(Handed.times) }; var safe by remember { mutableStateOf<Any?>(null) }
    LaunchedEffect(Handed.times) { if (Handed.times != known) { known = Handed.times; safe = work } }
    AskBeforeLeaving(work != null && work != safe, onLeave)
}
