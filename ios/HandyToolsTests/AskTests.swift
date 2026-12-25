import XCTest
@testable import HandyTools

/// Realistic requests (terse, polite, rambling, spoken, typos, eight other languages) checked against the one understanding path (Ask):
/// the right tool, or steps that do the job. Search and Describe must name the same tool first. Accuracy is printed (ASK| lines) per style
/// and language. The same list as Android's AskTest.kt.
struct AskCases {
    struct Case { let style: String; let lang: String; let ask: String; let want: String }
    static let all: [Case] = [
        Case(style: "terse", lang: "en", ask: "trim video", want: "video|+videoTrim"),
        Case(style: "terse", lang: "en", ask: "remove background photo", want: "studio|+cutout"),
        Case(style: "terse", lang: "en", ask: "scan to pdf", want: "scan|+photoPdf"),
        Case(style: "terse", lang: "en", ask: "sign pdf", want: "pdfsign"),
        Case(style: "terse", lang: "en", ask: "split bill", want: "billsplit"),
        Case(style: "terse", lang: "en", ask: "qr wifi", want: "qrwifi|+wifiQr"),
        Case(style: "terse", lang: "en", ask: "make sticker", want: "sticker|+sticker"),
        Case(style: "terse", lang: "en", ask: "translate menu", want: "menu|translate|+translate"),
        Case(style: "terse", lang: "en", ask: "find duplicate photos", want: "cleaner"),
        Case(style: "terse", lang: "en", ask: "mute video", want: "video|+videoMute"),
        Case(style: "terse", lang: "en", ask: "compress pdf", want: "fitit|+pdfShrink"),
        Case(style: "terse", lang: "en", ask: "heic to jpg", want: "formatfix|+convertImage"),
        Case(style: "terse", lang: "en", ask: "ringtone from song", want: "ringtone"),
        Case(style: "terse", lang: "en", ask: "is this a scam", want: "shield|+scamCheck"),
        Case(style: "terse", lang: "en", ask: "meeting notes", want: "meetingnotes|+actionItems"),
        Case(style: "terse", lang: "en", ask: "make collage", want: "collage"),
        Case(style: "terse", lang: "en", ask: "password pdf", want: "pdfprotect|+pdfLock"),
        Case(style: "terse", lang: "en", ask: "blur faces", want: "scrub|faceemoji|+hideSensitive"),
        Case(style: "terse", lang: "en", ask: "make a meme", want: "meme|+meme"),
        Case(style: "terse", lang: "en", ask: "voice memo to text", want: "voicenotes|+speechText"),
        Case(style: "polite", lang: "en", ask: "Could you please help me cut the first ten seconds off my video?", want: "video|+videoTrim"),
        Case(style: "polite", lang: "en", ask: "Would you mind removing the background from this photo of me, please?", want: "studio|+cutout"),
        Case(style: "polite", lang: "en", ask: "I'd really appreciate it if you could turn this receipt into a row in my expenses sheet", want: "warranty|datagrab|+expenseRow|+pullReceipt"),
        Case(style: "polite", lang: "en", ask: "Please could you read this letter out loud for me", want: "seeread|+readAloud"),
        Case(style: "polite", lang: "en", ask: "Hi! Can you kindly make a QR code for my home wifi?", want: "qrwifi|+wifiQr"),
        Case(style: "polite", lang: "en", ask: "Would it be possible to put my signature on this contract?", want: "pdfsign|+stamp"),
        Case(style: "polite", lang: "en", ask: "Could you help me split the dinner bill between four friends please", want: "billsplit"),
        Case(style: "polite", lang: "en", ask: "Please help me find out whether this text message is a scam", want: "shield|+scamCheck"),
        Case(style: "polite", lang: "en", ask: "Could you make my recording a bit louder and clearer please", want: "audioclean"),
        Case(style: "polite", lang: "en", ask: "I would like to make a sticker of my dog for WhatsApp, please", want: "sticker|+sticker"),
        Case(style: "polite", lang: "en", ask: "Can you please translate the dishes on this menu into English", want: "menu|translate|+translate"),
        Case(style: "polite", lang: "en", ask: "Could you please hide the faces of the kids in this photo", want: "scrub|faceemoji|+hideSensitive|+emojiFaces"),
        Case(style: "polite", lang: "en", ask: "Please help me free up some space on my phone", want: "cleaner|reclaim"),
        Case(style: "polite", lang: "en", ask: "Would you be able to make this PDF smaller so I can email it", want: "fitit|+pdfShrink"),
        Case(style: "polite", lang: "en", ask: "Kindly turn my photos into a slideshow with music", want: "animate|beatreel"),
        Case(style: "rambling", lang: "en", ask: "so I took this video at my son's party and the first bit is just me fumbling with the phone, can I get rid of that part somehow", want: "video|+videoTrim"),
        Case(style: "rambling", lang: "en", ask: "ok so my storage keeps saying it's full and I honestly don't know what's taking all the room, there are probably loads of screenshots", want: "cleaner|reclaim"),
        Case(style: "rambling", lang: "en", ask: "I got this weird text saying my parcel is held and I need to pay a fee through a link, it looks dodgy, what do you think", want: "shield|+scamCheck"),
        Case(style: "rambling", lang: "en", ask: "we had a long team call and I recorded it, now I need to know who said they'd do what by friday", want: "meetingnotes|+actionItems"),
        Case(style: "rambling", lang: "en", ask: "there's this tiny print on the back of the medicine box and my eyes aren't what they used to be, can you make it bigger or read it", want: "seeread|+readAloud|+readText"),
        Case(style: "rambling", lang: "en", ask: "my landlord sent a contract as a PDF and I need to sign it and send it back today, I don't have a printer", want: "pdfsign|+stamp"),
        Case(style: "rambling", lang: "en", ask: "I want to post a picture of my house online but I don't want people to know where it is, the location thing in the photo", want: "scrub|+stripLocation"),
        Case(style: "rambling", lang: "en", ask: "we went out for dinner, six of us, and the bill came to 240 with tip, who owes what", want: "billsplit"),
        Case(style: "rambling", lang: "en", ask: "I have a bunch of receipts from my work trip and accounting wants them in a spreadsheet, it's so tedious", want: "warranty|datagrab|+expenseRow|+pullReceipt|+makeTable"),
        Case(style: "rambling", lang: "en", ask: "my daughter drew a little monster and I thought it would be fun if it could move like an animation", want: "animate"),
        Case(style: "rambling", lang: "en", ask: "there's a song I love and I want it to play when somebody calls me instead of the boring default one", want: "ringtone"),
        Case(style: "rambling", lang: "en", ask: "the photo I took is way too dark because it was at night, can it be brighter without looking fake", want: "studio|procam|+enhance"),
        Case(style: "rambling", lang: "en", ask: "I have a printed table of prices from a supplier and I'd like it in excel so I can sort it", want: "datagrab|+makeTable"),
        Case(style: "rambling", lang: "en", ask: "I took screenshots of a long chat and I want them as one long picture to send my lawyer", want: "stitch"),
        Case(style: "rambling", lang: "en", ask: "the video is too big to send on whatsapp, it keeps failing, can you shrink it", want: "video|fitit|shrinkvideos|post|+videoShrink"),
        Case(style: "spoken", lang: "en", ask: "um make the video like slower", want: "video|+videoSpeed"),
        Case(style: "spoken", lang: "en", ask: "hey tenzy whats this plant", want: "identify|+identify"),
        Case(style: "spoken", lang: "en", ask: "uh can you like translate this sign for me", want: "translate|+translate"),
        Case(style: "spoken", lang: "en", ask: "read it to me", want: "seeread|+readAloud"),
        Case(style: "spoken", lang: "en", ask: "turn the torch on", want: "light"),
        Case(style: "spoken", lang: "en", ask: "where did I park my car", want: "gpsdash"),
        Case(style: "spoken", lang: "en", ask: "how much is this in euros", want: "pricecheck|+priceCompare"),
        Case(style: "spoken", lang: "en", ask: "write down what I say", want: "voicenotes|+speechText"),
        Case(style: "spoken", lang: "en", ask: "take the sound off this clip", want: "video|+videoMute"),
        Case(style: "spoken", lang: "en", ask: "make my voice sound like a robot", want: "soundboard|+voiceChange"),
        Case(style: "spoken", lang: "en", ask: "tune my guitar", want: "audiolab"),
        Case(style: "spoken", lang: "en", ask: "is this link safe", want: "shield|+scamCheck|+cleanLinks"),
        Case(style: "spoken", lang: "en", ask: "put me on a beach", want: "scenes|celebrate"),
        Case(style: "spoken", lang: "en", ask: "scan this business card", want: "cards|+businessCard"),
        Case(style: "spoken", lang: "en", ask: "make a gif out of this", want: "video|+videoGif"),
        Case(style: "typo", lang: "en", ask: "remvoe backgrund", want: "studio|+cutout"),
        Case(style: "typo", lang: "en", ask: "trnaslate this", want: "translate|+translate"),
        Case(style: "typo", lang: "en", ask: "compres my vidoe", want: "video|fitit|shrinkvideos|+videoShrink"),
        Case(style: "typo", lang: "en", ask: "raed alowd", want: "seeread|+readAloud"),
        Case(style: "typo", lang: "en", ask: "mak a stiker", want: "sticker|+sticker"),
        Case(style: "other", lang: "es", ask: "recortar mi video", want: "video|+videoTrim"),
        Case(style: "other", lang: "es", ask: "quitar el fondo de la foto", want: "studio|+cutout"),
        Case(style: "other", lang: "es", ask: "traducir este menú", want: "menu|translate|+translate"),
        Case(style: "other", lang: "es", ask: "dividir la cuenta", want: "billsplit"),
        Case(style: "other", lang: "es", ask: "firmar un pdf", want: "pdfsign|+stamp"),
        Case(style: "other", lang: "fr", ask: "couper le début de ma vidéo", want: "video|+videoTrim"),
        Case(style: "other", lang: "fr", ask: "enlever l'arrière-plan de la photo", want: "studio|+cutout"),
        Case(style: "other", lang: "fr", ask: "traduire ce panneau", want: "translate|+translate"),
        Case(style: "other", lang: "fr", ask: "lire ce texte à voix haute", want: "seeread|+readAloud"),
        Case(style: "other", lang: "fr", ask: "partager l'addition", want: "billsplit"),
        Case(style: "other", lang: "de", ask: "Video kürzen", want: "video|+videoTrim"),
        Case(style: "other", lang: "de", ask: "Hintergrund vom Foto entfernen", want: "studio|+cutout"),
        Case(style: "other", lang: "de", ask: "dieses Schild übersetzen", want: "translate|+translate"),
        Case(style: "other", lang: "de", ask: "PDF unterschreiben", want: "pdfsign|+stamp"),
        Case(style: "other", lang: "de", ask: "Rechnung teilen", want: "billsplit"),
        Case(style: "other", lang: "it", ask: "tagliare il mio video", want: "video|+videoTrim"),
        Case(style: "other", lang: "it", ask: "rimuovere lo sfondo dalla foto", want: "studio|+cutout"),
        Case(style: "other", lang: "it", ask: "tradurre questo menu", want: "menu|translate|+translate"),
        Case(style: "other", lang: "it", ask: "leggere ad alta voce", want: "seeread|+readAloud"),
        Case(style: "other", lang: "it", ask: "dividere il conto", want: "billsplit"),
        Case(style: "other", lang: "pt", ask: "cortar o meu vídeo", want: "video|+videoTrim"),
        Case(style: "other", lang: "pt", ask: "remover o fundo da foto", want: "studio|+cutout"),
        Case(style: "other", lang: "pt", ask: "traduzir este cardápio", want: "menu|translate|+translate"),
        Case(style: "other", lang: "pt", ask: "assinar um pdf", want: "pdfsign|+stamp"),
        Case(style: "other", lang: "pt", ask: "dividir a conta", want: "billsplit"),
        Case(style: "other", lang: "hi", ask: "वीडियो छोटा करो", want: "video|fitit|shrinkvideos|+videoShrink|+videoTrim"),
        Case(style: "other", lang: "hi", ask: "फोटो का बैकग्राउंड हटाओ", want: "studio|+cutout"),
        Case(style: "other", lang: "hi", ask: "इसका अनुवाद करो", want: "translate|+translate"),
        Case(style: "other", lang: "hi", ask: "ज़ोर से पढ़ो", want: "seeread|+readAloud"),
        Case(style: "other", lang: "hi", ask: "बिल बाँटो", want: "billsplit"),
        Case(style: "other", lang: "ja", ask: "動画をトリミング", want: "video|+videoTrim"),
        Case(style: "other", lang: "ja", ask: "写真の背景を消す", want: "studio|+cutout"),
        Case(style: "other", lang: "ja", ask: "メニューを翻訳", want: "menu|translate|+translate"),
        Case(style: "other", lang: "ja", ask: "読み上げて", want: "seeread|+readAloud"),
        Case(style: "other", lang: "ja", ask: "割り勘", want: "billsplit"),
        Case(style: "other", lang: "zh", ask: "剪辑我的视频", want: "video|+videoTrim"),
        Case(style: "other", lang: "zh", ask: "去掉照片背景", want: "studio|+cutout"),
        Case(style: "other", lang: "zh", ask: "翻译这个菜单", want: "menu|translate|+translate"),
        Case(style: "other", lang: "zh", ask: "朗读这段文字", want: "seeread|+readAloud"),
        Case(style: "other", lang: "zh", ask: "分摊账单", want: "billsplit"),
    ]
}

