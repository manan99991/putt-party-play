package com.handytools.app.tools.builder

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Tenzy Builder on Android. A chain is plain data: a list of built-in blocks with settings. It is run by calling
 * the engines the app already ships, so a chain from a template, a friend or the describe-it box can never run
 * anything that isn't already in the app. The JSON matches iOS, so tools copy between the two.
 */
enum class Kind(val label: String) {
    IMAGE("a photo"), TEXT("text"), FILE("a file"), PHOTO_FILE("a photo"), VIDEO("a video"),
    /** A recording or other sound file, and a PDF. Both travel as file bytes; the kind says which steps fit. */
    AUDIO("a recording"), PDF("a PDF");

    fun feeds(need: Kind) = this == need || (need == IMAGE && this == PHOTO_FILE)
}

enum class Block(val id: String, val title: String, val takes: Kind, val gives: Kind, val blurb: String) {
    READ_TEXT("readText", "Read text", Kind.IMAGE, Kind.TEXT, "Reads the words in a photo."),
    PULL_RECEIPT("pullReceipt", "Pull receipt fields", Kind.TEXT, Kind.TEXT, "Finds store, date, items and total."),
    SUMMARIZE("summarize", "Summarize", Kind.TEXT, Kind.TEXT, "Boils long text down to the key sentences."),
    SHRINK("shrinkImage", "Shrink to size", Kind.IMAGE, Kind.PHOTO_FILE, "Makes a photo fit under a size you pick."),
    STRIP_LOCATION("stripLocation", "Strip location", Kind.IMAGE, Kind.PHOTO_FILE, "Removes where and when a photo was taken."),
    CONVERT("convertImage", "Convert format", Kind.IMAGE, Kind.PHOTO_FILE, "Saves the photo as JPG or PNG."),
    BUSINESS_CARD("businessCard", "Make a contact", Kind.TEXT, Kind.FILE, "Turns card text into a contact file."),
    CALENDAR_EVENT("calendarEvent", "Make a calendar event", Kind.TEXT, Kind.FILE, "Turns event text into a calendar file."),
    ACTION_ITEMS("actionItems", "Find tasks", Kind.TEXT, Kind.TEXT, "Pulls out the things someone has to do."),
    HIDE_SENSITIVE("hideSensitive", "Hide faces and writing", Kind.IMAGE, Kind.PHOTO_FILE, "Covers faces and everything written, as Hide faces and location does. Or only the faces, or faces and numbers."),
    CLEAN_TEXT("cleanText", "Tidy text", Kind.TEXT, Kind.TEXT, "Removes extra spaces, blank gaps and repeated lines."),
    PULL_DETAILS("pullDetails", "Find links, emails, phones", Kind.TEXT, Kind.TEXT, "Lists every web link, email address and phone number."),
    MAKE_TABLE("makeTable", "Text to spreadsheet", Kind.TEXT, Kind.FILE, "Turns rows of text into a spreadsheet (CSV) file."),
    SCAM_CHECK("scamCheck", "Check for scams", Kind.TEXT, Kind.TEXT, "Says if a message looks like a scam, and why."),
    CLEAN_LINKS("cleanLinks", "Clean tracking from links", Kind.TEXT, Kind.TEXT, "Strips the tracking off web links."),
    MAKE_QR("makeQr", "Make a QR code", Kind.TEXT, Kind.IMAGE, "Turns text or a link into a QR code."),
    PHOTO_PDF("photoPdf", "Make a PDF", Kind.IMAGE, Kind.PDF, "Turns the photo into a PDF."),
    WATERMARK("watermark", "Add a watermark", Kind.IMAGE, Kind.IMAGE, "Writes your words and today's date across it, so a copy can't be misused."),
    RESIZE_PHOTO("resizePhoto", "Exact pixel size", Kind.IMAGE, Kind.IMAGE, "Fits an exact size in pixels, for ID photos and upload forms."),
    EXPENSE_ROW("expenseRow", "Receipt to one expense row", Kind.TEXT, Kind.TEXT, "Date, store and total as one row."),
    ADD_TO_LIST("addToList", "Add to a running list", Kind.TEXT, Kind.FILE, "Adds the rows to the same sheet every time, one sheet a month."),
    CHAT_LINK("chatLink", "WhatsApp link for a number", Kind.TEXT, Kind.TEXT, "Opens a WhatsApp chat with a number without saving it as a contact."),
    CONTACT_QR("contactQr", "Contact as a QR code", Kind.TEXT, Kind.IMAGE, "A code another phone scans to save the contact. Only what you typed is included."),
    PRICE_COMPARE("priceCompare", "Find the best deal", Kind.TEXT, Kind.TEXT, "Ranks priced, sized items by what they really cost per unit."),
    DESCRIBE("describe", "Describe the photo", Kind.IMAGE, Kind.TEXT, "Says what the photo shows."),
    ENHANCE("enhance", "Enhance", Kind.IMAGE, Kind.IMAGE, "Balances a flat or dull photo."),
    PASSPORT_PHOTO("passportPhoto", "Passport photo", Kind.IMAGE, Kind.PHOTO_FILE, "Crops to an official ID size on a white background."),
    IDENTIFY("identify", "Identify it", Kind.IMAGE, Kind.TEXT, "Names the object or reads the barcode."),
    CUTOUT("cutout", "Cut out subject", Kind.IMAGE, Kind.IMAGE, "Lifts the main subject off its background."),
    RETURN_BY("returnBy", "Return-by reminder", Kind.TEXT, Kind.FILE, "Puts the last day to return it in your calendar, counted from the receipt's date."),
    WIFI_QR("wifiQr", "Wi-Fi join code", Kind.TEXT, Kind.IMAGE, "Finds the network name and password and makes a code guests scan to join. No typing."),
    VIDEO_SHRINK("videoShrink", "Shrink video to size", Kind.VIDEO, Kind.VIDEO, "Makes a video fit under a size you pick, and leaves its location behind."),
    VIDEO_STILL("videoStill", "Grab a still", Kind.VIDEO, Kind.IMAGE, "Picks the sharpest, best-lit frame from the video."),
    VIDEO_MUTE("videoMute", "Remove the sound", Kind.VIDEO, Kind.VIDEO, "The same video with no sound."),
    VIDEO_AUDIO("videoAudio", "Keep only the sound", Kind.VIDEO, Kind.AUDIO, "Just the sound, as an audio file."),
    STAMP("stamp", "Sign and stamp", Kind.IMAGE, Kind.IMAGE, "Puts your saved signature, your name and today's date where you placed them."),
    VIDEO_TRIM("videoTrim", "Keep the start or the end", Kind.VIDEO, Kind.VIDEO, "Keeps the first or last part, for stories and status posts with a time limit."),
    VIDEO_GIF("videoGif", "Make a GIF", Kind.VIDEO, Kind.FILE, "Turns the first few seconds into a GIF that plays anywhere."),
    VIDEO_ROTATE("videoRotate", "Turn it", Kind.VIDEO, Kind.VIDEO, "Turns a sideways or upside-down video the right way up."),
    VIDEO_VERTICAL("videoVertical", "Crop to tall (9:16)", Kind.VIDEO, Kind.VIDEO, "Crops the middle to the tall shape phones and stories use."),
    VIDEO_CAPTIONS("videoCaptions", "Add captions", Kind.VIDEO, Kind.VIDEO, "Listens to the video and writes what is said along the bottom."),
    SPEECH_TEXT("speechText", "Write out what is said", Kind.AUDIO, Kind.TEXT, "Turns a voice memo or any recording into text. The recording stays on this phone."),
    READ_ALOUD("readAloud", "Read it aloud", Kind.TEXT, Kind.AUDIO, "Reads the text into an audio file you can listen to later."),
    TRANSLATE("translate", "Translate", Kind.TEXT, Kind.TEXT, "Puts the text into the language you pick. Works out the original language itself."),
    REWRITE("rewrite", "Rewrite it", Kind.TEXT, Kind.TEXT, "Rewrites the text clearer, shorter, friendlier or more formal."),
    READ_CODE("readCode", "Read a QR or barcode", Kind.IMAGE, Kind.TEXT, "Reads what a QR code or barcode says, without opening it."),
    PAGE_TEXT("pageText", "Read the page at a link", Kind.TEXT, Kind.TEXT, "Opens the link and keeps only the words: no menus, ads or pop-ups."),
    TEXT_PDF("textPdf", "Text to PDF", Kind.TEXT, Kind.PDF, "Lays the text out as a clean PDF."),
    PDF_SHRINK("pdfShrink", "Shrink the PDF", Kind.PDF, Kind.PDF, "Makes a PDF smaller, so it fits in an email or an upload form."),
    PDF_LOCK("pdfLock", "Lock with a password", Kind.PDF, Kind.PDF, "Asks for a password before the PDF opens."),
    PDF_PAGES("pdfPages", "Keep some pages", Kind.PDF, Kind.PDF, "Keeps only the pages you list. Leave it empty to keep them all."),
    PDF_TEXT("pdfText", "Read the PDF's words", Kind.PDF, Kind.TEXT, "Pulls the words out of a PDF."),
    STICKER("sticker", "Make a sticker", Kind.IMAGE, Kind.PHOTO_FILE, "Cuts out the person, pet or object and gives it a white edge, ready for WhatsApp or Messages."),
    EMOJI_FACES("emojiFaces", "Emoji over faces", Kind.IMAGE, Kind.IMAGE, "Puts an emoji over every face. Handy for posting a photo without showing who is in it."),
    MEME("meme", "Add meme text", Kind.IMAGE, Kind.IMAGE, "Big white words across the top and bottom of the photo."),
    EMOJI_MOSAIC("emojiMosaic", "Rebuild it from emojis", Kind.IMAGE, Kind.IMAGE, "Rebuilds the photo out of hundreds of emojis. Zoom in to see them."),
    VIDEO_SPEED("videoSpeed", "Slow it down or speed it up", Kind.VIDEO, Kind.VIDEO, "1.5× to 10× faster or slower, or your own number. Full size and quality, voices at their own pitch."),
    VIDEO_LOOP("videoLoop", "Boomerang GIF", Kind.VIDEO, Kind.FILE, "The first couple of seconds played forwards and back, as a GIF that loops for ever."),
    ART_FILTER("artFilter", "Sketch, comic or pop art", Kind.IMAGE, Kind.IMAGE, "Redraws the photo as a pencil sketch, a comic, black and white or pop art."),
    VOICE_CHANGE("voiceChange", "Change the voice", Kind.AUDIO, Kind.AUDIO, "Plays the recording as a chipmunk, a deep voice or a giant."),
    VIDEO_CELEBRATE("videoCelebrate", "Decorate it for a celebration", Kind.VIDEO, Kind.VIDEO, "Snow, fireworks, diyas, lanterns — any of 50 celebrations, or one you type — with the greeting placed clear of faces."),
    POST_TO("postTo", "Get it ready to post", Kind.VIDEO, Kind.VIDEO, "The right shape, length and size for TikTok, Reels, Stories, Shorts, YouTube, Facebook, Snapchat, X or WhatsApp Status, then it opens the app.");

    companion object { fun byId(id: String) = values().firstOrNull { it.id == id } }
}

/** What the person is trying to get done. The builder groups steps under these goals. Same wording as iOS. */
val Block.goal: String get() = when (this) {
    Block.SHRINK, Block.CONVERT, Block.RESIZE_PHOTO, Block.VIDEO_SHRINK, Block.VIDEO_TRIM, Block.PDF_SHRINK, Block.POST_TO -> "Make it easy to send"
    Block.STRIP_LOCATION, Block.HIDE_SENSITIVE, Block.WATERMARK, Block.VIDEO_MUTE, Block.PDF_LOCK -> "Keep it private"
    Block.READ_TEXT, Block.IDENTIFY, Block.DESCRIBE, Block.READ_CODE, Block.SPEECH_TEXT, Block.PAGE_TEXT, Block.PDF_TEXT -> "Read what's in it"
    Block.CUTOUT, Block.ENHANCE, Block.VIDEO_ROTATE, Block.VIDEO_VERTICAL, Block.VIDEO_CAPTIONS -> "Make it look better"
    Block.PHOTO_PDF, Block.STAMP, Block.TEXT_PDF, Block.PDF_PAGES -> "Paperwork"
    Block.MAKE_TABLE, Block.BUSINESS_CARD, Block.CALENDAR_EVENT, Block.MAKE_QR, Block.CHAT_LINK, Block.CONTACT_QR, Block.WIFI_QR, Block.PASSPORT_PHOTO, Block.VIDEO_STILL, Block.VIDEO_AUDIO, Block.VIDEO_GIF, Block.READ_ALOUD -> "Turn it into something"
    Block.SUMMARIZE, Block.ACTION_ITEMS, Block.SCAM_CHECK, Block.TRANSLATE -> "Understand it"
    Block.CLEAN_TEXT, Block.CLEAN_LINKS, Block.PULL_DETAILS, Block.REWRITE -> "Clean it up"
    Block.PULL_RECEIPT, Block.EXPENSE_ROW, Block.ADD_TO_LIST, Block.RETURN_BY, Block.PRICE_COMPARE -> "Money"
    Block.STICKER, Block.EMOJI_FACES, Block.MEME, Block.EMOJI_MOSAIC, Block.VIDEO_SPEED, Block.VIDEO_LOOP, Block.ART_FILTER, Block.VOICE_CHANGE, Block.VIDEO_CELEBRATE -> "Just for fun"
}

object BlockGoals {
    val ORDER = listOf("Paperwork", "Make it easy to send", "Keep it private", "Make it look better", "Read what's in it", "Understand it", "Clean it up", "Turn it into something", "Just for fun", "Money")
    /** The given steps under their goals, goals in a fixed order, empty goals left out. */
    fun grouped(blocks: List<Block>): List<Pair<String, List<Block>>> =
        ORDER.mapNotNull { g -> blocks.filter { it.goal == g }.takeIf { it.isNotEmpty() }?.let { g to it } }
    /** Steps that can come first when a tool starts with a photo, or with text. */
    fun starting(kind: Kind): List<Block> = Block.values().filter { kind.feeds(it.takes) }
}

