import Foundation

/// Signs in Spanish, French, German, Italian and Portuguese, and English ones said another way, brought to the wording the rules are read in.
extension ParkSign {
    private static let days: [(String, String)] = [
        ("LUNES|LUNDI|MONTAGS?|LUNEDI|SEGUNDA(?:-FEIRA)?|LUN", "MON"), ("MARTES|MARDI|DIENSTAGS?|MARTEDI|TERCA(?:-FEIRA)?|MAR", "TUE"), ("MIERCOLES|MERCREDI|MITTWOCHS?|MERCOLEDI|QUARTA(?:-FEIRA)?|MIE|MER", "WED"),
        ("JUEVES|JEUDI|DONNERSTAGS?|GIOVEDI|QUINTA(?:-FEIRA)?|JUE|JEU|GIO", "THU"), ("VIERNES|VENDREDI|FREITAGS?|VENERDI|SEXTA(?:-FEIRA)?|VIE|VEN", "FRI"), ("SABADOS?|SAMEDI|SAMSTAGS?|SONNABENDS?|SABATO|SAB|SAM", "SAT"), ("DOMINGOS?|DIMANCHE|SONNTAGS?|DOMENICA|DOM|DIM", "SUN")]
    private static let german = ["MO": "MON", "DI": "TUE", "MI": "WED", "DO": "THU", "FR": "FRI", "SA": "SAT", "SO": "SUN"]
    private static let words: [(String, String)] = [
        // Hours written out before limits are looked for: "8 HEURES A 19 HEURES".
        (#"(\d{1,2})\s*(?:HEURES?|HORAS?|ORE)\s*(?:A|-|–)\s*(\d{1,2})\s*(?:HEURES?|HORAS?|ORE)\b"#, "$1H-$2H"),
        (#"\bEINGESCHRANKTES HALTEVERBOT\b|\bSTATIONNEMENT INTERDIT\b|\bINTERDIT DE STATIONNER\b|\bDEFENSE DE STATIONNER\b|\bPROHIBIDO (?:EL )?(?:ESTACIONAR(?:SE)?|APARCAR|ESTACIONAMIENTO)\b|\bNO (?:ESTACIONAR(?:SE)?|APARCAR)\b|\bPARKVERBOT\b|\bPARKEN VERBOTEN\b|\bDIVIETO DI SOSTA\b|\bSOSTA VIETATA\b|\bVIETATO (?:PARCHEGGIARE|SOSTARE)\b|\bPROIBIDO ESTACIONAR\b|\bNAO ESTACIONE\b"#, "NO PARKING"),
        (#"\bARRET (?:ET STATIONNEMENT )?INTERDITS?\b|\bPROHIBIDO PARAR(?: Y ESTACIONAR)?\b|\b(?:ABSOLUTES )?HALTEVERBOT\b|\bHALTEN VERBOTEN\b|\bDIVIETO DI FERMATA\b|\bPROIBIDO PARAR(?: E ESTACIONAR)?\b"#, "NO STOPPING"),
        (#"\bLIMPIEZA(?: DE CALLES| VIARIA)?\b|\bNETTOYAGE(?: DE (?:LA )?(?:RUE|VOIRIE))?\b|\bSTRASSENREINIGUNG\b|\bPULIZIA(?: STRADE| STRADALE| MECCANIZZATA)?\b|\bLIMPEZA(?: DE RUA| URBANA)?\b"#, "STREET CLEANING"),
        (#"\bCARGA (?:Y|E) DESCARGA\b|\bLIVRAISONS?\b|\bLADEZONE\b|\bLIEFERVERKEHR\b|\bCARICO (?:E )?SCARICO\b"#, "LOADING ZONE"),
        (#"\bGRUA\b|\bENLEVEMENT DEMANDE\b|\bMISE EN FOURRIERE\b|\bABSCHLEPP\w*\b|\bRIMOZIONE(?: FORZATA)?\b|\bREBOQUE\b|\bGUINCHO\b"#, "TOW-AWAY"),
        (#"\bRESIDENTS? (?:SEULEMENT|UNIQUEMENT)\b|\bRIVERAINS\b|\b(?:SOLO|EXCLUSIVO) RESIDENTES\b|\b(?:NUR )?BEWOHNER(?: MIT PARKAUSWEIS)?\b|\b(?:SOLO|RISERVATO) RESIDENTI\b|\bSOMENTE MORADORES\b"#, "PERMIT ONLY"),
        (#"\b(\d{1,3})\s*(?:HORAS?|HEURES?|STUNDEN?|STD|ORE|ORA)\b\.?"#, "$1 HOUR PARKING"), (#"\b(\d{1,3})\s*(?:MINUTOS?|MINUTEN|MINUTI)\b"#, "$1 MINUTE PARKING"),
        (#"\bPARQUIMETRO\b|\bPARCHIMETRE\b|\bSTATIONNEMENT PAYANT\b|\bPAYANT\b|\bPARKSCHEIN\b|\bA PAGAMENTO\b|\bZONA AZUL\b"#, "PAY AT METER"),
        (#"\bEXCEPTO\b|\bSAUF\b|\bAUSSER\b|\bESCLUSO\b|\bEXCETO\b|\bECCETTO\b"#, "EXCEPT"), (#"\bTODOS LOS DIAS\b|\bTOUS LES JOURS\b|\bTAGLICH\b|\bTUTTI I GIORNI\b|\bTODOS OS DIAS\b"#, "DAILY"),
        (#"\bWERKTAGS\b"#, "MON-SAT"), (#"\bLABORABLES\b|\bJOURS OUVRABLES\b|\bFERIALI\b|\bDIAS UTEIS\b"#, "MON-FRI"),
    ]

    static func plainEnglish(_ text: String) -> String {
        var u = text.uppercased().replacingOccurrences(of: "ß", with: "SS").folding(options: .diacriticInsensitive, locale: Locale(identifier: "en_US"))
        func put(_ p: String, _ r: String) { u = u.replacingOccurrences(of: p, with: r, options: .regularExpression) }
        for (p, r) in words { put(p, r) }
        for (p, d) in days { put("\\b(?:\(p))\\b", d) }
        let two = #"\b(MO|DI|MI|DO|FR|SA|SO)\.?\s*[-–]\s*(MO|DI|MI|DO|FR|SA|SO)\b"#
        while let r = u.range(of: two, options: .regularExpression) {
            let d = u[r].split { !$0.isLetter }.compactMap { german[String($0)] }; guard d.count == 2 else { break }
            u.replaceSubrange(r, with: d.joined(separator: "-"))
        }
        put(#"\b(SUN|MON|TUE|WED|THU|FRI|SAT)\s+(?:A|AL|AU|BIS|ALLE|ATE)\s+(SUN|MON|TUE|WED|THU|FRI|SAT)\b"#, "$1-$2")
        return u
    }

    /// "08:00-18:00", "8H30-19H", "7-19 UHR", "0800-1800 HRS": hours on a 24-hour clock. A bare "2-3" isn't one.
    static func hours24(in s: String) -> (Int, Int)? {
        let u = s.uppercased()
        func read(_ p: String, _ g: (Int, Int, Int, Int)) -> (Int, Int)? {
            guard let re = try? NSRegularExpression(pattern: p), let m = re.firstMatch(in: u, range: NSRange(u.startIndex..., in: u)) else { return nil }
            func n(_ i: Int) -> Int? { Range(m.range(at: i), in: u).flatMap { Int(u[$0]) } }
            guard let a = n(g.0), let b = n(g.2), a <= 24, b <= 24 else { return nil }
            let from = (a * 60 + (n(g.1) ?? 0)) % 1440, to = b * 60 + (n(g.3) ?? 0)
            return from == to || to > 1440 ? nil : (from, to)
        }
        return read(#"\b([01]\d|2[0-4])([0-5]\d)\s*[-–]\s*([01]\d|2[0-4])([0-5]\d)\b"#, (1, 2, 3, 4))
            ?? read(#"\b(\d{1,2})[:.H]([0-5]\d)\s*(?:H|UHR)?\s*(?:-|–|A|TO|BIS|ALLE|AS)\s*(\d{1,2})(?:[:.H]([0-5]\d))?"#, (1, 2, 3, 4))
            ?? read(#"\b(\d{1,2})\s?H?(?:([0-5]\d))?\s*(?:-|–|A|BIS|ALLE|AS)\s*(\d{1,2})\s?(?:H([0-5]\d)\b|H(?![A-Z])|UHR\b)"#, (1, 2, 3, 4))
    }

    /// Can the car stay from one time to another? nil: yes. Otherwise when it has to be gone, and what starts then.
    enum Stay: Equatable { case fine, moveBy(Date), notAtAll }
    static func stay(_ text: String, from: Date, hours: Double, cal: Calendar = .current) -> Stay {
        switch answer(text, now: from, cal: cal).verdict {
        case .yes: return .fine
        case .yesUntil(let d): return d >= from.addingTimeInterval(hours * 3600) ? .fine : .moveBy(d)
        default: return .notAtAll
        }
    }
}
