package com.handytools.app.tools.parksign

import java.text.Normalizer
import java.time.LocalDateTime

/**
 * Signs in Spanish, French, German, Italian and Portuguese, and English ones said another way, brought to the wording the rules
 * are read in (twin of iOS `ParkWords.swift`); 24-hour clocks; and how long the car can stay. Pure.
 */
object ParkWords {
    private val days = listOf(
        "LUNES|LUNDI|MONTAGS?|LUNEDI|SEGUNDA(?:-FEIRA)?|LUN" to "MON", "MARTES|MARDI|DIENSTAGS?|MARTEDI|TERCA(?:-FEIRA)?|MAR" to "TUE", "MIERCOLES|MERCREDI|MITTWOCHS?|MERCOLEDI|QUARTA(?:-FEIRA)?|MIE|MER" to "WED",
        "JUEVES|JEUDI|DONNERSTAGS?|GIOVEDI|QUINTA(?:-FEIRA)?|JUE|JEU|GIO" to "THU", "VIERNES|VENDREDI|FREITAGS?|VENERDI|SEXTA(?:-FEIRA)?|VIE|VEN" to "FRI", "SABADOS?|SAMEDI|SAMSTAGS?|SONNABENDS?|SABATO|SAB|SAM" to "SAT", "DOMINGOS?|DIMANCHE|SONNTAGS?|DOMENICA|DOM|DIM" to "SUN")
    private val german = mapOf("MO" to "MON", "DI" to "TUE", "MI" to "WED", "DO" to "THU", "FR" to "FRI", "SA" to "SAT", "SO" to "SUN")
    private val words = listOf(
        // Hours written out before limits are looked for: "8 HEURES A 19 HEURES".
        """(\d{1,2})\s*(?:HEURES?|HORAS?|ORE)\s*(?:A|-|–)\s*(\d{1,2})\s*(?:HEURES?|HORAS?|ORE)\b""" to "$1H-$2H",
        """\bEINGESCHRANKTES HALTEVERBOT\b|\bSTATIONNEMENT INTERDIT\b|\bINTERDIT DE STATIONNER\b|\bDEFENSE DE STATIONNER\b|\bPROHIBIDO (?:EL )?(?:ESTACIONAR(?:SE)?|APARCAR|ESTACIONAMIENTO)\b|\bNO (?:ESTACIONAR(?:SE)?|APARCAR)\b|\bPARKVERBOT\b|\bPARKEN VERBOTEN\b|\bDIVIETO DI SOSTA\b|\bSOSTA VIETATA\b|\bVIETATO (?:PARCHEGGIARE|SOSTARE)\b|\bPROIBIDO ESTACIONAR\b|\bNAO ESTACIONE\b""" to "NO PARKING",
        """\bARRET (?:ET STATIONNEMENT )?INTERDITS?\b|\bPROHIBIDO PARAR(?: Y ESTACIONAR)?\b|\b(?:ABSOLUTES )?HALTEVERBOT\b|\bHALTEN VERBOTEN\b|\bDIVIETO DI FERMATA\b|\bPROIBIDO PARAR(?: E ESTACIONAR)?\b""" to "NO STOPPING",
        """\bLIMPIEZA(?: DE CALLES| VIARIA)?\b|\bNETTOYAGE(?: DE (?:LA )?(?:RUE|VOIRIE))?\b|\bSTRASSENREINIGUNG\b|\bPULIZIA(?: STRADE| STRADALE| MECCANIZZATA)?\b|\bLIMPEZA(?: DE RUA| URBANA)?\b""" to "STREET CLEANING",
        """\bCARGA (?:Y|E) DESCARGA\b|\bLIVRAISONS?\b|\bLADEZONE\b|\bLIEFERVERKEHR\b|\bCARICO (?:E )?SCARICO\b""" to "LOADING ZONE",
        """\bGRUA\b|\bENLEVEMENT DEMANDE\b|\bMISE EN FOURRIERE\b|\bABSCHLEPP\w*\b|\bRIMOZIONE(?: FORZATA)?\b|\bREBOQUE\b|\bGUINCHO\b""" to "TOW-AWAY",
        """\bRESIDENTS? (?:SEULEMENT|UNIQUEMENT)\b|\bRIVERAINS\b|\b(?:SOLO|EXCLUSIVO) RESIDENTES\b|\b(?:NUR )?BEWOHNER(?: MIT PARKAUSWEIS)?\b|\b(?:SOLO|RISERVATO) RESIDENTI\b|\bSOMENTE MORADORES\b""" to "PERMIT ONLY",
        """\b(\d{1,3})\s*(?:HORAS?|HEURES?|STUNDEN?|STD|ORE|ORA)\b\.?""" to "$1 HOUR PARKING", """\b(\d{1,3})\s*(?:MINUTOS?|MINUTEN|MINUTI)\b""" to "$1 MINUTE PARKING",
        """\bPARQUIMETRO\b|\bPARCHIMETRE\b|\bSTATIONNEMENT PAYANT\b|\bPAYANT\b|\bPARKSCHEIN\b|\bA PAGAMENTO\b|\bZONA AZUL\b""" to "PAY AT METER",
        """\bEXCEPTO\b|\bSAUF\b|\bAUSSER\b|\bESCLUSO\b|\bEXCETO\b|\bECCETTO\b""" to "EXCEPT", """\bTODOS LOS DIAS\b|\bTOUS LES JOURS\b|\bTAGLICH\b|\bTUTTI I GIORNI\b|\bTODOS OS DIAS\b""" to "DAILY",
        """\bWERKTAGS\b""" to "MON-SAT", """\bLABORABLES\b|\bJOURS OUVRABLES\b|\bFERIALI\b|\bDIAS UTEIS\b""" to "MON-FRI",
    )

