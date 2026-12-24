import Foundation

/// The nearest tools to what someone asked for, when nothing can be built or the plan isn't it. The same as Android's NearTools.kt (24 Dec), under our
/// own tools' ids. Each tool is known by a few sentences people say when they want it; the request is compared with those sentences, rare words
/// counting most. No rules to keep up: a tool that isn't found gets another sentence here. Pure, tested.
enum NearTools {
    /// Tool id to what people say for it.
    static let said: [String: [String]] = [
        "sticker": ["make a sticker of my dog", "whatsapp stickers from my photos", "turn my face into a sticker"],
        "menu": ["read this menu", "translate the dishes on a menu", "what can I eat here", "which dish has no nuts"],
        "contacts": ["back up my contacts", "save my contacts to a file", "merge duplicate contacts", "find a phone number in my contacts", "export my contacts", "move my contacts to a new phone"],
        "cards": ["save a business card", "scan a visiting card into my contacts", "add this card to my address book"],
        "textstudio": ["fix my spelling and grammar", "correct the mistakes in this text", "reply to this email", "answer this message", "make my message more polite", "rewrite this text", "shorten this text", "make this text longer", "turn my notes into a letter", "write an email", "write a thank you note", "subject line for my email", "explain this in plain english", "count the words", "how many words is this essay", "make text all capitals", "lower case", "remove extra spaces", "remove line breaks", "put this list in alphabetical order", "sort a list", "remove duplicate lines"],
        "planner": ["whiteboard photo to a to do list", "photo of a handwritten list into a checklist", "shopping list from a photo", "make a list of what to buy from this photo", "a list of what has to be bought", "wall calendar into events"],
        "untangle": ["plan my day", "organize my to-dos", "I have too much to do today", "put my tasks in order"],
        "thinking": ["help me decide", "pros and cons", "I'm worried about something", "weigh two options"],
        "audiolab": ["tune my guitar", "test my speakers", "get water out of my speaker"],
        "seeread": ["the print is tiny", "small print on a letter", "magnify small print", "make this bigger so I can read it", "zoom in on the text", "I can't read this small text", "describe what the camera sees", "read this letter to me", "read it out loud", "read this pdf aloud", "listen to this article", "turn this text into audio", "audiobook from a pdf", "voice note from a text"],
        "measure": ["measure this room", "how long is this table", "how big is this wall", "ruler"],
        "video": ["trim my video", "cut the start off my video", "cut the end of my video", "cut a video in half", "start my video at 30 seconds", "convert a video to mp4", "make my video slower", "speed up my video", "mute my video", "take the sound out of a video", "get the audio from a video", "make a video square", "make my video wide or landscape", "shrink a video", "split a video into parts", "crop my video", "make a gif from my video", "loop a video", "make a loop of my dog jumping", "looping clip", "gif from photos"],
        "celebrate": ["add music to my video", "replace the music in my video", "change the background of a video", "put me on a beach", "funny faces on a video", "add effects to my video", "add rain sounds to my video", "add text to my video", "make my video brighter", "black and white video", "put stickers on my video", "beauty filter", "blur the background of my video", "add a filter"],
        "post": ["get my video ready for tiktok", "post to instagram", "make a reel", "upload to youtube shorts", "video for whatsapp status"],
        "beatreel": ["make a reel to the beat", "photos in time with music", "join my videos with music", "put my clips together with a song"],
        "trailer": ["make a movie trailer", "join my videos into one", "put my videos one after another", "film of our holiday from my clips", "merge two videos"],
        "funny": ["add a funny sound to my video", "dramatic zoom", "record scratch"],
        "animate": ["make a slideshow from my photos", "turn photos into a video", "photo video with music", "make my photo move", "flipbook from photos", "3d photo", "animation from my drawings", "bring a drawing to life", "birthday video from photos with music"],
        "fileviewer": ["open a file", "open a word document", "open this zip", "unzip a file", "what is this file", "read an excel file", "file won't open", "open a docx"],
        "scan": ["scan a document", "scan paper to pdf", "straighten a crooked scan", "clean up a scanned page", "join pdfs into one file", "split a pdf into pages", "merge my resume and cover letter", "combine pdf files", "each page as its own pdf", "photo of a paper into a clean pdf", "scan with searchable text"],
        "datagrab": ["copy a table into excel", "photo of a table to spreadsheet", "table from a screenshot", "turn a printed table into a csv"],
        "studio": ["cut out my photo", "remove the background from a photo", "change the background of my photo", "blur the background of my photo", "white background", "make my photo bigger", "enlarge a picture", "upscale a photo", "passport photo", "fix a dark photo", "make my photo brighter", "make my photo sharper", "shrink a photo", "remove a person from my photo", "get someone out of a picture", "lighten a dark photo", "erase something from a photo", "crop my photo", "rotate my photo", "make my selfie look better", "put a border around my photo", "make a logo transparent", "resize my photos to the same size"],
        "scrub": ["hide faces in a photo", "blur a number plate", "remove the location from a photo", "hide my address on a letter", "cover faces in a video", "safe to post", "hide everything except one part", "remove the date and place from my photos", "take the metadata off"],
        "faceemoji": ["cover faces with an emoji", "put a smiley on her face", "emoji over my kid's face", "put an emoji on a photo"],
        "comicstrip": ["make a comic", "speech bubbles on my photos", "comic strip from photos"],
        "meme": ["make a meme", "write on my photo", "add words to a photo", "put text on a picture", "funny caption", "put my face on a meme", "write happy birthday on my photo", "birthday card from my photo", "poster from my photo"],
        "scenes": ["put me on a beach", "put me on an island", "photo of me in Paris", "put me in space", "put me on the moon", "me in jail", "wanted poster with my face", "funny picture of me", "swap the place I'm in"],
        "collage": ["make a collage", "put four photos in a grid", "two photos side by side", "front and back in one picture", "join two photos", "several photos in one picture", "photos on one page"],
        "stitch": ["join screenshots", "one long screenshot", "stitch my chat screenshots", "one long picture out of screenshots"],
        "memory": ["find a photo of my dog", "search my photos", "where is the picture of my passport", "find photos with a receipt"],
        "cleaner": ["delete old screenshots", "find duplicate photos", "delete blurry photos", "clean up my phone", "my storage is full", "delete my old photos", "remove copies of photos", "sort out my photos", "tidy my gallery", "find big files", "what is using my space", "what fills my phone", "sort my photos by size", "which files are biggest"],
        "reclaim": ["free up gigabytes", "shrink all my photos and videos", "make space on my phone"],
        "shrinkvideos": ["shrink my biggest videos", "make all my videos smaller"],
        "shrinkphotos": ["shrink my biggest photos", "make all my photos smaller"],
        "formatfix": ["convert heic to jpg", "png to jpg", "change a file's format", "photo my computer can open", "convert mov to mp4", "webp to png"],
        "fitit": ["make a file smaller than 5 mb", "fit under an upload limit", "pdf under 1 mb", "photo under 200 kb", "file too big to email", "shrink a file for a website"],
        "vault": ["hide private photos", "lock my photos", "photos my kids can't see", "secret album", "lock away a file", "password on my photos"],
        "zipmaker": ["zip files together", "send many files as one", "send lots of photos in one go", "make a zip", "put a password on a zip"],
        "pdfsign": ["sign a pdf", "add my signature to a contract", "sign the last page", "put my name on a pdf", "initial every page", "date and sign"],
        "pdfform": ["fill in a form", "fill out a pdf form", "write my name on a form", "make a form fillable", "type into a pdf"],
        "pdfpages": ["delete a page from a pdf", "remove blank pages", "reorder pdf pages", "rotate pdf pages", "keep only some pages", "take pages out", "reverse the order of pages", "swap two pages", "crop a pdf"],
        "pdfconvert": ["pdf to photos", "pdf page as a picture", "pictures out of a pdf", "copy the text from a pdf", "pdf to word", "extract images from a pdf", "save a pdf page as jpg"],
        "pdfprotect": ["put a password on a pdf", "take the password off a pdf", "unlock a pdf", "stop people printing my pdf", "watermark a pdf", "put confidential on every page", "put my logo on every page", "remove a pdf password", "block copying"],
        "pdfredact": ["black out text in a pdf", "hide my bank details in a pdf", "remove my name from a pdf", "take my address off a pdf", "redact a document"],
        "pdfannotate": ["highlight a pdf", "draw on a pdf", "add notes to a pdf", "circle something on a pdf", "mark up a pdf"],
        "pdfsearchable": ["make a pdf searchable", "copy words from a scanned pdf", "ocr a pdf", "pdf with real text"],
        "translate": ["translate this", "what does this sign say", "translate a conversation", "translate a photo", "say this in spanish", "translate a menu", "subtitles in another language"],
        "voicenotes": ["record my voice", "write down what I say", "voice memo to text", "transcribe a recording", "dictate a note"],
        "meetingnotes": ["notes from a meeting", "who has to do what from a recording", "summary of a meeting", "what was said in this recording", "minutes of a call"],
        "speechnotes": ["live notes while someone talks", "notes from a lecture", "flashcards from my lecture"],
        "audioedit": ["trim a recording", "give me the first minute of a recording", "drop the last minute of a recording", "cut the first minute off a podcast", "cut the silences out", "fade out a song", "take out the ums", "cut a part out of a recording", "split my recording in two"],
        "audiomix": ["join recordings", "slow down a song", "speed up a voice memo", "merge two songs", "make a song slower without changing the pitch"],
        "audioclean": ["remove background noise", "make my recording louder", "make my recording quieter", "clearer voices", "remove the hiss", "wind noise", "even out the volume", "make my video louder"],
        "audiocompress": ["make a recording smaller", "shrink an audio file", "voice memo too big to email"],
        "audioconvert": ["convert m4a to mp3", "make my recording an mp3", "wav file", "sound from a video as a file", "save a voicemail as a file", "song won't play in my car"],
        "audiotags": ["name my recording", "add a title and cover to a song", "rename an audio file"],
        "ringtone": ["make a ringtone", "use this song as my alarm", "sound for my calls", "song as a ringtone"],
        "soundboard": ["make my voice deeper", "make my voice a chipmunk", "robot voice", "disguise my voice", "deep voice"],
        "shield": ["is this a scam", "check this link", "someone sent me a strange link", "is this email real", "is this website safe", "check a phone number", "is this message from my bank"],
        "qrwifi": ["scan a qr code", "make a qr code", "qr code for my wifi", "read a barcode", "code for my website"],
        "light": ["torch", "turn on the flashlight", "sos light"],
        "findphone": ["find my phone", "ring my phone when I whistle", "alarm if someone takes my phone"],
        "gpsdash": ["remember where I parked", "find my car", "speedometer", "how fast am I going", "send my location", "share where I am", "my coordinates"],
        "parksign": ["can I park here", "read this parking sign"],
        "accident": ["car accident", "I had a crash", "accident report"],
        "fixit": ["warning light in my car", "error code", "how do I fix this", "get a stain out", "laundry symbols", "my plant is sick"],
        "identify": ["what is this", "what plant is this", "what breed is this dog", "name this mushroom", "how to water this plant"],
        "colorvision": ["what color is this", "I'm color blind", "name this color"],
        "procam": ["manual camera", "long exposure", "timer on my camera", "better photos at night"],
        "pricecheck": ["compare prices", "which pack is cheaper", "best value", "is the big one cheaper", "price per ounce", "sale price", "convert a price to euros", "discount"],
        "pricewatch": ["tell me when the price drops", "watch a price"],
        "billsplit": ["split the bill", "who owes what", "share the dinner cost", "split a receipt between friends"],
        "warranty": ["read my receipts into excel", "keep my receipts", "warranty", "when can I return this", "save a receipt", "add receipts to my expenses", "add up my receipts", "expense sheet"],
        "sorted": ["when is this bill due", "track a bill", "remind me to pay a bill", "put this letter in my calendar", "when does this expire", "when does this milk expire"],
        "subfinder": ["find my subscriptions", "what do I pay every month", "cancel a subscription"],
        "terms": ["explain the fine print", "is there anything bad in this contract", "what am I agreeing to", "summarize a contract", "tell me what matters in this contract", "what does this lease say", "privacy policy"],
        "invoice": ["make an invoice", "write a quote for a customer", "bill a client"],
        "pricelist": ["make a price list", "list my prices"],
        "mileage": ["log my miles", "business drives"],
        "inventory": ["list what I own", "home inventory for insurance"],
        "brief": ["morning summary", "what's on today"],
        "ask": ["how much did I spend this month", "what did I spend at the supermarket", "search my own things", "receipts from last month"],
    ]

