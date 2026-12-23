package com.handytools.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.handytools.app.billing.PremiumCache
import com.handytools.app.billing.ReviewerAccess
import com.handytools.app.ui.HandyTheme
import com.handytools.app.ui.ReviewerEntry
import com.handytools.app.ui.ToolGate
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** The reviewers' entry in Settings, tapped through with a made-up code whose lock is made here. The subscription stays off throughout. */
@RunWith(AndroidJUnit4::class)
class ReviewerAccessOnDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app get() = HandyApp.instance
    private val shipped = HandyApp.instance.reviewer
    @After fun putBack() { app.reviewer = shipped; app.billing.setPreviewPremium(BuildConfig.INTERNAL_UNLOCK) }

    @Test fun theCodeOpensTheToolsAndNotTheSubscription() {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec("ONLYINTHISTEST".toCharArray(), salt, 1000, 256)).encoded
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        app.reviewer = ReviewerAccess(File(app.noBackupFilesDir, "reviewer-test-${System.nanoTime()}"), ReviewerAccess.Secret(hex(salt), hex(hash), 1000))
        app.billing.setPreviewPremium(false)
        assertTrue("locked to begin with", ToolGate.locked("media"))
        rule.setContent { HandyTheme { ReviewerEntry() } }

        rule.onNodeWithTag("reviewer-entry").performClick()
        rule.onNodeWithTag("reviewer-code").performTextInput("ANOTHER-CODE-1")
        rule.onNodeWithText("Open the tools").performClick()
        rule.waitUntil(20_000) { rule.onAllNodesWithText("That code isn't right.").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(ToolGate.locked("media"))

        rule.onNodeWithTag("reviewer-code").performTextClearance()
        rule.onNodeWithTag("reviewer-code").performTextInput("only-in-this-test")
        rule.onNodeWithText("Open the tools").performClick()
        rule.waitUntil(20_000) { app.reviewer.isOpen }
        rule.waitForIdle(); rule.onNodeWithTag("reviewer-open").assertIsDisplayed()
        assertFalse("open", ToolGate.locked("media"))
        assertFalse("not a subscription", app.billing.isPremium.value); assertFalse("and not remembered as one", PremiumCache.read(app))

        rule.onNodeWithText("Turn off").performClick(); rule.waitForIdle()
        assertTrue("locked again", ToolGate.locked("media"))
    }
}