@MainActor final class AskTests: XCTestCase {
    private func chain(_ s: Describe.Said) -> Chain? {
        switch s {
        case .plan(let p): return p.chain
        case .ask(let q): return (q.doubt ?? q.plans?.0)?.chain
        case .own(_, _, _, let steps): return steps?.chain
        case .none(_, _, let maybe): return maybe?.chain
        }
    }
    /// Right when the first answer is one of the wanted tools, or the steps lined up hold a wanted step.
    private func right(_ c: AskCases.Case) -> (Bool, String) {
        let a = Ask.understand(c.ask)
        let wants = c.want.split(separator: "|").map(String.init)
        let tools = Set(wants.filter { !$0.hasPrefix("+") }), steps = Set(wants.filter { $0.hasPrefix("+") }.map { String($0.dropFirst()) })
        let got = chain(a.said)?.steps.map(\.block.rawValue) ?? []
        let ok: Bool
        switch a.best?.kind {
        case .steps?: ok = !steps.isDisjoint(with: got) || (a.topTool.map(tools.contains) ?? false)
        case .tool?: ok = tools.contains(a.best!.id) || (!steps.isEmpty && !steps.isDisjoint(with: got) && a.others.contains { $0.kind == .steps })
        default: ok = false
        }
        return (ok, "\(a.best?.id ?? "-") steps=\(got) others=\(a.others.map(\.id))")
    }

