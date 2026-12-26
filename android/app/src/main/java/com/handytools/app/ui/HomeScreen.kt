package com.handytools.app.ui

import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubble
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.TheaterComedy
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Gif
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Hearing
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.ListAlt
import androidx.compose.material.icons.outlined.EnhancedEncryption
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalParking
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.material.icons.outlined.CarCrash
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.HandyApp
import com.handytools.app.R

/** A power tool: claymorphic icon + dark card background from the design kit. */
data class HTool(
    val route: String,
    val name: String,
    val blurb: String,
    val iconRes: Int,
    val cardRes: Int,
    val keywords: List<String> = emptyList(),
    /** A clear, plain-language line on what the tool does — shown at the top of its page. */
    val about: String = "",
    /** Fallback tile styling for tools without bespoke card art (new + brought-back ones): when
     *  cardRes/iconRes are 0 the card paints a soft gradient from [tint] with [vicon] on top. */
    val tint: Color = Color.Unspecified,
    val vicon: androidx.compose.ui.graphics.vector.ImageVector? = null,
)

/** The rebuilt Android catalog — flagship first. */
val TOOLS = listOf(
    HTool("fileviewer", "File Viewer", "Word, Excel, PDF, zip and more", R.drawable.ic_fileviewer, R.drawable.card_fileviewer,
        listOf("file","files","viewer","reader","open","any","unknown","pdf","zip","archive","apk","sqlite","db","database","hex","json","csv","xml","code","text","raw","epub","book","image","binary","inspect","extension","type"),
        about = "Open almost any file right on your phone — PDFs, Office and iWork docs, images, archives, databases, APKs, code, even files with no extension. Nothing is uploaded, and Tenzy shows up in other apps' “Open with” list."),
    HTool("docs", "Docs & Capture", "Paper into a clean PDF, or join and split PDFs", R.drawable.tool_documents, R.drawable.card_documents,
        listOf("document","documents","capture","scan","camera","ocr","receipt","card","contact","pdf","merge","split","compress","word","find","search","invoice","doc","excel","text","paper","extract","table","photo"),
        about = "A full document workflow in one place: scan paper to clean PDFs, pull out text and tables with OCR, then merge, split or compress. Signing and filling forms have their own tools."),
    HTool("scansort", "Scan & Sort", "Paper → table, bills & more", 0, 0,
        listOf("scan","sort","receipt","receipts","bill","bills","table","csv","spreadsheet","translate","translation","sorted","data","grab","invoice","paper","document","extract","ocr","calendar","due","warranty"),
        about = "Point your camera at paper and get something useful back — turn a receipt or table into a spreadsheet, file a receipt with its warranty, drop a bill's due date on your calendar, or translate text in a photo. All on your phone.",
        tint = Color(0xFF4F46E5), vicon = Icons.Outlined.DocumentScanner),
    HTool("media", "Media Studio", "Shrink it, cut it out or fix the light", R.drawable.tool_media, R.drawable.card_media,
        listOf("photo","video","shrink","compress","resize","smaller","background","remove","remove background","cut out","cutout","fix","fix a blurry photo","blurry","sharpen","brighten","redact","passport","id","convert","heic","jpg","gif","metadata","exif","send","upload"),
        about = "Shrink photos and videos to a target size, cut out backgrounds, make passport photos, and strip location and metadata — all before you share."),
    HTool("cleanup", "Clean Up", "Delete copies, old screenshots and big files", R.drawable.tool_cleanup, R.drawable.card_cleanup,
        listOf("clean","cleaner","space","storage","duplicate","duplicates","photos","screenshots","videos","large","big","free up","full","contacts","merge","declutter"),
        about = "Find exact duplicate photos and videos, big files and old screenshots to free up space, and tidy duplicate contacts — with a recoverable trash so nothing is lost by accident."),
    HTool("converter", "Converter", "Photos, PDFs, sound and video as another kind of file", R.drawable.ic_converter, R.drawable.card_converter,
        listOf("convert","converter","change","format","image","png","jpg","jpeg","webp","heic","pdf","audio","video","transcode","compress","mp4","m4a","aac"),
        about = "Convert images, PDFs, audio and video between formats. Pick one file or several at once, choose the output format, and it all runs on-device."),
    HTool("instruments", "Instruments", "Level, compass, sound and light meters", R.drawable.tool_instruments, R.drawable.card_instruments,
        listOf("measure","level","compass","north","sound","decibel","light","altitude","metal","detector","ruler","magnifier","zoom","sensor","flashlight","torch","strobe","sos","morse","screen","mirror"),
        about = "Your phone's sensors as a toolbox — spirit level, compass, sound and light meters, a metal detector, ruler, magnifier and torch."),
    HTool("safety", "Safety", "Spot scams & bad links", R.drawable.tool_safety, R.drawable.card_safety,
        listOf("scam","safety","phishing","fraud","link","text","sms","email","qr","suspicious","check","protect","shield","fake","spam"),
        about = "Paste a suspicious text, link, email or QR code and get a plain-language scam verdict with the reasons — before you tap."),
    HTool("share", "Share & Connect", "Send a file, or share your Wi-Fi", R.drawable.tool_share, R.drawable.card_share,
        listOf("share","send","transfer","file","wifi","nearby","connect","airdrop"),
        about = "Send a file to a phone or computer near you, or let someone join your Wi-Fi with a code. No account, no cloud."),
    HTool("network", "Network", "Speed, Wi-Fi & devices", R.drawable.ic_network, R.drawable.card_network,
        listOf("network","wifi","speed","internet","speedtest","signal","router","dns","ip","devices","scan","connection","ping","lan","mbps","latency","download","scout"),
        about = "Measure your real internet speed, see everything about your Wi-Fi connection — signal, IP, router, DNS — and scan the network to see who else is on it. All on your phone, nothing uploaded."),
    HTool("codes", "Codes", "Scan & make codes", R.drawable.ic_codes, R.drawable.card_codes,
        listOf("qr","barcode","code","scan","generate","create","nfc","tag","wifi","vcard","contact","url","link","payload"),
        about = "Scan any QR or barcode, or create your own for text, links, Wi-Fi, contacts and more — generated right on your phone."),
    HTool("scrubber", "Scrubber", "Cover faces, numbers and where it was taken", R.drawable.ic_scrubber, R.drawable.card_scrubber,
        listOf("scrub","scrubber","blur","hide","face","faces","plate","licence","license","redact","anonymize","privacy","metadata","exif","gps","location","strip","personal"),
        about = "Blur faces and license plates and strip hidden location and metadata from a photo before you post it — the covered pixels are gone for good."),
    HTool("thinking", "Thinking tools", "Untangle a worry, weigh a choice, get a plan", 0, 0,
        listOf("think","thinking","plan","planner","clear","head","brain","dump","todo","tasks","organise","organize","focus","break down","steps","mind"),
        about = "Bring a decision, a plan or a worry, and work it out step by step. It stays on your phone.",
        tint = Color(0xFF7C3AED), vicon = Icons.Outlined.Psychology),
    HTool("voice", "Voice", "Speak, and get it in writing", R.drawable.tool_voice, R.drawable.card_voice,
        listOf("voice","record","recorder","transcribe","transcript","speech","text","dictate","dictation","audio","trim","cut","memo","note","speak"),
        about = "Record speech and get an instant transcript you can tidy and share, or trim an audio clip down — all on your phone, no account."),
    HTool("memory", "Memory", "Find it by what's in the picture", R.drawable.ic_memory, R.drawable.card_memory,
        listOf("memory","find","search","screenshot","screenshots","photos","wifi","password","code","confirmation","parking","where","receipt","remember","ask"),
        about = "Ask your own screenshots anything — the Wi-Fi password, a confirmation number, where you parked. Read on your phone, never uploaded."),
    HTool("parked", "Where I Parked", "Save the spot when you park", 0, 0,
        listOf("park","parked","car","find","where","garage","lot","vehicle","location","walk back","pin","meter","parking meter","paid parking"),
        about = "Drop a pin where you parked, then get the distance and a compass arrow back to your car later. Saved on your phone.",
        tint = Color(0xFF0284C7), vicon = Icons.Outlined.DirectionsCar),
    HTool("collage", "Collage", "2 to 12 photos in one designed picture", 0, 0,
        listOf("collage","grid","photos together","combine photos","photo grid","layout","story","post","mosaic","strip","frame"),
        about = "Pick 2 to 12 photos, choose a layout and where it's going (Story, Portrait, Square or Wide), and add a caption. Faces stay in frame. Made on your phone.",
        tint = Color(0xFFEC4899), vicon = Icons.Outlined.Dashboard),
    HTool("meme", "Meme Maker", "Funny captions for your photo", 0, 0,
        listOf("meme","funny","caption","joke","top text","bottom text","laugh","lol","make a meme"),
        about = "Pick a photo: Tenzy writes three funny captions for what's in it (or type your own) and shows it in six meme looks so you pick the funniest. Made on your phone.",
        tint = Color(0xFFF59E0B), vicon = Icons.Outlined.EmojiEmotions),
    HTool("faceemoji", "Face Emoji", "You choose which faces", 0, 0,
        listOf("emoji","cover face","hide face","kids","children","privacy","face","sticker on face","before posting"),
        about = "Tenzy finds the faces in a photo; tap to choose which get an emoji, pick a different one per face, or add one where it missed. Saved as a fresh copy with no location data. On your phone.",
        tint = Color(0xFFF59E0B), vicon = Icons.Outlined.Mood),
    HTool("comicstrip", "Comic Strip", "1 to 4 photos into a comic with speech bubbles", 0, 0,
        listOf("comic","cartoon","speech bubble","strip","funny story","panels","comic book","make a comic"),
        about = "Pick 1 to 4 photos: each becomes an inked comic panel with a speech bubble you type, framed like a newspaper strip. One photo makes a funny four-panel story. On your phone.",
        tint = Color(0xFFEF4444), vicon = Icons.Outlined.ChatBubble),
    HTool("billsplit", "Split the Bill", "Snap the receipt, send each share", 0, 0,
        listOf("split","bill","check","receipt","share","owe","friends","restaurant","dinner","tip","tax","divide","venmo","pay back"),
        about = "Photograph the receipt, tap who had what, and send each person what they owe, with tax and tip shared fairly. The shares always add up to the bill to the cent. Read on your phone.",
        tint = Color(0xFF0EA5E9), vicon = Icons.Outlined.ReceiptLong),
    HTool("subfinder", "Subscriptions", "Find what you pay for, cancel the rest", 0, 0,
        listOf("subscription","subscriptions","recurring","monthly","cancel","netflix","spotify","statement","bank","card","charges","save money","renew"),
        about = "Screenshot your bank or card statement and see every subscription you pay for, what it costs a year, when it charges next, and how to cancel. Read on your phone; nothing is uploaded.",
        tint = Color(0xFFDB2777), vicon = Icons.Outlined.Subscriptions),
    HTool("parksign", "Can I Park Here?", "Snap the sign: yes, no, or until when", 0, 0,
        listOf("park","parking","sign","can i park","street cleaning","tow","permit","meter","no parking","time limit","loading zone"),
        about = "Photograph a parking sign, or the whole stack on the pole, and get yes, no, or yes until a time, for right now, with every rule written out to check. Got a time limit? Start a parking timer in one tap.",
        tint = Color(0xFFF59E0B), vicon = Icons.Outlined.LocalParking),
    HTool("inventory", "Home Inventory", "What you own, ready for insurance", 0, 0,
        listOf("inventory","home","insurance","belongings","possessions","valuables","claim","fire","flood","theft","list","rooms","serial"),
        about = "Room by room, photograph what you own; Tenzy names each thing, you add what it's worth. One list with photos and one PDF for your insurer, kept on your phone.",
        tint = Color(0xFF0D9488), vicon = Icons.Outlined.Inventory2),
    HTool("fixit", "Fix It", "Snap a problem, see what it means and the fix", 0, 0,
        listOf("fix","fix it","repair","broken","problem","warning light","dashboard light","check engine","error code","washer error","dishwasher error","router","wifi not working","no internet","stain","remove stain","plant dying","yellow leaves","laundry symbol","care label"),
        about = "Photograph a car warning light, an appliance error code, the router, a stain, a sick plant or a laundry label, or pick it from the list. See what it means, how urgent it is, and the steps to fix it, safest first.",
        tint = Color(0xFFEF4444), vicon = Icons.Outlined.Handyman),
    HTool("accident", "Car Accident Kit", "What to do, their details, photos and a report", 0, 0,
        listOf("car accident","accident","crash","fender bender","collision","insurance claim","other driver","exchange details","accident report","car crash"),
        about = "The calm checklist for the minutes after a crash: the other driver's details read from their license barcode and insurance card, photos of the scene, where and when, and one PDF report for your insurer. Everything stays on your phone.",
        tint = Color(0xFFDC2626), vicon = Icons.Outlined.CarCrash),
    HTool("terms", "What Am I Agreeing To?", "Terms and update emails in plain words", 0, 0,
        listOf("terms","terms of service","privacy policy","agreement","fine print","policy update","updated terms","what am i agreeing to","explain terms","contract","cardholder agreement","arbitration"),
        about = "Paste, screenshot or link a terms page, a privacy policy or a 'we've updated our terms' email. See what it is, what you're agreeing to and what it means for you, with the sentences it found. Next time, see only what changed. Not legal advice.",
        tint = Color(0xFF4F46E5), vicon = Icons.Outlined.Gavel),
    HTool("findphone", "Find My Phone", "Guard it from theft, or ring it when it's lost", 0, 0,
        listOf("find","lost","phone","whistle","ring","misplaced","where is my phone","guard","alarm","thief","pick up","unplug"),
        about = "Whistle and your phone rings loudly, even on silent, with the light flashing. Phone Guard sounds an alarm if someone picks it up or unplugs it. Heard on your phone only, nothing recorded.",
        tint = Color(0xFF7C3AED), vicon = Icons.Outlined.Hearing),
    HTool("invoice", "Invoices & Quotes", "Make a PDF invoice or quote, track unpaid", 0, 0,
        listOf("invoice","bill","client","charge","quote","pdf","payment","freelance","receipt","line item"),
        about = "Make a clean PDF invoice or quote, send it, and see what's still unpaid — your details remembered, totals worked out. Made on your phone; 3 a month free.",
        tint = Color(0xFFEA580C), vicon = Icons.Outlined.ReceiptLong),
    HTool("shrinkvideos", "Shrink Videos", "Only videos: make the biggest ones smaller", 0, 0,
        listOf("shrink","compress","smaller","video","videos","storage","space","free up","gb","hevc","reduce","big","large","full"),
        about = "Find your biggest videos, make them about half the size (checked frame by frame), keep the new copy or the original, and see the space you got back.",
        tint = Color(0xFF8B5CF6), vicon = Icons.Outlined.VideoLibrary),
    HTool("shrinkphotos", "Shrink Photos", "Only photos: make the biggest ones smaller", 0, 0,
        listOf("shrink","compress","smaller","photo","photos","pictures","jpeg","jpg","storage","space","free up","reduce","big","large"),
        about = "Find your biggest photos, make them smaller with the same picture (checked over the whole photo), keep the new copy or the original, and see the space you got back.",
        tint = Color(0xFF0EA5E9), vicon = Icons.Outlined.PhotoLibrary),
    HTool("reclaim", "Free up space", "Shrink the biggest photos and videos together", 0, 0,
        listOf("free up space","free space","gigabytes","storage full","shrink","compress","bulk","batch","biggest","photos","videos","smaller"),
        about = "Scan your phone for the biggest photos and videos, shrink a whole batch at once without losing the picture, see every before and after, then get the space back — the originals go to the trash for 30 days, never deleted for good.",
        tint = Color(0xFF0EA5E9), vicon = Icons.Outlined.CleaningServices),
    HTool("storage", "Storage", "Only looks: what fills your phone, and how much", 0, 0,
        listOf("storage","space","full","breakdown","disk","gb","files","photos","videos","folders","largest","clean"),
        about = "A clear map of what's using your space — photos, videos, the biggest folders and largest files — so you know what to clear.",
        tint = Color(0xFF10B981), vicon = Icons.Outlined.PieChart),
    HTool("animate", "Animate", "Your pictures start to move", 0, 0,
        listOf("animate","animation","slideshow","photo video","3d","cube","flipbook","flip book","polaroid","carousel","card flip","doors","ken burns","page turn","photos to video","montage","memories"),
        about = "Pick photos and a style and Tenzy makes a video: a real 3D cube turning, a flipbook riffling on a table, cards flipping, doors opening, Polaroids dropping onto a pile — or one of 20 smooth and fun transitions. Made on your phone.",
        tint = Color(0xFF6366F1), vicon = Icons.Outlined.ViewInAr),
    HTool("gifmaker", "GIF Maker", "Video → looping GIF", 0, 0,
        listOf("gif","video","animation","loop","convert","share","clip","meme"),
        about = "Pick a short video and Tenzy turns it into a smooth looping GIF, made on your phone.",
        tint = Color(0xFFDB2777), vicon = Icons.Outlined.Gif),
    HTool("post", "Social Video", "One video, ready for every app you post on", 0, 0,
        listOf("post it","post","tiktok","instagram","reels","reel","stories","story","youtube","shorts","facebook","snapchat","whatsapp status","linkedin","threads","pinterest","share video","upload","social"),
        about = "Pick every app you post on and a video. Tenzy makes it the right shape, length and size for TikTok, Instagram, YouTube, Facebook, Snapchat, WhatsApp, X, Threads, LinkedIn or Pinterest, then opens that app on it, with your caption copied.",
        tint = Color(0xFFE1306C), vicon = Icons.Outlined.IosShare),
    HTool("beatreel", "Beat Reel", "Your clips and photos, in time with a song", 0, 0,
        listOf("reel","reels","beat","music video","montage","tiktok","shorts","highlights","slideshow","music","combine videos","join videos","edit"),
        about = "Pick a few clips and photos, pick the music, and Tenzy cuts them into a tall reel — every cut on the beat. The music is Tenzy's own, made on your phone.",
        tint = Color(0xFF8B5CF6), vicon = Icons.Outlined.MusicNote),
    HTool("trailer", "Movie Trailer", "Your clips as an epic trailer", 0, 0,
        listOf("trailer","movie trailer","film trailer","in a world","coming soon","epic","cinematic","narrator","voiceover","movie","film","teaser","intro video"),
        about = "Pick a few clips and photos and name your film: Tenzy makes a half-minute trailer with title cards, a deep narrator and its own score — all on your phone.",
        tint = Color(0xFFF59E0B), vicon = Icons.Outlined.Movie),
    HTool("funny", "Funny Moments", "Record scratch, dramatic zoom, crickets…", 0, 0,
        listOf("funny","funny moment","joke","comedy","record scratch","freeze frame","that's me","dramatic zoom","crickets","awkward","air horn","boing","ba dum tss","rimshot","meme video","prank","laugh"),
        about = "Pick a video and a classic joke — a record-scratch freeze, a dramatic zoom, crickets, air horns — and Tenzy finds the funniest moment and puts it in with its sound.",
        tint = Color(0xFFF59E0B), vicon = Icons.Outlined.TheaterComedy),
    HTool("videofx", "Video Studio", "Funny faces, backgrounds, music, looks", 0, 0,
        listOf("video studio","video effects","effects","filter","filters","face filter","funny face","big head","sunglasses","crown","bunny ears","puppy","background music","add music","music","change background","look","color grade","cinematic","vintage","film grain","vhs","zoom","words on video","caption","glow"),
        about = "Make faces funny, swap what's behind you, add Tenzy's music or your own song, a look and words — watch a preview, save it, and post it. All made on your phone.",
        tint = Color(0xFF8B5CF6), vicon = Icons.Outlined.AutoAwesome),
    HTool("texttools", "Text Tools", "Capitals, extra spaces and a word count", 0, 0,
        listOf("text","case","uppercase","lowercase","title case","trim","spaces","line breaks","reverse","word count","character count","clean","format"),
        about = "Paste text and fix it fast — change the case, strip extra spaces and line breaks, reverse it, or just count the words and characters.",
        tint = Color(0xFF0D9488), vicon = Icons.Outlined.TextFields),
    HTool("myphone", "My Phone", "Battery, space, model and network", 0, 0,
        listOf("phone","device","info","specs","battery","storage","ram","memory","model","android","screen","hardware","about"),
        about = "A clear read-out of your phone — battery, storage, RAM, screen, model and network — with a one-tap copy for support.",
        tint = Color(0xFF475569), vicon = Icons.Outlined.PhoneAndroid),
    HTool("hearing", "Sound Boost", "Through your earphones", 0, 0,
        listOf("boost","amplify","amplifier","sound","listen","loud","louder","lecture","tv","quiet","earbuds","mic"),
        about = "Picks up the sound around you and plays it louder in your earbuds, at a level you control — a quiet talk, a far TV. Best with wired or low-latency earbuds.",
        tint = Color(0xFF0891B2), vicon = Icons.Outlined.Hearing),
    HTool("quick", "Quick Buttons", "Light, camera and hotspot on big buttons", 0, 0,
        listOf("quick","buttons","easy","flashlight","torch","brightness","camera","selfie","video","hotspot","shortcut","toggle","web page","website","bookmark","home screen icon"),
        about = "The things you reach for in a hurry on big one-tap buttons — flashlight, brightness, camera, selfie, video, hotspot, and a web page on your Home screen.",
        tint = Color(0xFF7C3AED), vicon = Icons.Outlined.GridView),
    HTool("more", "Everything else", "The rest of the toolbox", 0, 0,
        listOf("more","everything","else","other","extra","pro camera","color vision","long screenshot","price check","gps","identify","see and read","lens"),
        about = "A handful of more specialized tools, kept together here so the main grid stays tidy — tap in to find them.",
        tint = Color(0xFF64748B), vicon = Icons.Outlined.Apps),
    HTool("brief", "Morning Summary", "One note each morning: birthdays, what's due, your car", 0, 0,
        listOf("morning","summary","brief","daily","today","my day","agenda","digest","birthday","birthdays","overview","wake"),
        about = "One short note each morning with what matters today — late invoices, birthdays, your parked car and a tidy-up nudge. Set it once and it just comes.",
        tint = Color(0xFFF59E0B), vicon = Icons.Outlined.WbSunny),
    HTool("pdfpages", "Organize Pages", "Turn pages, or take some out", 0, 0,
        listOf("organize","pages","reorder","rotate","delete page","remove page","merge","combine","split","blank page","pdf"),
        about = "Reorder, rotate or remove pages, add another PDF, drop blank pages or split into single pages — then save a clean new PDF.",
        tint = Color(0xFF2563EB), vicon = Icons.Outlined.Layers),
    HTool("pdfconvert", "Convert", "Send one page, or copy its words", 0, 0,
        listOf("convert","pdf to jpg","pdf to image","pdf to photo","pdf to text","extract text","copy text","pdf"),
        about = "Turn every page into a photo, or pull out the text to copy — a scan's words are read right on your phone.",
        tint = Color(0xFF0EA5E9), vicon = Icons.Outlined.Transform),
    HTool("pdfprotect", "Protect", "It opens only with your password", 0, 0,
        listOf("password","protect","lock","encrypt","unlock","secure","pdf"),
        about = "Lock a PDF with a password so only people you tell can open it — or take the lock off one you know the password to.",
        tint = Color(0xFF7C3AED), vicon = Icons.Outlined.Lock),
    // 14 Dec: the iPhone's PDF tools, each with its own page (the old "Sign & fill" tab inside Docs & Capture is gone).
    HTool("pdfsign", "Sign PDF", "Write your name with your finger", 0, 0,
        listOf("sign","signature","signing","e-sign","esign","sign a document","initial","initials","contract","agreement","lease","date","pdf"),
        about = "Your signature, the date or any text on any page — drag it where it goes.",
        tint = Color(0xFFEF4444), vicon = Icons.Outlined.Draw),
    HTool("pdfform", "Fill a Form", "No printer needed", 0, 0,
        listOf("fill a form","fill in","form filler","application","tax form","checkbox","tick boxes","fillable","questionnaire","enrollment","form","pdf"),
        about = "Type into a PDF form's boxes, tick its checkboxes, pick its options.",
        tint = Color(0xFFEF4444), vicon = Icons.Outlined.FactCheck),
    HTool("pdfredact", "Redact PDF", "Really gone, not just covered", 0, 0,
        listOf("redact","redaction","black out","hide","censor","pdf","private","confidential","remove","text","leak","cover","account number"),
        about = "Black out anything — the hidden text is destroyed, not just covered over.",
        tint = Color(0xFFEF4444), vicon = Icons.Outlined.VisibilityOff),
    HTool("pdfannotate", "Annotate PDF", "Highlight and draw on a PDF", 0, 0,
        listOf("annotate","annotation","highlight","highlighter","marker","markup","mark up","draw","drawing","pen","freehand","note","notes","comment","pdf"),
        about = "Highlight a line or draw on the page — the marks are written into the file.",
        tint = Color(0xFFEF4444), vicon = Icons.Outlined.BorderColor),
    HTool("pdfsearchable", "Make Searchable", "Find and copy the words in a scan", 0, 0,
        listOf("searchable","make searchable","ocr","selectable text","copy text from scan","find text","scanned","text layer","scan","pdf"),
        about = "Turn a scanned PDF into one you can search and copy text from.",
        tint = Color(0xFFEF4444), vicon = Icons.Outlined.FindInPage),
    HTool("fitit", "Fit Under a Limit", "Shrink any file under an upload limit", 0, 0,
        listOf("fit it","compress","size","mb","kb","limit","upload","email","shrink","reduce","smaller","too big","pdf","photo","video","fit","attachment"),
        about = "Shrink a photo, video, or PDF to land just under the size limit you need.",
        tint = Color(0xFF8B5CF6), vicon = Icons.Outlined.Compress),
    HTool("vault", "Vault", "Lock away private photos and files", 0, 0,
        listOf("vault","secure","private","lock","hidden","photos","notes","files","secret","password","pin","passport expiry","safe","fingerprint"),
        about = "Notes, secrets, photos, videos and files — sealed, opened only with your screen lock.",
        tint = Color(0xFF14B8A6), vicon = Icons.Outlined.EnhancedEncryption),
    HTool("scenes", "Put Me In…", "A funny picture of you or anyone", 0, 0,
        listOf("put me in","scene","funny","cartoon","jail","plane","toilet","bull","superhero","romantic","scary","fire","astronaut","wanted poster","situation","prank"),
        about = "Put anyone in a funny scene — jail, a bull chase, a wanted poster, outer space.",
        tint = Color(0xFFEC4899), vicon = Icons.Outlined.TheaterComedy),
    HTool("pricewatch", "Price Watch", "Get told when it drops", 0, 0,
        listOf("price watch","price drop","price alert","tell me when","watch a price","deal alert","cheaper","back in stock","track price","rate alert","web page","notify me"),
        about = "Tell me when a price on a web page drops — set it once; the phone checks quietly.",
        tint = Color(0xFFF97316), vicon = Icons.Outlined.NotificationsActive),
    HTool("mileage", "Business Miles", "Log drives, see a rough deduction", 0, 0,
        listOf("mileage","miles","mile log","mileage log","drive","driving","trip","business miles","irs","deduction","tax","car","odometer","reimbursement","expense","accountant","small business","self employed","1099"),
        about = "Log a drive in seconds. See your miles and a rough deduction, and send the year to your accountant.",
        tint = Color(0xFF0D9488), vicon = Icons.Outlined.DirectionsCar),
    HTool("pricelist", "Price List", "Your prices, as a PDF and on invoices", 0, 0,
        listOf("price list","prices","price sheet","rate card","rates","menu of services","services","products","catalog","quote","small business","what I charge","pricing"),
        about = "What you sell or charge, with prices. Send it as a PDF, and pick from it on an invoice.",
        tint = Color(0xFF0D9488), vicon = Icons.Outlined.ListAlt),
    HTool("zipmaker", "Make a Zip", "Many files, sent as one", 0, 0,
        listOf("zip","compress","archive","bundle","many files","attachment","send files"),
        about = "Put photos, PDFs or any files into one zip, to send as a single attachment.",
        tint = Color(0xFF64748B), vicon = Icons.Outlined.FolderZip),
) + com.handytools.app.tools.audio.AUDIO_TOOLS + PARITY_TOOLS + com.handytools.app.tools.health.HealthTools.tools   // the iPhone's audio tools (tools/audio) and the tools Android was missing (ui/ParityTools.kt)