    private static let plain: Set<String> = ["a", "an", "the", "to", "of", "and", "or", "for", "with", "into", "in", "on", "my", "me", "i", "it", "this", "that", "is", "be", "can", "do", "please", "want", "need", "some", "make", "get", "so", "just", "am", "are", "you", "your", "we", "our", "his", "her", "their", "its", "have", "has", "at", "by", "as", "from", "but", "then", "one", "these", "those", "them", "how", "what", "why", "who", "which", "when", "will", "should", "going", "tell", "s", "there", "up", "all", "out", "off"]
    /// Words that mean the same here.
    private static let same: [String: String] = {
        var m: [String: String] = [:]
        for g in ["make a sticker of my dog", "whatsapp stickers from my photos", "turn my face into a sticker"),
        "menu" to listOf("read this menu", "translate the dishes on a menu", "what can I eat here", "which dish has no nuts"),
        "contacts" to listOf("back up my contacts", "save my contacts to a file", "merge duplicate contacts", "find a phone number in my contacts", "export my contacts", "move my contacts to a new phone"),
        "cards" to listOf("save a business card", "scan a visiting card into my contacts", "add this card to my address book"),
        "wallet" to listOf("keep my loyalty cards", "store card barcode", "membership card on my phone"),
        "textstudio" to listOf("fix my spelling and grammar", "correct the mistakes in this text", "reply to this email", "answer this message", "make my message more polite", "rewrite this text", "shorten this text", "make this text longer", "turn my notes into a letter", "write an email", "write a thank you note", "subject line for my email", "explain this in plain english"),
        "texttools" to listOf("count the words", "how many words is this essay", "make text all capitals", "lower case", "remove extra spaces", "remove line breaks", "put this list in alphabetical order", "sort a list", "remove duplicate lines"),
        "planner" to listOf("whiteboard photo to a to do list", "photo of a handwritten list into a checklist", "shopping list from a photo", "make a list of what to buy from this photo", "a list of what has to be bought", "wall calendar into events"),
        "untangle" to listOf("plan my day", "organize my to-dos", "I have too much to do today", "put my tasks in order"),
        "thinking" to listOf("help me decide", "pros and cons", "I'm worried about something", "weigh two options"),
        "audiolab" to listOf("tune my guitar", "test my speakers", "get water out of my speaker"),
        "seeread" to listOf("the print is tiny", "small print on a letter", "magnify small print", "make this bigger so I can read it", "zoom in on the text", "I can't read this small text", "describe what the camera sees"),
        "lens" to listOf("read this letter to me", "read it out loud", "read this pdf aloud", "listen to this article", "turn this text into audio", "audiobook from a pdf", "voice note from a text"),
        "measure" to listOf("measure this room", "how long is this table", "how big is this wall", "ruler"),
        "video" to listOf("trim my video", "cut the start off my video", "cut the end of my video", "cut a video in half", "start my video at 30 seconds", "convert a video to mp4", "make my video slower", "speed up my video", "mute my video", "take the sound out of a video", "get the audio from a video", "make a video square", "make my video wide or landscape", "shrink a video", "split a video into parts", "crop my video"),
        "videofx" to listOf("add music to my video", "replace the music in my video", "change the background of a video", "put me on a beach", "funny faces on a video", "add effects to my video", "add rain sounds to my video", "add text to my video", "make my video brighter", "black and white video", "put stickers on my video", "beauty filter", "blur the background of my video", "add a filter"),
        "post" to listOf("get my video ready for tiktok", "post to instagram", "make a reel", "upload to youtube shorts", "video for whatsapp status"),
        "beatreel" to listOf("make a reel to the beat", "photos in time with music", "join my videos with music", "put my clips together with a song"),
        "trailer" to listOf("make a movie trailer", "join my videos into one", "put my videos one after another", "film of our holiday from my clips", "merge two videos"),
        "funny" to listOf("add a funny sound to my video", "dramatic zoom", "record scratch"),
        "animate" to listOf("make a slideshow from my photos", "turn photos into a video", "photo video with music", "make my photo move", "flipbook from photos", "3d photo", "animation from my drawings", "bring a drawing to life", "birthday video from photos with music"),
        "gifmaker" to listOf("make a gif from my video", "loop a video", "make a loop of my dog jumping", "looping clip", "gif from photos"),
        "fileviewer" to listOf("open a file", "open a word document", "open this zip", "unzip a file", "what is this file", "read an excel file", "file won't open", "open a docx"),
        "docs" to listOf("scan a document", "scan paper to pdf", "straighten a crooked scan", "clean up a scanned page", "join pdfs into one file", "split a pdf into pages", "merge my resume and cover letter", "combine pdf files", "each page as its own pdf", "photo of a paper into a clean pdf", "scan with searchable text"),
        "scancsv" to listOf("copy a table into excel", "photo of a table to spreadsheet",  "table from a screenshot", "turn a printed table into a csv"),
        "media" to listOf("cut out my photo", "remove the background from a photo", "change the background of my photo", "blur the background of my photo", "white background", "make my photo bigger", "enlarge a picture", "upscale a photo", "passport photo", "fix a dark photo", "make my photo brighter", "make my photo sharper", "shrink a photo", "remove a person from my photo", "get someone out of a picture", "lighten a dark photo", "erase something from a photo", "crop my photo", "rotate my photo", "make my selfie look better", "put a border around my photo", "make a logo transparent", "resize my photos to the same size"),
        "scrubber" to listOf("hide faces in a photo", "blur a number plate", "remove the location from a photo", "hide my address on a letter", "cover faces in a video", "safe to post", "hide everything except one part", "remove the date and place from my photos", "take the metadata off"),
        "faceemoji" to listOf("cover faces with an emoji", "put a smiley on her face", "emoji over my kid's face", "put an emoji on a photo"),
        "comicstrip" to listOf("make a comic", "speech bubbles on my photos", "comic strip from photos"),
        "meme" to listOf("make a meme", "write on my photo", "add words to a photo", "put text on a picture", "funny caption", "put my face on a meme", "write happy birthday on my photo", "birthday card from my photo", "poster from my photo"),
        "scenes" to listOf("put me on a beach", "put me on an island", "photo of me in Paris", "put me in space", "put me on the moon", "me in jail", "wanted poster with my face", "funny picture of me", "swap the place I'm in"),
        "collage" to listOf("make a collage", "put four photos in a grid", "two photos side by side", "front and back in one picture", "join two photos", "several photos in one picture", "photos on one page"),
        "stitch" to listOf("join screenshots", "one long screenshot", "stitch my chat screenshots", "one long picture out of screenshots"),
        "memory" to listOf("find a photo of my dog", "search my photos", "where is the picture of my passport", "find photos with a receipt"),
        "cleanup" to listOf("delete old screenshots", "find duplicate photos", "delete blurry photos", "clean up my phone", "my storage is full", "delete my old photos", "remove copies of photos", "sort out my photos", "tidy my gallery", "find big files"),
        "reclaim" to listOf("free up gigabytes", "shrink all my photos and videos", "make space on my phone"),
        "shrinkvideos" to listOf("shrink my biggest videos", "make all my videos smaller"), "shrinkphotos" to listOf("shrink my biggest photos", "make all my photos smaller"),
        "storage" to listOf("what is using my space", "what fills my phone", "sort my photos by size", "which files are biggest"),
        "converter" to listOf("convert heic to jpg", "png to jpg", "change a file's format", "photo my computer can open", "convert mov to mp4", "webp to png"),
        "fitit" to listOf("make a file smaller than 5 mb", "fit under an upload limit", "pdf under 1 mb", "photo under 200 kb", "file too big to email", "shrink a file for a website"),
        "vault" to listOf("hide private photos", "lock my photos", "photos my kids can't see", "secret album", "lock away a file", "password on my photos"),
        "zipmaker" to listOf("zip files together", "send many files as one", "send lots of photos in one go", "make a zip", "put a password on a zip"),
        "pdfsign" to listOf("sign a pdf", "add my signature to a contract", "sign the last page", "put my name on a pdf", "initial every page", "date and sign"),
        "pdfform" to listOf("fill in a form", "fill out a pdf form", "write my name on a form", "make a form fillable", "type into a pdf"),
        "pdfpages" to listOf("delete a page from a pdf", "remove blank pages", "reorder pdf pages", "rotate pdf pages", "keep only some pages", "take pages out", "reverse the order of pages", "swap two pages", "crop a pdf"),
        "pdfconvert" to listOf("pdf to photos", "pdf page as a picture", "pictures out of a pdf", "copy the text from a pdf", "pdf to word", "extract images from a pdf", "save a pdf page as jpg"),
        "pdfprotect" to listOf("put a password on a pdf", "take the password off a pdf", "unlock a pdf", "stop people printing my pdf", "watermark a pdf", "put confidential on every page", "put my logo on every page", "remove a pdf password", "block copying"),
        "pdfredact" to listOf("black out text in a pdf", "hide my bank details in a pdf", "remove my name from a pdf", "take my address off a pdf", "redact a document"),
        "pdfannotate" to listOf("highlight a pdf", "draw on a pdf", "add notes to a pdf", "circle something on a pdf", "mark up a pdf"),
        "pdfsearchable" to listOf("make a pdf searchable", "copy words from a scanned pdf", "ocr a pdf", "pdf with real text"),
        "translate" to listOf("translate this", "what does this sign say", "translate a conversation", "translate a photo", "say this in spanish", "translate a menu", "subtitles in another language"),
        "voice" to listOf("record my voice", "write down what I say", "voice memo to text", "transcribe a recording", "dictate a note"),
        "meetingnotes" to listOf("notes from a meeting", "who has to do what from a recording", "summary of a meeting", "what was said in this recording", "minutes of a call"),
        "speechnotes" to listOf("live notes while someone talks", "notes from a lecture", "flashcards from my lecture"),
        "audioedit" to listOf("trim a recording", "give me the first minute of a recording", "drop the last minute of a recording", "cut the first minute off a podcast", "cut the silences out", "fade out a song", "take out the ums", "cut a part out of a recording", "split my recording in two"),
        "audiomix" to listOf("join recordings", "slow down a song", "speed up a voice memo", "merge two songs", "make a song slower without changing the pitch"),
        "audioclean" to listOf("remove background noise", "make my recording louder", "make my recording quieter", "clearer voices", "remove the hiss", "wind noise", "even out the volume", "make my video louder"),
        "audiocompress" to listOf("make a recording smaller", "shrink an audio file", "voice memo too big to email"),
        "audioconvert" to listOf("convert m4a to mp3", "make my recording an mp3", "wav file", "sound from a video as a file", "save a voicemail as a file", "song won't play in my car"),
        "audiotags" to listOf("name my recording", "add a title and cover to a song", "rename an audio file"),
        "ringtone" to listOf("make a ringtone", "use this song as my alarm", "sound for my calls", "song as a ringtone"),
        "soundboard" to listOf("make my voice deeper", "make my voice a chipmunk", "robot voice", "disguise my voice", "deep voice"),
        "hearing" to listOf("make sound louder in my earphones", "I can't hear people", "amplify sound"),
        "safety" to listOf("is this a scam", "check this link", "someone sent me a strange link", "is this email real", "is this website safe", "check a phone number", "is this message from my bank"),
        "codes" to listOf("scan a qr code", "make a qr code", "qr code for my wifi", "read a barcode", "code for my website"),
        "share" to listOf("send a file to a nearby phone", "send many photos at once to someone nearby", "share my wifi", "send files without internet"),
        "network" to listOf("test my internet speed", "what is my wifi speed", "why is my wifi slow", "who is on my wifi"),
        "myphone" to listOf("battery health", "how old is my phone", "what phone do I have", "phone model"),
        "instruments" to listOf("is this shelf level", "compass", "how loud is it here", "light meter"),
        "flashlight" to listOf("torch", "turn on the flashlight", "sos light"), "quick" to listOf("big buttons for camera and light", "turn on hotspot"),
        "findphone" to listOf("find my phone", "ring my phone when I whistle", "alarm if someone takes my phone"),
        "parked" to listOf("remember where I parked", "find my car"), "gpsdash" to listOf("speedometer", "how fast am I going", "send my location", "share where I am", "my coordinates"),
        "parksign" to listOf("can I park here", "read this parking sign"), "accident" to listOf("car accident", "I had a crash", "accident report"),
        "fixit" to listOf("warning light in my car", "error code", "how do I fix this", "get a stain out", "laundry symbols", "my plant is sick"),
        "identify" to listOf("what is this", "what plant is this", "what breed is this dog", "name this mushroom", "how to water this plant"),
        "colorvision" to listOf("what color is this", "I'm color blind", "name this color"), "procam" to listOf("manual camera", "long exposure", "timer on my camera", "better photos at night"),
        "pricecheck" to listOf("compare prices", "which pack is cheaper", "best value", "is the big one cheaper", "price per ounce", "sale price", "convert a price to euros", "discount"),
        "pricewatch" to listOf("tell me when the price drops", "watch a price"),
        "billsplit" to listOf("split the bill", "who owes what", "share the dinner cost", "split a receipt between friends"),
        "receipts" to listOf("read my receipts into excel", "keep my receipts", "warranty", "when can I return this", "save a receipt", "add receipts to my expenses", "add up my receipts", "expense sheet"),
        "sorted" to listOf("when is this bill due", "track a bill", "remind me to pay a bill", "put this letter in my calendar", "when does this expire", "when does this milk expire"),
        "subfinder" to listOf("find my subscriptions", "what do I pay every month", "cancel a subscription"),
        "terms" to listOf("explain the fine print", "is there anything bad in this contract", "what am I agreeing to", "summarize a contract", "tell me what matters in this contract", "what does this lease say", "privacy policy"),
        "invoice" to listOf("make an invoice", "write a quote for a customer", "bill a client"), "pricelist" to listOf("make a price list", "list my prices"), "mileage" to listOf("log my miles", "business drives"),
        "inventory" to listOf("list what I own", "home inventory for insurance"), "details" to listOf("ask someone for their details", "collect birthdays", "get someone's address"),
        "brief" to listOf("morning summary", "what's on today"), "ask" to listOf("how much did I spend this month", "what did I spend at the supermarket", "search my own things", "receipts from last month"),
        
    )

