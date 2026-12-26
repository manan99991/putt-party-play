package com.handytools.app

import android.content.ContentProviderOperation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.provider.ContactsContract
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.builder.PostReadyCard
import com.handytools.app.tools.contacts.ContactsEngine
import com.handytools.app.tools.contacts.ContactsScreen
import com.handytools.app.tools.postit.PostIt
import com.handytools.app.tools.studio.Reels
import com.handytools.app.tools.textstudio.TextStudioScreen
import com.handytools.app.ui.HandyTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The newly ported pages driven on an emulator with made-up input (made-up contacts, made-up text, a made-up clip):
 * tap what a person taps, then check what the page hands them is right.
 */
@RunWith(AndroidJUnit4::class)
class BuilderParityScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("BPARITY", "BPARITY|$s")
    private fun textOf(n: SemanticsNodeInteraction): String = n.fetchSemanticsNode().config.let { c ->
        (c.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString { it.text }) + (c.getOrElseNullable(SemanticsProperties.EditableText) { null }?.text ?: "")
    }

    // ---- Text Studio: every button works on a phone without Gemini Nano (the emulator has none).

    @Test fun textStudioDoesEveryJobWithoutThePhonesAi() {
        rule.setContent { HandyTheme { TextStudioScreen() } }
        val input = rule.onNodeWithTag("textstudio-input")
        input.performTextInput("hey priya, i'm gonna send teh slides tomorow. can't make the call, sorry!!")

        fun runAndRead(): String {
            rule.onNodeWithTag("textstudio-run").performScrollTo().performClick()
            rule.waitUntil(15_000) { rule.onAllNodesWithTag("textstudio-output-text").fetchSemanticsNodes().isNotEmpty() }
            return textOf(rule.onNodeWithTag("textstudio-output-text"))
        }

        // Fix: the typos and the capitals.
        val fixed = runAndRead()
        log("textstudio fix: $fixed")
        assertTrue(fixed, fixed.contains("the slides") && fixed.contains("tomorrow") && fixed.startsWith("Hey"))

        // Rewrite, more formal: no dead end on a phone without AI, a real rewrite by rules.
        rule.onNodeWithContentDescription("Rewrite").performScrollTo().performClick()
        rule.onNodeWithContentDescription("More formal").performScrollTo().performClick()
        rule.onNodeWithTag("textstudio-rules-note").assertExists()
        val formal = runAndRead()
        log("textstudio formal: $formal")
        assertTrue(formal, formal.contains("I am going to send the slides tomorrow") && formal.lowercase().contains("cannot") && !formal.contains("!!"))

        // A reply: their name, a yes, in a friendly tone.
        input.performTextReplacement("Hi! Could you send the Q3 slides by Friday?\n\nThanks, Priya")
        rule.onNodeWithContentDescription("Reply").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Yes").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Friendlier").performScrollTo().performClick()
        val reply = runAndRead()
        log("textstudio reply: ${reply.replace("\n", " / ")}")
        assertTrue(reply, reply.contains("Hi Priya") && reply.contains("happy to"))

        // Subject lines: five, short.
        input.performTextReplacement("The budget review moved to Friday. Can you update the budget numbers before the review?")
        rule.onNodeWithContentDescription("Subject line").performScrollTo().performClick()
        val subjects = runAndRead()
        log("textstudio subjects: ${subjects.replace("\n", " / ")}")
        assertTrue(subjects, subjects.lowercase().contains("budget") && subjects.contains("Regarding:"))
    }

    // ---- "Get it ready to post": the finish card.

    private fun clip(): Uri = runBlocking {
        val b = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888).apply { Canvas(this).drawColor(Color.rgb(40, 120, 200)) }
        val f = File(ctx.cacheDir, "post-test-${System.nanoTime()}.png").also { o -> o.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        Uri.fromFile(Reels.photoClip(ctx, Uri.fromFile(f)) ?: throw AssertionError("the test clip couldn't be made"))
    }

    @Test fun thePostFinishCardMakesTheVideoReadyAndShowsIt() {
        val src = clip()
        val tiktok = PostIt.platform("tiktok")!!
        rule.setContent { HandyTheme { androidx.compose.foundation.layout.Column { PostReadyCard(src, tiktok) } } }
        rule.waitUntil(120_000) { rule.onAllNodesWithTag("post-open").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Ready for TikTok").assertExists()
        // A short tall clip is already right for TikTok: the card says so, and plays it before it leaves the app.
        rule.onNodeWithText("Already the right shape, length and size.", substring = true).assertExists()
        rule.onNodeWithTag("post-preview").assertExists()
        rule.onNodeWithTag("post-caption").performTextInput("Made with Tenzy")
        assertTrue(textOf(rule.onNodeWithTag("post-caption")).contains("Made with Tenzy"))
        // Stories cut a longer video into pieces; a 3-second one stays one piece.
        val stories = PostIt.plan(PostIt.platform("stories")!!, 130.0, 10_000_000L, 1080, 1920)
        assertTrue(stories.steps.toString(), stories.steps.any { it.contains("parts") || it.contains("pieces") || it.contains("60") })
        log("post card ok")
    }

    // ---- Contacts: made-up people, found, filtered and merged on the page.

    private val tag = "Parityzed"
    private fun addContact(given: String, phone: String?, email: String?) {
        val ops = arrayListOf(
            ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null).withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null).build(),
            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, given)
                .withValue(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME, tag).build())
        phone?.let { ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
            .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
            .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, it).withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE).build() }
        email?.let { ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
            .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
            .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, it).build() }
        ctx.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
    }

    @After fun removeMadeUpContacts() {
        runCatching {
            ctx.contentResolver.delete(ContactsContract.RawContacts.CONTENT_URI.buildUpon().appendQueryParameter(ContactsContract.CALLER_IS_SYNCADAPTER, "true").build(),
                "${ContactsContract.RawContacts.DISPLAY_NAME_PRIMARY} LIKE ?", arrayOf("%$tag%"))
        }
    }

    @Test fun contactsFindsFiltersAndMergesMadeUpPeople() {
        removeMadeUpContacts()
        // Marisel and Marisela with one number are one person twice. Zoe shares that number too (a home landline) and is someone else.
        addContact("Marisel", "+1 555 010 0111", null)
        addContact("Marisela", "+1 555 010 0111", "sam@example.test")
        addContact("Zoe", "+1 555 010 0111", "zoe@example.test")
        addContact("Ben", null, "ben@example.test")
        rule.setContent { HandyTheme { ContactsScreen() } }
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("contacts-search").fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(20_000) { rule.onAllNodesWithText("in all", substring = true).fetchSemanticsNodes().isNotEmpty() }

        // Search: all four made-up people.
        rule.onNodeWithTag("contacts-search").performTextInput(tag)
        rule.waitUntil(10_000) { rule.onAllNodesWithText("4 contacts").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("Ben $tag").fetchSemanticsNodes().let { assertEquals(1, it.size) }

        // Marisel and Marisela are one person twice: Clean up offers to merge them, and the merge leaves one.
        rule.onNodeWithTag("contacts-search").performTextReplacement("")
        val before = ContactsEngine.scan(ctx).duplicateGroups.filter { g -> g.any { it.name.contains(tag) } }
        assertEquals("one group: Marisel and Marisela", listOf(setOf("Marisel $tag", "Marisela $tag")), before.map { g -> g.map { it.name }.toSet() })
        rule.onAllNodesWithText("Marisela $tag", substring = true)[0].performScrollTo().assertIsDisplayed()
        // Merging now goes through the merged card first (see it, pick the name), then its own Merge button.
        rule.onAllNodesWithText("See the merged card").fetchSemanticsNodes().let { assertTrue("no merge button", it.isNotEmpty()) }
        rule.onAllNodesWithText("See the merged card")[0].performScrollTo().performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Merge 2 into one").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("Merge 2 into one")[0].performClick()   // the card's button sits under its scrolling part
        rule.waitUntil(20_000) { ContactsEngine.scan(ctx).duplicateGroups.none { g -> g.any { it.name.contains(tag) } } }
        val zoes = ctx.contentResolver.query(ContactsContract.Contacts.CONTENT_URI, null, "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} = ?", arrayOf("Zoe $tag"), null)!!.use { it.count }
        assertEquals("Zoe is still her own contact", 1, zoes)
        log("contacts merge ok")

        // After the merge Sam has both a number and an email, so only nobody of ours; "No phone" finds Ben.
        rule.onNodeWithTag("finder-no_phone").performScrollTo().performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Ben $tag", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(rule.onAllNodesWithText("Zoe $tag", substring = true).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag("results-back").performClick()

        // Plan a call with Ben: the alert is booked for the time shown, and a Test run sends it now.
        rule.onNodeWithTag("contacts-search").performTextInput("Ben $tag")
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Ben $tag", substring = true).fetchSemanticsNodes().isNotEmpty() }
        // Ben's row (not the search box, which holds the same words).
        rule.onAllNodes(hasText("Ben $tag", substring = true) and hasClickAction() and !hasSetTextAction())[0].performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("plan-contact").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("plan-contact").performClick()
        rule.onNodeWithTag("plan-calendar").performClick()      // no calendar screen in a test
        rule.onNodeWithTag("plan-setup").performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("plan-reminder").fetchSemanticsNodes().isNotEmpty() }
        val booked = textOf(rule.onNodeWithTag("plan-reminder"))
        log("contacts plan: $booked")
        assertTrue(booked, booked.contains("Reminder:"))
        rule.onNodeWithTag("plan-test").performScrollTo().performClick()
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
        rule.waitUntil(5_000) { nm.activeNotifications.any { it.notification.extras.getString("android.title").orEmpty().contains("Time to call Ben") } }
    }

    // ---- See & Read keeps the reader inside the hub; Plan My Day hands a worry to Think it through.

    @Test fun seeAndReadReadsTextRightThere() {
        rule.setContent { HandyTheme { com.handytools.app.tools.seeread.SeeReadScreen() } }
        rule.onNodeWithTag("seeread-reader").assertExists()
        rule.onNodeWithTag("lens-text").assertExists()
        rule.onNodeWithTag("tool-camera").assertExists()
    }

    @Test fun planMyDayHandsAWorryToThinkItThrough() {
        val s = com.handytools.app.tools.untangle.UntangleSession
        s.plan = null; s.think = null; s.input = "life, overwhelming, money, debts"
        var opened: String? = null
        rule.setContent { HandyTheme { androidx.compose.runtime.CompositionLocalProvider(LocalOpenTool provides { id: String -> opened = id }) {
            com.handytools.app.tools.untangle.UntangleScreen() } } }
        rule.onNodeWithTag("untangle-make").performClick()
        rule.onNodeWithTag("untangle-think").assertExists()
        assertEquals(null, s.plan)
        rule.onNodeWithTag("untangle-think-go").performScrollTo().performClick()
        assertEquals("thinking", opened)
        assertEquals("life, overwhelming, money, debts", com.handytools.app.tools.untangle.ThinkSeed.take())
        // "Plan it anyway" plans it as a list: the hand-off card goes.
        rule.onNodeWithTag("untangle-plan-anyway").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(null, s.think)
    }
}
