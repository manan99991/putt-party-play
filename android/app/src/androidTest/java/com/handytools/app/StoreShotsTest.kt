package com.handytools.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.handytools.app.tools.Share
import com.handytools.app.tools.untangle.DayPlan
import com.handytools.app.tools.untangle.UntangleSession
import com.handytools.app.ui.HandyTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The Play Store pictures: the app's own pages, used the way a person uses them, with made-up names, letters and drawn
 * pictures. Only the screenshot job runs this (never the device check), at the store's phone size.
 */
@RunWith(AndroidJUnit4::class)
class StoreShotsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val device get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    private fun open(vararg files: File, page: @Composable () -> Unit) {
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                    if (files.isEmpty()) return
                    val all = files.map { Share.address(ctx, it) }
                    dispatchResult(requestCode, if (contract.javaClass.simpleName.contains("Multiple")) all else all.first())
                }
            }
        }
        rule.runOnUiThread { rule.activity.enableEdgeToEdge() }
        rule.setContent { HandyTheme { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { page() } } } }
        rule.waitForIdle()
    }
    private fun shoot(name: String) {
        rule.runOnUiThread { rule.activity.currentFocus?.clearFocus(); androidx.core.view.WindowCompat.getInsetsController(rule.activity.window, rule.activity.window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime()) }
        rule.waitForIdle(); Thread.sleep(2_500)
        val dir = File(ctx.filesDir, "storeshots").also { it.mkdirs() }
        check(device.takeScreenshot(File(dir, "$name.png"))) { "no screenshot" }
    }

    private fun save(b: Bitmap, name: String): File = File(ctx.cacheDir, "$name.png").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    /** A drawn landscape: sky, sun, hills and water. */
    private fun scene(i: Int): File {
        val sky = listOf(0xFFFF9A5A to 0xFFFFD9A0, 0xFF4A90E2 to 0xFFCDE9FF, 0xFF3B2A6B to 0xFFE07A9B, 0xFF1FA2A6 to 0xFFD8F5E3)[i % 4]
        val hill = listOf(0xFF7A3E48, 0xFF2F7D4F, 0xFF241A45, 0xFF14595B)[i % 4].toInt()
        val b = Bitmap.createBitmap(1200, 1200, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, 900f, sky.first.toInt(), sky.second.toInt(), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 1200f, 1200f, p); p.shader = null
        p.color = Color.argb(235, 255, 247, 220); c.drawCircle(300f + i * 190f, 380f, 95f, p)
        for (k in 0..2) {
            val y = 640f + k * 130f
            p.color = Color.rgb((Color.red(hill) * (1.5f - k * 0.3f)).toInt().coerceAtMost(255), (Color.green(hill) * (1.5f - k * 0.3f)).toInt().coerceAtMost(255), (Color.blue(hill) * (1.5f - k * 0.3f)).toInt().coerceAtMost(255))
            c.drawPath(Path().apply { moveTo(0f, 1200f); lineTo(0f, y); cubicTo(250f + k * 60, y - 230, 420f, y + 120, 640f + i * 30, y - 60); cubicTo(860f, y - 240, 1000f, y + 60, 1200f, y - 120); lineTo(1200f, 1200f); close() }, p)
        }
        return save(b, "scene$i")
    }
    private fun letter(): File {
        val b = Bitmap.createBitmap(1000, 1100, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.rgb(252, 251, 247)); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        listOf("Lakeside Swim Club" to 62f, "" to 40f, "Member: Alex Morgan" to 46f, "Phone: 415 555 0132" to 46f, "Email: alex@example.com" to 46f, "Card: 4111 1111 1111 1111" to 46f, "" to 40f, "Your lessons start on Monday." to 46f, "Bring a towel and goggles." to 46f)
            .forEachIndexed { i, (s, size) -> p.textSize = size; p.isFakeBoldText = i == 0; p.color = Color.rgb(35, 38, 52); c.drawText(s, 80f, 150f + i * 105f, p) }
        return save(b, "letter")
    }

    @Test fun s1Home() { open { com.handytools.app.ui.HomeScreen(onOpen = {}) }; Thread.sleep(3_000); shoot("01_home") }

    @Test fun s2PlanMyDay() {
        UntangleSession.plan = null; UntangleSession.input = "Shower\ngroceries: milk, eggs, bread\nemail the school\npick up the parcel\nwater the plants"
        UntangleSession.startIn = 0; UntangleSession.energy = null; UntangleSession.detail = DayPlan.Detail.BALANCED
        open { com.handytools.app.tools.untangle.UntangleScreen() }
        rule.onNodeWithTag("untangle-make").performScrollTo().performClick(); rule.waitForIdle()
        rule.onAllNodesWithTag("untangle-step")[2].performScrollTo()
        shoot("02_plan_my_day")
    }

    @Test fun s3HidePrivateDetails() {
        open(letter()) { com.handytools.app.tools.power.ScrubberToolScreen() }
        rule.onNodeWithText("Pick photos").performClick()
        rule.waitUntil(90_000) { rule.onAllNodesWithTag("scrub-photo").fetchSemanticsNodes().isNotEmpty() }
        Thread.sleep(8_000); rule.onNodeWithTag("scrub-photo").performScrollTo()
        shoot("03_hide_private_details")
    }

    @Test fun s4BillsAndLetters() {
        open { com.handytools.app.tools.sorted.SortedScreen() }
        val due = LocalDate.now().plusDays(20).format(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US))
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("City Water Company\nAmount due: \$42.10\nPayment due by $due\nQuestions? Call 415 555 0132")
        rule.onNodeWithText("Make sense of it").performScrollTo().performClick()
        rule.waitUntil(30_000) { rule.onAllNodesWithTag("letter-keep").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("letter-keep").performScrollTo()
        shoot("04_bills_and_letters")
    }

    @Test fun s5Collage() {
        open(scene(0), scene(1), scene(2), scene(3)) { com.handytools.app.tools.collage.CollageScreen() }
        rule.onNodeWithTag("collage-pick").performClick()
        rule.waitUntil(30_000) { rule.onAllNodesWithTag("collage-caption").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("collage-caption").performTextInput("Our summer")
        shoot("05_collage")
    }

    @Test fun s6WifiCard() {
        open { com.handytools.app.tools.power.CodesToolScreen() }
        rule.onNodeWithText("Create", useUnmergedTree = true).performClick()
        rule.onNodeWithText("Wi-Fi", useUnmergedTree = true).performScrollTo().performClick()
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("Sunny Cottage")
        rule.onAllNodes(hasSetTextAction())[1].performTextInput("breakfast-at-nine")
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("codes-wifi-card").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("codes-wifi-card").performScrollTo()
        shoot("06_wifi_card")
    }

    @Test fun s7FaceToFace() {
        open { com.handytools.app.tools.power.FaceToFace("en", "es", "Straight on, then turn left.", "¿Dónde está la estación?", null, null, {}) {} }
        shoot("07_face_to_face")
    }

    @Test fun s8MakeYourOwnTool() {
        open { UnderClock { com.handytools.app.tools.builder.BuilderScreen() } }
        rule.onNodeWithTag("describe-field").performTextInput("Take a photo, read the words, translate them to Spanish and share it")
        rule.onNodeWithText("Build it for me", useUnmergedTree = true).performClick()
        Thread.sleep(6_000)
        shoot("08_make_your_own_tool")
    }
}
