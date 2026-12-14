package com.handytools.app.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.ui.graphics.Color

/**
 * The iPhone tools that were missing on Android (Android parity audit, 14 Dec), same ids as the iPhone. Each is added
 * here only once its page exists, so no tile ever leads nowhere.
 */
val PARITY_TOOLS = listOf(
    HTool("sticker", "Sticker Maker", "Photos into stickers for WhatsApp and more", 0, 0,
        listOf("sticker", "stickers", "make a sticker", "cut out", "whatsapp sticker", "sticker pack", "animated sticker", "die cut", "emoji",
            "pet sticker", "face sticker", "sticker sheet", "print stickers", "cutout", "remove background"),
        about = "Turn photos into designed stickers for WhatsApp, Messages and more — still or animated.",
        tint = Color(0xFFEC4899), vicon = Icons.Outlined.ContentCut),
)
