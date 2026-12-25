import Foundation

/// One map: what it is → the jobs that fit it, best first. The file page, the Share sheet, Home and the ask box all read this and nothing else, so
/// the same thing is offered the same way wherever it came in. "tool-…" is a tool, "chain-…" a ready-made flow, the names Guide.Option uses.
/// A job is on a list only when the tool takes that kind of thing straight from the page (WhatIsItJobsTests holds both ways round).
enum WhatIsItJobs {
    typealias Subject = WhatIsIt.Subject

    private static let photo: [Subject: String] = [
        .restaurantBill: "tool-billsplit chain-receipt-run tool-warranty tool-scan tool-translate chain-photo-words",
        .receipt: "chain-receipt-run tool-warranty chain-return-by tool-scan tool-datagrab tool-translate",
        .bill: "tool-sorted tool-scan chain-receipt-run tool-translate chain-photo-listen tool-shield",
        .invoice: "tool-sorted chain-receipt-run tool-scan tool-datagrab tool-pdfsign tool-translate",
        .statement: "tool-subfinder tool-datagrab tool-vault tool-scrub tool-scan tool-sorted",
        .expenseSheet: "tool-datagrab tool-scan chain-photo-words tool-translate",
        .table: "tool-datagrab tool-scan chain-photo-words tool-translate",
        .form: "tool-pdfform tool-scan tool-pdfsign tool-terms tool-translate chain-photo-listen",
        .contract: "tool-terms tool-pdfsign tool-scan chain-photo-listen tool-translate chain-photo-words",
        .letter: "chain-photo-listen tool-scan tool-translate chain-photo-words tool-sorted tool-shield",
        .id: "tool-vault tool-scan tool-scrub chain-photo-words",
        .businessCard: "tool-cards chain-photo-words tool-translate tool-scan",
        .menu: "tool-menu tool-translate chain-photo-listen chain-photo-words",
        .poster: "chain-poster-to-event tool-translate chain-photo-words tool-identify tool-studio",
        .ticket: "chain-poster-to-event tool-scan tool-vault tool-qrwifi chain-photo-words tool-datagrab",
        .medicineLabel: "tool-medreminder chain-photo-listen tool-translate tool-identify chain-photo-words",
        .foodLabel: "tool-translate chain-photo-listen tool-identify chain-photo-words",
        .priceTag: "tool-pricecheck tool-identify tool-translate chain-photo-words",
        .parkingSign: "tool-parksign tool-translate chain-photo-words",
        .whiteboard: "tool-planner chain-whiteboard-email tool-scan chain-photo-words tool-translate",
        .handwriting: "chain-photo-words tool-planner tool-scan tool-translate chain-photo-listen",
        .list: "tool-planner chain-photo-words chain-whiteboard-email tool-scan tool-translate",
        .timetable: "tool-planner tool-datagrab chain-poster-to-event tool-scan chain-photo-words",
        .map: "chain-photo-words chain-photo-listen tool-translate tool-scan",
        .address: "chain-photo-words tool-translate chain-photo-listen tool-scan",
        .bookPage: "chain-photo-listen chain-photo-words tool-translate tool-scan",
        .homework: "tool-thinking tool-scan chain-photo-words tool-translate",
        .recipe: "tool-planner chain-photo-words tool-translate chain-photo-listen tool-scan",
        .cv: "tool-scan chain-photo-words tool-translate tool-textstudio",
        .slides: "chain-photo-words tool-scan tool-translate chain-photo-listen",
        .writing: "chain-photo-words tool-translate chain-photo-listen tool-scan tool-identify",
        .chat: "chain-photo-words tool-translate tool-textstudio tool-shield tool-scrub tool-stitch",
        .email: "tool-textstudio chain-photo-words tool-shield chain-poster-to-event tool-translate",
        .scamLike: "tool-shield chain-photo-words tool-scrub tool-translate",
        .error: "tool-fixit chain-photo-words tool-translate tool-textstudio",
        .code: "chain-photo-words tool-fixit tool-translate",
        .qr: "tool-qrwifi tool-shield tool-identify chain-photo-words",
        .person: "tool-studio tool-sticker tool-scrub tool-scenes tool-collage tool-animate",
        .animal: "tool-sticker tool-identify tool-studio tool-meme tool-animate tool-collage",
        .plant: "tool-identify tool-studio tool-sticker tool-animate tool-collage",
        .food: "tool-identify tool-studio tool-sticker tool-meme tool-collage",
        .product: "tool-identify tool-pricecheck chain-photo-sell tool-inventory tool-studio tool-sticker",
        .object: "tool-identify tool-studio chain-photo-sell tool-inventory tool-fixit tool-sticker",
        .place: "tool-studio tool-scrub tool-identify tool-collage tool-animate",
        .plainPhoto: "tool-studio tool-scrub tool-fitit tool-identify tool-sticker tool-animate"]