/** The tools folded into the "Scan & Sort" tile — snap paper, get data/actions back. Off the main
 *  grid but reached from Scan & Sort and by search; kept here for PowerToolPage + group rendering. */
val SCANSORT_TOOLS = listOf(
    HTool("scancsv", "Data Grabber", "A photo of a table into a spreadsheet", R.drawable.ic_scancsv, R.drawable.card_scancsv,
        listOf("data","table","csv","spreadsheet","receipt","list","rows","columns","scan","extract","grab","ocr","excel"),
        about = "Photograph a receipt, list or simple table and turn it into a spreadsheet-ready CSV you can fix and share — read entirely on your phone."),
    HTool("receipts", "Receipts", "Proof of what you paid, for when it breaks", R.drawable.ic_receipts, R.drawable.card_receipts,
        listOf("receipt","receipts","warranty","warranties","proof of purchase","store","expiry","expires","return","refund","appliance","guarantee"),
        about = "File receipts and never miss a warranty — snap the receipt, Tenzy keeps it and reminds you before the warranty or return window runs out."),
    HTool("sorted", "Sorted", "Snap a bill → calendar", R.drawable.ic_sorted, R.drawable.card_sorted,
        listOf("sorted","bill","letter","mail","appointment","notice","invoice","due","deadline","calendar","remind","reminder","scan","amount","pay","admin","paperwork"),
        about = "Snap a bill, letter or appointment and Sorted pulls out the due date and amount and drops a reminder on your calendar."),
    HTool("translate", "Translate", "Text, camera & conversation", R.drawable.tool_translate, R.drawable.card_translate,
        listOf("translate","translation","language","languages","text","camera","photo","conversation","speak","interpret","foreign","phrase"),
        about = "Translate typed text, text in a photo, or a live back-and-forth conversation between two languages — on your phone."),
)