data class Step(val block: Block, val settings: Map<String, String> = emptyMap(),
                /** Only run this step when this holds. Null: always. */ val only: StepRule? = null,
                /** Do it on every page of a PDF, or every line of a text, instead of once on the whole. */ val each: Boolean = false) {
    /** A photo step whose result is a photo can be done to each page of a PDF; a text step to each line. */
    val canRepeat: Boolean get() = (block.takes == Kind.IMAGE && block.gives in listOf(Kind.IMAGE, Kind.PHOTO_FILE)) || (block.takes == Kind.TEXT && block.gives == Kind.TEXT)
    private val onPages: Boolean get() = each && block.takes == Kind.IMAGE && canRepeat
    /** What this step needs to be given. */
    val takes: Kind get() = if (onPages) Kind.PDF else block.takes
    /** What comes out when it's given [k]; null when it can't work with that. */
    fun gives(k: Kind): Kind? = if (onPages && k == Kind.PDF) Kind.PDF else if (k.feeds(block.takes)) block.gives else null
    /** What it does, with when and how often: "Shrink to size (only if it's over 2 MB)". */
    /** What the step is called, in English: what is covered says how much of the photo is. */
    val plain: String get() = if (block != Block.HIDE_SENSITIVE) block.title else when (covers) { "faces" -> "Hide faces"; "numbers" -> "Hide faces and numbers"; "words" -> "Hide the writing"; else -> block.title }
    /** What hiding covers: "all" is what the Hide faces and location page covers; page by page in a PDF only the personal numbers, or nothing would be left to read. */
    val covers: String get() = settings["what"]?.takeIf { w -> TextTidy.HIDE_WHAT.any { it.first == w } } ?: if (each) "numbers" else "all"
    val title: String get() = com.handytools.app.I18n.t(plain) + (if (each) " " + com.handytools.app.I18n.t(if (takes == Kind.PDF) "on every page" else "line by line") else "") + (only?.takeIf { !it.isBlank }?.let { " (" + it.label + ")" } ?: "")
}

/** The short "how this works" at the top of Build your own. Same three ideas and wording as iOS. */
object BuilderIntro {
    val PAGES = listOf(
        "1. Start with what you have" to "A photo, a scan, a PDF, a video, a recording, a link, some text, something you say, or a contact.",
        "2. Stack small steps" to "Hide private details, shrink it, read it, translate it, sign it. The basic steps are free; the rest unlock with Tenzy Pro. You only see steps that fit, and that your phone can run.",
        "3. Choose how it ends" to com.handytools.app.I18n.t("Share it, open an email or WhatsApp ready to send, add a row to a sheet. Add a reminder and it comes back on schedule."),
    )
    const val DEMO_ID = "share-shield"

    /** Starters for what the person has in hand. null shows all of them. */
    fun starters(kind: Kind?, all: List<Chain> = ChainTemplates.listed): List<Chain> = if (kind == null) all else all.filter { it.start == kind }
}

/** One thing "Sign and stamp" puts on a page. [x], [y] are the centre and [w] the width, all as fractions of the page. */
data class StampSpot(val mark: String, val x: Double, val y: Double, val w: Double)

/**
 * Where a tool puts your signature, your name and the date. Positions are fractions of the page, so one plan fits every
 * scan of the same form. Same text form as iOS: "sig@0.720,0.880,0.300;date@0.250,0.880,0.220".
 */
object StampPlan {
    const val SIG = "sig"; const val NAME = "name"; const val DATE = "date"
    val MARKS = listOf(SIG, NAME, DATE)
    const val STANDARD = "sig@0.720,0.880,0.300;date@0.250,0.880,0.220"

    fun title(mark: String) = when (mark) { SIG -> "My signature"; NAME -> com.handytools.app.I18n.t("My name"); else -> "Today's date" }
    fun short(mark: String) = when (mark) { SIG -> "Signature"; NAME -> "Name"; else -> "Date" }

    /** Where a mark starts before it is moved: signature bottom right, date bottom left, name above the date. */
    fun home(mark: String) = when (mark) {
        SIG -> StampSpot(SIG, 0.72, 0.88, 0.30)
        NAME -> StampSpot(NAME, 0.25, 0.82, 0.30)
        else -> StampSpot(DATE, 0.25, 0.88, 0.22)
    }

    /** Anything malformed is skipped, values are kept on the page, and a mark listed twice counts once. */
    fun parse(text: String): List<StampSpot> {
        val out = ArrayList<StampSpot>()
        for (part in text.split(';')) {
            val bits = part.split('@')
            if (bits.size != 2) continue
            val mark = bits[0].trim()
            if (mark !in MARKS || out.any { it.mark == mark }) continue
            val n = bits[1].split(',').mapNotNull { it.trim().toDoubleOrNull() }
            if (n.size != 3) continue
            out.add(StampSpot(mark, n[0].coerceIn(0.0, 1.0), n[1].coerceIn(0.0, 1.0), n[2].coerceIn(0.08, 0.9)))
        }
        return out
    }

    fun text(spots: List<StampSpot>): String =
        spots.joinToString(";") { "${it.mark}@" + listOf(it.x, it.y, it.w).joinToString(",") { v -> String.format(java.util.Locale.US, "%.3f", v) } }

    fun set(spots: List<StampSpot>, mark: String, on: Boolean): List<StampSpot> = when {
        on && spots.none { it.mark == mark } -> spots + home(mark)
        !on -> spots.filter { it.mark != mark }
        else -> spots
    }

    /** The same plan with one mark moved by a fraction of the page, kept on the page. */
    fun moved(spots: List<StampSpot>, mark: String, dx: Double, dy: Double): List<StampSpot> =
        spots.map { if (it.mark == mark) it.copy(x = (it.x + dx).coerceIn(0.0, 1.0), y = (it.y + dy).coerceIn(0.0, 1.0)) else it }
}

/**
 * Where a tool's result goes when it finishes. "share" (the default) opens the share menu; "mail", "message" and
 * "whatsapp" open that app already filled in with the result attached, so sending is one tap. No app is allowed to
 * send by itself.
 */
data class Finish(val kind: String = "share", val to: String = "") {
    val recipients: List<String> get() = to.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }
    val label: String get() {
        val who = when (recipients.size) { 0 -> ""; 1 -> " to ${recipients[0]}"; else -> " to ${recipients.size} people" }
        return when (kind) { "mail" -> com.handytools.app.I18n.f("Email it%@", who); "message" -> com.handytools.app.I18n.f("Message it%@", who); "whatsapp" -> "Send on WhatsApp"; "open" -> "Open it"; else -> "Save or share" }
    }
    companion object {
        val KINDS = listOf("share", "mail", "message", "whatsapp", "open")
        fun title(kind: String) = when (kind) { "mail" -> "Email"; "message" -> "Message"; "whatsapp" -> "WhatsApp"; "open" -> "Open"; else -> "Share" }
    }
}

/**
 * When a tool should come back to you: a time of day, and the days it applies. It is a reminder: tap it and the tool
 * opens ready to run. Days are numbered as on iOS and in java.util.Calendar: 1 = Sunday ... 7 = Saturday; empty = every day.
 */
data class Schedule(val hour: Int = 9, val minute: Int = 0, val days: List<Int> = emptyList()) {
    /** Sorted, no repeats, only real weekdays. All seven is the same as every day, so it comes back empty. */
    val cleanDays: List<Int> get() = days.filter { it in 1..7 }.distinct().sorted().let { if (it.size == 7) emptyList() else it }

    /** "Every day at 9:00 AM", "Weekdays at 6:30 PM", "Mon, Thu at 8:00 AM". */
    fun label(uses24h: Boolean = false): String {
        val d = cleanDays
        val names = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        val who = when {
            d.isEmpty() -> "Every day"
            d == listOf(2, 3, 4, 5, 6) -> "Weekdays"
            d == listOf(1, 7) -> "Weekends"
            else -> (d.filter { it != 1 } + d.filter { it == 1 }).joinToString(", ") { names[it - 1] }   // week reads Mon first
        }
        return who + " at " + clock(hour, minute, uses24h)
    }

    /** The next moment this reminder is due, strictly after [from]. */
    fun next(from: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Long {
        val d = cleanDays
        val c = java.util.Calendar.getInstance(zone).apply {
            timeInMillis = from
            set(java.util.Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23)); set(java.util.Calendar.MINUTE, minute.coerceIn(0, 59))
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }
        if (c.timeInMillis <= from) c.add(java.util.Calendar.DAY_OF_YEAR, 1)
        if (d.isEmpty()) return c.timeInMillis
        repeat(7) {
            if (c.get(java.util.Calendar.DAY_OF_WEEK) in d) return c.timeInMillis
            c.add(java.util.Calendar.DAY_OF_YEAR, 1)
        }
        return c.timeInMillis
    }

    companion object {
        fun clock(hour: Int, minute: Int, uses24h: Boolean): String {
            val h = hour.coerceIn(0, 23); val mm = minute.coerceIn(0, 59).toString().padStart(2, '0')
            return if (uses24h) "$h:$mm" else "${if (h % 12 == 0) 12 else h % 12}:$mm ${if (h < 12) "AM" else "PM"}"
        }
    }
}

/**
 * A tool can offer itself when something new lands on the phone: a photo you just took, or a screenshot. Tenzy shows a
 * notification; one tap runs the tool on that picture. (Android only: an iPhone has no way to notice a new photo.)
 */
object AutoRun {
    const val OFF = ""
    const val PHOTO = "photo"
    const val SCREENSHOT = "screenshot"
    val ALL = listOf(OFF, PHOTO, SCREENSHOT)

    fun title(auto: String) = when (auto) { PHOTO -> com.handytools.app.I18n.t("New photo"); SCREENSHOT -> "New screenshot"; else -> "Off" }
    fun label(auto: String) = when (auto) { PHOTO -> "Offers itself when you take a photo"; SCREENSHOT -> "Offers itself when you take a screenshot"; else -> "" }

    /** Phones keep screenshots in a Screenshots folder and name them Screenshot_...; either is enough. */
    fun isScreenshot(folder: String, name: String) = folder.contains("screenshot", ignoreCase = true) || name.startsWith("screenshot", ignoreCase = true)

    /** Should a tool set to [auto] offer itself for this new picture? Screenshots and camera photos never cross over. */
    fun wants(auto: String, folder: String, name: String): Boolean = when (auto) {
        PHOTO -> !isScreenshot(folder, name)
        SCREENSHOT -> isScreenshot(folder, name)
        else -> false
    }
}

/** A tool that runs on its own at its time (see autoruns/CustomRuns.kt). [auto]: save each result straight away; otherwise it waits for a look. Same JSON as the iPhone's. */
data class OwnRun(val auto: Boolean = false)

