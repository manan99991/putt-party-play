package com.handytools.app.ui

import android.content.Context
import com.handytools.app.tools.health.HealthTools

/**
 * Home's tabs, the same design as the iPhone (Manan, 23 Nov: "make sure nothing is missing from the home page"; UX
 * audit decisions 1–4): a row of tabs all on screen at once (no sideways scrolling), and the tab you pick shows every
 * one of its tools as its own tile, named for the job ("Scan a document", not "Docs & Capture"), at most nine so a tab
 * always fits. Every Android tool sits in exactly one tab. Business shows only for people who say they run one.
 * Pure, so a unit test proves nothing built is missing from Home.
 */
object HomeShelves {
    data class Shelf(val id: String, val title: String, val line: String, val tools: List<String>)

    /** Four rows of three, like the iPhone's tabs (12 Dec: the new batch). At the smallest tile (76dp) four rows still fit
     *  a phone screen without scrolling. */
    const val MAX_PER_TAB = 12

    /** Tab names are one short word (two at most) so each fits one line under its icon (Manan, 23 Nov: "Contacts &
     *  phone" squeezed onto two lines looked crammed). Same names and colours as the iPhone. */
    const val MAX_TITLE = 10
    val colors: Map<String, Long> = mapOf(
        "camera" to 0xFF0EA5E9, "photos" to 0xFFEC4899, "video" to 0xFF8B5CF6, "pdf" to 0xFFEF4444, "audio" to 0xFFF59E0B,
        "words" to 0xFF22C55E, "day" to 0xFFF97316, "phone" to 0xFF14B8A6, "business" to 0xFF0D9488,
    )

    /** Android's tabs. Same ids and words as the iPhone where the tools match; Android has its own mix of tools,
     *  so Photos and video share a tab and Files holds the file tools. */
    val all: List<Shelf> = HealthTools.shelves(listOf(
        Shelf("camera", "Camera", "Point your camera at something",
            listOf("fixit", "parksign", "docs", "identify", "procam", "measure", "codes", "menu", "cards", "scancsv", "colorvision", "instruments")),
        Shelf("photos", "Photos", "Fix, cut out, hide and have fun with your photos",
            listOf("media", "sticker", "collage", "meme", "comicstrip", "scenes", "scrubber", "faceemoji", "stitch", "memory", "shrinkphotos")),
        // Video gets its own tab, as on the iPhone (12 Dec: Photos had grown past what fits).
        Shelf("video", "Video", "Add effects, make reels and trailers, post anywhere",
            listOf("video", "videofx", "funny", "beatreel", "trailer", "animate", "gifmaker", "post", "fitit")),
        // 14 Dec: the iPhone's Documents tab (Sign, Black out, Fill, Mark up, Searchable); Join screenshots moved to Photos, as there.
        Shelf("pdf", "Documents", "Sign, black out, fill, organize, lock and open files",
            listOf("pdfsign", "pdfredact", "pdfform", "pdfannotate", "pdfpages", "pdfconvert", "pdfprotect", "pdfsearchable", "zipmaker", "fileviewer", "converter", "share")),
        Shelf("audio", "Audio", "Edit recordings, ringtones, voices and sounds",
            listOf("audioedit", "ringtone", "audiomix", "audioclean", "audiocompress", "audioconvert", "audiotags", "soundboard", "voice", "hearing", "audiolab")),
        Shelf("words", "Words", "Translate, read aloud, check and plan",
            listOf("textstudio", "terms", "translate", "lens", "seeread", "safety", "texttools", "thinking", "untangle", "planner", "meetingnotes")),
        // No Alarm tile: that tool was cut on 2 Nov (Google reserves exact alarms for alarm apps), so its screen
        // can't ring. Timers runs only while open, so it isn't offered either.
        // 29 Nov: the car moved here from Phone so Phone fits Shrink Videos and Shrink Photos on one screen (9 a tab).
        // 14 Dec: Price Watch joins (as on the iPhone); Find a photo moved to Photos, where the iPhone has it.
        Shelf("day", "Everyday", "Your morning, bills, receipts, prices and your car",
            listOf("inventory", "subfinder", "billsplit", "brief", "sorted", "receipts", "pricecheck", "pricewatch", "wallet", "parked", "gpsdash")),
        Shelf("phone", "Phone", "Contacts, find your phone, space, shrinking, network and light",
            listOf("contacts", "accident", "findphone", "cleanup", "reclaim", "shrinkvideos", "storage", "myphone", "network", "flashlight", "quick", "vault")),
    ))

