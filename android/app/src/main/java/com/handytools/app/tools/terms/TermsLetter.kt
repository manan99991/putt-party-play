package com.handytools.app.tools.terms

import android.net.Uri
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A letter to a company, ready to send: opting out, cancelling, or asking for your information to be deleted (twin of iOS
 * `TermsLetter`). In English, since it goes to the company whose English terms were read. General wording, not legal advice.
 */
enum class TermsLetter(val title: String, val subject: String) {
    OPT_OUT("Opt out", "Opt-out notice"), CANCEL("Cancel", "Cancellation of my subscription"), DELETE("Delete my information", "Request to delete my personal information");

    fun text(company: String?, name: String, account: String, clause: String?, date: LocalDate = LocalDate.now()): String {
        val who = company?.takeIf { it.isNotEmpty() } ?: "Customer Service"
        val me = name.trim().ifEmpty { "[your name]" }
        val acc = account.trim().ifEmpty { "[the email or number of your account]" }
        val day = date.format(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US))
        val quote = clause?.let { "Your terms say: \"${it.trim()}\"\n\n" } ?: ""
        val body = when (this) {
            OPT_OUT -> {
                val what = if (clause != null && Regex("arbitrat|class", RegexOption.IGNORE_CASE).containsMatchIn(clause)) "the arbitration agreement and the waiver of class actions" else "the terms described above"
                quote + "I am writing to opt out of $what. Please apply this to my account from today and confirm in writing that my choice has been recorded."
            }
            CANCEL -> quote + "Please cancel my subscription and turn off automatic renewal. Do not charge me again. Please confirm in writing the date it ends."
            DELETE -> "Please delete the personal information you hold about me, and do not sell or share it with other companies. If you must keep some of it, please tell me what and why. Please confirm in writing when this is done."
        }
        return "$day\n\nTo $who,\n\n$body\n\nName: $me\nAccount: $acc\n\nThank you,\n$me"
    }

    /** Where the terms say to write: the address in the sentence about it, or the only one there is. */
    fun address(text: String): String? {
        val mail = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)+""")
        val word = when (this) { OPT_OUT -> "opt"; CANCEL -> "cancel"; DELETE -> "delet|privacy" }
        for (s in TermsExplainer.sentences(text)) if (Regex(word, RegexOption.IGNORE_CASE).containsMatchIn(s)) mail.find(s)?.let { return it.value }
        val all = mail.findAll(text).map { it.value.lowercase() }.toSet()
        return all.singleOrNull()
    }

    fun mail(body: String, to: String?): Uri = Uri.parse("mailto:" + (to ?: "") + "?subject=" + Uri.encode(subject) + "&body=" + Uri.encode(body))

    companion object {
        /** Which fit these terms: opting out only where the terms offer it. */
        fun fitting(flags: List<TermsExplainer.Flag>): List<TermsLetter> {
            val ids = flags.map { it.id }.toSet()
            return listOfNotNull(OPT_OUT.takeIf { "optout" in ids }, CANCEL.takeIf { ids.any { it in setOf("autorenew", "cancel", "nofund") } },
                DELETE.takeIf { ids.any { it in setOf("sell", "share", "aitraining", "sensitive", "ads") } })
        }
    }
}