/** @param combine when several pages or photos go in at once, put every result into one PDF instead of one file each. */
data class Chain(val id: String, val name: String, val steps: List<Step>, val finish: Finish? = null, val combine: Boolean = false,
                 /** What the result file is called, e.g. "Signed form {date}". Empty keeps the plain default. */
                 val fileName: String = "",
                 /** With [combine]: lay every photo out on a single page (both sides of an ID card) instead of a page each. */
                 val onePage: Boolean = false,
                 /** A reminder to run this tool at a set time. null: no reminder. */
                 val schedule: Schedule? = null,
                 /** One of [AutoRun.ALL]: offer this tool when a new photo or screenshot appears. */
                 val auto: String = AutoRun.OFF,
                 /** When several photos go in at once, lay the results out as one picture (a collage) instead of one file each. */
                 val collage: Boolean = false,
                 /** When several photos go in at once, play the results one after another as a single looping GIF. */
                 val gif: Boolean = false,
                 /** Before and after: the first and last of the photos side by side, each with its label. */
                 val versus: Boolean = false,
                 /** Several photos flip like the pages of a book: a page-riffle video (the iPhone's flipbook). */
                 val flipbook: Boolean = false,
                 /** Runs on its own at [schedule], on what's new in the gallery (25 Dec, as on the iPhone). null: the schedule is a plain reminder. */
                 val ownRun: OwnRun? = null) {
    /** Several videos joined and nothing else: a tool with no step of its own. */
    val onlyJoins: Boolean get() = steps.isEmpty() && combine
    val start: Kind get() = steps.firstOrNull()?.takes ?: if (onlyJoins) Kind.VIDEO else Kind.IMAGE
    val end: Kind? get() = if (onlyJoins) Kind.VIDEO else if (steps.isEmpty()) null else given(steps.size)
    /** What step [i] is given when every step before it runs. */
    fun given(i: Int): Kind = steps.take(i).fold(start) { k, s -> s.gives(k) ?: s.block.gives }

    /** Under its name: what is done. A collage or a joined PDF is one result, not the small step it's made of. */
    val line: String get() {
        val t = com.handytools.app.I18n::t
        return when {
            collage -> t("All of them in one picture"); gif -> t("One moving picture"); versus -> t("One picture that wipes from before to after"); onePage -> t("Both on one page")
            id == "where-i-am" -> t("Your place as a map link, in a message")
            steps.isEmpty() -> t("One after another, with their own sound"); combine && start == Kind.VIDEO -> steps.joinToString("  ›  ") { t(it.title) } + "  ›  " + t("Join videos")
            combine && steps.first().block == Block.PDF_PAGES -> t("All in one PDF, in this order"); combine && steps.last().block == Block.PHOTO_PDF -> t("Each photo a page, in this order")
            else -> steps.joinToString("  ›  ") { t(it.title) }
        }
    }

    /** What the result file is called: the person's own pattern, else what it is ("Receipts 2026-12-23.xlsx"), else the tool's name. */
    fun outName(ext: String, day: java.util.Date = java.util.Date()): String {
        val receipts = steps.any { it.block == Block.EXPENSE_ROW || it.block == Block.PULL_RECEIPT } && ext in listOf("xlsx", "csv")
        return TextTidy.fileName(fileName.ifBlank { if (receipts) com.handytools.app.I18n.t("Receipts") + " {date}" else "" }, name, day, ext = ext)
    }

    /** The same tool for something of [kind]: one that starts with text first reads the words in the photo, PDF or recording. */
    fun fitted(kind: Kind): Chain {
        if (steps.isEmpty() || start != Kind.TEXT) return this
        val read = when (kind) { Kind.IMAGE -> Block.READ_TEXT; Kind.PDF -> Block.PDF_TEXT; Kind.AUDIO -> Block.SPEECH_TEXT; else -> return this }
        return copy(steps = listOf(Step(read)) + steps)
    }

    /** null when the steps fit together, otherwise a plain-words reason. */
    fun problem(starting: Kind = start): String? {
        if (onlyJoins && starting == Kind.VIDEO) return null
        if (steps.isEmpty()) return com.handytools.app.I18n.t("Add at least one step.")
        // Everything the step above might hand over: a step with "only if" may be left out, and then what it was given goes on.
        var kinds = listOf(starting); var maybe: Int? = null
        steps.forEachIndexed { i, s ->
            val out = LinkedHashSet<Kind>(if (s.only == null) emptyList() else kinds)
            for (k in kinds) {
                val next = s.gives(k)
                if (next == null) {
                    val m = maybe
                    return if (m != null && k != kinds.last()) com.handytools.app.I18n.f("Step %@ only runs sometimes. When it doesn't, step %@, %@, gets %@ but needs %@.", m + 1, i + 1, s.block.title, k.label, s.takes.label)
                    else com.handytools.app.I18n.f("Step %@, %@, needs %@ but gets %@.", i + 1, s.block.title, s.block.takes.label, k.label)
                }
                out += next
            }
            if (s.only != null) maybe = i
            kinds = out.toList()
        }
        return null
    }

    /** @param forSharing a shared tool never carries the owner's recipients (someone's email or phone number). */
    fun toJson(forSharing: Boolean = false): JSONObject = JSONObject().put("id", id).put("name", name).put("steps", JSONArray().also { a ->
        // A shared tool never carries a PDF password either.
        steps.forEach { s -> a.put(JSONObject().put("block", s.block.id).put("settings", JSONObject(if (forSharing) s.settings - "password" else s.settings)).also { o -> s.only?.let { o.put("only", it.toJson()) }; if (s.each) o.put("each", true) }) }
    }).also { o -> if (collage) o.put("collage", true); if (gif) o.put("gif", true); if (versus) o.put("versus", true); if (flipbook) o.put("flipbook", true); finish?.let { f -> o.put("finish", JSONObject().put("kind", f.kind).put("to", if (forSharing) "" else f.to)) }; if (combine) o.put("combine", true); if (fileName.isNotBlank()) o.put("fileName", fileName); if (onePage) o.put("onePage", true)
        // A shared tool never carries the owner's reminder times.
        if (!forSharing) schedule?.let { w -> o.put("schedule", JSONObject().put("hour", w.hour).put("minute", w.minute).put("days", JSONArray(w.cleanDays))) }
        if (!forSharing && auto.isNotEmpty()) o.put("auto", auto)
        if (!forSharing) ownRun?.let { o.put("ownRun", JSONObject().put("auto", it.auto)) } }

    /** For a one-PDF run each page keeps its picture: the steps without a trailing "Make a PDF", which the join replaces. */
    val stepsPerPage: List<Step> get() = if (joinAt < 0) steps else steps.take(joinAt)
    /** What is done to the one file once everything is in it: shrinking or locking each page by itself never made one PDF (23 Dec). */
    val stepsAfterJoin: List<Step> get() = if (joinAt < 0) emptyList() else steps.drop(joinAt).let { if (it.firstOrNull()?.block == Block.PHOTO_PDF) it.drop(1) else it }
    private val joinAt: Int get() = if (!combine) -1 else steps.indexOfFirst { it.block == Block.PHOTO_PDF }.takeIf { it >= 0 }
        ?: if (start == Kind.PDF) steps.indexOfFirst { it.block != Block.PDF_PAGES }.let { if (it < 0) steps.size else it } else -1

    val shareText: String get() = PREFIX + toJson(forSharing = true).toString()

    companion object {
        const val PREFIX = "tenzy-tool:"

        fun fromJson(o: JSONObject): Chain? = try {
            val arr = o.getJSONArray("steps")
            val steps = (0 until arr.length()).map { i ->
                val s = arr.getJSONObject(i)
                val b = Block.byId(s.getString("block")) ?: return null   // a block this phone doesn't have
                val st = s.optJSONObject("settings")
                val map = HashMap<String, String>()
                st?.keys()?.forEach { k -> map[k] = st.optString(k) }
                // A question this phone doesn't know can't be judged, and running the step anyway isn't what was asked.
                val only = s.optJSONObject("only")?.let { StepRule.fromJson(it) ?: return null }
                Step(b, map, only, s.optBoolean("each"))
            }
            val fin = o.optJSONObject("finish")?.let { f -> Finish(f.optString("kind", "share").takeIf { it in Finish.KINDS } ?: "share", f.optString("to", "")) }
            Chain(o.optString("id", UUID.randomUUID().toString()), o.optString("name", "My tool"), steps, fin, o.optBoolean("combine", false), o.optString("fileName", ""), o.optBoolean("onePage", false),
                o.optJSONObject("schedule")?.let { w ->
                    val a = w.optJSONArray("days")
                    Schedule(w.optInt("hour", 9), w.optInt("minute", 0), if (a == null) emptyList() else (0 until a.length()).map { a.optInt(it) })
                },
                o.optString("auto", "").takeIf { it in AutoRun.ALL } ?: AutoRun.OFF,
                o.optBoolean("collage", false), o.optBoolean("gif", false), o.optBoolean("versus", false), o.optBoolean("flipbook", false),
                o.optJSONObject("ownRun")?.let { OwnRun(it.optBoolean("auto", false)) })
        } catch (_: Exception) { null }

        /** Accepts a copied tool only if it is well formed and its steps fit together. */
        fun imported(text: String): Chain? {
            val t = text.trim()
            if (!t.startsWith(PREFIX)) return null
            val c = try { fromJson(JSONObject(t.removePrefix(PREFIX))) } catch (_: Exception) { null } ?: return null
            if (c.steps.size > 12 || c.problem() != null) return null
            return c.copy(id = UUID.randomUUID().toString(), schedule = null, auto = AutoRun.OFF, ownRun = null)   // a pasted tool never arrives with reminders or auto-offers switched on
        }

        fun blank() = Chain(UUID.randomUUID().toString(), "", emptyList())
    }
}

/**
 * How many of your own tools the free tier keeps. Building and running are always unlimited; Pro lifts the cap on
 * how many you can save. Pure, so it matches iOS and is unit-tested.
 */
object BuilderLimits {
    const val FREE_SAVED = 2
    /** Can a tool be saved, given how many are already kept and whether the person has Pro? */
    fun canSave(savedCount: Int, isPremium: Boolean): Boolean = isPremium || savedCount < FREE_SAVED

    /** The basic steps a free tool may use. Everything else is a Pro step. Matches iOS; unit-tested. */
    val FREE_STEP_IDS: Set<String> = setOf("readText", "cleanText", "translate", "summarize", "pullDetails", "makeQr", "wifiQr", "contactQr", "chatLink", "cleanLinks")
}

/** A Pro step needs the subscription; the basic free steps don't. */
val Block.isProStep: Boolean get() = id !in BuilderLimits.FREE_STEP_IDS
/** The Pro steps in this tool, in order (empty when every step is free). */
val Chain.proSteps: List<Block> get() = steps.map { it.block }.filter { it.isProStep }
/** True when running or saving this tool needs Pro. */
val Chain.needsPro: Boolean get() = proSteps.isNotEmpty()

/** What a shared or picked thing is, from its type: a photo, a video, a recording, a PDF, or (with no file) text. Null for a file no tool takes. */
fun kindOf(mime: String?, hasText: Boolean): Kind? = when {
    mime == null -> if (hasText) Kind.TEXT else null
    mime.startsWith("image/") -> Kind.IMAGE
    mime.startsWith("video/") -> Kind.VIDEO
    mime.startsWith("audio/") -> Kind.AUDIO
    mime == "application/pdf" -> Kind.PDF
    mime.startsWith("text/") && hasText -> Kind.TEXT
    else -> if (hasText) Kind.TEXT else null
}

private val ARCHIVE_MIMES = setOf(
    "application/zip", "application/x-zip-compressed", "application/x-rar-compressed", "application/vnd.rar",
    "application/x-7z-compressed", "application/x-tar", "application/gzip", "application/x-gzip", "application/x-bzip2",
)
private val ARCHIVE_EXTS = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "zipx", "iso")

/** A specific, non-dead-end message when a file can't be opened — a ZIP is a box of files, not a file to
 * work on, so it gets its own helpful next step instead of a vague "no tool for that kind of file". */
fun unsupportedNote(mime: String?, name: String?): String {
    val ext = name?.substringAfterLast('.', "")?.lowercase().orEmpty()
    val isArchive = mime in ARCHIVE_MIMES || ext in ARCHIVE_EXTS
    return if (isArchive) {
        val label = if (ext.isNotEmpty()) ext.uppercase() else "ZIP"
        com.handytools.app.I18n.f("That's a %@ archive — a bundle of other files. Tenzy works on the files inside it, not the box. Open it in the Files app to unzip, then share one of the files from it back here.", label)
    } else "Tenzy has no tool for that kind of file yet."
}

/** What "Share to Tenzy" offers for a shared photo or text: the user's own tools first, then the starters, last-used on top. */
object ChainOffers {
    fun forKind(kind: Kind, mine: List<Chain>, last: String?, text: String? = null): List<Chain> {
        val all = (mine + ChainTemplates.listed).filter {
            (it.steps.isNotEmpty() || it.onlyJoins) && it.start == kind && it.problem(kind) == null &&
                (kind != Kind.TEXT || text == null || fitsText(it, text))
        }.toMutableList()
        val i = all.indexOfFirst { it.id == last }
        if (i > 0) all.add(0, all.removeAt(i))
        return all
    }

    /** A link/phone/page tool fits a piece of text only when that text really has a link, number or URL —
     * so plain prose never offers a tool that would immediately dead-end with "didn't find one". */
    fun fitsText(chain: Chain, text: String): Boolean = if (chain.id == "where-i-am") false else when (chain.steps.firstOrNull()?.block) {
        Block.CONTACT_QR -> false
        Block.CLEAN_LINKS -> TextTidy.cleanLinks(text) != null
        Block.CHAT_LINK -> TextTidy.chatLink(text, TextTidy.callingCode(java.util.Locale.getDefault().country)) != null
        Block.PAGE_TEXT -> TextTidy.pageLink(text) != null
        else -> true
    }
}

object ChainTemplates {
    /** Ready-made tools that repeat a full tool or another ready-made one (the iPhone's 4 Dec audit). They still run (old
     *  links, reminders, tests) but are never listed; the one that does the job better is shown instead. */
    val retired: Set<String> = setOf("portal-photo", "id-copy-watermarked", "scam-check", "chat-scam", "scan-to-pdf", "photo-to-pdf",
        "sign-and-send", "sign-to-english", "shelf-best-deal", "pdf-first-page", "voice-chipmunk", "voice-deep", "voice-helium", "voice-giant",
        "voice-robot", "voice-alien", "voice-monster", "voice-walkie", "voice-cave", "voice-ghost", "voice-autotune", "voice-announcer",
        "voice-radio", "voice-whisper")
    /** What lists show: everything but the retired ones. */
    val listed: List<Chain> by lazy { all.filter { it.id !in retired } }