/** The tools folded into the "Everything else" tile. Reached from that tile and by search. */
val MORE_TOOLS = listOf(
    HTool("lens", "See & Read", "Hear any text, or just its main points", R.drawable.ic_lens, R.drawable.card_lens,
        listOf("read","see","lens","ocr","text","photo","listen","read aloud","tts","speak","gist","summarize","summary","accessibility","magnify"),
        about = "Grab text from a photo or paste it, then listen to it read aloud or boil it down to the gist — all on your phone."),
    HTool("identify", "Identify", "Plants, animals and things, from a photo", R.drawable.ic_identify, R.drawable.card_identify,
        listOf("identify","what is this","recognize","plant","flower","tree","animal","dog","breed","bug","insect","object","landmark","barcode","product","scan","camera","lookup"),
        about = "Point a photo at something and know what it is — everyday objects, plants, animals and products, recognized on your phone, with a one-tap web lookup."),
    HTool("gpsdash", "GPS Dashboard", "Speed, heading & altitude", R.drawable.ic_gpsdash, R.drawable.card_gpsdash,
        listOf("gps","speed","speedometer","heading","bearing","altitude","elevation","hud","trip","drive","bike","hike","mph","kph","km/h","dashboard","location"),
        about = "A live read-out of your speed, heading, altitude and GPS fix quality for a drive, ride or hike — straight from the phone's GNSS, nothing uploaded."),
    HTool("pricecheck", "Price Check", "Best value per unit", R.drawable.ic_pricecheck, R.drawable.card_pricecheck,
        listOf("price","unit price","compare","deal","cheaper","per 100g","per litre","per unit","budget","shopping","grocery","value","cost","bulk"),
        about = "Enter the price and size of two or more products and Tenzy works out the real cost per 100 g, per liter or per unit — so the bigger pack can't trick you."),
    HTool("stitch", "Long Screenshot", "Stitch shots into one", R.drawable.ic_stitch, R.drawable.card_stitch,
        listOf("long screenshot","stitch","scroll","combine","merge","tall","chat","thread","conversation","full page","screenshots","join"),
        about = "Stitch a set of scrolling screenshots into one tall image — Tenzy finds the overlap between each shot and joins them seamlessly, so a chat or page reads as one picture."),
    HTool("colorvision", "Color Vision", "Name a color, or see it another way", R.drawable.ic_colorvision, R.drawable.card_colorvision,
        listOf("color","colour","blind","colorblind","colourblind","daltonize","correct","vision","red green","protan","deutan","tritan","accessibility"),
        about = "Shifts colors that look alike into ones you can tell apart — pick a photo, pick which colors, and compare. Tap any spot to name its color. All on your phone."),
    HTool("procam", "Pro Camera", "Set the light and speed yourself", R.drawable.ic_procam, R.drawable.card_procam,
        listOf("camera","pro","manual","iso","shutter","exposure","raw","long exposure","night","photography","sensor","aperture"),
        about = "Manual control of the camera sensor — ISO and shutter speed with a live preview — on phones that allow it, falling back to auto elsewhere. Photos save to your gallery."),
) + com.handytools.app.tools.health.HealthTools.moreTools

