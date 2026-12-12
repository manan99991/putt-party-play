package com.handytools.app.tools.meme

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.handytools.app.tools.ai.OnDeviceAI
import kotlinx.coroutines.tasks.await

/**
 * Funny meme lines for a photo (the iPhone's MemeWriter, ported 12 Dec). Tenzy sees what's in the photo on the phone,
 * and the phone's own model writes three different top/bottom captions; without one, proven formats that fit the photo
 * are filled in. Clean humour, nothing about anyone's looks.
 */
object MemeWriter {
    data class Lines(val top: String, val bottom: String)

    fun isPlaceholder(l: Lines): Boolean {
        val t = l.top.trim { !it.isLetterOrDigit() && it != '\'' }.uppercase(); val b = l.bottom.trim { !it.isLetterOrDigit() && it != '\'' }.uppercase()
        return t in setOf("TOP", "TOP LINE", "SET-UP", "SETUP") || b in setOf("BOTTOM", "BOTTOM LINE", "PUNCHLINE") || t == b
    }

    suspend fun suggest(photo: Bitmap?): List<Lines> {
        val things = labels(photo)
        val topic = if (things.isEmpty()) "an everyday photo" else "a photo showing ${things.joinToString(", ")}"
        val answer = OnDeviceAI.ask(
            "You write internet memes for a photo: a short set-up line on top and a short punchline at the bottom, in classic " +
                "meme style (relatable, absurd, about what is actually in the photo). Clean: no swearing, nothing sexual, nothing " +
                "about anyone's looks, weight, race or religion. Each line at most 8 words. Example for a photo of a sleepy cat: " +
                "ME AT 9 AM MEETINGS | TECHNICALLY PRESENT. Answer with exactly three lines, each as SET-UP | PUNCHLINE, nothing else.",
            "Write three very different memes for $topic.")
        val lines = parse(answer)
        if (lines.size >= 2) return lines.take(3)
        return cannedFor(things).shuffled().take(3)
    }

    /** "SET-UP | PUNCHLINE" lines from the model, cleaned; anything else is dropped. */
    fun parse(answer: String?): List<Lines> = answer.orEmpty().lines()
        .map { it.trim().trimStart('-', '*', '•', ' ').replace(Regex("^\\d+[.)]\\s*"), "") }
        .mapNotNull { l -> l.split("|").takeIf { it.size == 2 }?.let { Lines(it[0].trim().trim('"').uppercase(), it[1].trim().trim('"').uppercase()) } }
        .filter { it.top.isNotEmpty() && it.bottom.isNotEmpty() && !isPlaceholder(it) }

    fun cannedFor(things: List<String>): List<Lines> {
        val t = things.joinToString(" ").lowercase()
        return when {
            listOf("food", "dish", "meal", "seafood", "pasta", "pizza", "cake", "dessert", "bread", "soup", "salad", "burger").any { it in t } -> food
            listOf("dog", "cat", "pet", "puppy", "kitten", "animal").any { it in t } -> pets
            listOf("beach", "mountain", "sky", "sunset", "ocean", "lake", "forest", "landscape").any { it in t } -> outdoors
            else -> canned
        }
    }
    val food = listOf(Lines("I'LL JUST HAVE A LITTLE", "THE LITTLE:"), Lines("MADE IT LOOK LIKE A RESTAURANT", "TASTES LIKE A TUESDAY"),
        Lines("ME: I'M ON A DIET", "ALSO ME: SECONDS PLEASE"), Lines("PHONE EATS FIRST", "THOSE ARE THE RULES"), Lines("WHEN THE FOOD ARRIVES", "AND CONVERSATION STOPS"))
    val pets = listOf(Lines("I DIDN'T DO IT", "BUT I'D DO IT AGAIN"), Lines("MY BOSS", "THE ACTUAL BOSS OF THE HOUSE"),
        Lines("ME WAITING FOR THE WEEKEND", "LIKE"), Lines("PAYS NO RENT", "RUNS THE HOUSEHOLD"))
    val outdoors = listOf(Lines("MY PHONE'S CAMERA", "DOING ITS ABSOLUTE BEST"), Lines("OUT OF OFFICE", "AND OUT OF REACH"),
        Lines("TOOK 47 PHOTOS", "THIS ONE MADE THE CUT"), Lines("NATURE IS HEALING", "I AM ALSO HEALING"))
    val canned = listOf(Lines("ME: I'LL JUST HAVE ONE", "ALSO ME: ORDERS THE WHOLE MENU"), Lines("WHEN THE WI-FI DROPS", "FOR ONE SECOND"),
        Lines("NOBODY:", "ABSOLUTELY NOBODY: ME, POSING LIKE THIS"), Lines("MONDAY MORNING", "I WAS NOT CONSULTED"), Lines("MY PLANS", "VS. MY ENERGY"),
        Lines("WHEN SOMEONE SAYS", "“QUICK QUESTION”"), Lines("I DIDN'T CHOOSE THE DRAMA", "THE DRAMA CHOSE ME"),
        Lines("ME AFTER ONE GYM VISIT", "WHERE'S MY PROTEIN SPONSOR"), Lines("SAID I'D BE THERE IN 5", "STILL CHOOSING SOCKS"),
        Lines("THAT FACE WHEN", "THE GROUP CHAT GOES QUIET"))

    private suspend fun labels(photo: Bitmap?): List<String> = runCatching {
        if (photo == null) return emptyList()
        ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(photo, 0)).await()
            .filter { it.confidence > 0.5f }.sortedByDescending { it.confidence }.take(6).map { it.text }
    }.getOrDefault(emptyList())
}