    private val plain = setOf("a", "an", "the", "to", "of", "and", "or", "for", "with", "into", "in", "on", "my", "me", "i", "it", "this", "that", "is", "be", "can", "do", "please", "want", "need", "some", "make", "get", "so", "just", "am", "are", "you", "your", "we", "our", "his", "her", "their", "its", "have", "has", "at", "by", "as", "from", "but", "then", "one", "these", "those", "them", "how", "what", "why", "who", "which", "when", "will", "should", "going", "tell", "s", "there", "up", "all", "out", "off")
    /** Words that mean the same here. */
    private val same: Map<String, String> = listOf("photo picture pic image selfie snap", "video clip movie film footage", "recording audio sound memo podcast voicemail", "shrink smaller compress reduce", "join merge combine together", "remove delete erase take", "bigger enlarge larger upscale magnify", "text word writing wording",
        "message email mail letter", "contract agreement lease", "cut trim chop", "slow slower", "fast faster speed", "hide cover blur censor", "aloud loud", "resume cv", "essay article", "song music tune", "kid child", "sort order arrange", "capital uppercase cap", "pay spend spent owe", "phone mobile", "car vehicle", "put place", "transparent see-through", "write type"] { let w = g.split(separator: " ").map(String.init); for x in w { m[x] = w[0] } }
        return m
    }()

    static func words(_ s: String) -> [String] {
        s.lowercased().replacingOccurrences(of: "\u{2019}", with: "'").replacingOccurrences(of: "'s", with: "").split { !$0.isLetter && !$0.isNumber }.map(String.init)
            .filter { !plain.contains($0) }.map { MeaningSearch.stem($0) }.map { same[$0] ?? $0 }
    }
    private static func pairs(_ w: [String]) -> Set<String> { Set(zip(w, w.dropFirst()).map { $0 + " " + $1 }) }
    private struct Line { let id: String; let words: Set<String>; let pairs: Set<String> }
    private static let lines: [Line] = said.sorted { $0.key < $1.key }.flatMap { k, l in l.map { s in let w = words(s); return Line(id: k, words: Set(w), pairs: pairs(w)) } }
    /// How telling a word is: "photo" is in many tools' sentences, "warranty" in one.
    private static let weight: [String: Double] = {
        var m: [String: Set<String>] = [:]; for l in lines { for w in l.words { m[w, default: []].insert(l.id) } }
        return m.mapValues { 0.35 + log(1 + Double(said.count) / Double($0.count)) }
    }()

    /// The tools nearest to `ask`, best first; nothing when no word of it is known.
    static func nearest(_ ask: String, _ count: Int = 3) -> [String] {
        let said = PlanReader.english(ask).lowercased(), thing = Rx.of(things).find(said)?.value
        if thing == nil, PlanReader.outside(PlannerWords.tidy(said)) { return [] }
        let all = ranked(ask), core = Set(words(PlannerWords.tidy(said)))
        // One stray word in a sentence about something else isn't close ("what is the capital of france" isn't about capital letters).
        let met = all.first.map { b in lines.filter { $0.id == b.0 }.map { $0.words.intersection(core).count }.max() ?? 0 } ?? 0
        if let best = all.first, best.1 >= CLOSE, thing != nil || met >= 2 || core.count == 1 { return all.prefix(count).filter { $0.1 >= ALSO }.map(\.0) }
        // What it's about is named, so the page that does most with it is still worth a tap.
        guard let thing else { return [] }
        func like(_ p: [String]) -> Bool { p.contains { thing.hasPrefix($0) } }
        return like(["photo", "pic", "image", "selfie"]) ? ["studio"] : like(["video", "clip"]) ? ["video"] : like(["pdf"]) ? ["pdfpages"] : like(["record", "audio", "song"]) ? ["audioedit"] : []
    }
    /// Under this nothing is close, and saying so is better than three guesses ("order me a pizza" was offered Free up space).
    private static let CLOSE = 0.52, ALSO = 0.45
    private static let things = #"\b(?:photos?|pictures?|images?|selfies?|screenshots?|pdfs?|videos?|clips?|recordings?|audio|songs?|text|files?|receipts?|contacts?|gifs?|zips?|documents?|links?)\b"#

    /// The tools that do what a step does. A plan none of whose steps is near what was said was built on a stray word.
    static func homes(_ b: Block) -> Set<String> {
        switch b.takes {
        case .video: return ["video", "celebrate", "post", "trailer", "beatreel", "funny", "shrinkvideos", "fitit", "formatfix", "audioconvert", "audioclean", "ringtone", "meetingnotes", "voicenotes", "animate", "scrub", "reclaim", "audioedit"]
        case .pdf: return ["pdfpages", "pdfconvert", "pdfprotect", "scan", "fitit", "pdfsearchable", "seeread", "pdfsign", "translate", "formatfix", "terms", "zipmaker", "vault", "pdfannotate", "pdfredact", "pdfform", "reclaim"]
        case .audio: return ["voicenotes", "meetingnotes", "speechnotes", "audioedit", "audiomix", "soundboard", "audioconvert", "translate", "textstudio", "audiocompress", "audioclean", "formatfix"]
        case .image:
            switch b {
            case .stripLocation, .hideSensitive: return ["scrub", "faceemoji", "collage", "comicstrip", "video", "animate", "pdfredact", "stitch", "studio", "formatfix", "fitit", "post"]
            case .cutout, .enhance, .resizePhoto, .passportPhoto, .shrinkImage, .convertImage: return ["studio", "fitit", "formatfix", "sticker", "shrinkphotos", "reclaim", "scan", "scenes", "meme", "celebrate", "post"]
            case .stamp: return ["pdfsign", "pdfform", "scan", "meme", "pdfannotate"]
            case .watermark, .meme: return ["meme", "pdfprotect", "studio", "scrub", "pdfsign", "pdfannotate", "celebrate", "comicstrip"]
            case .sticker: return ["sticker", "studio", "celebrate"]
            case .emojiFaces, .emojiMosaic: return ["faceemoji", "scrub", "sticker", "celebrate"]
            case .artFilter: return ["studio", "scenes", "celebrate", "comicstrip", "sticker"]
            case .identify, .describe: return ["identify", "seeread", "memory", "fixit", "colorvision", "shield"]
            case .readCode: return ["qrwifi", "shield"]
            case .photoPdf: return ["scan", "formatfix", "pdfpages", "zipmaker", "pdfconvert", "collage"]
            default: return ["seeread", "scan", "datagrab", "translate", "menu", "planner", "stitch", "warranty", "cards", "textstudio", "pricecheck", "sorted", "terms", "pdfsearchable", "pricelist", "identify", "shield"]
        }
        default:
            switch b {
            case .makeQr, .contactQr, .wifiQr: return ["qrwifi"]
            case .scamCheck, .cleanLinks: return ["shield", "textstudio", "qrwifi"]
            case .businessCard: return ["cards"]
            case .calendarEvent: return ["sorted", "planner"]
            case .expenseRow, .addToList, .pullReceipt, .returnBy: return ["warranty", "datagrab", "sorted", "subfinder", "billsplit", "pricecheck"]
            case .priceCompare: return ["pricecheck", "pricewatch", "pricelist"]
            case .readAloud: return ["seeread", "voicenotes"]
            case .translate: return ["translate", "menu", "seeread"]
            case .makeTable: return ["datagrab", "warranty", "textstudio", "pricelist", "menu"]
            case .textPdf: return ["scan", "formatfix", "pdfconvert"]
            case .actionItems: return ["planner", "meetingnotes", "untangle"]
            case .chatLink: return ["contacts", "shield"]
            default: return ["textstudio", "terms", "seeread", "meetingnotes", "scan", "translate", "voicenotes", "shield", "contacts"]
        }
    }
    }

    /// The tool that was clearly meant when the steps in `c` are about something else; nil when they agree or nothing is clear.
    static func rather(_ ask: String, _ c: Chain) -> String? {
        let top = ranked(ask).prefix(3); guard let best = top.first else { return nil }
        var all = Set(c.steps.flatMap { homes($0.block) })
        if c.collage == true { all.formUnion(["collage", "stitch", "comicstrip"]) }; if c.gif == true { all.formUnion(["video", "animate"]) }; if c.combine == true { all.formUnion(["scan", "pdfpages", "zipmaker"]) }
        return best.1 >= SURE && !top.contains { all.contains($0.0) } ? best.0 : nil
    }
    static let SURE = 0.45

    static func ranked(_ ask: String) -> [(String, Double)] {
        let q = words(PlannerWords.tidy(PlanReader.english(ask))); if q.isEmpty { return [] }
        let set = Set(q), two = pairs(q); func w(_ x: String) -> Double { let v = weight[x] ?? 1.8; return v * v }
        let own = set.reduce(0) { $0 + w($1) }.squareRoot(); var best: [String: Double] = [:]
        for l in lines {
            let hit = l.words.intersection(set); if hit.isEmpty { continue }
            let score = hit.reduce(0) { $0 + w($1) } / (own * l.words.reduce(0) { $0 + w($1) }.squareRoot()) + 0.12 * Double(l.pairs.intersection(two).count)
            // A second sentence that fits as well counts a little: it's that tool's kind of job.
            best[l.id] = best[l.id].map { max($0, score) + 0.08 * min($0, score) } ?? score
        }
        return best.sorted { $0.value != $1.value ? $0.value > $1.value : $0.key < $1.key }.map { ($0.key, $0.value) }
    }
}

/// Android's names for the tools, in the rules both apps share, and ours.
enum ToolRoutes {
    private static let ours: [String: String] = ["docs": "scan", "media": "studio", "scrubber": "scrub", "converter": "formatfix", "codes": "qrwifi", "receipts": "warranty", "cleanup": "cleaner", "storage": "cleaner", "lens": "seeread", "voice": "voicenotes", "parked": "gpsdash", "safety": "shield", "videofx": "celebrate", "gifmaker": "video", "scancsv": "datagrab", "texttools": "textstudio", "flashlight": "light"]
    private static let none: Set<String> = ["instruments", "hearing", "network", "myphone", "share", "wallet", "details", "quick"]
    static func id(_ route: String) -> String? { none.contains(route) ? nil : ours[route] ?? route }
}