    private static let pdf: [Subject: String] = [
        .restaurantBill: "tool-sorted tool-pdfconvert chain-pdf-email", .receipt: "tool-sorted tool-pdfconvert chain-pdf-email", .bill: "tool-sorted tool-pdfconvert chain-pdf-email tool-pdfprotect",
        .invoice: "tool-sorted tool-pdfsign tool-pdfconvert chain-pdf-email", .statement: "tool-subfinder tool-pdfconvert tool-pdfprotect tool-pdfredact",
        .form: "tool-pdfform tool-pdfsign tool-terms chain-pdf-email", .contract: "tool-terms tool-pdfsign tool-pdfannotate chain-pdf-summary", .letter: "chain-pdf-listen tool-pdfsign tool-pdfconvert chain-pdf-summary",
        .id: "tool-pdfprotect tool-pdfredact tool-pdfconvert", .ticket: "tool-pdfconvert chain-pdf-email tool-pdfpages", .slides: "chain-pdf-summary tool-pdfconvert tool-pdfpages chain-pdf-email",
        .bookPage: "chain-pdf-listen chain-pdf-summary tool-pdfconvert tool-pdfannotate", .cv: "tool-pdfconvert chain-pdf-email tool-pdfannotate tool-pdfsign", .homework: "tool-pdfannotate tool-pdfform tool-pdfconvert",
        .expenseSheet: "tool-pdfconvert chain-pdf-email tool-pdfpages", .menu: "tool-pdfconvert chain-pdf-listen"]
    private static let anyPDF = "tool-pdfsign tool-pdfconvert chain-pdf-summary chain-pdf-email tool-pdfpages chain-pdf-listen"
    private static let scanned = "tool-pdfsearchable tool-pdfconvert tool-pdfsign chain-pdf-email tool-pdfpages tool-pdfform"

    private static let text: [Subject: String] = [
        .message: "tool-textstudio tool-translate chain-tidy-text tool-shield", .scamLike: "tool-shield tool-translate chain-tidy-text", .email: "tool-textstudio tool-shield chain-signature-contact tool-translate",
        .question: "tool-thinking tool-translate tool-textstudio", .event: "chain-own-text-event tool-translate tool-untangle", .list: "tool-untangle tool-translate chain-tidy-text tool-thinking",
        .recipe: "tool-translate chain-tidy-text chain-short-summary", .contract: "tool-terms chain-short-summary tool-translate", .webLink: "chain-page-to-pdf chain-text-to-qr tool-shield chain-clean-link", .phone: "chain-whatsapp-no-save tool-shield chain-text-to-qr",
        .address: "chain-links-and-numbers chain-text-to-qr tool-translate", .trackingNumber: "chain-links-and-numbers chain-text-to-qr", .code: "chain-tidy-text tool-textstudio", .table: "chain-own-text-table tool-translate", .receipt: "chain-own-text-expense tool-translate", .writing: "chain-short-summary tool-textstudio tool-translate chain-listen-later chain-tidy-text"]