    fun plainEnglish(text: String): String {
        var u = Normalizer.normalize(text.uppercase().replace("ß", "SS"), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
        for ((p, r) in words) u = u.replace(Regex(p), r)
        for ((p, d) in days) u = u.replace(Regex("\\b(?:$p)\\b"), d)
        val two = Regex("""\b(MO|DI|MI|DO|FR|SA|SO)\.?\s*[-–]\s*(MO|DI|MI|DO|FR|SA|SO)\b""")
        while (true) {
            val m = two.find(u) ?: break
            val d = m.value.split(Regex("[^A-Z]+")).filter { it.isNotEmpty() }.mapNotNull { german[it] }
            if (d.size != 2) break
            u = u.replaceRange(m.range, d.joinToString("-"))
        }
        u = u.replace(Regex("""\b(SUN|MON|TUE|WED|THU|FRI|SAT)\s+(?:A|AL|AU|BIS|ALLE|ATE)\s+(SUN|MON|TUE|WED|THU|FRI|SAT)\b"""), "$1-$2")
        return u
    }

    /** "08:00-18:00", "8H30-19H", "7-19 UHR", "0800-1800 HRS": hours on a 24-hour clock. A bare "2-3" isn't one. */
    fun hours24(s: String): Pair<Int, Int>? {
        val u = s.uppercase()
        fun read(p: String): Pair<Int, Int>? {
            val m = Regex(p).find(u) ?: return null
            fun n(i: Int) = m.groups[i]?.value?.toIntOrNull()
            val a = n(1) ?: return null; val b = n(3) ?: return null
            if (a > 24 || b > 24) return null
            val from = (a * 60 + (n(2) ?: 0)) % 1440; val to = b * 60 + (n(4) ?: 0)
            return if (from == to || to > 1440) null else from to to
        }
        return read("""\b([01]\d|2[0-4])([0-5]\d)\s*[-–]\s*([01]\d|2[0-4])([0-5]\d)\b""")
            ?: read("""\b(\d{1,2})[:.H]([0-5]\d)\s*(?:H|UHR)?\s*(?:-|–|A|TO|BIS|ALLE|AS)\s*(\d{1,2})(?:[:.H]([0-5]\d))?""")
            ?: read("""\b(\d{1,2})\s?H?(?:([0-5]\d))?\s*(?:-|–|A|BIS|ALLE|AS)\s*(\d{1,2})\s?(?:H([0-5]\d)\b|H(?![A-Z])|UHR\b)""")
    }

    /** Can the car stay from one time for so many hours? */
    sealed class Stay { object Fine : Stay(); data class MoveBy(val at: LocalDateTime) : Stay(); object NotAtAll : Stay() }
    fun stay(text: String, from: LocalDateTime, hours: Double): Stay = when (val v = ParkSign.answer(text, from).verdict) {
        is ParkSign.Verdict.Yes -> Stay.Fine
        is ParkSign.Verdict.YesUntil -> if (!v.at.isBefore(from.plusMinutes((hours * 60).toLong()))) Stay.Fine else Stay.MoveBy(v.at)
        else -> Stay.NotAtAll
    }
}