    val all: List<Chain> = listOf(
        Chain("receipt-to-row", "List what's on a receipt", listOf(Step(Block.READ_TEXT), Step(Block.PULL_RECEIPT))),
        Chain("photo-under-2mb", "Shrink a photo to under 2 MB", listOf(Step(Block.SHRINK, mapOf("mb" to "2")))),
        Chain("safe-to-share", "Make a photo safe to share", listOf(Step(Block.STRIP_LOCATION))),
        Chain("card-to-contact", "Turn a business card into a contact", listOf(Step(Block.READ_TEXT), Step(Block.BUSINESS_CARD))),
        Chain("poster-to-event", "Turn a poster into a calendar event", listOf(Step(Block.READ_TEXT), Step(Block.CALENDAR_EVENT))),
        Chain("whiteboard-to-tasks", "Turn a whiteboard into a task list", listOf(Step(Block.READ_TEXT), Step(Block.ACTION_ITEMS))),
        Chain("hide-sensitive", "Hide faces and writing in a photo", listOf(Step(Block.HIDE_SENSITIVE))),
        Chain("short-summary", "Sum up long text in 3 sentences", listOf(Step(Block.SUMMARIZE, mapOf("sentences" to "3")))),
        Chain("table-to-sheet", "Turn a photo of a table into a spreadsheet", listOf(Step(Block.READ_TEXT), Step(Block.MAKE_TABLE))),
        Chain("links-and-numbers", "Pull out links, emails and phone numbers", listOf(Step(Block.PULL_DETAILS))),
        Chain("tidy-text", "Tidy up pasted text", listOf(Step(Block.CLEAN_TEXT))),
        Chain("scam-check", "Check if a message is a scam", listOf(Step(Block.SCAM_CHECK))),
        Chain("clean-link", "Strip the tracking from a link", listOf(Step(Block.CLEAN_LINKS))),
        Chain("photo-to-pdf", "Turn a photo into a PDF", listOf(Step(Block.PHOTO_PDF))),
        Chain("text-to-qr", "Turn text or a link into a QR code", listOf(Step(Block.MAKE_QR))),
        Chain("scan-to-pdf", "Scan pages into one PDF", listOf(Step(Block.PHOTO_PDF)), combine = true),
        Chain("sign-and-send", "Sign a form and send it", listOf(Step(Block.STAMP, mapOf("marks" to StampPlan.STANDARD)), Step(Block.PHOTO_PDF)),
            finish = Finish("mail", ""), combine = true, fileName = "Signed form {date}"),
        Chain("receipt-run", "Read a receipt into your expenses", listOf(Step(Block.READ_TEXT), Step(Block.EXPENSE_ROW), Step(Block.ADD_TO_LIST, mapOf("list" to TextTidy.DEFAULT_LIST)))),
        Chain("whatsapp-no-save", "WhatsApp a number without saving it", listOf(Step(Block.CHAT_LINK)), finish = Finish("open")),
        Chain("contact-qr", "Share my contact as a QR code", listOf(Step(Block.CONTACT_QR))),
        Chain("video-email", "Shrink a video under 25 MB and email it", listOf(Step(Block.VIDEO_SHRINK, mapOf("mb" to "25"))), finish = Finish("mail", "")),
        Chain("video-chat", "Shrink a video for chat (under 16 MB)", listOf(Step(Block.VIDEO_SHRINK, mapOf("mb" to "16")))),
        Chain("video-still", "Grab a still from a video", listOf(Step(Block.VIDEO_STILL))),
        Chain("video-quiet", "Remove the sound from a video", listOf(Step(Block.VIDEO_MUTE))),
        Chain("return-by", "Turn a receipt into a return-by reminder", listOf(Step(Block.READ_TEXT), Step(Block.RETURN_BY, mapOf("days" to "30")))),
        Chain("wifi-sign", "Turn a Wi-Fi sign into a join code", listOf(Step(Block.READ_TEXT), Step(Block.WIFI_QR))),
        Chain("what-is-this", "Find out what this is", listOf(Step(Block.IDENTIFY))),
        Chain("passport-photo", "Make a passport photo", listOf(Step(Block.PASSPORT_PHOTO, mapOf("country" to "us")))),
        Chain("shelf-best-deal", "Find the best deal on a shelf photo", listOf(Step(Block.READ_TEXT), Step(Block.PRICE_COMPARE))),
        Chain("sticker", "Cut the subject out of a photo", listOf(Step(Block.CUTOUT))),
        Chain("id-both-sides", "Put both sides of an ID on one page", listOf(Step(Block.WATERMARK, mapOf("text" to "For verification only"))), combine = true, onePage = true),
        Chain("share-shield", "Hide, strip and shrink a photo to share", listOf(Step(Block.HIDE_SENSITIVE), Step(Block.STRIP_LOCATION), Step(Block.SHRINK, mapOf("mb" to "2")))),
        Chain("id-copy-watermarked", "Watermark a copy of my ID", listOf(Step(Block.WATERMARK, mapOf("text" to "For verification only")), Step(Block.STRIP_LOCATION))),
        Chain("portal-photo", "Passport photo: 35x45 mm under 50 KB", listOf(Step(Block.RESIZE_PHOTO, mapOf("size" to "413x531")), Step(Block.SHRINK, mapOf("mb" to "0.05")))),
        Chain("memo-to-notes", "Turn a voice memo into written notes", listOf(Step(Block.SPEECH_TEXT), Step(Block.CLEAN_TEXT))),
        Chain("memo-to-tasks", "Turn a meeting recording into tasks", listOf(Step(Block.SPEECH_TEXT), Step(Block.ACTION_ITEMS))),
        Chain("qr-safe", "Check if a QR code is safe", listOf(Step(Block.READ_CODE), Step(Block.SCAM_CHECK))),
        Chain("sign-to-english", "Translate a sign or menu into English", listOf(Step(Block.READ_TEXT), Step(Block.TRANSLATE, mapOf("to" to "en")))),
        Chain("page-to-pdf", "Save a web page as a clean PDF", listOf(Step(Block.PAGE_TEXT), Step(Block.TEXT_PDF))),
        Chain("page-summary", "Sum up a web page in 3 sentences", listOf(Step(Block.PAGE_TEXT), Step(Block.SUMMARIZE, mapOf("sentences" to "3")))),
        Chain("listen-later", "Read it aloud, listen later", listOf(Step(Block.READ_ALOUD))),
        Chain("pdf-email", "Shrink a PDF under 5 MB and email it", listOf(Step(Block.PDF_SHRINK, mapOf("mb" to "5"))), finish = Finish("mail", "")),
        Chain("pdf-join", "Join PDFs into one", listOf(Step(Block.PDF_PAGES, mapOf("pages" to ""))), combine = true),
        Chain("pdf-first-page", "Keep just the first page of a PDF", listOf(Step(Block.PDF_PAGES, mapOf("pages" to "1")))),
        Chain("video-story", "Cut a video's first 30 s, tall for stories", listOf(Step(Block.VIDEO_TRIM, mapOf("side" to "first", "secs" to "30")), Step(Block.VIDEO_VERTICAL))),
        Chain("video-gif", "Turn a video into a GIF", listOf(Step(Block.VIDEO_GIF))),
        Chain("video-words", "Write out what was said in a video", listOf(Step(Block.VIDEO_AUDIO), Step(Block.SPEECH_TEXT))),
        Chain("photo-collage", "Photos into one collage", listOf(Step(Block.STRIP_LOCATION)), collage = true),
        Chain("where-i-am", "Send where I am", listOf(Step(Block.CLEAN_TEXT)), finish = Finish("message", "")),
        Chain("photos-gif", "Turn photos into a GIF", listOf(Step(Block.STRIP_LOCATION)), gif = true),
        Chain("sticker-maker", "Turn a photo into a sticker", listOf(Step(Block.STICKER))),
        Chain("emoji-faces", "Put an emoji over every face", listOf(Step(Block.EMOJI_FACES, mapOf("emoji" to TextTidy.FACE_EMOJIS[0])))),
        Chain("meme", "Make a meme", listOf(Step(Block.MEME, mapOf("top" to "", "bottom" to "")))),
        Chain("emoji-mosaic", "Photo made of emojis", listOf(Step(Block.EMOJI_MOSAIC))),
        Chain("video-boomerang", "Make a boomerang GIF from a video", listOf(Step(Block.VIDEO_LOOP, mapOf("style" to "boomerang")))),
        Chain("video-post", "Post a video to TikTok, Reels or Shorts", listOf(Step(Block.POST_TO, mapOf("platform" to "tiktok")))),
        Chain("video-slowmo", "Slow-motion video", listOf(Step(Block.VIDEO_SPEED, mapOf("speed" to "slow")))),
        Chain("video-fast", "Change video speed", listOf(Step(Block.VIDEO_SPEED, mapOf("speed" to "fast")))),
        Chain("photo-sketch", "Turn a photo into a pencil sketch", listOf(Step(Block.ART_FILTER, mapOf("style" to "sketch")))),
        Chain("photo-comic", "Turn a photo into a comic", listOf(Step(Block.ART_FILTER, mapOf("style" to "comic")))),
        Chain("voice-chipmunk", "Make a recording sound like a chipmunk", listOf(Step(Block.VOICE_CHANGE, mapOf("voice" to "chipmunk")))),
        Chain("voice-deep", "Make a voice sound deep", listOf(Step(Block.VOICE_CHANGE, mapOf("voice" to "deep")))),
        Chain("video-voice", "Give a video a funny voice", listOf(Step(Block.VIDEO_AUDIO), Step(Block.VOICE_CHANGE, mapOf("voice" to "chipmunk")))),
        Chain("before-after", "Make a before-and-after reveal", listOf(Step(Block.STRIP_LOCATION)), versus = true),
        // Ported from the iPhone (14 Dec): the same ids, names, steps and finishes.
        Chain("photos-flipbook", "Turn photos into a flipbook", listOf(Step(Block.STRIP_LOCATION)), flipbook = true),
        Chain("video-celebrate", "Decorate a video for a celebration", listOf(Step(Block.VIDEO_CELEBRATE, mapOf("theme" to "", "text" to "")))),
        Chain("voice-helium", "Make a voice sound like helium", listOf(Step(Block.VOICE_CHANGE, mapOf("voice" to "helium")))),
        Chain("voice-giant", "Make a voice sound like a giant", listOf(Step(Block.VOICE_CHANGE, mapOf("voice" to "giant")))),
        Chain("voice-robot", "Make a voice sound like a robot", listOf(Step(Block.VOICE_CHANGE, mapOf("voice" to "robot")))),
        Chain("voice-alien", "Make a voice sound like an alien", listOf(Step(Block.VOICE_CHANGE, mapOf("voice" to "alien")))),
        Chain("voice-monster", "Make a voice sound like a monster", listOf(Step(Block.VOICE_CHANGE, mapOf("voice" to "monster")))),
        Chain("voice-walkie", "Make a voice sound like a walkie-talkie", listOf(Step(Block.VOICE_CHANGE, mapOf("voice" to "walkie")))),
        Chain("voice-cave", "Make a voice echo like in a cave", listOf(Step(Block.VOICE_CHANGE, mapOf("voice" to "cave")))),
        Chain("voice-ghost", "Make a voice sound like a ghost", listOf(Step(Block.VOICE_CHANGE, mapOf("voice" to "ghost")))),
        Chain("voice-autotune", "Make a voice sing in tune", listOf(Step(Block.VOICE_CHANGE, mapOf("voice" to "autotune")))),
        Chain("voice-announcer", "Make a voice sound like an announcer", listOf(Step(Block.VOICE_CHANGE, mapOf("voice" to "announcer")))),
        Chain("voice-radio", "Make a voice sound like an old radio", listOf(Step(Block.VOICE_CHANGE, mapOf("voice" to "radio")))),
        Chain("voice-whisper", "Turn a voice into a whisper", listOf(Step(Block.VOICE_CHANGE, mapOf("voice" to "whisper")))),
        // Start-to-finish jobs: several steps that together finish a real task, named as what you'd ask for.
        Chain("photo-sell", "Get a product photo ready to sell online", listOf(Step(Block.CUTOUT), Step(Block.ENHANCE), Step(Block.RESIZE_PHOTO, mapOf("size" to "1080x1080")), Step(Block.STRIP_LOCATION))),
        Chain("letter-listen", "Read a foreign letter out loud in English", listOf(Step(Block.READ_TEXT), Step(Block.TRANSLATE, mapOf("to" to "en")), Step(Block.READ_ALOUD))),
        Chain("lecture-summary", "Sum up a lecture recording in 5 sentences", listOf(Step(Block.SPEECH_TEXT), Step(Block.SUMMARIZE, mapOf("sentences" to "5")))),
        Chain("meeting-email", "Turn a meeting into tasks and email them", listOf(Step(Block.SPEECH_TEXT), Step(Block.ACTION_ITEMS)), finish = Finish("mail", "")),
        Chain("voice-spanish", "Turn a voice memo into Spanish speech", listOf(Step(Block.SPEECH_TEXT), Step(Block.TRANSLATE, mapOf("to" to "es")), Step(Block.READ_ALOUD))),
        Chain("form-portal", "Sign a form and make it a PDF under 1 MB", listOf(Step(Block.STAMP, mapOf("marks" to StampPlan.STANDARD)), Step(Block.PHOTO_PDF), Step(Block.PDF_SHRINK, mapOf("mb" to "1"))), combine = true),
        Chain("doc-portal", "Scan a document to a PDF under 1 MB", listOf(Step(Block.PHOTO_PDF), Step(Block.PDF_SHRINK, mapOf("mb" to "1"))), combine = true),
        Chain("id-portal", "Watermark my ID and shrink it for upload", listOf(Step(Block.WATERMARK, mapOf("text" to "For verification only", "flatten" to "yes")), Step(Block.STRIP_LOCATION), Step(Block.SHRINK, mapOf("mb" to "0.5")))),
        Chain("reel-captions", "Make a captioned tall clip for Reels", listOf(Step(Block.VIDEO_TRIM, mapOf("side" to "first", "secs" to "60")), Step(Block.VIDEO_VERTICAL), Step(Block.VIDEO_CAPTIONS))),
        Chain("video-minute-email", "Email the first minute of a video", listOf(Step(Block.VIDEO_TRIM, mapOf("side" to "first", "secs" to "60")), Step(Block.VIDEO_SHRINK, mapOf("mb" to "25"))), finish = Finish("mail", "")),
        Chain("pdf-summary", "Sum up a PDF in 5 sentences", listOf(Step(Block.PDF_TEXT), Step(Block.SUMMARIZE, mapOf("sentences" to "5")))),
        Chain("pdf-english", "Translate a PDF into English", listOf(Step(Block.PDF_TEXT), Step(Block.TRANSLATE, mapOf("to" to "en")))),
        Chain("pdf-listen", "Listen to a PDF read aloud", listOf(Step(Block.PDF_TEXT), Step(Block.READ_ALOUD))),
        Chain("page-listen", "Hear a web page in English", listOf(Step(Block.PAGE_TEXT), Step(Block.TRANSLATE, mapOf("to" to "en")), Step(Block.READ_ALOUD))),
        Chain("whiteboard-email", "Email the tasks on a whiteboard", listOf(Step(Block.READ_TEXT), Step(Block.ACTION_ITEMS)), finish = Finish("mail", "")),
        Chain("photo-words", "Copy the words from a photo", listOf(Step(Block.READ_TEXT))),
        Chain("photo-listen", "Hear the words in a photo", listOf(Step(Block.READ_TEXT), Step(Block.READ_ALOUD))),
        Chain("chat-scam", "Check a screenshot of a chat for scams", listOf(Step(Block.READ_TEXT), Step(Block.SCAM_CHECK))),
        Chain("rewrite-clear", "Tidy and rewrite a message more clearly", listOf(Step(Block.CLEAN_TEXT), Step(Block.REWRITE))),
        Chain("signature-contact", "Turn an email signature into a contact", listOf(Step(Block.CLEAN_TEXT), Step(Block.BUSINESS_CARD))),
    )
}