/** The payment wall, iPhone-style: a few basic tools are free, the rest need Pro. The Builder's
 *  first two custom tools stay free too (see [com.handytools.app.tools.builder.BuilderLimits]).
 *  One place to tune the split — change [FREE] and both the badges and the gate follow. */
object ToolGate {
    val FREE: Set<String> = setOf("fileviewer", "codes", "instruments", "cleanup", "myphone", "findphone",
        "pdfsign", "vault",
        "docs", "translate", "identify", "parked", "gpsdash", "flashlight",
        "sticker", "menu", "seeread", "measure")   // free on the iPhone too (Tool.freeIDs)
    /** Open to everyone with a monthly allowance the tool counts itself (Invoices: 3 a month), like the iPhone. */
    val METERED: Set<String> = setOf("invoice")
    private val CATALOG: Set<String> by lazy { (TOOLS + SCANSORT_TOOLS + MORE_TOOLS).map { it.route }.toSet() }
    /** A catalog tool that isn't in the free set — shows a lock for non-Pro users. */
    fun isPro(route: String): Boolean = route in CATALOG && route !in FREE && route !in METERED
    /** True when this route should show the unlock screen instead of the tool right now. */
    fun locked(route: String): Boolean = isPro(route) && !com.handytools.app.ToolsOpen.now()
}

