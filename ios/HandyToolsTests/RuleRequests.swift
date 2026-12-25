import Foundation
@testable import HandyTools

/// Requests with a condition or "every page" in them, and exactly what should come out: each step, with its rule.
enum RuleRequests {
    static let all: [(ask: String, want: String)] = [
        ("shrink my photo if it's over 2 MB", "shrinkImage[overMB 2]"),
        ("Remove the location from my photo, and if it's bigger than 5 mb shrink it", "stripLocation shrinkImage[overMB 5]"),
        ("if the photo is over 1 MB, make it smaller", "shrinkImage[overMB 1]"),
        ("make my photo smaller unless it's under 500 kb", "shrinkImage[overMB 0.5]"),
        ("compress this pdf only if it is larger than 10 MB", "pdfShrink[overMB 10]"),
        ("shrink the video when it's more than 25 mb", "videoShrink[overMB 25]"),
        ("summarise this text if it's over 200 words", "summarize[overWords 200]"),
        ("tidy up my text and summarise it only if it's longer than 100 words", "cleanText summarize[overWords 100]"),
        ("trim the video if it's longer than 1 minute", "videoTrim[overSeconds 60]"),
        ("blur the faces on every page of this pdf", "hideSensitive*"),
        ("watermark each page of my pdf", "watermark*"),
        ("black out names and numbers on all the pages of a pdf", "hideSensitive*"),
        ("translate this text to spanish line by line", "translate*"),
        ("translate my text to french unless it says bonjour", "translate[not says bonjour]"),
        ("rewrite this message politely if it mentions the word invoice", "rewrite[says invoice]"),
        ("shrink my photo if it's over 2 MB and email it", "shrinkImage[overMB 2] mail"),
        ("translate this pdf to spanish if it has more than 3 pages", "pdfText translate"),   // the words can't be left out of the middle: see `cannotDo`
        ("make my photos smaller if they are bigger than 3 MB then remove the location", "stripLocation shrinkImage[overMB 3]"),
        ("add a watermark to my photo if it's tall", "watermark[tall]"),
        ("if the pdf is over 10 MB, shrink it", "pdfShrink[overMB 10]"),
        // The app's other eight languages.
        ("reduce mi foto si pesa más de 2 MB", "shrinkImage[overMB 2]"),
        ("si el vídeo dura más de 1 minuto, quita el sonido del vídeo", "videoMute[overSeconds 60]"),
        ("traduce mi texto al inglés salvo que diga gracias", "translate[not says gracias]"),
        ("resume este texto solo si tiene más de 200 palabras", "summarize[overWords 200]"),
        ("oculta las caras en cada página de este pdf", "hideSensitive*"),
        ("traduce mi texto al inglés línea por línea", "translate*"),
        ("réduis ma photo si elle fait plus de 2,5 Mo", "shrinkImage[overMB 2.5]"),
        ("si le pdf dépasse 10 Mo, compresse-le", "pdfShrink[overMB 10]"),
        ("traduis mon texte en anglais s'il contient le mot facture", "translate[says facture]"),
        ("traduis ce texte en anglais à moins qu'il ne dise merci", "translate[not says merci]"),
        ("floute les visages sur toutes les pages de ce pdf", "hideSensitive*"),
        ("traduis ce texte en anglais ligne par ligne", "translate*"),
        ("wenn das Foto größer als 2 MB ist, verkleinere es", "shrinkImage[overMB 2]"),
        ("verkleinere mein Foto, es sei denn, es ist kleiner als 500 KB", "shrinkImage[overMB 0.5]"),
        ("übersetze meinen Text ins Englische, wenn er das Wort Rechnung enthält", "translate[says rechnung]"),
        ("fasse diesen Text zusammen, wenn er länger als 200 Wörter ist", "summarize[overWords 200]"),
        ("verpixel die Gesichter auf jeder Seite dieser PDF", "hideSensitive*"),
        ("übersetze diesen Text ins Englische Zeile für Zeile", "translate*"),
        ("rimpicciolisci la mia foto se è più grande di 2 MB", "shrinkImage[overMB 2]"),
        ("traduci il mio testo in inglese a meno che non dica grazie", "translate[not says grazie]"),
        ("traduci questo testo in inglese se contiene la parola fattura", "translate[says fattura]"),
        ("sfoca i volti su ogni pagina di questo pdf", "hideSensitive*"),
        ("traduci questo testo in inglese riga per riga", "translate*"),
        ("diminua a minha foto se for maior que 2 MB", "shrinkImage[overMB 2]"),
        ("resuma este texto só se tiver mais de 200 palavras", "summarize[overWords 200]"),
        ("traduza meu texto para inglês se não disser obrigado", "translate[not says obrigado]"),
        ("desfoque os rostos em todas as páginas deste pdf", "hideSensitive*"),
        ("traduza este texto para inglês linha por linha", "translate*"),
        ("अगर फोटो 2 MB से बड़ी हो तो उसे छोटा करो", "shrinkImage[overMB 2]"),
        ("अगर टेक्स्ट में \"बिल\" लिखा हो तो इसका अंग्रेज़ी में अनुवाद करो", "translate[says बिल]"),
        ("इस पीडीएफ के हर पेज पर चेहरे छिपाओ", "hideSensitive*"),
        ("इस टेक्स्ट का अंग्रेज़ी में अनुवाद करो लाइन दर लाइन", "translate*"),
        ("写真が2MB以上なら小さくして", "shrinkImage[overMB 2]"),
        ("文章が200文字を超える場合は要約して", "summarize[overWords 200]"),
        ("テキストに「請求書」と書かれていれば英語に翻訳して", "translate[says 請求書]"),
        ("PDFのすべてのページで顔をぼかして", "hideSensitive*"),
        ("テキストを1行ずつ英語に翻訳して", "translate*"),
        ("如果照片超过2MB就缩小", "shrinkImage[overMB 2]"),
        ("如果文字超过200字，就总结", "summarize[overWords 200]"),
        ("如果文字包含“发票”，就翻译成英语", "translate[says 发票]"),
        ("把PDF每一页上的人脸模糊", "hideSensitive*"),
        ("把文字逐行翻译成英语", "translate*"),
        // No condition in these either.
        ("make my photo smaller, unless it's under 500 kb", "shrinkImage[overMB 0.5]"),
        ("enlève le son de la vidéo si elle dure plus de 1 minute", "videoMute[overSeconds 60]"),
        ("togli l'audio dal video se dura più di 30 secondi", "videoMute[overSeconds 30]"),
        ("verkleinere mein Foto, wenn es größer als 2 MB ist, und schick es per E-Mail", "shrinkImage[overMB 2] mail"),
        ("quita la ubicación de mi foto, y si pesa más de 5 MB redúcela", "stripLocation shrinkImage[overMB 5]"),
        ("supprime la localisation de ma photo, et si elle dépasse 5 Mo réduis-la", "stripLocation shrinkImage[overMB 5]"),
        ("फोटो छोटा करो अगर वह 2 MB से बड़ी हो", "shrinkImage[overMB 2]"),
        ("把照片的位置去掉，如果超过5MB就缩小", "stripLocation shrinkImage[overMB 5]"),
        ("写真の位置情報を消して、5MB以上なら小さくして", "stripLocation shrinkImage[overMB 5]"),
        ("prüfe, ob diese Nachricht Betrug ist", "scamCheck"),
        ("dime si este mensaje es una estafa", "scamCheck"),
        // These hold "if" or "when" and no condition: nothing may change.
        ("check if this message is a scam", "scamCheck"),
        ("tell me if this text is a scam", "scamCheck"),
        ("shrink my photo to under 2 MB", "shrinkImage"),
    ]
    static func told(_ c: Chain) -> String {
        var parts: [String] = c.steps.map(step)
        if c.finish?.kind == .mail { parts.append("mail") }
        if c.finish?.kind == .message { parts.append("message") }
        return parts.joined(separator: " ")
    }
    private static func step(_ s: ChainStep) -> String {
        var t = s.block.rawValue
        if s.each == true { t += "*" }
        guard let r = s.only else { return t }
        var said: [String] = r.not == true ? ["not"] : []
        said.append(r.test.rawValue)
        if !r.value.isEmpty { said.append(r.value) }
        return t + "[" + said.joined(separator: " ") + "]"
    }
}