    /// The jobs for this answer, best first, before the page drops what this phone can't do.
    static func jobs(_ a: WhatIsIt.Answer) -> [String] {
        func list(_ s: String?) -> [String] { (s ?? "").split(separator: " ").map(String.init) }
        // Not sure: the first job of each of the likeliest, then their second ones, so the right one is there whichever it is.
        func two(_ table: [Subject: String], _ rest: String?) -> [String] {
            let from = a.sure || a.likely.isEmpty ? (a.sure ? [] : a.maybe) + [a.subject].compactMap { $0 } : a.likely
            let each = from.map { list(table[$0]) }; var out: [String] = []
            for i in 0..<8 { for e in each where i < e.count { out.append(e[i]) } }
            return once(out + list(rest))
        }
        switch a.type {
        case .photo:
            if a.marks.contains(.mixed) || a.marks.contains(.sameKind), a.subject.map({ [.receipt, .restaurantBill].contains($0) }) != true { return once((a.subject == .menu ? ["tool-menu"] : a.subject == .businessCard ? ["tool-cards"] : []) + list("tool-collage tool-scan tool-animate tool-comicstrip chain-photos-gif tool-scrub")) }
            if a.marks.contains(.samePaper) { return once(list("tool-scan") + two(photo, nil)) }
            var out = two(photo, a.subject == nil || a.subject == .writing ? photo[.writing] : nil)
            // Not sure what it is, but there is a code or there are words in it: reading those is always among the first four.
            if !a.sure { for (has, id) in [(a.hasWords, "chain-photo-words"), (a.hasCode, "tool-qrwifi")] where has && !out.prefix(4).contains(id) { out.removeAll { $0 == id }; out.insert(id, at: min(3, out.count)) } }
            // Sure of a receipt, with a restaurant bill close behind: splitting it is offered as well.
            if a.sure, a.close, a.likely.count > 1, let id = list(photo[a.likely[1]]).first, !out.prefix(4).contains(id) { out.removeAll { $0 == id }; out.insert(id, at: min(2, out.count)) }
            return out
        case .gif: return list("tool-formatfix tool-fitit tool-studio tool-sticker")
        case .pdf: return a.state == .locked ? list("tool-pdfprotect") : two(pdf, a.marks.contains(.scannedPDF) ? scanned : anyPDF)
        case .video:
            var v = a.marks.contains(.vertical) ? "tool-fitit tool-video tool-post tool-celebrate tool-audioconvert tool-formatfix" : "tool-fitit tool-video tool-celebrate tool-audioconvert tool-post tool-formatfix"
            if a.marks.contains(.speech) { v = "tool-fitit tool-video chain-reel-captions tool-celebrate tool-meetingnotes " + v }
            return once(list(v))
        case .audio:
            switch a.subject {
            case .speech where a.sure: return list(a.marks.contains(.long) ? "tool-meetingnotes chain-lecture-summary tool-audioclean tool-audioedit tool-audioconvert tool-audiocompress" : "chain-memo-to-notes tool-meetingnotes tool-audioclean voices tool-audioedit tool-audioconvert")
            case .song where a.sure: return list("tool-ringtone tool-audiotags tool-audioconvert tool-audioedit tool-audiomix tool-audiocompress")
            default: return list("chain-memo-to-notes tool-audioconvert tool-audioclean tool-audioedit tool-ringtone tool-audiocompress")
            }
        case .text, .word, .email, .web, .link, .contact, .event, .sheet:
            var out = two(text, text[.writing])
            // Money in a message: whether it's a trick comes right after the likeliest job.
            if a.hasMoney, a.type != .sheet, ![.receipt, .table, .list, .code].contains(a.subject), out.first != "tool-shield" { out.removeAll { $0 == "tool-shield" }; out.insert("tool-shield", at: min(1, out.count)) }
            return out
        case .slides, .book, .zip, .other: return list("tool-zipmaker")
        }
    }
    static func once(_ a: [String]) -> [String] { var seen = Set<String>(); return a.filter { seen.insert($0).inserted } }

    // MARK: how it's said