/** Tools that aren't on the home grid but still render through PowerToolPage (e.g. opened from
 *  another tool). They need scaffold metadata so the shared page shows THEIR header, not the first
 *  grid tool's. Looked up alongside TOOLS by PowerToolPage. */
val EXTRA_TOOLS = listOf(
    HTool("details", "Ask for details", "Birthdays, numbers and more, from the person", 0, 0,
        about = "Send a friend or contact a link; they fill in only what they want and send it back. Tap their reply to save it to Contacts. Nothing is stored online.",
        tint = Color(0xFFDB2777), vicon = Icons.Outlined.Cake),
    HTool("flashlight", "Flashlight", "Torch, patterns, Morse & more", R.drawable.tool_flashlight, R.drawable.card_flashlight,
        about = "The real camera torch: tap on, pick a light pattern (steady, strobe, SOS, beacon, pulse), set the brightness, flash a Morse message, turn the whole screen into a light, or use the front camera as a mirror."),
)

/** Every tool's scaffold metadata, grid + folded-in, for PowerToolPage lookup. */
val ALL_TOOLS = (TOOLS + SCANSORT_TOOLS + MORE_TOOLS + EXTRA_TOOLS).map { com.handytools.app.tools.health.HealthTools.worded(it) }

/** Everything a user can search for and open directly — grid tiles plus the tools folded into the
 *  Scan & Sort and Everything-else groups. */