    /** What each tile says: the job, in the words people search with. Matches the iPhone's names where it can. */
    val jobNames: Map<String, String> = HealthTools.jobNames + mapOf(
        "docs" to "Scan a document", "identify" to "What is this?", "procam" to "Take better photos", "measure" to "Measure a room",
        "codes" to "Scan a QR code", "scancsv" to "Copy a table", "colorvision" to "Tell colors apart",
        "media" to "Shrink or cut out", "sticker" to "Make a sticker", "menu" to "Read a menu", "contacts" to "Contacts and backup", "cards" to "Save a business card", "scrubber" to "Hide faces and location", "stitch" to "Join screenshots",
        "gifmaker" to "Make a GIF", "animate" to "Photos to 3D video", "beatreel" to "Make a reel to the beat", "trailer" to "Make a movie trailer", "funny" to "Add a funny moment", "videofx" to "Add effects to a video", "post" to "Post to social apps", "memory" to "Find a photo", "video" to "Edit a video",
        "fileviewer" to "Open any file", "pdfpages" to "Reorder PDF pages", "pdfconvert" to "PDF to photos or text",
        "pdfprotect" to "Lock a PDF", "pdfsign" to "Sign a PDF", "pdfredact" to "Black out text", "pdfform" to "Fill in a form",
        "pdfannotate" to "Mark up a PDF", "pdfsearchable" to "Make a PDF searchable",
        "fitit" to "Fit under a size limit", "vault" to "Hide private photos", "scenes" to "Put me in a scene",
        "pricewatch" to "Watch a price", "zipmaker" to "Zip files together", "converter" to "Change a file's format", "share" to "Send files nearby",
        "voice" to "Record and transcribe", "hearing" to "Make sound louder", "audiolab" to "Tune or test speakers",
        "audioedit" to "Trim a recording", "ringtone" to "Make a ringtone", "audiomix" to "Join or speed up",
        "audioclean" to "Clean up a recording", "audiocompress" to "Shrink a recording", "audioconvert" to "Change audio format",
        "audiotags" to "Name a recording", "soundboard" to "Change your voice", "meetingnotes" to "Notes from a meeting",
        "audiostudio" to "Edit a recording", "speechnotes" to "Notes from speech",
        "seeread" to "See, read or magnify", "translate" to "Translate anything", "lens" to "Read it aloud", "safety" to "Is this a scam?",
        "texttools" to "Change case and count", "textstudio" to "Fix or rewrite text", "planner" to "Photo to checklist", "thinking" to "Think it through", "untangle" to "Plan my day",
        "brief" to "Morning summary", "sorted" to "Track a bill", "receipts" to "Keep receipts", "pricecheck" to "Compare prices",
        "wallet" to "Keep my cards",
        "cleanup" to "Free up space", "reclaim" to "Free up gigabytes", "shrinkvideos" to "Shrink big videos", "shrinkphotos" to "Shrink big photos", "storage" to "See what's using space", "myphone" to "About my phone",
        "network" to "Test my internet", "instruments" to "Level and compass", "flashlight" to "Flashlight and SOS",
        "quick" to "Quick buttons", "findphone" to "Find my phone", "terms" to "Explain the fine print", "accident" to "After a car accident", "fixit" to "Fix a problem", "inventory" to "List what I own", "parksign" to "Can I park here?", "subfinder" to "Find my subscriptions", "billsplit" to "Split a bill", "collage" to "Make a collage", "meme" to "Make a meme", "faceemoji" to "Cover faces with emoji", "comicstrip" to "Make a comic", "parked" to "Find my car", "gpsdash" to "Speedometer",
    )

    fun jobName(route: String): String? = jobNames[route]

    /** Tools that are only a menu of jobs (Audio Editor, Notes from Speech): each job has its own tile, so the menu has
     *  none (a tile would repeat them). Search still finds the menu. Same as the iPhone's HomeShelves.hubs. */
    val hubs: Set<String> get() = com.handytools.app.tools.audio.AUDIO_HUBS
    fun shelf(of: String): Shelf? = all.firstOrNull { of in it.tools }