    /// "This looks like …": the thing with its article, in English; the page translates the whole sentence.
    static func called(_ s: Subject) -> String {
        switch s {
        case .receipt: return "a receipt"; case .restaurantBill: return "a restaurant bill"; case .bill: return "a bill to pay"; case .invoice: return "an invoice"; case .statement: return "a bank or card statement"
        case .expenseSheet, .table: return "a table"; case .form: return "a form to fill in"; case .contract: return "a contract or terms"; case .letter: return "a letter"; case .id: return "an ID or pass"
        case .businessCard: return "a business card"; case .menu: return "a menu"; case .poster: return "a poster or invitation"; case .ticket: return "a ticket"; case .medicineLabel: return "a medicine label"
        case .foodLabel: return "a food label"; case .priceTag: return "a price tag"; case .parkingSign: return "a parking sign"; case .whiteboard: return "a whiteboard"; case .handwriting: return "handwritten notes"
        case .list: return "a list"; case .timetable: return "a timetable"; case .map: return "a map"; case .address: return "an address"; case .bookPage: return "a page to read"; case .homework: return "homework"
        case .recipe: return "a recipe"; case .cv: return "a CV"; case .slides: return "a slide"; case .writing: return "a photo with writing"; case .chat: return "a chat"; case .email: return "an email"
        case .scamLike: return "a message with scam signs"; case .error: return "an error message"; case .code: return "code"; case .qr: return "a QR code or barcode"; case .person: return "a photo of someone"
        case .animal: return "an animal"; case .plant: return "a plant"; case .food: return "food"; case .product: return "a product"; case .place: return "a place"; case .object, .plainPhoto: return "a photo"
        case .speech: return "someone talking"; case .song: return "music"; case .sound: return "a sound"; case .phone: return "a phone number"; case .webLink: return "a link"; case .trackingNumber: return "a parcel number"
        case .event: return "an event"; case .question: return "a question"; case .message: return "a message"
        }
    }
    /// The one or two words on a "Not right?" choice.
    static func short(_ s: Subject) -> String {
        switch s {
        case .receipt: return "Receipt"; case .restaurantBill: return "Restaurant bill"; case .bill: return "Bill to pay"; case .invoice: return "Invoice"; case .statement: return "Bank statement"; case .expenseSheet, .table: return "Table"
        case .form: return "Form"; case .contract: return "Contract"; case .letter: return "Letter"; case .id: return "ID"; case .businessCard: return "Business card"; case .menu: return "Menu"; case .poster: return "Poster"; case .ticket: return "Ticket"
        case .medicineLabel: return "Medicine"; case .foodLabel: return "Food label"; case .priceTag: return "Price tag"; case .parkingSign: return "Parking sign"; case .whiteboard: return "Whiteboard"; case .handwriting: return "Handwriting"
        case .list: return "List"; case .timetable: return "Timetable"; case .map: return "Map"; case .address: return "Address"; case .bookPage: return "Page to read"; case .homework: return "Homework"; case .recipe: return "Recipe"; case .cv: return "CV"
        case .slides: return "Slide"; case .writing: return "Something else"; case .chat: return "Chat"; case .email: return "Email"; case .scamLike: return "Possible scam"; case .error: return "Error message"; case .code: return "Code"; case .qr: return "QR code"
        case .person: return "Person"; case .animal: return "Animal"; case .plant: return "Plant"; case .food: return "Food"; case .product: return "Product"; case .place: return "Place"; case .object, .plainPhoto: return "Just a photo"
        case .speech: return "Talking"; case .song: return "Music"; case .sound: return "Sound"; case .phone: return "Phone number"; case .webLink: return "Link"; case .trackingNumber: return "Parcel number"; case .event: return "Event"
        case .question: return "Question"; case .message: return "Message"
        }
    }
    /// What "Not right?" offers for a photo or PDF: the kinds with jobs of their own, everyday ones first.
    static let choices: [Subject] = [.receipt, .restaurantBill, .bill, .invoice, .form, .contract, .letter, .table, .menu, .businessCard, .poster, .ticket, .whiteboard, .list, .handwriting, .timetable, .bookPage, .homework, .recipe, .medicineLabel, .foodLabel, .priceTag, .parkingSign, .chat, .email, .scamLike, .error, .qr, .id, .statement, .person, .animal, .plant, .food, .place, .product, .plainPhoto]

    /// "A photo", "A PDF": the plain type, always true.
    static func plain(_ a: WhatIsIt.Answer) -> String {
        switch a.type {
        case .photo: return a.marks.contains(.screenshot) ? "A screenshot" : a.hasWords ? (a.subject == .bookPage && a.chance >= 0.8 ? "A page of text" : "A photo with writing") : "A photo"
        case .gif: return "A moving picture"; case .video: return a.marks.contains(.screenRecording) ? "A screen recording" : "A video"; case .audio: return "A recording"
        case .pdf: return a.state == .locked ? "A locked PDF" : a.marks.contains(.scannedPDF) ? "A scanned PDF" : "A PDF"
        case .word: return "A document"; case .sheet: return "A spreadsheet"; case .slides: return "Slides"; case .text: return a.subject == .message ? "A message" : "Some text"; case .web: return "A web page"; case .link: return "A link"; case .contact: return "A contact"
        case .event: return "A calendar event"; case .email: return "An email"; case .book: return "An e-book"; case .zip: return "A ZIP of files"; case .other: return "A file"
        }
    }
}