/** "Describe it": a sentence in, a list of existing blocks out, checked before anyone sees it. */
object ChainPlanner {
    /** The tool a sentence asks for, whatever its spelling. Null when it names nothing Tenzy works with. */
    fun plan(ask: String): Chain? = guess(ask)?.first

    /**
     * The tool for a sentence, and whether the sentence said enough to be sure of it. When it is not sure, the tool
     * is the closest sensible one: a starter that shares a word with the request, or the most useful tool for the
     * kind of thing mentioned.
     */
    fun guess(ask: String): Pair<Chain, Boolean>? {
        val clean = PlannerWords.tidy(ask)
        fun named(c: Chain) = c.copy(name = toolName(ask, c))
        RuleReader.condition(clean)?.let { said ->
            val g = guess(said.rest) ?: return@let
            // Only what the rest surely asks for counts: "email it" alone is guessed into a tool of its own.
            val job = said.without.replace(Regex("""\b(?:and|then|please|(?:e-?mail|text|message|send|share|whatsapp) (?:it|them|this)(?: to \w+)?)\b"""), " ")
            val other = if (job.any { it.isLetter() }) guess(said.without)?.takeIf { it.second }?.first else null
            RuleReader.put(said.rule, g.first, other, number(" ${said.rest} ", "mb", "megabyte", "kb") != null)?.let { return named(it) to g.second }
        }
        RuleReader.everyPage.find(clean)?.let { m ->
            val photo = clean.replaceRange(m.range, " ").replace(Regex("""\bpdfs?\b"""), "photo")
            plainGuess(if ("photo" in photo) photo else "$photo photo")?.takeIf { it.first.start == Kind.IMAGE }?.let { g -> RuleReader.onPages(g.first)?.let { return named(it) to g.second } }
        }
        RuleReader.everyLine.find(clean)?.let { m -> plainGuess(clean.replaceRange(m.range, " text "))?.let { g -> RuleReader.onLines(g.first)?.let { return named(it) to g.second } } }
        return plainGuess(ask)
    }

    /** What "Describe it" answers: a tool to build ([chain]), what it can't do of what was asked ([cannot]), or the tool of Tenzy's own that does this ([tool]). */
    class Answer(val chain: Chain?, val sure: Boolean, val cannot: List<String> = emptyList(), val tool: PlanCheck.BuiltIn? = null, /** The tool of Tenzy's own that does the missing part. */ val elsewhere: PlanCheck.BuiltIn? = null, /** A locked PDF's password is asked for when the tool runs, and the new copy opens without one. */ val unlocks: Boolean = false)

    /** Every job the sentence names is in the tool, or said to be missing. A tool is only called what was asked when it does it. */
    fun answer(ask: String): Answer {
        val whole = ask.trim(); if (whole.isEmpty()) return Answer(null, false)
        // Which way round each job goes is settled first: "take the password off" must never reach a rule as "password".
        val heard = PlanSaid.hear(PlannerWords.tidy(PlanReader.english(whole)), whole)
        val turned = heard.missing.isNotEmpty() || heard.rest != PlannerWords.tidy(PlanReader.english(whole)).trim().trim(',', ';', '.').trim()
        val text = if (turned) heard.rest else whole
        if (heard.missing.isNotEmpty()) {
            val left = PlanReader.read(heard.rest).jobs.map { it.block }
            // That is all that was asked, or all but the cutting out that the tool does by itself.
            if (left.isEmpty() && !PlanSaid.asks(heard.rest) || heard.route in listOf("videofx", "scenes", "media") && left.all { it == Block.CUTOUT })
                return heard.route?.let { Answer(null, true, tool = PlanCheck.BuiltIn(it)) } ?: Answer(null, false, heard.missing)
        }
        PlanCheck.builtIn(text)?.let { tool ->
            // One tool for one part, steps for the others ("make my recording louder and turn it into text"): the steps are built and the tool is named.
            val (own, rest) = PlanSaid.apart(text, tool)
            if (own.isNotEmpty() && rest.isNotEmpty()) answer(rest).let { a -> if (a.chain != null) return Answer(a.chain.copy(name = withEnding(autoName(a.chain), a.chain.finish)), a.sure, (heard.missing + own.map { "“$it”" } + a.cannot).distinct(), elsewhere = tool) }
        }
        PlanCheck.builtIn(text)?.let { return if (heard.missing.isEmpty()) PlanSaid.second(text, it).let { o -> Answer(null, true, o.first, it, o.second) } else heard.route?.let { r -> Answer(null, true, listOf("“$text”"), PlanCheck.BuiltIn(r), it) } ?: Answer(null, false, heard.missing + "the rest is a job for one tool: ask for it by itself") }
        var plain = text; var s = " " + PlannerWords.tidy(PlanReader.english(text)) + " "; val extra = ArrayList(heard.missing)
        // Something no step does, beside something they do: the rest is built, and this is named.
        if (PlanComplete.hopeless(s)) {
            val rest = PlanComplete.without(s)
            if (!PlanSaid.asks(rest)) return Answer(null, false, extra + PlanComplete.beyond(s))
            extra += PlanComplete.beyond(s).filter { it !in PlanComplete.beyond(rest) }; plain = rest.trim(); s = rest
        }
        val (c, sure) = guess(plain) ?: return Answer(null, false, extra + PlanComplete.beyond(s))
        if (c.steps.any { it.only != null || it.each }) return Answer(c, sure, extra)
        // Pages, but not which: they're picked by eye on the page made for it. The step would keep them all.
        if (c.steps.any { it.block == Block.PDF_PAGES && it.settings["pages"].isNullOrBlank() } && !c.combine) return Answer(null, true, extra, PlanCheck.BuiltIn("pdfpages"))
        val done = PlanComplete.finish(c, plain).let { d ->
            // The bar: every step asked for by a word, and the thing named is the thing it starts from.
            PlanProof.settle(s, d.chain)?.let { PlanComplete.Done(PlanProof.counted(s, PlanProof.covering(s, it)), d.cannot) } ?: return Answer(null, false, extra + d.cannot.ifEmpty { listOf("“${whole.take(80)}”") }) }
        // Only a kind of thing was recognised ("a photo"), and the rest is beyond any step: nothing is built, and why is said.
        if (!sure && PlanComplete.beyond(s).isNotEmpty()) return Answer(null, false, extra + done.cannot)
        val clean = s.trim()
        // Every tool that starts from a PDF opens a locked one with its password first, so the password coming off needs no step.
        val unlocks = heard.route == "pdfprotect" && done.chain.start == Kind.PDF; if (unlocks) extra -= "taking a password off a PDF"
        if (PlanSaid.leftOver(clean, done.chain, whole).let { it.size == 1 && done.chain.steps.size == 1 && done.chain.steps[0].block in listOf(Block.SPEECH_TEXT, Block.VIDEO_SHRINK) && it[0].length >= minOf(clean.length, 60) }) return Answer(null, false, listOf("“$whole”"))
        // The nearest tool to an order nobody understood is a wrong tool: what was asked is said back instead.
        if (!sure && PlanReader.read(clean).jobs.isEmpty() && (PlanSaid.orders(clean) || whole.any { it.code > 0x24F && it.isLetter() })) return Answer(null, false, (extra + done.cannot).ifEmpty { listOf("“${whole.take(80)}”") })
        // One order, and the plan misses the word that carries it ("make the text in my photo sharper" isn't reading it).
        if (PlanSaid.single(clean) && (PlanProof.undone(clean, done.chain) || PlanProof.missed(clean, done.chain))) return Answer(null, false, (extra + done.cannot).ifEmpty { listOf("“${whole.take(80)}”") })
        // Several photos into one PDF is one file, however the plan was reached.
        val together = if (done.chain.steps.any { it.block == Block.PHOTO_PDF } && Regex("""\b(?:one|single|same|a single) pdf\b|\binto one\b""").containsMatchIn(clean)) done.chain.copy(combine = true) else done.chain
        val said = (extra + done.cannot + PlanProof.extras(clean, done.chain) + PlanSaid.dropped(clean, done.chain) + PlanSaid.leftOver(clean, done.chain, if (turned || plain != text) clean else whole)).distinct()
        val cannot = said + if (!sure && said.isEmpty()) listOf("exactly what you described (this is the closest)") else emptyList()
        // Always named for what it does: named with the person's own words, a wrong tool looked like the right one.
        val name = autoName(done.chain)
        return Answer(together.copy(name = withEnding(name, done.chain.finish)), sure, cannot, elsewhere = heard.route?.let { PlanCheck.BuiltIn(it) }.takeIf { !unlocks }, unlocks = unlocks)
    }

    /** A name that leaves out the sending isn't what was asked: "Write out what is said, then email it". */
    private fun withEnding(name: String, f: Finish?): String = when {
        f?.kind == "mail" && !Regex("(?i)mail").containsMatchIn(name) -> com.handytools.app.I18n.f("%@, then email it", name)
        f?.kind == "message" && !Regex("(?i)message|text|whatsapp|send").containsMatchIn(name) -> com.handytools.app.I18n.f("%@, then message it", name)
        else -> name
    }

    /** The tool for a sentence with no conditions in it. */
    private fun plainGuess(ask: String): Pair<Chain, Boolean>? {
        val clean = PlannerWords.tidy(PlanReader.english(ask))
        val first = firstGuess(ask, clean)
        // Every job the words name, not only the first one a rule knows. The first plan stays when it does them all.
        val read = PlanReader.read(clean); val outside = PlanReader.outside(clean)
        val steps = PlanReader.steps(read) ?: return if (outside) null else first
        if (outside && !read.said) return null
        // A voice, a celebration, a post or a meme named outright: the reader below knows only the everyday jobs.
        // Getting ready to post is a step for videos: a photo is changed first, then shared from its own page.
        val photoFirst = first?.first?.steps?.singleOrNull()?.block == Block.POST_TO && steps[0].block.takes == Kind.IMAGE && !Regex("""\b(?:videos?|clips?|movies?)\b""").containsMatchIn(clean)
        if (!photoFirst && first?.second == true && first.first.steps.any { it.block in setOf(Block.VOICE_CHANGE, Block.VIDEO_CELEBRATE, Block.POST_TO, Block.MEME, Block.EMOJI_MOSAIC) }) return first
        if (first != null && (first.first.start == steps[0].block.takes || !read.said) && first.first.steps.map { it.block }.containsAll(steps.map { it.block }) &&
            // A starter that was only the nearest one may do more than was said ("read this letter out loud" isn't a translation).
            (first.second && (!read.said || first.first.steps.none { it.block == Block.TRANSLATE } || steps.any { it.block == Block.TRANSLATE }) || !read.said || first.first.steps.map { it.block }.toSet() == steps.map { it.block }.toSet())) return first.first to (first.second || first.first.steps.map { it.block }.toSet() == steps.map { it.block }.toSet())
        var c = Chain(UUID.randomUUID().toString(), "", steps.take(8)); if (c.problem() != null) return first
        val many = Regex("""\b(?:photos|pictures|images|receipts|pages|screenshots|scans|these|all|one pdf|single pdf|several|estas|estos|essas|esses|ces|diese|diesen|queste|questi|mis|mes|meine|minhas)\b""").containsMatchIn(clean)
        c = c.copy(finish = PlanReader.ending(clean), schedule = timing(clean),
            combine = steps.any { it.block == Block.PHOTO_PDF || it.block == Block.PDF_PAGES } && (steps.any { it.block == Block.PDF_PAGES && it.settings["pages"] == "" } && Regex("""\b(?:merg\w*|join\w*|combin\w*|together|into one|one pdf|single pdf)\b""").containsMatchIn(clean) || first?.first?.combine == true || (many && steps.any { it.block == Block.PHOTO_PDF })))
        return c.copy(name = toolName(ask, c)) to true
    }

    /** "Every evening" (7 PM), "every morning" (8), "daily at 6 pm", "on weekdays": the reminder to run it, set to what was said. */
    fun timing(clean: String): Schedule? {
        val s = " " + clean.lowercase() + " "; fun has(vararg w: String) = w.any { it in s }
        var hour: Int? = when {
            has("every evening", "each evening", "evenings", "end of the day", "end of day", "end of each day") -> 19
            has("every night", "each night", "nightly", "before bed") -> 21
            has("every morning", "each morning", "mornings") -> 8
            has("every afternoon", "each afternoon", "afternoons") -> 14
            has("every day", "each day", " daily ", "everyday", "once a day") -> 9
            else -> null
        }
        val names = listOf("sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday")
        val days = when { has("weekday", "workday", "work day") -> listOf(2, 3, 4, 5, 6); has("weekend") -> listOf(1, 7)
            else -> names.indices.filter { has("every ${names[it]}", "on ${names[it]}s", "${names[it]}s ") }.map { it + 1 } }
        var minute = 0
        if (hour != null || days.isNotEmpty()) Regex("""\bat (\d{1,2})(?::(\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?""").find(s)?.let { m ->
            var h = m.groupValues[1].toInt(); val half = m.groupValues[3]
            if (half.startsWith("p") && h < 12) h += 12 else if (half.startsWith("a") && h == 12) h = 0 else if (half.isEmpty() && h < 7 && (hour ?: 0) >= 12) h += 12
            if (h in 0..23) { hour = h; minute = (m.groupValues[2].toIntOrNull() ?: 0).coerceIn(0, 59) }
        }
        val at = hour ?: if (days.isEmpty()) return null else 9
        return Schedule(at, minute, days)
    }

