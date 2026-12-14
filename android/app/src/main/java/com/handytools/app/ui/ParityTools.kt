package com.handytools.app.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.RestaurantMenu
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
    HTool("menu", "Menu Assistant", "Dishes, prices in your money, what fits your diet", 0, 0,
        listOf("menu", "read a menu", "restaurant", "dish", "dishes", "food", "translate menu", "allergy", "vegetarian", "vegan", "halal", "gluten",
            "nuts", "what should I order", "abroad", "travel", "prices", "currency"),
        about = "Snap a menu — dishes, prices in your money, what's in each, what fits your diet.",
        tint = Color(0xFFF97316), vicon = Icons.Outlined.RestaurantMenu),
    HTool("contacts", "Contacts", "Find, fix, back up and merge your contacts", 0, 0,
        listOf("contacts", "contact", "address book", "duplicates", "merge contacts", "backup contacts", "vcf", "vcard", "birthday", "birthdays",
            "no email", "missing numbers", "export contacts", "spreadsheet", "csv", "country code", "delete contacts", "move contacts", "gmail contacts"),
        about = "Find anyone by what they have or what's missing, then send, save, back up or fix them together. Duplicates merged, backups on a schedule. All on your phone.",
        tint = Color(0xFF14B8A6), vicon = Icons.Outlined.Contacts),
)
