package com.handytools.app.tools.builder

import com.handytools.app.ui.searchTools
import com.handytools.app.ui.MeaningSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The iPhone's AskTests on Android routes: realistic requests in nine languages -> right tool or steps; search and Describe agree. ASK| lines. */
class AskTest {
    data class Case(val style: String, val lang: String, val ask: String, val want: String)
    private val all = listOf(
        Case("terse", "en", "trim video", "video|gifmaker|+videoTrim"),
        Case("terse", "en", "remove background photo", "studio|media|+cutout"),
        Case("terse", "en", "scan to pdf", "scan|docs|+photoPdf"),
        Case("terse", "en", "sign pdf", "pdfsign"),
        Case("terse", "en", "split bill", "billsplit"),
        Case("terse", "en", "qr wifi", "qrwifi|codes|+wifiQr"),
        Case("terse", "en", "make sticker", "sticker|+sticker"),
        Case("terse", "en", "translate menu", "menu|translate|+translate"),
        Case("terse", "en", "find duplicate photos", "cleaner|cleanup|storage"),
        Case("terse", "en", "mute video", "video|gifmaker|+videoMute"),
        Case("terse", "en", "compress pdf", "fitit|+pdfShrink"),
        Case("terse", "en", "heic to jpg", "formatfix|converter|+convertImage"),
        Case("terse", "en", "ringtone from song", "ringtone"),
        Case("terse", "en", "is this a scam", "shield|safety|+scamCheck"),
        Case("terse", "en", "meeting notes", "meetingnotes|+actionItems"),
        Case("terse", "en", "make collage", "collage"),
        Case("terse", "en", "password pdf", "pdfprotect|+pdfLock"),
        Case("terse", "en", "blur faces", "scrub|scrubber|faceemoji|+hideSensitive"),
        Case("terse", "en", "make a meme", "meme|+meme"),
        Case("terse", "en", "voice memo to text", "voicenotes|voice|+speechText"),
        Case("polite", "en", "Could you please help me cut the first ten seconds off my video?", "video|gifmaker|+videoTrim"),
        Case("polite", "en", "Would you mind removing the background from this photo of me, please?", "studio|media|+cutout"),
        Case("polite", "en", "I'd really appreciate it if you could turn this receipt into a row in my expenses sheet", "warranty|receipts|datagrab|scancsv|+expenseRow|+pullReceipt"),
        Case("polite", "en", "Please could you read this letter out loud for me", "seeread|lens|+readAloud"),
        Case("polite", "en", "Hi! Can you kindly make a QR code for my home wifi?", "qrwifi|codes|+wifiQr"),
        Case("polite", "en", "Would it be possible to put my signature on this contract?", "pdfsign|+stamp"),
        Case("polite", "en", "Could you help me split the dinner bill between four friends please", "billsplit"),
        Case("polite", "en", "Please help me find out whether this text message is a scam", "shield|safety|+scamCheck"),
        Case("polite", "en", "Could you make my recording a bit louder and clearer please", "audioclean"),
        Case("polite", "en", "I would like to make a sticker of my dog for WhatsApp, please", "sticker|+sticker"),
        Case("polite", "en", "Can you please translate the dishes on this menu into English", "menu|translate|+translate"),
        Case("polite", "en", "Could you please hide the faces of the kids in this photo", "scrub|scrubber|faceemoji|+hideSensitive|+emojiFaces"),
        Case("polite", "en", "Please help me free up some space on my phone", "cleaner|cleanup|storage|reclaim"),
        Case("polite", "en", "Would you be able to make this PDF smaller so I can email it", "fitit|+pdfShrink"),
        Case("polite", "en", "Kindly turn my photos into a slideshow with music", "animate|beatreel"),
        Case("rambling", "en", "so I took this video at my son's party and the first bit is just me fumbling with the phone, can I get rid of that part somehow", "video|gifmaker|+videoTrim"),
        Case("rambling", "en", "ok so my storage keeps saying it's full and I honestly don't know what's taking all the room, there are probably loads of screenshots", "cleaner|cleanup|storage|reclaim"),
        Case("rambling", "en", "I got this weird text saying my parcel is held and I need to pay a fee through a link, it looks dodgy, what do you think", "shield|safety|+scamCheck"),
        Case("rambling", "en", "we had a long team call and I recorded it, now I need to know who said they'd do what by friday", "meetingnotes|+actionItems"),
        Case("rambling", "en", "there's this tiny print on the back of the medicine box and my eyes aren't what they used to be, can you make it bigger or read it", "seeread|lens|+readAloud|+readText"),
        Case("rambling", "en", "my landlord sent a contract as a PDF and I need to sign it and send it back today, I don't have a printer", "pdfsign|+stamp"),
        Case("rambling", "en", "I want to post a picture of my house online but I don't want people to know where it is, the location thing in the photo", "scrub|scrubber|+stripLocation"),
        Case("rambling", "en", "we went out for dinner, six of us, and the bill came to 240 with tip, who owes what", "billsplit"),
        Case("rambling", "en", "I have a bunch of receipts from my work trip and accounting wants them in a spreadsheet, it's so tedious", "warranty|receipts|datagrab|scancsv|+expenseRow|+pullReceipt|+makeTable"),
        Case("rambling", "en", "my daughter drew a little monster and I thought it would be fun if it could move like an animation", "animate"),
        Case("rambling", "en", "there's a song I love and I want it to play when somebody calls me instead of the boring default one", "ringtone"),
        Case("rambling", "en", "the photo I took is way too dark because it was at night, can it be brighter without looking fake", "studio|media|procam|+enhance"),
        Case("rambling", "en", "I have a printed table of prices from a supplier and I'd like it in excel so I can sort it", "datagrab|scancsv|+makeTable"),
        Case("rambling", "en", "I took screenshots of a long chat and I want them as one long picture to send my lawyer", "stitch"),
        Case("rambling", "en", "the video is too big to send on whatsapp, it keeps failing, can you shrink it", "video|gifmaker|fitit|shrinkvideos|post|+videoShrink"),
        Case("spoken", "en", "um make the video like slower", "video|gifmaker|+videoSpeed"),
        Case("spoken", "en", "hey tenzy whats this plant", "identify|+identify"),
        Case("spoken", "en", "uh can you like translate this sign for me", "translate|+translate"),
        Case("spoken", "en", "read it to me", "seeread|lens|+readAloud"),
        Case("spoken", "en", "turn the torch on", "light|flashlight"),
        Case("spoken", "en", "where did I park my car", "gpsdash|parked"),
        Case("spoken", "en", "how much is this in euros", "pricecheck|+priceCompare"),
        Case("spoken", "en", "write down what I say", "voicenotes|voice|+speechText"),
        Case("spoken", "en", "take the sound off this clip", "video|gifmaker|+videoMute"),
        Case("spoken", "en", "make my voice sound like a robot", "soundboard|+voiceChange"),
        Case("spoken", "en", "tune my guitar", "audiolab"),
        Case("spoken", "en", "is this link safe", "shield|safety|+scamCheck|+cleanLinks"),
        Case("spoken", "en", "put me on a beach", "scenes|celebrate|videofx"),
        Case("spoken", "en", "scan this business card", "cards|+businessCard"),
        Case("spoken", "en", "make a gif out of this", "video|gifmaker|+videoGif"),
        Case("typo", "en", "remvoe backgrund", "studio|media|+cutout"),
        Case("typo", "en", "trnaslate this", "translate|+translate"),
        Case("typo", "en", "compres my vidoe", "video|gifmaker|fitit|shrinkvideos|+videoShrink"),
        Case("typo", "en", "raed alowd", "seeread|lens|+readAloud"),
        Case("typo", "en", "mak a stiker", "sticker|+sticker"),
        Case("other", "es", "recortar mi video", "video|gifmaker|+videoTrim"),
        Case("other", "es", "quitar el fondo de la foto", "studio|media|+cutout"),
        Case("other", "es", "traducir este menú", "menu|translate|+translate"),
        Case("other", "es", "dividir la cuenta", "billsplit"),
        Case("other", "es", "firmar un pdf", "pdfsign|+stamp"),
        Case("other", "fr", "couper le début de ma vidéo", "video|gifmaker|+videoTrim"),
        Case("other", "fr", "enlever l'arrière-plan de la photo", "studio|media|+cutout"),
        Case("other", "fr", "traduire ce panneau", "translate|+translate"),
        Case("other", "fr", "lire ce texte à voix haute", "seeread|lens|+readAloud"),
        Case("other", "fr", "partager l'addition", "billsplit"),
        Case("other", "de", "Video kürzen", "video|gifmaker|+videoTrim"),
        Case("other", "de", "Hintergrund vom Foto entfernen", "studio|media|+cutout"),
        Case("other", "de", "dieses Schild übersetzen", "translate|+translate"),
        Case("other", "de", "PDF unterschreiben", "pdfsign|+stamp"),
        Case("other", "de", "Rechnung teilen", "billsplit"),
        Case("other", "it", "tagliare il mio video", "video|gifmaker|+videoTrim"),
        Case("other", "it", "rimuovere lo sfondo dalla foto", "studio|media|+cutout"),
        Case("other", "it", "tradurre questo menu", "menu|translate|+translate"),
        Case("other", "it", "leggere ad alta voce", "seeread|lens|+readAloud"),
        Case("other", "it", "dividere il conto", "billsplit"),
        Case("other", "pt", "cortar o meu vídeo", "video|gifmaker|+videoTrim"),
        Case("other", "pt", "remover o fundo da foto", "studio|media|+cutout"),
        Case("other", "pt", "traduzir este cardápio", "menu|translate|+translate"),
        Case("other", "pt", "assinar um pdf", "pdfsign|+stamp"),
        Case("other", "pt", "dividir a conta", "billsplit"),
        Case("other", "hi", "वीडियो छोटा करो", "video|gifmaker|fitit|shrinkvideos|+videoShrink|+videoTrim"),
        Case("other", "hi", "फोटो का बैकग्राउंड हटाओ", "studio|media|+cutout"),
        Case("other", "hi", "इसका अनुवाद करो", "translate|+translate"),
        Case("other", "hi", "ज़ोर से पढ़ो", "seeread|lens|+readAloud"),
        Case("other", "hi", "बिल बाँटो", "billsplit"),
        Case("other", "ja", "動画をトリミング", "video|gifmaker|+videoTrim"),
        Case("other", "ja", "写真の背景を消す", "studio|media|+cutout"),
        Case("other", "ja", "メニューを翻訳", "menu|translate|+translate"),
        Case("other", "ja", "読み上げて", "seeread|lens|+readAloud"),
        Case("other", "ja", "割り勘", "billsplit"),
        Case("other", "zh", "剪辑我的视频", "video|gifmaker|+videoTrim"),
        Case("other", "zh", "去掉照片背景", "studio|media|+cutout"),
        Case("other", "zh", "翻译这个菜单", "menu|translate|+translate"),
        Case("other", "zh", "朗读这段文字", "seeread|lens|+readAloud"),
        Case("other", "zh", "分摊账单", "billsplit"),
    )
    private fun chain(s: Describe.Said): Chain? = when (s) {
        is Describe.Said.Plan -> s.chain; is Describe.Said.Own -> s.steps?.chain; is Describe.Said.None -> s.maybe?.chain; else -> null
    }
    private fun right(c: Case): Pair<Boolean, String> {
        val a = Ask.understand(c.ask)
        val wants = c.want.split("|"); val tools = wants.filter { !it.startsWith("+") }.toSet(); val steps = wants.filter { it.startsWith("+") }.map { it.drop(1) }.toSet()
        val got = chain(a.said)?.steps?.map { it.block.id } ?: emptyList()
        val ok = when (a.best?.kind) {
            Ask.Kind.STEPS -> got.any { it in steps } || a.topTool in tools
            Ask.Kind.TOOL -> a.best!!.id in tools || steps.isNotEmpty() && got.any { it in steps } && a.others.any { it.kind == Ask.Kind.STEPS }
            else -> false
        }
        return ok to "${a.best?.id} steps=$got others=${a.others.map { it.id }}"
    }
    @Test fun rightToolOrSteps() {
        val by = HashMap<String, IntArray>()
        for (c in all) {
            val (ok, got) = right(c)
            for (k in listOf("style:" + c.style, "lang:" + c.lang, "all")) { val v = by.getOrPut(k) { IntArray(2) }; v[1]++; if (ok) v[0]++ }
            if (!ok) println("ASK| wrong: [${c.style}/${c.lang}] ${c.ask} -> $got, wanted ${c.want}")
        }
        by.toSortedMap().forEach { (k, v) -> println("ASK| $k: ${v[0]}/${v[1]} = ${Math.round(v[0] * 100.0 / v[1])}%") }
        val en = all.filter { it.lang == "en" }; val enRight = en.count { right(it).first }
        assertTrue("English $enRight/${en.size}", enRight >= en.size * 0.85)
        assertTrue("All ${by["all"]!![0]}/${all.size}", by["all"]!![0] >= all.size * 0.75)
    }
    @Test fun searchAndDescribeAgree() {
        val differ = mutableListOf<String>(); var n = 0
        for (c in all) {
            if (MeaningSearch.core(PlanReader.english(c.ask)).size < 2) continue
            val t = Ask.understand(c.ask).topTool ?: continue
            n++
            val s = searchTools(c.ask).firstOrNull()?.route
            if (s != t) differ += "${c.ask}: search $s, describe $t"
        }
        println("ASK| agree: ${n - differ.size}/$n"); differ.forEach { println("ASK| differ: $it") }
        assertEquals(emptyList<String>(), differ)
    }
}