    /** The rules' own answer: the first job they recognise. */
    private fun firstGuess(ask: String, clean: String): Pair<Chain, Boolean>? {
        val ruled = rules(clean)
        var c = ruled ?: fallback(clean) ?: return null
        val sure = ruled != null
        if (c.finish == null) c = c.copy(finish = ending(clean))
        if (c.schedule == null) c = c.copy(schedule = timing(clean))
        // A short request is its own best name; a long one gets a name from what the tool does. A starter keeps its name.
        if (sure || c.name.isEmpty()) c = c.copy(name = toolName(ask, c))
        return c to sure
    }

    /** "…and email it" / "…then text it": how the tool should end, when the sentence says. Null leaves it at Save or share. */
    /** PNG or JPG: what it should become, not what it is ("turn a png into a jpg"). */
    fun format(s: String): String = Regex("""\b(?:in ?to|to|as|into|in) (?:an? )?(?:\w+ )?(png|jpe?g)s?\b""").findAll(s).lastOrNull()?.let { if (it.groupValues[1] == "png") "PNG" else "JPG" } ?: if (s.contains("png") && !s.contains("jpg") && !s.contains("jpeg")) "PNG" else "JPG"

    fun ending(clean: String): Finish? {
        PlanReader.ending(clean)?.let { return it }
        val s = " $clean "
        fun has(vararg w: String) = w.any { s.contains(it) }
        if (has("text it", "message it", "imessage", " sms", "by text", "as a message", "send a message")) return Finish("message", "")
        return null
    }

    /** When no rule fits. Null only when the request names nothing Tenzy works with. */
    fun fallback(clean: String): Chain? {
        val s = " $clean "
        fun has(vararg w: String) = w.any { s.contains(it) }
        val words = PlannerWords.words(clean).filter { it.length >= 4 && it !in PlannerWords.PLAIN }
        var best: Chain? = null; var bestScore = 0
        for (t in ChainTemplates.all) {
            val name = PlannerWords.words(t.name.lowercase())
            val score = words.count { w -> name.any { n -> n == w || (n.length >= 5 && w.length >= 5 && PlannerWords.distance(n, w, 1) <= 1) } }
            if (score > bestScore) { best = t; bestScore = score }
        }
        best?.let { return it.copy(id = UUID.randomUUID().toString()) }
        val steps = when {
            has("photo", "picture", "image", "screenshot", "selfie") -> listOf(Step(Block.STRIP_LOCATION), Step(Block.SHRINK, mapOf("mb" to "2")))
            has("http", "www.", "link", " url") -> listOf(Step(Block.CLEAN_LINKS))
            has("text", "notes", "words", "message", "paragraph", "essay", "letter") -> listOf(Step(Block.CLEAN_TEXT))
            else -> return null
        }
        return Chain(UUID.randomUUID().toString(), "", steps)
    }

    /** A short name for a tool nobody has named: a starter's name when the steps are a starter's, otherwise the steps themselves. */
    fun autoName(chain: Chain): String {
        val blocks = chain.steps.map { it.block }
        if (blocks.isEmpty()) return "My tool"
        // A step with "only if" or on every page isn't what the ready-made tool of the same steps does, so it's named for itself.
        if (chain.steps.any { it.only != null || it.each }) return chain.steps[0].title + (if (blocks.size > 1) " + ${blocks.size - 1} more" else "")
        // A ready-made tool's name only when the settings say the same too: "…into English" must never sit on a tool set to Spanish.
        val alike = ChainTemplates.all.filter { t -> t.steps.map { it.block } == blocks && t.collage == chain.collage && t.gif == chain.gif && t.versus == chain.versus && t.flipbook == chain.flipbook && t.onePage == chain.onePage &&
            // "Shrink a PDF and email it" isn't the name of one that is only shrunk.
            (t.finish?.kind == chain.finish?.kind || t.finish == null || !Regex("(?i)mail|send|text|message").containsMatchIn(t.name)) }
        fun differ(t: Chain) = t.steps.zip(chain.steps).flatMap { (a, b) -> a.settings.keys.filter { k -> b.settings[k] != null && b.settings[k] != a.settings[k] } }
        alike.firstOrNull { t -> differ(t).isEmpty() && t.steps.zip(chain.steps).all { (a, b) -> a.block != Block.HIDE_SENSITIVE || a.covers == b.covers } }?.let { return it.name }
        fun language(c: Chain) = c.steps.firstNotNullOfOrNull { it.settings["to"] }?.let { java.util.Locale.forLanguageTag(it).getDisplayLanguage(java.util.Locale.ENGLISH) }.orEmpty()
        alike.firstOrNull { t -> differ(t) == listOf("to") && language(t).isNotEmpty() && t.name.contains(language(t)) && language(chain).isNotEmpty() }
            ?.let { return it.name.replace(language(it), language(chain)) }
        fun title(i: Int): String = when {
            blocks[i] == Block.ART_FILTER -> when (chain.steps[i].settings["style"]) { "noir" -> com.handytools.app.I18n.t("Black and white photo"); "comic" -> com.handytools.app.I18n.t("Photo as a comic"); "pop" -> com.handytools.app.I18n.t("Pop art photo"); "sketch" -> com.handytools.app.I18n.t("Pencil sketch of a photo"); "film" -> com.handytools.app.I18n.t("Photo with an old film look"); "oil" -> com.handytools.app.I18n.t("Photo as an oil painting"); "watercolor" -> com.handytools.app.I18n.t("Photo as a watercolor"); else -> blocks[i].title }
            blocks[i] == Block.PDF_PAGES && chain.combine && chain.steps[i].settings["pages"].isNullOrEmpty() -> "Join PDFs"
            blocks[i] == Block.VIDEO_SPEED -> if (TextTidy.speedRate(chain.steps[i].settings["speed"]) < 1) com.handytools.app.I18n.t("Slow it down") else com.handytools.app.I18n.t("Speed it up")
            // Two tools for two sizes, languages or lengths are told apart by name.
            blocks[i] == Block.SHRINK -> com.handytools.app.I18n.f("Shrink to %@", TextTidy.limitLabel(chain.steps[i].settings["mb"]?.toDoubleOrNull() ?: 2.0))
            blocks[i] == Block.VIDEO_SHRINK -> com.handytools.app.I18n.f("Shrink a video to %@", TextTidy.limitLabel(TextTidy.videoLimit(chain.steps[i].settings["mb"])))
            blocks[i] == Block.PDF_SHRINK -> com.handytools.app.I18n.f("Shrink a PDF to %@", TextTidy.limitLabel(TextTidy.pdfLimit(chain.steps[i].settings["mb"])))
            blocks[i] == Block.TRANSLATE -> com.handytools.app.I18n.f("Translate into %@", TextTidy.languageShown(chain.steps[i].settings["to"]))
            blocks[i] == Block.PDF_PAGES && !chain.steps[i].settings["pages"].isNullOrBlank() -> com.handytools.app.I18n.f("Keep pages %@", chain.steps[i].settings["pages"])
            blocks[i] == Block.VIDEO_TRIM -> com.handytools.app.I18n.f(if (chain.steps[i].settings["side"] == "last") "Keep the last %@ seconds" else "Keep the first %@ seconds", chain.steps[i].settings["secs"] ?: "30")
            blocks[i] == Block.WATERMARK && !chain.steps[i].settings["text"].isNullOrBlank() -> "Write “" + chain.steps[i].settings["text"]!!.take(20) + "” on it"
            else -> chain.steps[i].plain
        }
        return when (blocks.size) { 1 -> title(0); 2 -> title(0) + " + " + title(1); else -> blocks.indices.joinToString(" + ") { title(it) }.takeIf { it.length <= 48 } ?: (title(0) + " + ${blocks.size - 1} more") }
    }
    /** [autoName] with how it ends. */
    fun named(c: Chain): String = withEnding(autoName(c), c.finish)
    /** Everything a tool does, in order, from its steps: "Hide faces, then Shrink to size, then Open email". */
    fun does(c: Chain): String { val t = com.handytools.app.I18n.t("then"); return (c.steps.map { it.title } + listOfNotNull(c.finish?.takeIf { it.kind != "share" }?.let { com.handytools.app.I18n.t(it.label) })).joinToString(", $t ") }
    /** The name "Describe it" gives a tool: the request itself when it is short enough to read as a name, otherwise [autoName]. */
    fun toolName(ask: String, chain: Chain): String {
        val t = ask.trim().replace("\n", " ")
        return if (t.isEmpty() || t.length > 28 || ' ' !in t) autoName(chain) else t.take(1).uppercase() + t.drop(1)
    }
    /** What a tool is saved as: the name typed, or [autoName] when it was left empty or as "My tool". */
    fun savedName(chain: Chain): String = chain.name.trim().let { if (it.isEmpty() || it == "My tool") autoName(chain) else it }

