package com.handytools.app.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.Movie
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
    HTool("cards", "Business Cards", "Scan cards into real contacts", 0, 0,
        listOf("business card", "business cards", "card scanner", "scan card", "visiting card", "contact card", "networking", "conference",
            "save a business card", "stack of cards", "linkedin", "follow up", "follow-up", "vcard", "qr contact"),
        about = "Scan cards into real contacts — check every detail first, never a duplicate.",
        tint = Color(0xFF0EA5E9), vicon = Icons.Outlined.Badge),
    HTool("textstudio", "Text Studio", "Fix, rewrite, shorten, summarize or reply", 0, 0,
        listOf("text studio", "fix spelling", "spell check", "grammar", "rewrite", "shorten", "make shorter", "expand", "bullet points", "summarize",
            "summary", "reply", "draft a reply", "answer an email", "subject line", "tone", "formal", "casual", "proofread", "typo"),
        about = "Fix, rewrite, shorten, bullet, summarize, or draft a reply — then send it on.",
        tint = Color(0xFF22C55E), vicon = Icons.Outlined.EditNote),
    HTool("planner", "Photo to Checklist", "Whiteboard, calendar or list into a planner", 0, 0,
        listOf("photo to checklist", "whiteboard", "wall calendar", "to do list", "to-do list", "checklist", "planner", "fridge list", "family schedule",
            "rota", "chore chart", "sticky notes", "week plan", "handwritten list", "board"),
        about = "Snap a whiteboard, wall calendar, list or schedule. It becomes a planner you can tick off, with a morning note of what's due.",
        tint = Color(0xFFF97316), vicon = Icons.Outlined.Checklist),
    HTool("untangle", "Plan My Day", "Your to-dos as a timed plan for how you feel", 0, 0,
        listOf("plan my day", "untangle", "organize my day", "organise my day", "my day", "to do", "to-do", "todo", "overwhelmed", "overwhelm", "tasks", "errands",
            "schedule my day", "not feeling well", "day plan", "reminders for my tasks", "tired", "low energy"),
        about = "Your to-do list → a timed plan built around how you feel today.",
        tint = Color(0xFF22C55E), vicon = Icons.Outlined.EventNote),
    HTool("audiolab", "Audio Lab", "Tune an instrument, test speakers", 0, 0,
        listOf("tuner", "guitar", "guitar tuner", "pitch", "tone", "frequency", "generator", "tone generator", "speaker", "speaker test", "earbuds",
            "left right", "water", "eject water", "water in speaker", "hearing test", "bass", "ukulele", "violin", "hz"),
        about = "Tune an instrument, generate any tone, test your speakers and earbuds, or shake water out of them.",
        tint = Color(0xFF8B5CF6), vicon = Icons.Outlined.GraphicEq),
    HTool("seeread", "See & Read", "Magnify and read small print aloud", 0, 0,
        listOf("see", "read", "magnifier", "magnify", "zoom", "fine print", "small text", "contrast", "loupe", "glasses", "describe", "describe scene",
            "what's in front of me", "blind", "low vision", "read aloud", "yellow on black", "high contrast"),
        about = "Read any text, hear what the camera sees, or magnify small print — whatever helps you make sense of what's in front of you.",
        tint = Color(0xFF0EA5E9), vicon = Icons.Outlined.Visibility),
    HTool("measure", "Measure", "Measure a room with your camera", 0, 0,
        listOf("measure", "measurement", "tape", "tape measure", "ruler", "distance", "length", "area", "height", "room", "ar", "how tall", "how far",
            "wall", "floor", "will it fit", "paint", "flooring", "tiles", "sofa"),
        about = "Pick what you're measuring. Tenzy walks you through it, writes the size on every line, and works out what to buy.",
        tint = Color(0xFF0EA5E9), vicon = Icons.Outlined.Straighten),
    HTool("video", "Video", "Trim, shrink, mute, convert, GIF — one clip, one place", 0, 0,
        listOf("video", "clip", "movie", "mp4", "mov", "trim", "cut", "shorten", "shrink video", "compress video", "smaller video", "mute",
            "remove sound", "silent", "convert", "to mp4", "extract audio", "pull audio", "rip audio", "gif", "make a gif", "reframe",
            "resize video", "9:16", "reels", "tiktok", "shorts", "social", "whatsapp video", "under 25mb", "email video"),
        about = "One clip in, the things people hunt across six apps for: shrink to a size limit, trim, convert to MP4, mute, pull the audio out, make a GIF, or reshape it for TikTok, Reels and Shorts. All on your phone.",
        tint = Color(0xFF6366F1), vicon = Icons.Outlined.Movie),
)