    // ---- Business (only for people who say they run one, in Settings or on the welcome screen) ----

    const val PREFS = "home"
    const val BUSINESS_KEY = "tenzy.business"
    const val TAB_KEY = "tenzy.homeTab"

    fun businessOn(ctx: Context): Boolean = ctx.getSharedPreferences(PREFS, 0).getBoolean(BUSINESS_KEY, false)
    fun setBusiness(ctx: Context, on: Boolean) = ctx.getSharedPreferences(PREFS, 0).edit().putBoolean(BUSINESS_KEY, on).apply()

    /** Home's "Most loved" (the Figma design, 12 Dec): the standout jobs, in Manan's marketing order. */
    data class Loved(val route: String, val title: String, val hint: String, val color: Long)
    val mostLoved = listOf(
        Loved("videofx", "Add effects to a video", "Funny faces, music", 0xFF8B5CF6),
        Loved("findphone", "Find a lost phone", "Whistle, even on silent", 0xFF14B8A6),
        Loved("cleanup", "Free up space", "Duplicates, big videos", 0xFF3B82F6),
        Loved("safety", "Is this a scam?", "Spot fake links", 0xFFEF4444),
        Loved("fixit", "Fix a problem", "Photo of it → the fix", 0xFFF97316),
        Loved("collage", "Make a collage", "Many photos, one", 0xFFEC4899),
    )

    // 26 Dec (Manan): Most loved goes by real use, counted on the phone (ToolDays: the days each tool was opened).
    // Until a tool has been used on ENOUGH days the first three are Audio to transcript, Free up gigabytes and Contacts
    // clean-up. Worked out at most once a day so the tiles never jump.
    val lovedDefaults = listOf(
        Loved("voice", "Audio to transcript", "Every word, written", 0xFF22C55E),
        Loved("reclaim", "Free up gigabytes", "Shrink big videos", 0xFF3B82F6),
        Loved("contacts", "Contacts clean-up", "Merge the doubles", 0xFF06B6D4),
        Loved("findphone", "Clap to find your phone", "Even on silent", 0xFF14B8A6),
        Loved("safety", "Is this a scam?", "Spot fake links", 0xFFEF4444),
        Loved("videofx", "Add effects to a video", "Funny faces, music", 0xFF8B5CF6),
    )
    const val ENOUGH = 2
    private val notTiles = setOf("settings", "home", "homepro", "alltools", "paywall")

    /** Pure: the six to show. Tools used on [ENOUGH] days or more first (most first), then the defaults. */
    fun rankLoved(uses: Map<String, Int>, known: (String) -> Loved?, count: Int = 6): List<Loved> {
        val out = mutableListOf<Loved>()
        uses.filter { it.value >= ENOUGH && it.key !in notTiles }.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .forEach { e -> if (out.size < count) (lovedDefaults.firstOrNull { it.route == e.key } ?: known(e.key))?.let { out += it } }
        lovedDefaults.forEach { d -> if (out.size < count && out.none { it.route == d.route }) out += d }
        return out
    }

    /** Today's six, from the phone's own counts, worked out once a day. */
    fun mostLoved(ctx: Context): List<Loved> {
        val prefs = ctx.getSharedPreferences(PREFS, 0)
        val today = com.handytools.app.tools.autoruns.ToolDays.day(System.currentTimeMillis())
        val known: (String) -> Loved? = { r -> ALL_TOOLS.firstOrNull { it.route == r }?.let { Loved(it.route, it.name, it.blurb, 0xFF7B5CFF) } }
        if (prefs.getInt("tenzy.loved.day", -1) == today) {
            val ids = prefs.getString("tenzy.loved.order", "")!!.split(',').filter { it.isNotEmpty() }
            val list = ids.mapNotNull { id -> lovedDefaults.firstOrNull { it.route == id } ?: known(id) }
            if (list.size == lovedDefaults.size) return list
        }
        val uses = com.handytools.app.tools.autoruns.ToolDays.all(ctx).mapValues { it.value.size }
        val list = rankLoved(uses, known)
        prefs.edit().putInt("tenzy.loved.day", today).putString("tenzy.loved.order", list.joinToString(",") { it.route }).apply()
        return list
    }
    /** Home's three tiles: what the person said they want help with first (two of its tools), then the most loved. */
    fun lovedFor(tab: String?): List<Loved> {
        val shelf = tabs(true).firstOrNull { it.id == tab } ?: return mostLoved.take(3)
        val theirs = shelf.tools.filter { r -> r !in onHome }.take(2).map { r -> mostLoved.firstOrNull { it.route == r } ?: Loved(r, titleOn(shelf.id, r) ?: r, ALL_TOOLS.firstOrNull { it.route == r }?.blurb.orEmpty(), colors[shelf.id] ?: 0xFF8B5CF6) }
        return (theirs + mostLoved.filter { m -> theirs.none { it.route == m.route } }).take(3)
    }