    /** The rules themselves, read from a sentence whose spelling has already been tidied. */
    fun rules(ask: String): Chain? {
        val s = " " + ask.lowercase() + " "
        fun has(vararg w: String) = w.any { s.contains(it) }
        val name = ask.trim().replace("\n", " ").replaceFirstChar { it.uppercase() }.let { if (it.length > 34) it.take(32) + "…" else it }
        fun made(steps: List<Step>, combine: Boolean = false): Chain? =
            Chain(UUID.randomUUID().toString(), name, steps.take(8), combine = combine).takeIf { steps.isNotEmpty() && it.problem() == null }

        // Just for fun. These requests name exactly what they want, so they are read before anything else.
        val film = has("video", " clip", "movie", "footage", "live photo")
        if (Regex("""\b(?:both|two|2) sides\b.{0,50}\b(?:one|same|single|a) (?:page|sheet)\b|\b(?:one|same|single) (?:page|sheet)\b.{0,50}\b(?:both|two) sides\b""").containsMatchIn(s)) ChainTemplates.all.firstOrNull { it.id == "id-both-sides" }?.let { return it.copy(id = UUID.randomUUID().toString()) }
        if (has("boomerang")) return made(listOf(Step(Block.VIDEO_LOOP, mapOf("style" to "boomerang"))))
        // "Post on TikTok", "make it a reel", "upload to YouTube Shorts": made ready for that platform, then the app opens.
        postPlatform(s)?.let { platform ->
            if (!has(" qr", " link", " code", "thumbnail", " still ") && !has(" photo", " pic", "picture", "image", "selfie", "screenshot") &&
                (film || has("post", "upload", "publish", "share", " put ", " for ", " on ", " to ", " make it", "ready"))) return made(listOf(Step(Block.POST_TO, mapOf("platform" to platform))))
        }
        // "Christmas video", "add fireworks to my clip", "Diwali greeting video": decorate it for that celebration.
        if (film && (has("celebrat", "festival", "decorat", "greeting", "fireworks", "confetti", "snow", "festive", "holiday") || com.handytools.app.tools.studio.CelebrateThemes.match(s) != null)) {
            val t = com.handytools.app.tools.studio.CelebrateThemes.match(s)
            return made(listOf(Step(Block.VIDEO_CELEBRATE, mapOf("theme" to (t?.id ?: ""), "text" to ""))))
        }
        if (has("reverse", "backwards", "backward") && (film || has(" gif"))) return made(listOf(Step(Block.VIDEO_LOOP, mapOf("style" to "reverse"))))
        if (has("slow mo", "slow-mo", "slowmo", "slow motion", "slow it down", "slow down", "half speed")) return made(listOf(Step(Block.VIDEO_SPEED, mapOf("speed" to "slow"))))
        if (has("speed up", "speed it up", "sped up", "timelapse", "time lapse", "time-lapse", "fast forward", "double speed", " 2x", " 4x") || (film && has("faster"))) {
            return made(listOf(Step(Block.VIDEO_SPEED, mapOf("speed" to if (has(" 4x", "four times", "timelapse", "time lapse", "time-lapse")) "faster" else "fast"))))
        }
        if (Regex("""\b(?:merg\w*|join\w*|combin\w*)\b.*\binto (?:one|a single|1) (?:file|document)\b""").containsMatchIn(s) && !has("photo", "picture", "video", "clip", "recording", "voice", "song", "scan", "screenshot", "image")) return ChainTemplates.all.first { it.id == "pdf-join" }.copy(id = UUID.randomUUID().toString())
        if (Regex("""\bfront and back\b.{0,40}\b(?:one|a single|same) (?:picture|photo|image)\b""").containsMatchIn(s)) return made(listOf(Step(Block.STRIP_LOCATION)))?.copy(collage = true)
        if (has("photo", "picture", "image") && Regex("""\b(?:ebay|etsy|vinted|marketplace|craigslist|gumtree|to sell|for sale|online shop)\b""").containsMatchIn(s)) ChainTemplates.all.firstOrNull { it.id == "photo-sell" }?.let { return it.copy(id = UUID.randomUUID().toString()) }
        if (has("collage") || Regex("""\b(?:in|into|as) (?:a |one )?(?:\w+ )?grid\b|\bside by side\b(?!.*(?:before|after))""").containsMatchIn(s)) return made(listOf(Step(Block.STRIP_LOCATION)))?.let { m -> m.copy(collage = true, steps = (if (Regex("""\b(?:blur|hide|cover)\b.{0,20}\bfaces?\b""").containsMatchIn(s)) listOf(Step(Block.HIDE_SENSITIVE, mapOf("what" to "faces"))) else emptyList()) + m.steps) }
        if (has("meme")) return made(listOf(Step(Block.MEME, mapOf("top" to "", "bottom" to ""))))
        if (has("sticker")) return made(listOf(Step(Block.STICKER)))
        if (has("mosaic") || (has("emoji") && has("made of", "out of", "made from", "rebuild", " art "))) return made(listOf(Step(Block.EMOJI_MOSAIC)))
        if (has("emoji", "smiley")) return made(listOf(Step(Block.EMOJI_FACES, mapOf("emoji" to TextTidy.FACE_EMOJIS[0]))))
        if (has("before and after", "before/after", "before after", "side by side")) return made(listOf(Step(Block.STRIP_LOCATION)))?.copy(versus = true)
        // The iPhone's voice words, in the same order: the first voice named wins; a plain "funny voice" is the chipmunk.
        val voiceWords = listOf(
            "autotune" to listOf("auto-tune", "autotune", "auto tune", "sing in tune", "singing voice", "make me sing", "make it sing"),
            "announcer" to listOf("announcer", "stadium", "commentator", "ringmaster", "boxing ring"),
            "radio" to listOf("old radio", "vintage radio", "1940s", "old-time radio", "wireless set"),
            "whisper" to listOf("whisper"),
            "robot" to listOf("robot"), "alien" to listOf("alien"), "monster" to listOf("monster"), "giant" to listOf("giant"),
            "walkie" to listOf("walkie", "radio voice"), "ghost" to listOf("ghost", "spooky"), "cave" to listOf("cave", "echo voice"),
            "baby" to listOf("baby voice", "like a baby"), "oldman" to listOf("old man voice", "like an old man", "grandpa voice"),
            "underwater" to listOf("underwater"), "megaphone" to listOf("megaphone", "loudspeaker"), "villain" to listOf("villain", "evil voice"),
            "deep" to listOf("deep voice", "low voice"), "helium" to listOf("helium", "high voice", "squeaky"), "chipmunk" to listOf("chipmunk"),
        )
        val voice = voiceWords.firstOrNull { (_, w) -> has(*w.toTypedArray()) }?.first
            ?: if (has("voice changer", "funny voice", "change my voice", "change the voice")) "chipmunk" else null
        if (voice != null) {
            return made((if (film) listOf(Step(Block.VIDEO_AUDIO)) else emptyList()) + Step(Block.VOICE_CHANGE, mapOf("voice" to voice)))
        }
        if (has("sketch", "pencil", "drawing", "cartoon", "comic", "pop art", "black and white", "noir")) {
            val style = if (has("cartoon", "comic")) "comic" else if (has("pop art")) "pop" else if (has("black and white", "noir")) "noir" else "sketch"
            return made(listOf(Step(Block.ART_FILTER, mapOf("style" to style))))
        }
        if (has(" gif", "slideshow", "slide show") && !has("video", " clip", "movie", "footage")) {
            // A Live Photo carries a short video; several photos play one after another.
            if (has("live photo")) return made(listOf(Step(Block.VIDEO_GIF)))
            return made(listOf(Step(Block.STRIP_LOCATION)))?.copy(gif = true)
        }

        // A recording: write out what was said, then whatever else was asked for.
        if (has("voice memo", "recording", "transcribe", "transcript", "what was said", "speech to text", "audio to text")) {
            val a = ArrayList<Step>()
            if (has("video", " clip", "movie", "footage")) a.add(Step(Block.VIDEO_AUDIO))
            a.add(Step(Block.SPEECH_TEXT))
            if (has("task", "to-do", "todo", "action item")) a.add(Step(Block.ACTION_ITEMS))
            else if (has("summar", "key points", "gist")) a.add(Step(Block.SUMMARIZE, mapOf("sentences" to "3")))
            return made(a)
        }

        // Video jobs come first: a video takes its own steps, never the photo ones.
        if (has("video", " clip", "movie", "footage")) {
            val v = ArrayList<Step>()
            when {
                has("caption", "subtitle") -> v.add(Step(Block.VIDEO_CAPTIONS))
                has(" gif") -> v.add(Step(Block.VIDEO_GIF))
                has("still", "frame", "thumbnail") -> v.add(Step(Block.VIDEO_STILL))
                has("audio only", "just the audio", "only the sound", "just the sound", "extract audio", "extract the audio", "as audio", "mp3") -> v.add(Step(Block.VIDEO_AUDIO))
                else -> {
                    if (has("trim", "seconds", " secs", "first part", "last part", "cut the")) {
                        v.add(Step(Block.VIDEO_TRIM, mapOf("side" to if (has("last ", "the end")) "last" else "first", "secs" to (number(s, "second", "sec") ?: 30).toString())))
                    }
                    if (has("rotate", "sideways", "upside down", "right way up")) {
                        v.add(Step(Block.VIDEO_ROTATE, mapOf("turn" to if (has("upside down")) "flip" else if (has(" left")) "left" else "right")))
                    }
                    if (has("vertical", "portrait", "9:16", " tall", "story", "stories", "reel", "tiktok")) v.add(Step(Block.VIDEO_VERTICAL))
                    if (has("mute", "no sound", "without sound", "without its sound", "remove the sound", "remove sound", "silent")) v.add(Step(Block.VIDEO_MUTE))
                    if (v.isEmpty() || has("shrink", "smaller", "compress", "reduce", "under ", " mb", "email", "whatsapp", "send", "size")) {
                        val mb = Regex("""(\d+)\s*(?:mb|megabyte)""").find(s)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 } ?: if (has("whatsapp", "chat")) 16 else 25
                        v.add(Step(Block.VIDEO_SHRINK, mapOf("mb" to mb.toString())))
                    }
                }
            }
            val t = ask.trim().replace("\n", " ").replaceFirstChar { it.uppercase() }
            return Chain(UUID.randomUUID().toString(), if (t.length > 34) t.take(32) + "…" else t, v)
        }
        // Jobs that start from a PDF (a photo turned into a PDF is handled further down).
        if (has("pdf") && !has("photo", "picture", "image", "scan", "screenshot", "receipt", "web page", "webpage", "article", "link", "text to", "form")) {
            if (has("words", "text from", "text out", "copy the text", "read the pdf")) return made(listOf(Step(Block.PDF_TEXT)))
            val p = ArrayList<Step>()
            val join = has("merge", "join", "combine", "into one")
            if (join || has("page ", "pages", "split", "extract")) p.add(Step(Block.PDF_PAGES, mapOf("pages" to if (join) "" else if (has("first page")) "1" else PlanReader.pages(s))))
            if (has("shrink", "smaller", "compress", "reduce", "under ", " mb", "email")) p.add(Step(Block.PDF_SHRINK, mapOf("mb" to (number(s, "mb", "megabyte") ?: 5).toString())))
            if (has("password", "lock", "protect", "encrypt")) p.add(Step(Block.PDF_LOCK, mapOf("password" to "")))
            if (p.isNotEmpty()) return made(p, combine = join)
        }

        val wantsPhoto = has("photo", "picture", "image", "scan", "screenshot", "snap", "camera", "receipt", "card", "poster", "flyer", "whiteboard", "sign ")

        // Translating: read the words first when a picture is meant.
        if (has("translat")) {
            val to = TextTidy.LANGUAGES.firstOrNull { (_, n) -> s.contains(" " + n.lowercase()) && !s.contains("from " + n.lowercase()) }?.first ?: "en"
            return made((if (wantsPhoto || has("menu")) listOf(Step(Block.READ_TEXT)) else emptyList()) + Step(Block.TRANSLATE, mapOf("to" to to)))
        }
        // A web page: keep its words, then make a PDF, a summary or an audio file of them.
        if (has("web page", "webpage", "article", "website")) {
            val w = arrayListOf(Step(Block.PAGE_TEXT))
            if (has("pdf")) w.add(Step(Block.TEXT_PDF))
            else if (has("summar", "gist", "key points", "shorten")) w.add(Step(Block.SUMMARIZE, mapOf("sentences" to "3")))
            else if (has("read aloud", "listen", "audio")) w.add(Step(Block.READ_ALOUD))
            return made(w)
        }
        if (has("read aloud", " aloud", "read out", "listen to", "text to speech", "audio file")) {
            return made((if (wantsPhoto) listOf(Step(Block.READ_TEXT)) else emptyList()) + Step(Block.READ_ALOUD))
        }
        // Reading a code (making one is handled below).
        if (has("qr", "barcode") && has("read ", "scan ", "what does", "safe", "decode") && !has("wifi", "wi-fi", "make ", "create", "turn ", "into a qr", "to qr", "to a qr")) {
            return made(listOf(Step(Block.READ_CODE)) + (if (has("safe", "scam")) listOf(Step(Block.SCAM_CHECK)) else emptyList()))
        }
        if (has("rewrite", "reword", "rephrase", "more formal", "friendlier", "more polite")) {
            val style = if (has("formal", "polite", "professional")) "formal" else if (has("friendl", "warm")) "friendly" else if (has("short", "brief")) "short" else "clear"
            return made(listOf(Step(Block.REWRITE, mapOf("style" to style))))
        }

        // "Tidy up this photo" is about the picture, so tidying only means text when text is what is being talked about.
        val textish = has("text", "notes", "words", "list", "lines", "pasted", "paste")
        val wantsClean = has("tidy", "clean up", "clean the", "dedupe", "de-dupe", "duplicate line", "remove duplicates", "extra spaces", "blank lines") && (!wantsPhoto || textish)
        val job: Block? = when {
            has("scam", "phishing", "fraud", "is this real", "suspicious") -> Block.SCAM_CHECK
            has("best deal", "cheapest", "cheaper", "unit price", "per unit", "better value") -> Block.PRICE_COMPARE
            has("tracking", "clean link", "clean the link", "clean my link", "utm") -> Block.CLEAN_LINKS
            has("wifi", "wi-fi") -> Block.WIFI_QR
            has("qr") -> Block.MAKE_QR
            has("receipt", "expense", "invoice") -> Block.PULL_RECEIPT
            has("business card", "contact", "vcard") -> Block.BUSINESS_CARD
            has("calendar", "event", "poster", "flyer", "invite", "appointment") -> Block.CALENDAR_EVENT
            has("spreadsheet", "csv", "excel", "table", "columns") -> Block.MAKE_TABLE
            has("links", "urls", "web address", "email address", "phone number") -> Block.PULL_DETAILS
            has("task", "to-do", "todo", "whiteboard", "action item", "checklist") -> Block.ACTION_ITEMS
            has("summar", "tl;dr", "tldr", "shorten", "gist", "key points") -> Block.SUMMARIZE
            else -> null
        }
        val steps = ArrayList<Step>()
        // A running sheet: each receipt becomes one row added to the same list.
        if (has("expense sheet", "expense log", "ledger", "running list", "running sheet", "monthly sheet") ||
            // Receipts into Excel: a row for each receipt, all in one sheet.
            (has("receipts", "bills", "invoices") && has("excel", "xlsx", "spreadsheet", "sheet"))) {
            if (wantsPhoto || has("receipt")) steps.add(Step(Block.READ_TEXT))
            steps.add(Step(Block.EXPENSE_ROW)); steps.add(Step(Block.ADD_TO_LIST, mapOf("list" to TextTidy.DEFAULT_LIST)))
            return finish(ask, steps)
        }
        if (job != null || wantsClean) {
            val needsPhoto = wantsPhoto || job == Block.PULL_RECEIPT || job == Block.BUSINESS_CARD || job == Block.CALENDAR_EVENT
            if (needsPhoto) steps.add(Step(Block.READ_TEXT))
            // Tidying goes first so the next step sees clean text.
            if (wantsClean) steps.add(Step(Block.CLEAN_TEXT))
            if (job != null) steps.add(if (job == Block.SUMMARIZE) Step(job, mapOf("sentences" to (number(s, "sentence", "line", "point") ?: 3).toString())) else Step(job))
            return finish(ask, steps)
        }
        // Questions about a picture: the answer is words, so nothing else follows.
        if (has("identify", "what is this", "what's this", "what plant", "what bug", "what breed", "what kind of")) return finish(ask, listOf(Step(Block.IDENTIFY)))
        if (has("describe", "what's in", "what is in", "what does it show")) return finish(ask, listOf(Step(Block.DESCRIBE)))

        // Picture jobs, in the order that gives the best result.
        if (has("cut out", "cutout", "remove background", "remove the background", "background", "isolate")) steps.add(Step(Block.CUTOUT))
        if (has("enhance", "sharpen", "improve", "fix the photo", "better quality", "clearer", "brighten")) steps.add(Step(Block.ENHANCE))
        if (has("blur", "hide", "redact", "private", "anonym", "censor", "personal", "sensitive", "confidential", "identity") || Regex("""\b(?:cover\w*|remov\w*|without|no|pixel\w*|mask\w*|block\w*|obscur\w*|protect\w*|black out) .{0,16}\bfaces?\b""").containsMatchIn(s)) steps.add(Step(Block.HIDE_SENSITIVE))
        if (has("passport", "id photo", "visa photo", "headshot size")) steps.add(Step(Block.PASSPORT_PHOTO, mapOf("country" to "us")))
        if (has("watermark")) steps.add(Step(Block.WATERMARK, mapOf("text" to "For verification only")))
        // Posting a photo, or taking the personal details out of it, also means leaving behind where it was taken.
        val posting = has(" post", "social", "instagram", "facebook", "online", "publicly")
        if (posting || has("location", "gps", "exif", "metadata", "safe to share", "safe-to-share", "strip", "personal", "sensitive", "confidential")) steps.add(Step(Block.STRIP_LOCATION))
        if (has("35x45", "35 x 45", "pixels", "pixel size", " px")) steps.add(Step(Block.RESIZE_PHOTO, mapOf("size" to if (has("35x45", "35 x 45")) "413x531" else "600x600")))
        if (has("png", "jpg", "jpeg", "convert", "format")) steps.add(Step(Block.CONVERT, mapOf("format" to format(s))))
        if (posting || has("shrink", "smaller", "compress", "reduce", "under ", " mb", " kb", "email", "upload", "size")) {
            // "under 50 kb" is common for upload forms; a kilobyte figure wins over the megabyte default.
            val kb = number(s, "kb", "kilobyte")
            steps.add(Step(Block.SHRINK, mapOf("mb" to if (kb != null) (kb / 1000.0).toString() else (number(s, "mb", "megabyte") ?: 2).toString())))
        }
        // A PDF comes last: it takes whatever the photo has become.
        if (has("pdf")) steps.add(Step(Block.PHOTO_PDF))
        return finish(ask, steps)
    }

    private fun finish(ask: String, steps: List<Step>): Chain? {
        if (steps.isEmpty()) return null
        val ordered = steps.filter { it.block != Block.SHRINK } + steps.filter { it.block == Block.SHRINK }
        val t = ask.trim().replace('\n', ' ')
        val name = (t.take(1).uppercase() + t.drop(1)).let { if (it.length > 34) it.take(32) + "…" else it }
        val c = Chain(UUID.randomUUID().toString(), name, ordered.take(8))
        return if (c.problem() == null) c else null
    }

    /** The number written just before a unit word: "under 3 mb" gives 3. */
    internal fun number(s: String, vararg units: String): Int? {
        for (u in units) {
            val i = s.indexOf(u)
            if (i <= 0) continue
            val head = s.substring(0, i).trimEnd()
            val digits = head.takeLastWhile { it.isDigit() }
            digits.toIntOrNull()?.takeIf { it > 0 }?.let { return it }
        }
        return null
    }
}

