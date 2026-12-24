package com.handytools.app.tools.ai

import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The phone's own language model (Gemini Nano through ML Kit's Prompt API, on phones that have it: recent Pixels,
 * Galaxy S24/S25 and others). The Android twin of the iPhone's AIEngine: nothing leaves the phone, and when the model
 * isn't on this phone every caller falls back to its rules. It's only used once it's already downloaded — Tenzy never
 * starts a large download by itself.
 */
object OnDeviceAI {
    private val model by lazy { runCatching { Generation.getClient() }.getOrNull() }
    @Volatile private var known: Boolean? = null

    suspend fun isAvailable(): Boolean {
        known?.let { return it }
        val ok = runCatching { model?.checkStatus() == FeatureStatus.AVAILABLE }.getOrDefault(false)
        known = ok
        return ok
    }

    /** The same asked of a long text part by part (it takes about 6,000 letters at a time). Null when any part didn't come: half an answer isn't one. */
    suspend fun askAll(instructions: String, text: String, timeoutMs: Long = 20_000): String? {
        val parts = com.handytools.app.tools.LongSpeech.parts(text, 6_000); if (parts.isEmpty()) return null
        return parts.map { ask(instructions, it, timeoutMs)?.trim()?.ifEmpty { null } ?: return null }.joinToString("\n\n")
    }

    /** The model's answer, or null when it isn't here, fails or takes too long. */
    suspend fun ask(instructions: String, prompt: String, timeoutMs: Long = 20_000): String? {
        if (!isAvailable()) return null
        val m = model ?: return null
        return withTimeoutOrNull(timeoutMs) {
            runCatching {
                m.generateContent(generateContentRequest(TextPart(instructions + "\n\n" + prompt)) { temperature = 0f })
                    .candidates.firstOrNull()?.text
            }.getOrNull()
        }
    }
}