/// A job's own short name on the page: what happens to this thing, in two or three words.
extension WhatIsItJobs {
    static func title(_ id: String, _ a: WhatIsIt.Answer) -> String {
        let s = a.subject
        switch id {
        case "tool-billsplit": return "Split the bill"; case "chain-receipt-run", "chain-own-text-expense": return "Add to expenses"; case "tool-warranty": return "Keep the receipt"; case "chain-return-by": return "Remind me to return it"
        case "tool-scan": return "Make it a PDF"; case "tool-translate": return "Translate it"; case "chain-photo-words": return "Copy the words"; case "tool-datagrab", "chain-own-text-table": return "Put it in a spreadsheet"
        case "tool-sorted": return s == .bill || s == .invoice ? "Remind me to pay" : "Keep track of it"; case "chain-photo-listen", "chain-pdf-listen", "chain-listen-later": return "Read it to me"; case "tool-shield": return "Is it a scam?"
        case "tool-pdfsign": return "Sign it"; case "tool-subfinder": return "Find subscriptions"; case "tool-vault": return "Lock it away"; case "tool-scrub": return "Hide private details"; case "tool-pdfform": return "Fill it in"
        case "tool-terms": return "What am I agreeing to?"; case "tool-cards", "chain-signature-contact": return "Save to contacts"; case "tool-menu": return "Read the menu"; case "chain-poster-to-event", "chain-own-text-event": return "Add to calendar"
        case "tool-identify": return "What is it?"; case "tool-studio": return "Make it look better"; case "tool-qrwifi": return "Read the code"; case "tool-medreminder": return "Set dose reminders"; case "tool-pricecheck": return "Compare the price"
        case "tool-parksign": return "Can I park here?"; case "tool-planner": return "Make a checklist"; case "chain-whiteboard-email": return "Email the tasks"; case "tool-thinking": return "Help me with it"; case "tool-untangle": return "Plan it"
        case "tool-textstudio": return [.chat, .email, .message].contains(s) ? "Write a reply" : "Improve the words"; case "tool-fixit": return "How do I fix it?"; case "tool-sticker": return "Make a sticker"; case "tool-scenes": return "Put them in a scene"
        case "tool-collage": return "Make a collage"; case "tool-animate": return "Make a video of it"; case "tool-meme": return "Make a meme"; case "tool-comicstrip": return "Make a comic"; case "chain-photos-gif": return "Make a GIF"; case "chain-photo-sell": return "Ready to sell"
        case "tool-inventory": return "Add to my things"; case "tool-fitit", "tool-audiocompress": return "Make it smaller"; case "tool-stitch": return "Join screenshots"; case "tool-pdfconvert": return "Photos or text"
        case "chain-pdf-email": return "Shrink and email it"; case "tool-pdfprotect": return a.state == .locked ? "Take the password off" : "Lock with a password"; case "tool-pdfredact": return "Black out words"; case "tool-pdfannotate": return "Draw and highlight"
        case "chain-pdf-summary", "chain-short-summary", "chain-lecture-summary": return "Sum it up"; case "tool-pdfpages": return "Keep or move pages"; case "tool-pdfsearchable": return "Make it searchable"
        case "tool-celebrate": return "Make it stunning"; case "tool-video", "tool-audioedit": return "Trim it"; case "tool-formatfix": return "Change its format"; case "tool-post": return "Ready to post"
        case "tool-audioconvert": return a.type == .video ? "Take the sound out" : "Change its format"; case "chain-reel-captions": return "Add captions"; case "tool-meetingnotes": return "Get notes from it"; case "tool-audioclean": return "Clean up the sound"
        case "chain-memo-to-notes": return "Write it down"; case "voices": return "Change the voice"; case "tool-ringtone": return "Make a ringtone"; case "tool-audiotags": return "Give it a name"; case "tool-audiomix": return "Join or speed up"
        case "chain-tidy-text": return "Tidy it up"; case "chain-text-to-qr": return "Make a QR code"; case "chain-page-to-pdf": return "Save as PDF"; case "chain-clean-link": return "Remove tracking"; case "chain-whatsapp-no-save": return "WhatsApp it"
        case "chain-links-and-numbers": return "Pull out the details"; case "tool-zipmaker": return "Zip it"
        default: return ""
        }
    }
}