/**
 * Makes sense of what was typed before the rules read it: fixes misspelt words it knows and expands short forms, so
 * "shrnk my foto" reads as "shrink my photo". Everything else (numbers, punctuation, words it doesn't know) is left
 * exactly as written. Pure, and the same lists and rules as iOS.
 */
object PlannerWords {
    val SHORT = mapOf("pic" to "photo", "pics" to "photos", "img" to "image", "foto" to "photo", "fotos" to "photos", "vid" to "video", "vids" to "videos", "msg" to "message", "pwd" to "password")

    /** Words the rules look for. A typed word close to exactly one of these is taken to be it. */
    val VOCAB: Set<String> = ("photo photos picture pictures image images scan screenshot camera receipt receipts card poster flyer whiteboard video videos clip movie footage still frame " +
        "thumbnail audio sound mute silent shrink smaller compress reduce under email whatsapp send size caption captions subtitle subtitles trim seconds rotate sideways " +
        "upside vertical portrait story stories reel tiktok merge join combine pages page split extract password lock protect encrypt words translate translation webpage " +
        "article website link links aloud listen speech barcode read safe decode rewrite reword rephrase formal friendlier polite professional scam phishing fraud " +
        "suspicious deal cheapest cheaper tracking wifi expense expenses invoice business contact contacts vcard calendar event invite appointment spreadsheet excel " +
        "table columns urls address number numbers task tasks todo checklist action summarize summarise summary shorten gist points tidy clean clear dedupe duplicate " +
        "duplicates spaces blank lines identify describe cutout background sticker isolate enhance sharpen improve quality clearer brighten blur hide redact private " +
        "faces anonymous censor passport visa headshot watermark location metadata strip pixels pixel convert format upload voice memo recording transcribe transcript " +
        "collage personal sensitive confidential identity details data date information post posting social instagram facebook online share remove delete signature " +
        "sign stamp text notes message messages list pasted paste sheet ledger running monthly return plant breed menu document documents file files kilobyte megabyte " +
        "sentence sentences letter paragraph essay record quiet crop tall wide turn first last start keep english spanish french german italian portuguese hindi arabic " +
        "chinese japanese korean russian turkish dutch polish indonesian vietnamese thai ukrainian boomerang reverse backwards motion slowmo speed faster timelapse meme memes stickers emoji emojis mosaic slideshow funny sketch pencil drawing cartoon comic chipmunk helium comparison black white").split(" ").toSet()

    /** Ordinary words that sit one letter away from a word above and must never be "corrected" into it. */
    /** Real words that stand one slip from a word above and aren't it: "contract" is no contact, "films" are no files. From the commonest words of six languages. */
    private val OTHERS: Set<String> = ("acciones actin addio aktion alluded arabia auction auctioned auctions audit audited auditing audits backward backyard berichten blanc bland bleed " +
        "bleeding bleeds blick blink blinked blinking block blocked blocking blocks brachten bread brewed brightest brightly brightness brighton captains " +
        "captives cared caution cautioned cautious cheater cheaters chiese chinoise cinese cleaner cleaners cleanser cleansing cleared cleaver collagen " +
        "collapse collapses colleague colleagues college colleges columbus column columnist combing comin companion companions comparaison compares compassion " +
        "complessa complessi complesso comprise comprises concert concerted concerti concerto concerts conducts congress connects constant constantes constants " +
        "contains contamos contatos contents contests contexts contract contracted contracting contracts contrast contrasted contrasting contrasts contrats " +
        "convent converge converse convicts convient convierte couvert covert crean crear dante dealt decade decades decal decide decides delegate delegates " +
        "delicate depleted descreve detail detalles ditch ditched ditches ditching dokument doucement drafting dragging draining dreaming drowning durch durchs " +
        "enfance entrance entrances excess excesses expanse expel expensive expresses facet facets facts fades fakes fanny fares fases fastened fates fatter " +
        "feces fester fieles fills films fines fires fives fixes flames flies formulated foster fostered fostering fosters fotos foyer foyers freud friendlies " +
        "funky geist germain germanic germany gorman headphones heide hindu hindus imagines improper improv improvise improvised incite indonesia informaciones " +
        "informatics informational informative informato informazione informazioni italia japonesa japoneses joint joints koran korea lanes latter leder ledge " +
        "leisten leiter lester letzter letztere letzteres licks liebsten liens lignes likes linen listed lister litter littered lives locating locke lunes " +
        "lutter marge massage massages menge mensagens mensajes merle meses monies movin nodes noites nomes noses nummer paces pacte paige paints pares parte " +
        "parted partes pasaporte pases passaporte passaporto passed passeport passes passiert pasta pastures pattes peinture peintures persona personalised " +
        "personalized personnel peste photons pints pinturas piste pistes plage plages planes planet planets plank planks planned planning plans platt plotting " +
        "pointe pointing pointless pointy police polishing ponts portait porter portoghese portrays poser posing poter potter pourrait primate primates prints " +
        "profesional profesionales profession professions profissionais profissional project projected projecting projecto projectos projects prosecuted " +
        "prosecuting prospect prospects protectors protest protested protesting protests proto provate proyecto proyectos puncture punishing qualify qualifying " +
        "quantity quilt quite quitting react reacted reacting reacts ready rebel rebels receitas receives recurring reforming regarding remote repel reporting " +
        "resorting retourne retraite retraites revel revere reversal reverted reward rewarded rewarding rewards reworked rewritten riduce rounding ruining " +
        "runnin russia russland russlands sacan saeed scant scare scares seize sensibile sequence sequences shade shades shake shakes shale shame shane shapes " +
        "shards shark sharks sharp sharper sharpness shave sheen sheep sheer shilling shire shore shores shortest shrine shrines shrunk sidewalk sidewalks " +
        "sientes signatories silenced silencing sketchy skill skilled skills smallest smart snare snickers soares societal sorten sozial soziales space spacex " +
        "spades spare spares speedy spices spied spill spilled spilling spills stall stalled stalling stalls stark starling starr starred starring stars " +
        "startled startling starved starving stell stiles stirling stomp stomping stony stores storey storm stormed storming storms stormy straps stricken " +
        "stricter strides strikers strikes striking stripe strives striving stuart stump stumps summaries suspicion suspicions swamp swamps sweet sweets tablet " +
        "tablets tackling talks tally tanks teaching teachings thanking tracing trailing training transaction transactions transition transitioned " +
        "transitioning transitions translating translational trapping trekking tricking trucking turin unload unloaded unloading unser unseres unter vista " +
        "wards webseite weite whine whyte widen widened widening wilde woods works worlds worms ").trim().split(" ").toSet()

    val REAL: Set<String> = ("silence silences shorter longer write wrote written writes bright brighter darker lighter bigger larger louder quieter slower older younger thinner lecture picnic birthday wedding mother father sister brother daughter teacher doctor customer garden kitchen beach forest mountain river ocean music dance dinner lunch breakfast recipe grocery shopping market travel flight hotel ticket money dollar euros pound salary apartment window floor chair letters colour color colors colours green yellow orange purple brown square circle round corner middle center front behind below inside outside third fourth fifth begin finish close opened paint printed border shape crown heart smile happy silly angry crazy pretty dirty wrong broken fixed found heavy early twice least extra enough double triple whole entire parts piece pieces stick stuck laminate mirror shirt shirts cover covers carton cosmic spend fasten notion store phone strap plane plate price point their there where which about would could should these those other after before every later thing things something anything everything people person month today tomorrow title state place right light night great small large please thanks really always never maybe while without within between through because again being doing going having making taking getting using wants wanted needs needed friend friends family client clients office house school second flame world paper print").split(" ").toSet()

    /** Words too general to tell one starter from another. */
    val PLAIN: Set<String> = ("photo photos picture pictures image images text video videos into from with that this your mine make turn want need have please some them then just only also file files thing something anything notes words page pages link links code list sheet").split(" ").toSet()

    /** The sentence in lower case with each misspelt word it recognises put right. Nothing else changes. */
    fun tidy(ask: String): String {
        val out = StringBuilder(); val word = StringBuilder()
        for (ch in ask.lowercase()) {
            if (ch in 'a'..'z') word.append(ch) else { out.append(fix(word.toString())); word.setLength(0); out.append(ch) }
        }
        return out.append(fix(word.toString())).toString()
    }

    /** The words of a sentence: runs of letters, lower case. */
    fun words(text: String): List<String> = text.lowercase().split(Regex("[^a-z]+")).filter { it.isNotEmpty() }

    /**
     * One word put right: a short form spelt out, or a word of five letters or more that is one slip (two for long
     * words) away from exactly one known word starting with the same letter. An "-ing", "-ed" or "-s" ending is tried
     * without it too. Anything else comes back unchanged.
     */
    fun fix(w: String): String {
        SHORT[w]?.let { return it }
        if (w.length < 5 || w in VOCAB || w in REAL || w in OTHERS) return w
        nearest(w)?.let { return it }
        for (ending in listOf("ing", "ed", "es", "s")) {
            if (!w.endsWith(ending) || w.length - ending.length < 5) continue
            val stem = w.dropLast(ending.length)
            if (stem in VOCAB) return w
            nearest(stem)?.let { return it }
        }
        return w
    }

    private fun nearest(w: String): String? {
        val reach = if (w.length >= 8) 2 else 1
        var best: String? = null; var bestD = reach + 1; var tie = false
        for (v in VOCAB) {
            if (v[0] != w[0] || Math.abs(v.length - w.length) > reach) continue
            val d = distance(w, v, reach)
            if (d < bestD) { best = v; bestD = d; tie = false } else if (d == bestD && d <= reach) tie = true
        }
        return if (tie) null else best
    }

    /**
     * How many slips apart two words are: a wrong, missing or extra letter, or two neighbours swapped, each count one.
     * Anything over [limit] comes back as limit + 1.
     */
    fun distance(a: String, b: String, limit: Int): Int {
        if (Math.abs(a.length - b.length) > limit) return limit + 1
        if (a.isEmpty()) return minOf(b.length, limit + 1)
        if (b.isEmpty()) return minOf(a.length, limit + 1)
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
        }
        return minOf(d[a.length][b.length], limit + 1)
    }
}

/**
 * A tool as a link or a QR code. The whole tool rides in the part of the link after "#", which a browser never sends
 * to the website, so the page that opens it learns nothing about the tool.
 */
object ToolLink {
    /** The page below is published (12 Nov 2026), so link and QR sharing are offered. Set this to false to hide them again. */
    const val LIVE = true
    const val PAGE = "https://manan99991.github.io/tenzy/t.html"

    /** The link for a tool. It never carries recipients, reminder times or a PDF password (see [Chain.shareText]). */
    fun link(chain: Chain): String =
        PAGE + "#" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(chain.shareText.removePrefix(Chain.PREFIX).toByteArray(Charsets.UTF_8))

    /**
     * The tool in a link from [link], in the "tenzy://import?d=..." form the page hands to the app, or in copied tool
     * text. Null for anything else, or for a tool whose steps don't fit together.
     */
    fun chain(link: String): Chain? {
        val t = link.trim()
        if (t.startsWith(Chain.PREFIX)) return Chain.imported(t)
        val packed = when {
            t.startsWith(PAGE) && t.contains('#') -> t.substringAfter('#')
            t.startsWith("tenzy://import") && t.contains("d=") -> t.substringAfter("d=")
            else -> return null
        }.substringBefore('&')
        val json = try { String(java.util.Base64.getUrlDecoder().decode(packed), Charsets.UTF_8) } catch (_: Exception) { return null }
        return Chain.imported(Chain.PREFIX + json)
    }
}

/** The platform a sentence names, for "Get it ready to post" (the iPhone's ChainPlanner.postPlatform). */
fun postPlatform(text: String): String? {
    val s = " " + text.lowercase() + " "
    fun has(vararg w: String) = w.any { s.contains(it) }
    return when {
        has("whatsapp status") -> "whatsapp"
        has("facebook", " fb ") -> "facebook"
        has("instagram stor", "insta stor", " ig stor") -> "stories"
        has(" reel") -> "reels"
        has("youtube short", " shorts ") -> "shorts"
        has("youtube", " yt ") -> "youtube"
        has("tiktok", "tik tok") -> "tiktok"
        has("snapchat", " snap story") -> "snapchat"
        has("twitter", " on x ", " to x ", " for x ") -> "x"
        has("instagram", " insta ") -> "reels"
        else -> null
    }
}