    /** "Try something new" (Manan, 12 Dec: no greeting — show a tool they haven't used that would help them): helpful
     *  everyday tools, best first, with the one line that says why. Most loved ones aren't repeated here. */
    data class Suggest(val route: String, val title: String, val why: String, val art: String)
    val tryNext: List<Suggest> = HealthTools.tryNext + listOf(
        Suggest("subfinder", "Find your subscriptions", "What you pay for each month, and how to cancel", "fy_bill"),
        Suggest("brief", "Morning summary", "Your day in one note: birthdays, bills, your car", "brief"),
        Suggest("scrubber", "Hide faces and location", "Before you post a photo anywhere", "scrub"),
        Suggest("docs", "Scan a document", "Paper to a clean, searchable PDF", "scan"),
        Suggest("translate", "Translate anything", "Point at a sign or menu, read it in yours", "translate"),
        Suggest("billsplit", "Split a bill", "Snap the receipt, send each share", "receipt"),
        Suggest("meme", "Make a meme", "Funny lines written for your photo", "meme"),
        Suggest("terms", "Explain the fine print", "What an email or contract really means", "textstudio"),
        Suggest("inventory", "List what you own", "A photo list for insurance, room by room", "warranty"),
    ).map { HealthTools.worded(it) }

    /** The suggestion for today: one they haven't used, changing day by day so it never nags with the same one. */
    val onHome = setOf("parked", "gpsdash", if (HealthTools.ON) "medreminder" else "untangle")
    fun suggestion(used: Set<String>, day: Int): Suggest? {
        // Never one Home already shows: Most loved, or what Today for you holds.
        val fresh = tryNext.filter { it.route !in used && it.route !in onHome && mostLoved.none { m -> m.route == it.route } }
        return if (fresh.isEmpty()) null else fresh[Math.floorMod(day, fresh.size)]
    }

    /** One Business tile: a job that opens a tool. Every one says a job no other tile says. */
    data class BusinessJob(val id: String, val title: String, val route: String)
    val businessJobs: List<BusinessJob> = listOf(
        BusinessJob("invoice", "Send an invoice", "invoice"),
        BusinessJob("mileage", "Log business miles", "mileage"),
        BusinessJob("pricelist", "My price list", "pricelist"),
        BusinessJob("expense", "Log an expense", "receipts"),
        BusinessJob("table", "Receipt to spreadsheet", "scancsv"),
        BusinessJob("customer", "Save a customer", "cards"),
        BusinessJob("reviewqr", "Make a QR code", "codes"),
        BusinessJob("product", "Product photo to sell", "media"),
    )
    /** The Business tab: its jobs' tools, the same ones and in the same order as the iPhone's. */
    val business = Shelf("business", "Business", "Invoices, expenses, customers and QR codes", businessJobs.map { it.route })
    /** What a tool is called on a shelf: on Business, the business job ("Log an expense", not "Keep receipts"). */
    fun titleOn(shelf: String, route: String): String? = if (shelf == "business") businessJobs.firstOrNull { it.route == route }?.title else jobName(route)
    /** Tools whose only tile is on the Business tab. */
    val businessTools: Set<String> get() = businessJobs.map { it.route }.toSet() - all.flatMap { it.tools }.toSet()

    fun tabs(business: Boolean): List<Shelf> = if (business) all + this.business else all
}