/** 25 Dec: the Flashlight is a real tool but was in none of these lists, so "turn on the torch" couldn't find it anywhere: it's searchable now. */
val SEARCHABLE = (TOOLS + SCANSORT_TOOLS + MORE_TOOLS + EXTRA_TOOLS.filter { it.route == "flashlight" }).map { com.handytools.app.tools.health.HealthTools.worded(it) }

/** Count of real, usable tools (excludes the two group-launcher tiles, which aren't themselves tools). */
val TENZY_TOOL_COUNT = (TOOLS + SCANSORT_TOOLS + MORE_TOOLS).count { it.route != "scansort" && it.route != "more" }

/** Every search box ranks by meaning first (the iPhone's, 10 Dec): whole words, word families, typos. One plain word
 *  keeps the tuned letter ranking in front; the letter ranking also answers when meaning finds nothing. */
fun searchTools(raw: String): List<HTool> {
    val letters = letterSearchTools(raw)
    // Test report TZ-08: "free up" found unrelated tools — the tile's job name ("Free up space") is searched too.
    val docs = SEARCHABLE.map { MeaningSearch.Doc(it.route, MeaningSearch.Kind.TOOL, listOfNotNull(HomeShelves.jobName(it.route), it.name).distinct().joinToString(" "),
        it.blurb, it.keywords) }
    val hits = MeaningSearch.rank(raw, docs, MeaningSearch::synonyms)
    val byId = SEARCHABLE.associateBy { it.route }
    // A sentence: the one understanding Describe uses leads (Ask), so search and Describe name the same tool first (same as the iPhone).
    if (MeaningSearch.core(com.handytools.app.tools.builder.PlanReader.english(raw)).size >= 2) {
        val lead = com.handytools.app.tools.builder.Ask.order(raw).take(1).mapNotNull { byId[it] }
        if (lead.isNotEmpty()) return (lead + hits.mapNotNull { byId[it.id] } + letters).distinctBy { it.route }
    }
    if (hits.isEmpty()) return letters
    if (MeaningSearch.core(raw).size <= 1 && letters.isNotEmpty()) {
        return letters + hits.mapNotNull { byId[it.id] }.filter { t -> letters.none { it.route == t.route } }
    }
    val order = letters.withIndex().associate { it.value.route to it.index }
    return hits.sortedWith(compareByDescending<MeaningSearch.Hit> { it.score }.thenBy { order[it.id] ?: Int.MAX_VALUE })
        .mapNotNull { byId[it.id] }.distinctBy { it.route }
}

/** The older letter-match ranking. */
fun letterSearchTools(raw: String): List<HTool> {
    val query = raw.lowercase().trim().replace("wi-fi", "wifi")
    if (query.isEmpty()) return emptyList()
    val tokens = query.split(" ").filter { it.length >= 2 }
    fun score(t: HTool): Int {
        // The name on its tile and page counts like its own; "Wi-Fi" is found by "wifi".
        val name = (HomeShelves.jobName(t.route).orEmpty() + " " + t.name).lowercase().replace("-", "").trim(); val blurb = t.blurb.lowercase().replace("-", "")
        var s = 0
        if (name == query) s += 1000
        if (name.startsWith(query)) s += 500
        if (name.contains(query)) s += 250
        if (t.keywords.contains(query)) s += 200
        for (tok in tokens) {
            if (name.contains(tok)) s += 120
            for (k in t.keywords) { if (k == tok) s += 90 else if (k.contains(tok) || (k.length >= 4 && tok.contains(k))) s += 45 }
            if (blurb.contains(tok)) s += 25
        }
        // The two group tiles come after the tools they hold.
        return if (t.route == "scansort" || t.route == "more") s / 3 else s
    }
    return SEARCHABLE.map { it to score(it) }.filter { it.second > 0 }.sortedByDescending { it.second }.let { all -> all.filter { it.second * 5 >= all.first().second } }.map { it.first }
}