    func testRightToolOrSteps() {
        var by: [String: (Int, Int)] = [:], wrong: [String] = []
        for c in AskCases.all {
            let (ok, got) = right(c)
            for k in ["style:" + c.style, "lang:" + c.lang, "all"] { var v = by[k] ?? (0, 0); v.1 += 1; if ok { v.0 += 1 }; by[k] = v }
            if !ok { wrong.append("[\(c.style)/\(c.lang)] \(c.ask) -> \(got), wanted \(c.want)") }
        }
        for (k, v) in by.sorted(by: { $0.key < $1.key }) { print("ASK| \(k): \(v.0)/\(v.1) = \(Int((Double(v.0) / Double(v.1) * 100).rounded()))%") }
        wrong.forEach { print("ASK| wrong: \($0)") }
        let all = by["all"]!, en = AskCases.all.filter { $0.lang == "en" }.count
        let enRight = AskCases.all.filter { $0.lang == "en" }.filter { right($0).0 }.count
        XCTAssertGreaterThanOrEqual(Double(enRight) / Double(en), 0.85, "English: \(enRight)/\(en)")
        XCTAssertGreaterThanOrEqual(Double(all.0) / Double(all.1), 0.75, "All: \(all.0)/\(all.1)")
    }

    /// Search and Describe name the same tool first, for every request where Describe's first answer is a tool.
    func testSearchAndDescribeAgree() {
        var differ: [String] = [], n = 0
        for c in AskCases.all where MeaningSearch.core(PlanReader.english(c.ask)).count >= 2 {
            guard let t = Ask.understand(c.ask).topTool else { continue }
            n += 1
            let s = searchTools(c.ask).first?.id
            if s != t { differ.append("\(c.ask): search \(s ?? "-"), describe \(t)") }
        }
        print("ASK| agree: \(n - differ.count)/\(n)")
        differ.forEach { print("ASK| differ: \($0)") }
        XCTAssertEqual(differ, [])
    }

    func testTellDeveloperMail() {
        let u = Ask.tellDeveloper("You asked: order a pizza", missing: ["order food"], version: "1.2.72")
        XCTAssertEqual(u?.scheme, "mailto")
        XCTAssertTrue(u?.absoluteString.contains("order%20food") ?? false)
    }
}
