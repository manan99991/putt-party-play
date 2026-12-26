package com.handytools.app.billing

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.security.MessageDigest
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * A way in for app store reviewers, who can't buy anything or start a trial: a code typed in Settings opens every tool on this
 * phone for 14 days. It is not Tenzy Pro: [BillingManager.isPremium] and what it remembers are never touched, the buying page
 * and "Manage subscription" stay as they are, and it can be turned off.
 *
 * This code is public, so only a slow salted hash of the code is here. A new code is a new salt and hash in [SHIPPED].
 * What's kept is in a file that backups leave out, so it doesn't travel to another phone.
 */
class ReviewerAccess(private val file: File, private val secret: Secret = SHIPPED, private val now: () -> Long = System::currentTimeMillis) {

    /** The code's salted hash (PBKDF2, SHA-256), never the code. */
    class Secret(val salt: String, val hash: String, val rounds: Int)

    sealed interface Answer {
        data class Opened(val until: Long) : Answer
        data object Wrong : Answer
        data class Wait(val minutes: Int) : Answer
    }

    private data class Kept(val from: Long = 0, val until: Long = 0, val wrong: Int = 0, val waitUntil: Long = 0)
    private var kept = read()
    private val _until = MutableStateFlow(if (openNow()) kept.until else 0L)
    /** When it ends (milliseconds), or 0 when it's off. Ask [isOpen] whether it is still open. */
    val until: StateFlow<Long> = _until

    val isOpen: Boolean get() = openNow()

    /** Open from the moment it was given to the end of its 14 days. A clock turned back to before it was given closes it. */
    private fun openNow(): Boolean { val t = now(); return kept.until > 0 && t >= kept.from - 60_000 && t < kept.until && kept.until - kept.from <= DAYS * DAY }

    /** Checks what was typed. Takes about a second on purpose: call it off the main thread. */
    @Synchronized fun enter(typed: String): Answer {
        val t = now()
        // A wait longer than one wait can be means the clock was turned back: it starts again from now.
        if (kept.waitUntil - t > WAIT) keep(kept.copy(waitUntil = t + WAIT))
        if (t < kept.waitUntil) return Answer.Wait(((kept.waitUntil - t + 59_999) / 60_000).toInt())
        if (!matches(typed)) {
            val n = kept.wrong + 1
            return if (n >= TRIES) { keep(kept.copy(wrong = 0, waitUntil = t + WAIT)); Answer.Wait((WAIT / 60_000).toInt()) } else { keep(kept.copy(wrong = n)); Answer.Wrong }
        }
        keep(Kept(from = t, until = t + DAYS * DAY))
        return Answer.Opened(kept.until)
    }

    /** Off again, as if no code had been typed. */
    @Synchronized fun turnOff() = keep(kept.copy(from = 0, until = 0))

    private fun matches(typed: String): Boolean {
        val c = plain(typed); if (c.length !in 8..80) return false
        val got = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(c.toCharArray(), bytes(secret.salt), secret.rounds, 256)).encoded
        return MessageDigest.isEqual(got, bytes(secret.hash))
    }

    private fun keep(k: Kept) {
        kept = k; _until.value = if (openNow()) k.until else 0L
        runCatching { file.parentFile?.mkdirs(); file.writeText("${k.from} ${k.until} ${k.wrong} ${k.waitUntil}") }
    }
    private fun read(): Kept = runCatching {
        val p = file.readText().trim().split(" ").map { it.toLong() }; Kept(p[0], p[1], p[2].toInt(), p[3])
    }.getOrDefault(Kept())

    companion object {
        const val DAYS = 14L
        const val TRIES = 5
        const val DAY = 86_400_000L
        const val WAIT = 3_600_000L
        val SHIPPED = Secret(
            salt = "15619a65914b4afcc1c7b1c333ab38f5",
            hash = "bfad07d2f85467893543e2af2d5bf07dbde49a77defb1082ccba286f207cc3b8",
            rounds = 600_000,
        )
        /** Capitals, dashes and spaces don't matter. */
        fun plain(s: String): String = s.uppercase(java.util.Locale.ROOT).filter { it in 'A'..'Z' || it in '0'..'9' }
        private fun bytes(hex: String) = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }
}