@Composable
fun HomeScreen(onOpen: (String) -> Unit) {
    val premium = com.handytools.app.ToolsOpen.watch()
    var query by remember { mutableStateOf("") }
    val results = if (query.trim().isEmpty()) TOOLS else searchTools(query)
    // Test report TZ-06: saved, so opening a tool from Settings (or Build) and coming back lands on that same tab,
    // not Home with Settings' old state showing through on the next switch.
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }   // 0 Home · 1 My stuff · 2 Settings · 3 See all
    // An alert or a shortcut to My stuff opens that tab.
    LaunchedEffect(HomeAsk.tab) { HomeAsk.tab?.let { tab = it; HomeAsk.tab = null } }

    val dark = MaterialTheme.colorScheme.background.let { it.red + it.green + it.blue < 1.5f }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // A soft wash in the current theme's primary colour so the home page has some life AND follows
        // the selected theme. It used to paint a fixed dark image, which is why themes never reached it.
        // The Figma design's aurora (12 Dec): a violet glow from the top that fades into the page, over the theme's own
        // soft wash so a picked theme still shows through.
        Box(
            Modifier.fillMaxSize()
                // On a light page only the violet at the top: the dark middle turned the rest gray.
                .background(Brush.verticalGradient(0f to Color(0xFF7B5CFF).copy(alpha = if (dark) 0.30f else 0.22f), 0.55f to (if (dark) Color(0xFF2A1F6B).copy(alpha = 0.18f) else Color.Transparent), 1f to Color.Transparent))
        )
        Box(
            Modifier.fillMaxWidth().fillMaxHeight(0.42f).align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        0f to MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                        1f to Color.Transparent
                    )
                )
        )
        Column(Modifier.fillMaxSize()) {
          // Build-first shell: Build (the maker) is home, Search finds standalone tools, Settings holds
          // the map + themes + plan. One screen each, no horizontal rails — the whole app from one bar.
          // The bar below stands on the phone's own bar, so that space is spoken for: a page above it that kept its own
          // left a dead strip (three times the phone's bar on Settings, 1.0.24). While typing, the keyboard takes the bar's place.
          val typing = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
          Box(Modifier.weight(1f).fillMaxWidth().testTag("tab-page").then(if (typing) Modifier else Modifier.consumeWindowInsets(WindowInsets.navigationBars))) {
            when (tab) {
                // Home (23 Nov, same design as the iPhone): For you, every tab on screen, tiles named for the job.
                0 -> HomeTabsScreen(onOpen = { r -> if (r == "mystuff") tab = 1 else onOpen(r) }, onBuild = { said -> com.handytools.app.tools.builder.BuilderHandoff.ask = said; onOpen("builder") }, onSeeAll = { tab = 3 })
                // Test report TZ-05: Back on Build or Settings goes Home first, instead of leaving the app.
                // (Registered before the screen, so the screen's own Back — closing a sheet — still wins.)
                // My stuff (the iPhone's middle tab, 12 Dec): your helpers, reminders, autoruns, results and sheets.
                1 -> { androidx.activity.compose.BackHandler { tab = 0 }; MyStuffScreen(onOpen = onOpen) }
                2 -> { androidx.activity.compose.BackHandler { tab = 0 }; SettingsScreen(onOpen = onOpen) }
                // Home › See all: every helper by tab, searchable; Back (or the system back) returns Home.
                3 -> { androidx.activity.compose.BackHandler { tab = 0 }; AllHelpersScreen(onOpen = onOpen, onBack = { tab = 0 }) }
                else -> Column(Modifier.fillMaxSize().statusBarsPadding()) {
            // Search
            TextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text(com.handytools.app.I18n.f("Search %@ tools", TENZY_TOOL_COUNT)) },
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = Handy.palette.textSecondary) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Clear") } },
                singleLine = true, keyboardOptions = KeyboardOptions.Default, shape = RoundedCornerShape(50),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface, unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = HandyTokens.Gutter).padding(bottom = HandyTokens.Space8)
            )

            if (query.isBlank()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = HandyTokens.Gutter).padding(bottom = HandyTokens.Space8)
                        .clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                        .clickable { onOpen("builder") }.padding(HandyTokens.Space12),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Bolt, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(HandyTokens.Space8))
                    Column(Modifier.weight(1f)) {
                        Text(com.handytools.app.I18n.t("Build your own tool"), style = MaterialTheme.typography.titleSmall)
                        Text(com.handytools.app.I18n.t("Describe it or snap steps together"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                    }
                }
            }
            if (results.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(HandyTokens.Space24), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(HandyTokens.Space48))
                    Icon(Icons.Outlined.Search, null, tint = Handy.palette.textSecondary, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.height(HandyTokens.Space8))
                    Text(com.handytools.app.I18n.t("No tools match") + " \"$query\"", color = Handy.palette.textSecondary)
                }
            } else {
                // Fit every tool on one page: size each card so all rows land inside the viewport (no
                // scroll for the full 10), and only fall back to scrolling if there are ever more rows
                // than fit. Cards keep a sensible min height so they never collapse to a sliver.
                BoxWithConstraints(Modifier.weight(1f)) {
                    val rows = (results.size + 1) / 2
                    val pad = HandyTokens.Gutter
                    val gap = HandyTokens.Space12
                    val fitH = (maxHeight - pad * 2 - gap * (rows - 1).coerceAtLeast(0)) / rows.coerceAtLeast(1)
                    // Floor is set so the icon, title and a full two-line blurb always fit — below this
                    // the blurb would be clipped, so we scroll instead of cramming.
                    val cardH = fitH.coerceIn(120.dp, 168.dp)
                    val scroll = cardH * rows + gap * (rows - 1).coerceAtLeast(0) + pad * 2 > maxHeight
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier.fillMaxSize(),
                        userScrollEnabled = scroll,
                        contentPadding = PaddingValues(pad),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                        verticalArrangement = Arrangement.spacedBy(gap)
                    ) {
                        items(results, key = { it.route }) { t -> PowerToolCard(t, cardH) { onOpen(t.route) } }
                    }
                }
            }
                }
            }
          }
          if (!typing) TenzyTabBar(tab) { tab = it }
        }
    }
}

/** The one bar the whole app runs from: Build (the maker, home), Search (standalone tools),
 *  Settings (map + themes + plan). Matches the iPhone tab bar so both phones feel the same. */
@Composable
private fun TenzyTabBar(selected: Int, onSelect: (Int) -> Unit) {
    val items = listOf(
        Triple(0, Icons.Outlined.Home, "Home"),
        Triple(1, Icons.Outlined.Inventory2, "My stuff"),
        Triple(2, Icons.Outlined.Settings, "Settings")
    )
    // Spec §4: a floating glass bar (r=32) inset 16dp, three tabs — the active one a full lime pill
    // with dark-ink icon + label, the rest transparent with lavender icon + label. As the iPhone.
    val aurora = isAurora()
    Row(
        Modifier.fillMaxWidth().testTag("tab-bar").navigationBarsPadding()
            .padding(horizontal = HandyTokens.Space16, vertical = HandyTokens.Space8)
            .then(if (aurora) Modifier.glass(32.dp) else Modifier.background(MaterialTheme.colorScheme.surface, CircleShape))
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { (i, icon, label) ->
            val on = i == selected
            val tint = if (on) HandyColors.OnAccent else Handy.palette.textSecondary
            Column(
                Modifier.weight(1f).clip(CircleShape).background(if (on) HandyColors.Accent else Color.Transparent)
                    .clickable { onSelect(i) }.heightIn(min = 52.dp).padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // "Home" alone is also an address label (Contacts) and translates as a place; the tab has its own word.
                val shown = if (label == "Home") com.handytools.app.I18n.t("Home (tab)").let { if (it == "Home (tab)") "Home" else it }
                            else com.handytools.app.I18n.t(label)
                Icon(icon, shown, tint = tint, modifier = Modifier.size(20.dp))
                Spacer(Modifier.height(2.dp))
                Text(shown, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = tint, maxLines = 1)
            }
        }
    }
}

/** Approved card (HTML prototype v4): the kit's 1290×440 art has its glow + line-art on the
 *  right third, so a 2-column card crops anchored to the RIGHT edge — never center — and a
 *  bottom-only scrim keeps the art visible while the name stays crisp. */
// Aurora tile duotones — each tool keeps the same pair (stable by route), spread across Aurora's
// palette, so the home grid reads as one colourful set on the near-black ground. Matches iOS.
private val AURORA_TILES = listOf(
    listOf(Color(0xFF7B5CFF), Color(0xFF4F2BD6)), listOf(Color(0xFFFF4FA3), Color(0xFFB5247A)),
    listOf(Color(0xFF2BD4FF), Color(0xFF1C7FC2)), listOf(Color(0xFFBFE645), Color(0xFF7FA015)),
    listOf(Color(0xFFFF8A5C), Color(0xFFD64F2B)), listOf(Color(0xFF5CFFC2), Color(0xFF1CB98A)),
    listOf(Color(0xFFB15CFF), Color(0xFF7A24D6))
)
private fun auroraTile(route: String): List<Color> =
    AURORA_TILES[((route.hashCode() % AURORA_TILES.size) + AURORA_TILES.size) % AURORA_TILES.size]

@Composable
private fun PowerToolCard(tool: HTool, height: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    // Icon scales a little with the card so a shorter (fit-to-page) card still looks balanced.
    val iconSize = (height.value * 0.32f).coerceIn(34f, 54f).dp
    val premium = com.handytools.app.ToolsOpen.watch()
    Box(
        Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF0D0D16)).clickable(onClick = onClick)
    ) {
        // Aurora shows flat per-tool gradient tiles (its signature look, matching iOS) instead of the
        // photographic card art, so skip the art and go straight to the gradient when it's active.
        val aurora = LocalTenzyTheme.current == TenzyTheme.AURORA
        val cardRes = if (aurora) 0 else themedCardRes(tool.route).let { if (it != 0) it else tool.cardRes }
        if (cardRes != 0) {
            Image(
                painterResource(cardRes), null, modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop, alignment = Alignment.CenterEnd
            )
        } else {
            // No bespoke card art (Aurora, or new + brought-back tools): a soft diagonal gradient — an
            // Aurora duotone when that theme is on, else the tool's own tint — so the tile still reads
            // as designed rather than a flat black box.
            val g = if (aurora) auroraTile(tool.route) else {
                val base = if (tool.tint != Color.Unspecified) tool.tint else HandyColors.Accent
                listOf(base.copy(alpha = 0.95f), base.copy(alpha = 0.5f))
            }
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(g)))
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0.30f to Color.Transparent, 1f to Color(0xD6060610))
            )
        )
        // Icon pinned to the top-left. Kept in its own aligned node (not a SpaceBetween column) so it
        // can never push the text past the bottom edge. Drawable art when present, else the Material
        // fallback icon for tiles without bespoke art.
        val iconRes = themedIconRes(tool.route).let { if (it != 0) it else tool.iconRes }
        if (iconRes != 0) {
            Image(
                painterResource(iconRes), null,
                modifier = Modifier.align(Alignment.TopStart).padding(14.dp).size(iconSize)
            )
        } else if (tool.vicon != null) {
            Icon(
                tool.vicon, null, tint = Color.White,
                modifier = Modifier.align(Alignment.TopStart).padding(14.dp).size(iconSize)
            )
        }
        // Title + blurb pinned to the bottom. Anchoring here guarantees the full two-line description
        // always sits inside the card — if space is ever tight it's the gap above that shrinks, never
        // the words that get clipped.
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(14.dp)) {
            Text(com.handytools.app.I18n.t(tool.name), color = Color.White, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(com.handytools.app.I18n.t(tool.blurb), color = Color(0xCCFFFFFF), style = MaterialTheme.typography.bodySmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        // Pro badge, top-right — a free user sees at a glance which tools need Pro before tapping.
        if (ToolGate.isPro(tool.route) && !premium) {
            Text(
                com.handytools.app.I18n.t("PRO"), color = HandyColors.OnAccent, style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
                    .background(HandyColors.Accent, RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

/** Launcher page for a group tile (Scan & Sort, Everything else): lists the group's tools as tappable
 *  rows that open the real tool. The sub-tools keep their own screens and routes — this just gathers
 *  them under one grid tile. Uses PowerToolPage so it shares the standard header + themed backdrop. */
@Composable
fun GroupScreen(route: String, entries: List<HTool>, onOpen: (String) -> Unit) {
    PowerToolPage(route) {
        entries.forEach { t ->
            HCard(Modifier.fillMaxWidth().clickable { onOpen(t.route) }) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    val rowIcon = artRes(ART[t.route])
                    if (rowIcon != 0) {
                        Image(painterResource(rowIcon), null, Modifier.size(40.dp))
                    } else (routeIcon(t.route) ?: t.vicon)?.let { Icon(it, null, tint = HandyColors.Accent, modifier = Modifier.size(30.dp)) }
                    Spacer(Modifier.width(HandyTokens.Space12))
                    Column(Modifier.weight(1f)) {
                        Text(com.handytools.app.I18n.t(HomeShelves.jobName(t.route) ?: t.name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface)
                        Text(com.handytools.app.I18n.t(t.blurb), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                    }
                    Icon(Icons.Outlined.ChevronRight, null, tint = Handy.palette.textSecondary)
                }
            }
            Spacer(Modifier.height(HandyTokens.Space8))
        }
    }
}

/** Which of Home's tabs to open, asked for from outside it. */
object HomeAsk { var tab by mutableStateOf<Int?>(null); /** "sheets" or "results": open that list on My stuff. */ var list by mutableStateOf<String?>(null) }
