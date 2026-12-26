package com.handytools.app.tools.studio

import java.text.Normalizer
import java.time.LocalDate

/**
 * Celebrate's celebrations (the iPhone's Celebrate.themes, same ids, names, greetings, keywords, colours and layers):
 * snow and fairy lights for Christmas, fireworks for New Year, diyas for Diwali, colour bursts for Holi, lanterns for
 * Lunar New Year, falling leaves for Thanksgiving, or any celebration the person types (matched in many languages;
 * anything unknown gets a palette and confetti made from their own words and emoji). Plain Kotlin, unit-tested on the
 * JVM; the drawing is in [CelebratePainter] and the video in [CelebrateVideo].
 */
object CelebrateThemes {
    /** One kind of decoration. Light (glows, rays, stars, bokeh, fireworks, sparkles, embers) brightens what's under it. */
    sealed class Layer(val depth: Int, val isLight: Boolean = false) {
        object Snow : Layer(13)
        data class Confetti(val p: List<Int>) : Layer(15)
        data class Sparkles(val p: List<Int>) : Layer(6, true)
        /** A string of twinkling bulbs across the top. */
        data class Lights(val p: List<Int>) : Layer(7)
        data class Fireworks(val p: List<Int>) : Layer(5, true)
        /** Emoji drifting down: leaves, petals, shamrocks. */
        data class Fall(val e: List<String>) : Layer(11)
        /** Emoji floating up: balloons, hearts, lanterns. */
        data class Rise(val e: List<String>) : Layer(10)
        /** Emoji crossing the sky: bats, kites. */
        data class Fly(val e: List<String>) : Layer(9)
        /** Emoji tucked into the corners, gently bobbing. */
        data class Corners(val e: List<String>) : Layer(17)
        /** A row of flickering oil lamps along the bottom. */
        object Diyas : Layer(16)
        /** Holi colour bursts. */
        data class Powder(val p: List<Int>) : Layer(4)
        object Bubbles : Layer(12)
        /** A twinkling night sky across the top. */
        object Stars : Layer(2, true)
        /** A soft coloured glow around the edges. */
        data class Glow(val c: Int) : Layer(0, true)
        /** Big soft out-of-focus lights drifting, like a lens at a party. */
        data class Bokeh(val p: List<Int>) : Layer(3, true)
        /** Glowing sparks rising and flickering. */
        data class Embers(val c: Int) : Layer(14, true)
        /** Slow beams of warm light falling from the top corner. */
        data class Rays(val c: Int) : Layer(1, true)
        /** Santa's sleigh and reindeer crossing the sky with a trail of gold. */
        object Sleigh : Layer(8)
    }

    data class Theme(
        val id: String, val name: String, val emoji: String, val greeting: String,
        /** Months it usually falls in (1–12); empty = any day (birthdays, weddings). */
        val months: List<Int>,
        /** Other names for it, in many languages: what someone might type. */
        val keywords: List<String>,
        val palette: List<Int>, val layers: List<Layer>,
        /** Made from the person's own words rather than picked from the list. */
        val custom: Boolean = false,
        val look: String? = null, val light: String? = null,
    )

    const val gold = 0xFFD54A; const val red = 0xE53935; const val green = 0x2E7D32; const val white = 0xFFFFFF
    const val silver = 0xCFD8DC; const val blue = 0x1E88E5; const val orange = 0xFB8C00; const val pink = 0xF06292
    const val purple = 0x8E24AA; const val teal = 0x00ACC1; const val yellow = 0xFDD835; const val leaf = 0x43A047
    val rainbow = listOf(0xE53935, 0xFB8C00, 0xFDD835, 0x43A047, 0x1E88E5, 0x8E24AA)
    val pastels = listOf(0xF8BBD0, 0xB3E5FC, 0xC8E6C9, 0xFFF9C4, 0xE1BEE7)

    val themes: List<Theme> = listOf(
        Theme(id = "christmas", name = "Christmas", emoji = "🎄", greeting = "Merry Christmas", months = listOf(12), keywords = listOf("christmas", "xmas", "x-mas", "navidad", "feliz navidad", "noel", "joyeux noel", "weihnachten", "natale", "natal", "kerstmis", "jul", "god jul", "рождество", "クリスマス", "圣诞", "聖誕", "크리스마스", "क्रिसमस", "santa"), palette = listOf(red, green, gold), layers = listOf(Layer.Glow(0xC62828), Layer.Bokeh(listOf(gold, red, 0x66BB6A, 0xFFF3D6)), Layer.Lights(listOf(red, green, gold, blue)), Layer.Sleigh, Layer.Snow, Layer.Sparkles(listOf(gold, white)), Layer.Corners(listOf("🎄", "🎁", "⭐", "🔔"))), look = "xmas", light = "glow"),
        Theme(id = "newyear", name = "New Year", emoji = "🎆", greeting = "Happy New Year", months = listOf(12, 1), keywords = listOf("new year", "new years", "nye", "ano nuevo", "feliz ano nuevo", "ano novo", "nouvel an", "bonne annee", "neujahr", "silvester", "capodanno", "hogmanay", "countdown", "新年", "신년", "새해", "नया साल", "नव वर्ष", "с новым годом"), palette = listOf(gold, silver, white), layers = listOf(Layer.Bokeh(listOf(gold, silver, 0xFFF3D6)), Layer.Fireworks(listOf(gold, white, pink, teal)), Layer.Sparkles(listOf(gold, white)), Layer.Confetti(listOf(gold, silver, white))), look = "festive", light = "glow"),
        Theme(id = "hanukkah", name = "Hanukkah", emoji = "🕎", greeting = "Happy Hanukkah", months = listOf(11, 12), keywords = listOf("hanukkah", "chanukah", "hanukah", "chanukkah", "חנוכה", "menorah", "dreidel"), palette = listOf(blue, silver, white), layers = listOf(Layer.Glow(0x1565C0), Layer.Bokeh(listOf(blue, silver, white)), Layer.Sparkles(listOf(blue, silver, white)), Layer.Snow, Layer.Corners(listOf("🕎", "✡️"))), look = "frost", light = "glow"),
        Theme(id = "kwanzaa", name = "Kwanzaa", emoji = "🕯️", greeting = "Happy Kwanzaa", months = listOf(12, 1), keywords = listOf("kwanzaa", "habari gani"), palette = listOf(red, 0x212121, green), layers = listOf(Layer.Rays(gold), Layer.Bokeh(listOf(red, leaf, gold)), Layer.Lights(listOf(red, 0x424242, leaf)), Layer.Embers(gold), Layer.Corners(listOf("🕯️"))), look = "harvest", light = "glow"),
        Theme(id = "diwali", name = "Diwali", emoji = "🪔", greeting = "Happy Diwali", months = listOf(10, 11), keywords = listOf("diwali", "deepavali", "dipawali", "divali", "दिवाली", "दीपावली", "தீபாவளி", "దీపావళి", "ದೀಪಾವಳಿ", "দীপাবলি", "દિવાળી", "deepotsav", "lakshmi puja", "laxmi puja", "dhanteras", "festival of lights"), palette = listOf(gold, orange, pink), layers = listOf(Layer.Glow(orange), Layer.Bokeh(listOf(gold, orange, 0xFFE082)), Layer.Fireworks(listOf(gold, orange, pink, white)), Layer.Sparkles(listOf(gold, orange)), Layer.Embers(0xFFB74D), Layer.Diyas), look = "diwali", light = "glow"),
        Theme(id = "holi", name = "Holi", emoji = "🎨", greeting = "Happy Holi", months = listOf(3), keywords = listOf("holi", "होली", "હોળી", "festival of colours", "festival of colors", "rangwali", "dhuleti", "dhulandi", "phagwah", "rang"), palette = listOf(pink, yellow, leaf, blue, purple, orange), layers = listOf(Layer.Powder(listOf(pink, yellow, leaf, blue, purple, orange)), Layer.Confetti(listOf(pink, yellow, leaf, blue))), look = "vivid"),
        Theme(id = "navratri", name = "Navratri", emoji = "💃", greeting = "Happy Navratri", months = listOf(9, 10), keywords = listOf("navratri", "navaratri", "नवरात्रि", "નવરાત્રી", "garba", "dandiya", "dussehra", "dasara", "vijayadashami", "दशहरा"), palette = listOf(orange, pink, gold, leaf), layers = listOf(Layer.Bokeh(listOf(orange, pink, gold)), Layer.Sparkles(listOf(orange, pink, gold, leaf)), Layer.Confetti(listOf(orange, pink, gold, leaf, purple)), Layer.Corners(listOf("🪔", "🌺"))), look = "festive", light = "glow"),
        Theme(id = "durgapuja", name = "Durga Puja", emoji = "🌺", greeting = "Shubho Durga Puja", months = listOf(9, 10), keywords = listOf("durga puja", "pujo", "durgotsav", "দুর্গাপূজা", "শারদীয়া"), palette = listOf(red, gold), layers = listOf(Layer.Glow(red), Layer.Bokeh(listOf(red, gold)), Layer.Fall(listOf("🌺")), Layer.Sparkles(listOf(red, gold)), Layer.Embers(gold), Layer.Diyas), look = "diwali", light = "glow"),
        Theme(id = "ganesh", name = "Ganesh Chaturthi", emoji = "🐘", greeting = "Ganpati Bappa Morya", months = listOf(8, 9), keywords = listOf("ganesh", "ganpati", "ganesha", "ganapati", "गणेश", "गणपति", "chaturthi", "vinayaka", "bappa"), palette = listOf(orange, gold, red), layers = listOf(Layer.Glow(orange), Layer.Fall(listOf("🌺", "🌼")), Layer.Sparkles(listOf(gold, orange)))),
        Theme(id = "janmashtami", name = "Janmashtami", emoji = "🦚", greeting = "Happy Janmashtami", months = listOf(8, 9), keywords = listOf("janmashtami", "krishna", "gokulashtami", "जन्माष्टमी", "dahi handi"), palette = listOf(blue, gold, leaf), layers = listOf(Layer.Fall(listOf("🦚")), Layer.Sparkles(listOf(blue, gold)), Layer.Corners(listOf("🪈", "🧈")))),
        Theme(id = "rakhi", name = "Raksha Bandhan", emoji = "🎁", greeting = "Happy Raksha Bandhan", months = listOf(8), keywords = listOf("rakhi", "raksha bandhan", "rakshabandhan", "रक्षाबंधन", "राखी"), palette = listOf(orange, gold, pink), layers = listOf(Layer.Sparkles(listOf(gold, orange, pink)), Layer.Fall(listOf("🌸", "✨")), Layer.Corners(listOf("🎁", "💛")))),
        Theme(id = "onam", name = "Onam", emoji = "🌼", greeting = "Happy Onam", months = listOf(8, 9), keywords = listOf("onam", "ഓണം", "pookalam", "thiruvonam"), palette = listOf(yellow, orange, gold), layers = listOf(Layer.Fall(listOf("🌼", "🌸", "🏵️")), Layer.Sparkles(listOf(gold, orange)), Layer.Corners(listOf("🛶")))),
        Theme(id = "pongal", name = "Pongal · Sankranti", emoji = "🪁", greeting = "Happy Pongal", months = listOf(1), keywords = listOf("pongal", "sankranti", "makar sankranti", "uttarayan", "lohri", "bihu", "kite festival", "पतंग", "पोंगल", "மகர", "பொங்கல்", "ઉત્તરાયણ"), palette = listOf(orange, gold, leaf), layers = listOf(Layer.Fly(listOf("🪁", "🪁")), Layer.Sparkles(listOf(gold, orange)), Layer.Corners(listOf("🌾", "☀️")))),
        Theme(id = "baisakhi", name = "Baisakhi", emoji = "🌾", greeting = "Happy Baisakhi", months = listOf(4), keywords = listOf("baisakhi", "vaisakhi", "ਵਿਸਾਖੀ", "बैसाखी"), palette = listOf(orange, gold, leaf), layers = listOf(Layer.Fall(listOf("🌾")), Layer.Confetti(listOf(orange, gold, leaf)), Layer.Sparkles(listOf(gold)))),
        Theme(id = "gurpurab", name = "Gurpurab", emoji = "🪔", greeting = "Happy Gurpurab", months = listOf(11), keywords = listOf("gurpurab", "guru nanak jayanti", "prakash purab", "ਗੁਰਪੁਰਬ"), palette = listOf(gold, orange), layers = listOf(Layer.Glow(orange), Layer.Bokeh(listOf(gold, orange)), Layer.Sparkles(listOf(gold, orange)), Layer.Embers(0xFFB74D), Layer.Diyas), look = "diwali", light = "glow"),
        Theme(id = "eid", name = "Eid", emoji = "🌙", greeting = "Eid Mubarak", months = listOf(3, 4, 5, 6), keywords = listOf("eid", "eid mubarak", "eid al fitr", "eid ul fitr", "eid al adha", "eid ul adha", "bakrid", "bakra eid", "عيد", "عيد مبارك", "bayram", "hari raya", "lebaran", "عید"), palette = listOf(gold, white, 0x00897B), layers = listOf(Layer.Glow(0x00695C), Layer.Stars, Layer.Bokeh(listOf(gold, white)), Layer.Sparkles(listOf(gold, white)), Layer.Corners(listOf("🌙", "⭐"))), look = "lunar", light = "glow"),
        Theme(id = "ramadan", name = "Ramadan", emoji = "🕌", greeting = "Ramadan Kareem", months = listOf(2, 3), keywords = listOf("ramadan", "ramzan", "ramazan", "رمضان", "iftar", "ramadan kareem", "ramadan mubarak", "suhoor"), palette = listOf(gold, 0x3949AB), layers = listOf(Layer.Glow(0x283593), Layer.Stars, Layer.Bokeh(listOf(gold)), Layer.Sparkles(listOf(gold)), Layer.Corners(listOf("🌙", "🕌"))), look = "frost", light = "glow"),
        Theme(id = "lunarnewyear", name = "Lunar New Year", emoji = "🧧", greeting = "Happy Lunar New Year", months = listOf(1, 2), keywords = listOf("lunar new year", "chinese new year", "spring festival", "春节", "春節", "新年快乐", "新年快樂", "过年", "tet", "tết", "seollal", "설날", "cny", "gong xi fa cai", "kung hei fat choi"), palette = listOf(red, gold), layers = listOf(Layer.Bokeh(listOf(red, gold)), Layer.Rise(listOf("🏮")), Layer.Fireworks(listOf(red, gold)), Layer.Confetti(listOf(red, gold)), Layer.Corners(listOf("🧧", "🐉"))), look = "lunar", light = "glow"),
        Theme(id = "midautumn", name = "Mid-Autumn Festival", emoji = "🥮", greeting = "Happy Mid-Autumn Festival", months = listOf(9, 10), keywords = listOf("mid autumn", "mid-autumn", "moon festival", "mooncake", "中秋", "中秋节", "中秋節", "trung thu"), palette = listOf(gold, orange), layers = listOf(Layer.Glow(gold), Layer.Stars, Layer.Bokeh(listOf(gold, orange)), Layer.Rise(listOf("🏮")), Layer.Corners(listOf("🥮", "🌕"))), look = "harvest", light = "glow"),
        Theme(id = "chuseok", name = "Chuseok", emoji = "🌕", greeting = "Happy Chuseok", months = listOf(9, 10), keywords = listOf("chuseok", "추석", "hangawi", "한가위"), palette = listOf(gold, orange), layers = listOf(Layer.Stars, Layer.Fall(listOf("🍂")), Layer.Corners(listOf("🌕")))),
        Theme(id = "hanami", name = "Cherry blossom", emoji = "🌸", greeting = "Spring is here", months = listOf(3, 4), keywords = listOf("hanami", "sakura", "cherry blossom", "花見", "桜", "spring"), palette = listOf(pink, 0xF8BBD0), layers = listOf(Layer.Glow(0xF48FB1), Layer.Bokeh(listOf(0xF8BBD0, white)), Layer.Fall(listOf("🌸", "🌸", "💮"))), look = "spring", light = "glow"),
        Theme(id = "nowruz", name = "Nowruz", emoji = "🌷", greeting = "Happy Nowruz", months = listOf(3), keywords = listOf("nowruz", "norooz", "navroz", "nauryz", "persian new year", "نوروز"), palette = listOf(leaf, gold), layers = listOf(Layer.Fall(listOf("🌸", "🌷")), Layer.Sparkles(listOf(leaf, gold)), Layer.Corners(listOf("🌱")))),
        Theme(id = "songkran", name = "Songkran", emoji = "💦", greeting = "Happy Songkran", months = listOf(4), keywords = listOf("songkran", "thai new year", "water festival", "สงกรานต์", "thingyan"), palette = listOf(teal, blue), layers = listOf(Layer.Bubbles, Layer.Fall(listOf("💦")), Layer.Sparkles(listOf(teal, blue)))),
        Theme(id = "loikrathong", name = "Loi Krathong", emoji = "🪷", greeting = "Happy Loi Krathong", months = listOf(11), keywords = listOf("loi krathong", "yi peng", "ลอยกระทง", "lantern festival"), palette = listOf(gold, orange), layers = listOf(Layer.Glow(orange), Layer.Stars, Layer.Bokeh(listOf(gold, orange)), Layer.Rise(listOf("🏮")), Layer.Embers(gold), Layer.Corners(listOf("🪷"))), look = "diwali", light = "glow"),
        Theme(id = "vesak", name = "Vesak", emoji = "🪷", greeting = "Happy Vesak", months = listOf(5), keywords = listOf("vesak", "wesak", "buddha purnima", "buddha day", "buddha jayanti"), palette = listOf(gold, pink), layers = listOf(Layer.Glow(gold), Layer.Rise(listOf("🏮")), Layer.Fall(listOf("🪷")))),
        Theme(id = "roshhashanah", name = "Rosh Hashanah", emoji = "🍎", greeting = "Shana Tova", months = listOf(9, 10), keywords = listOf("rosh hashanah", "rosh hashana", "jewish new year", "shana tova", "ראש השנה"), palette = listOf(gold, red), layers = listOf(Layer.Glow(gold), Layer.Sparkles(listOf(gold, silver)), Layer.Corners(listOf("🍎", "🍯")))),
        Theme(id = "passover", name = "Passover", emoji = "🍷", greeting = "Chag Pesach Sameach", months = listOf(3, 4), keywords = listOf("passover", "pesach", "פסח", "seder"), palette = listOf(blue, silver, gold), layers = listOf(Layer.Sparkles(listOf(blue, silver, gold)), Layer.Corners(listOf("🍷", "✡️")))),
        Theme(id = "easter", name = "Easter", emoji = "🐣", greeting = "Happy Easter", months = listOf(3, 4), keywords = listOf("easter", "pascua", "paques", "ostern", "pasqua", "pascoa", "pasen", "resurrection"), palette = pastels, layers = listOf(Layer.Bokeh(pastels), Layer.Fall(listOf("🌸", "🌼")), Layer.Confetti(pastels), Layer.Corners(listOf("🐣", "🥚", "🐰", "🌷"))), look = "spring", light = "glow"),
        Theme(id = "valentines", name = "Valentine's Day", emoji = "❤️", greeting = "Happy Valentine's Day", months = listOf(2), keywords = listOf("valentine", "valentines", "san valentin", "saint valentin", "情人节", "발렌타인", "be mine", "i love you"), palette = listOf(pink, red), layers = listOf(Layer.Bokeh(listOf(pink, red, 0xF8BBD0)), Layer.Rise(listOf("❤️", "💕", "💖")), Layer.Sparkles(listOf(pink, red))), look = "romance", light = "leak"),
        Theme(id = "stpatricks", name = "St Patrick's Day", emoji = "☘️", greeting = "Happy St. Patrick's Day", months = listOf(3), keywords = listOf("st patrick", "st patricks", "saint patrick", "paddys day", "shamrock", "irish", "lá fhéile pádraig"), palette = listOf(green, gold), layers = listOf(Layer.Fall(listOf("☘️", "🍀")), Layer.Confetti(listOf(green, gold, 0x81C784)), Layer.Corners(listOf("🍀")))),
        Theme(id = "carnival", name = "Carnival", emoji = "🎭", greeting = "Happy Carnival", months = listOf(2, 3), keywords = listOf("carnival", "carnaval", "mardi gras", "fasching", "karneval", "fat tuesday"), palette = listOf(purple, leaf, gold), layers = listOf(Layer.Confetti(listOf(purple, leaf, gold)), Layer.Sparkles(listOf(gold, purple)), Layer.Corners(listOf("🎭", "🎉")))),
        Theme(id = "halloween", name = "Halloween", emoji = "🎃", greeting = "Happy Halloween", months = listOf(10), keywords = listOf("halloween", "spooky", "trick or treat", "samhain", "all hallows"), palette = listOf(orange, purple), layers = listOf(Layer.Glow(0xFF6F00), Layer.Stars, Layer.Bokeh(listOf(orange, purple)), Layer.Fly(listOf("🦇", "🦇")), Layer.Corners(listOf("🎃", "👻", "🕸️"))), look = "spooky", light = "vignette"),
        Theme(id = "dayofthedead", name = "Day of the Dead", emoji = "💀", greeting = "Feliz Día de Muertos", months = listOf(10, 11), keywords = listOf("dia de muertos", "dia de los muertos", "day of the dead", "calavera", "ofrenda"), palette = listOf(pink, purple, orange, teal), layers = listOf(Layer.Bokeh(listOf(orange, pink, gold)), Layer.Fall(listOf("🌼")), Layer.Confetti(listOf(pink, purple, orange, teal, gold)), Layer.Embers(gold), Layer.Corners(listOf("💀", "🕯️"))), look = "festive", light = "glow"),
        Theme(id = "thanksgiving", name = "Thanksgiving", emoji = "🦃", greeting = "Happy Thanksgiving", months = listOf(10, 11), keywords = listOf("thanksgiving", "turkey day", "friendsgiving", "action de grace", "grateful", "gratitude"), palette = listOf(orange, 0x8D6E63, gold), layers = listOf(Layer.Rays(0xFFB74D), Layer.Bokeh(listOf(orange, gold)), Layer.Fall(listOf("🍂", "🍁", "🍂")), Layer.Embers(0xFFCC80), Layer.Corners(listOf("🦃", "🥧", "🌽"))), look = "harvest", light = "sun"),
        Theme(id = "july4", name = "4th of July", emoji = "🇺🇸", greeting = "Happy 4th of July", months = listOf(7), keywords = listOf("4th of july", "fourth of july", "july 4", "independence day usa", "usa", "america"), palette = listOf(red, white, blue), layers = listOf(Layer.Stars, Layer.Bokeh(listOf(red, white, blue)), Layer.Fireworks(listOf(red, white, blue)), Layer.Confetti(listOf(red, white, blue))), look = "festive", light = "glow"),
        Theme(id = "india", name = "Independence · Republic Day", emoji = "🇮🇳", greeting = "Happy Independence Day", months = listOf(8, 1), keywords = listOf("independence day india", "republic day", "15 august", "26 january", "स्वतंत्रता दिवस", "गणतंत्र दिवस", "jai hind", "tiranga"), palette = listOf(0xFF9933, white, 0x138808), layers = listOf(Layer.Bokeh(listOf(0xFF9933, white, 0x138808)), Layer.Fireworks(listOf(0xFF9933, white, 0x138808)), Layer.Confetti(listOf(0xFF9933, white, 0x138808)), Layer.Corners(listOf("🇮🇳"))), look = "festive", light = "glow"),
        Theme(id = "canada", name = "Canada Day", emoji = "🇨🇦", greeting = "Happy Canada Day", months = listOf(7), keywords = listOf("canada day", "fete du canada"), palette = listOf(red, white), layers = listOf(Layer.Fall(listOf("🍁")), Layer.Bokeh(listOf(red, white)), Layer.Fireworks(listOf(red, white))), look = "festive", light = "glow"),
        Theme(id = "oktoberfest", name = "Oktoberfest", emoji = "🍺", greeting = "Prost!", months = listOf(9, 10), keywords = listOf("oktoberfest", "wiesn", "beer festival"), palette = listOf(0x1565C0, white), layers = listOf(Layer.Bubbles, Layer.Confetti(listOf(0x1565C0, white)), Layer.Corners(listOf("🍺", "🥨")))),
        Theme(id = "pride", name = "Pride", emoji = "🏳️‍🌈", greeting = "Happy Pride", months = listOf(6), keywords = listOf("pride", "lgbt", "lgbtq", "rainbow"), palette = rainbow, layers = listOf(Layer.Confetti(rainbow), Layer.Sparkles(rainbow), Layer.Rise(listOf("🏳️‍🌈")))),
        Theme(id = "mothersday", name = "Mother's Day", emoji = "💐", greeting = "Happy Mother's Day", months = listOf(5), keywords = listOf("mothers day", "mother's day", "mom", "mum", "mama", "dia de la madre", "fete des meres", "muttertag", "festa della mamma"), palette = listOf(pink, 0xF8BBD0), layers = listOf(Layer.Bokeh(listOf(pink, 0xF8BBD0)), Layer.Fall(listOf("🌷", "🌸")), Layer.Sparkles(listOf(pink)), Layer.Corners(listOf("💐"))), look = "spring", light = "glow"),
        Theme(id = "fathersday", name = "Father's Day", emoji = "👔", greeting = "Happy Father's Day", months = listOf(6), keywords = listOf("fathers day", "father's day", "dad", "papa", "dia del padre", "fete des peres", "vatertag"), palette = listOf(blue, teal, gold), layers = listOf(Layer.Confetti(listOf(blue, teal, gold)), Layer.Sparkles(listOf(gold)), Layer.Corners(listOf("👔", "🏆")))),
        Theme(id = "birthday", name = "Birthday", emoji = "🎂", greeting = "Happy Birthday", months = listOf(), keywords = listOf("birthday", "bday", "b-day", "cumpleanos", "feliz cumpleanos", "anniversaire", "geburtstag", "compleanno", "aniversario", "生日", "誕生日", "생일", "जन्मदिन", "happy bday"), palette = rainbow, layers = listOf(Layer.Bokeh(pastels), Layer.Rise(listOf("🎈", "🎈", "🎈")), Layer.Confetti(rainbow), Layer.Sparkles(listOf(gold, white)), Layer.Corners(listOf("🎂", "🎁"))), look = "festive", light = "glow"),
        Theme(id = "wedding", name = "Wedding", emoji = "💍", greeting = "Just Married", months = listOf(), keywords = listOf("wedding", "married", "marriage", "shaadi", "शादी", "boda", "mariage", "hochzeit", "matrimonio", "casamento", "结婚", "engagement", "engaged", "nikah"), palette = listOf(gold, white), layers = listOf(Layer.Bokeh(listOf(gold, 0xFFF3D6, 0xF8BBD0)), Layer.Fall(listOf("🌸", "🤍")), Layer.Sparkles(listOf(gold, white)), Layer.Corners(listOf("💍"))), look = "romance", light = "glow"),
        Theme(id = "anniversary", name = "Anniversary", emoji = "💞", greeting = "Happy Anniversary", months = listOf(), keywords = listOf("anniversary", "years together"), palette = listOf(gold, pink), layers = listOf(Layer.Bokeh(listOf(gold, pink)), Layer.Rise(listOf("💞", "❤️")), Layer.Sparkles(listOf(gold, pink))), look = "romance", light = "glow"),
        Theme(id = "graduation", name = "Graduation", emoji = "🎓", greeting = "Congratulations, Graduate!", months = listOf(5, 6), keywords = listOf("graduation", "graduate", "grad", "convocation", "commencement", "class of"), palette = listOf(gold, 0x1A237E, white), layers = listOf(Layer.Confetti(listOf(gold, 0x1A237E, white)), Layer.Rise(listOf("🎓")), Layer.Corners(listOf("🎓", "📜")))),
        Theme(id = "baby", name = "New baby", emoji = "🍼", greeting = "Welcome, little one!", months = listOf(), keywords = listOf("baby", "baby shower", "newborn", "gender reveal", "its a boy", "it's a boy", "its a girl", "it's a girl", "welcome baby", "godh bharai"), palette = pastels, layers = listOf(Layer.Bubbles, Layer.Rise(listOf("🎈")), Layer.Confetti(pastels), Layer.Corners(listOf("🍼", "🧸")))),
        Theme(id = "retirement", name = "Retirement", emoji = "🏖️", greeting = "Happy Retirement", months = listOf(), keywords = listOf("retirement", "retiring", "retired"), palette = listOf(gold, teal), layers = listOf(Layer.Confetti(listOf(gold, teal)), Layer.Rise(listOf("🎈")), Layer.Corners(listOf("🏖️", "🎉")))),
        Theme(id = "congrats", name = "Congratulations", emoji = "🎉", greeting = "Congratulations!", months = listOf(), keywords = listOf("congrats", "congratulations", "well done", "promotion", "new job", "achievement", "winner", "champion", "celebration", "party", "felicidades", "felicitations", "glückwunsch", "badhai", "बधाई"), palette = rainbow, layers = listOf(Layer.Bokeh(listOf(gold, white)), Layer.Fireworks(rainbow), Layer.Confetti(rainbow), Layer.Corners(listOf("🎉", "🏆"))), look = "festive", light = "glow"),
        Theme(id = "holidays", name = "Happy Holidays", emoji = "❄️", greeting = "Happy Holidays", months = listOf(12, 1), keywords = listOf("holidays", "happy holidays", "holiday season", "seasons greetings", "season's greetings", "winter", "snow"), palette = listOf(white, silver, 0x90CAF9), layers = listOf(Layer.Glow(0x90CAF9), Layer.Bokeh(listOf(white, silver, 0x90CAF9, gold)), Layer.Snow, Layer.Fall(listOf("❄️")), Layer.Sparkles(listOf(white, silver, 0x90CAF9))), look = "frost", light = "glow"),
        Theme(id = "autumn", name = "Autumn", emoji = "🍁", greeting = "Hello, Autumn", months = listOf(9, 10, 11), keywords = listOf("autumn", "fall season", "fall leaves"), palette = listOf(orange, 0x8D6E63), layers = listOf(Layer.Rays(0xFFB74D), Layer.Bokeh(listOf(orange, 0xFFCC80)), Layer.Fall(listOf("🍁", "🍂"))), look = "harvest", light = "sun"),
        Theme(id = "summer", name = "Summer", emoji = "☀️", greeting = "Hello, Summer", months = listOf(6, 7, 8), keywords = listOf("summer", "beach", "vacation", "summer holiday"), palette = listOf(gold, teal), layers = listOf(Layer.Bubbles, Layer.Sparkles(listOf(gold, teal)), Layer.Corners(listOf("☀️", "🌴", "🏖️")))),
    )

    fun theme(id: String): Theme? = themes.firstOrNull { it.id == id }

    /** Festivals that fall this month or next come first; "any day" ones (birthday, wedding…) after them. */
    fun ordered(month: Int = LocalDate.now().monthValue): List<Theme> {
        fun soon(t: Theme) = if (t.months.isEmpty()) 6 else t.months.minOf { (it - month + 12) % 12 }
        return themes.withIndex().sortedWith(compareBy({ soon(it.value) }, { it.index })).map { it.value }
    }

    fun comingUp(month: Int = LocalDate.now().monthValue): List<Theme> =
        ordered(month).filter { t -> t.months.any { (it - month + 12) % 12 <= 1 } }

    /** Lower-case, accents and full-width forms folded, curly apostrophes straight. */
    fun fold(s: String): String {
        val n = Normalizer.normalize(s, Normalizer.Form.NFKD).replace(Regex("\\p{Mn}+"), "")
        return n.lowercase().replace('\u2019', '\'')
    }

    /** For comparing what's typed with names: folded, apostrophes gone, punctuation as single spaces. */
    fun norm(s: String): String = fold(s).replace("'", "").replace(Regex("[^\\p{L}\\p{M}\\p{N}]+"), " ").trim()

    /** The listed celebration someone means by what they typed, in any of the languages we know; null if none. */
    fun match(text: String): Theme? {
        val t = " " + norm(text) + " "
        var best: Theme? = null; var bestLen = 0
        for (theme in themes) for (k in theme.keywords + listOf(theme.name, theme.id)) {
            val key = norm(k)
            if (key.isEmpty()) continue
            // Whole words for Latin words ("eid" is not inside "seidel"); any position for scripts without spaces.
            val latin = key.all { it.code < 128 }
            val hit = if (latin) t.contains(" $key ") || t.contains(" ${key}s ") else t.contains(key)
            if (hit && key.length > bestLen) { best = theme; bestLen = key.length }
        }
        return best
    }

    /** The emoji in a piece of text, one per picture (flags, skin tones and joined emoji kept whole). */
    fun emoji(text: String): List<String> {
        fun pictorial(cp: Int) = cp >= 0x1F000 && cp < 0xE0000 || cp in 0x2600..0x27BF || cp in 0x2B00..0x2BFF || cp in 0x2190..0x21FF || cp in 0x2300..0x23FF
        fun joins(cp: Int) = cp == 0xFE0F || cp == 0x20E3 || cp in 0x1F3FB..0x1F3FF || cp in 0xE0020..0xE007F
        val cps = text.codePoints().toArray()
        val out = ArrayList<String>()
        var i = 0
        while (i < cps.size) {
            val cp = cps[i]
            if (!pictorial(cp)) { i++; continue }
            val sb = StringBuilder().appendCodePoint(cp)
            var j = i + 1
            // A flag is two regional letters.
            if (cp in 0x1F1E6..0x1F1FF && j < cps.size && cps[j] in 0x1F1E6..0x1F1FF) { sb.appendCodePoint(cps[j]); j++ }
            while (j < cps.size) {
                when {
                    joins(cps[j]) -> { sb.appendCodePoint(cps[j]); j++ }
                    cps[j] == 0x200D && j + 1 < cps.size -> { sb.appendCodePoint(cps[j]).appendCodePoint(cps[j + 1]); j += 2 }
                    else -> break
                }
            }
            out += sb.toString(); i = j
        }
        return out
    }

    /** Words that suggest a picture when someone types a celebration we don't list. */
    val wordEmoji = mapOf(
        "dog" to "🐶", "puppy" to "🐶", "cat" to "🐱", "kitten" to "🐱", "football" to "⚽", "soccer" to "⚽", "cricket" to "🏏",
        "basketball" to "🏀", "baseball" to "⚾", "tennis" to "🎾", "golf" to "⛳", "music" to "🎵", "concert" to "🎵", "pizza" to "🍕",
        "coffee" to "☕", "travel" to "✈️", "trip" to "✈️", "beach" to "🏖️", "moon" to "🌙", "sun" to "☀️", "star" to "⭐",
        "flower" to "🌸", "rose" to "🌹", "cake" to "🎂", "love" to "❤️", "friend" to "🤝", "friends" to "🤝", "team" to "🙌",
        "game" to "🎮", "book" to "📚", "school" to "🏫", "house" to "🏡", "home" to "🏡", "housewarming" to "🏡", "car" to "🚗",
        "wine" to "🍷", "beer" to "🍺", "dance" to "💃", "farewell" to "👋", "goodbye" to "👋", "welcome" to "👋", "thank" to "🙏",
        "thanks" to "🙏", "prayer" to "🙏", "puja" to "🪔", "temple" to "🛕", "church" to "⛪", "mosque" to "🕌", "gift" to "🎁",
        "money" to "💰", "launch" to "🚀", "anniversary" to "💞", "kids" to "🧒", "teacher" to "🍎", "nurse" to "🩺", "doctor" to "🩺",
        "earth" to "🌍", "tree" to "🌳", "garden" to "🌷", "camp" to "🏕️", "fish" to "🐟", "horse" to "🐎", "rain" to "🌧️",
    )

    /** The iPhone's string hash (31·h + each Unicode scalar, wrapping at 32 bits, unsigned), so the same words pick the same colours. */
    fun hash(text: String): Long {
        var h = 7L
        var i = 0
        while (i < text.length) { val cp = text.codePointAt(i); h = (h * 31 + cp) and 0xFFFFFFFFL; i += Character.charCount(cp) }
        return h
    }

    /**
     * A celebration made from someone's own words when it isn't in the list: their emoji (or ones their words
     * suggest) rising and in the corners, confetti and sparkles in a palette chosen from the words.
     */
    fun custom(text: String): Theme {
        val words = fold(text).split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        val pics = emoji(text).toMutableList()
        for (w in words) wordEmoji[w]?.let { if (it !in pics) pics += it }
        val four = pics.take(4)
        val palettes = listOf(rainbow, listOf(gold, pink, white), listOf(teal, blue, white), listOf(orange, gold, red), listOf(purple, pink, gold), listOf(leaf, gold, teal))
        val palette = palettes[(hash(text) % palettes.size).toInt()]
        val layers = mutableListOf<Layer>(Layer.Sparkles(palette), Layer.Confetti(palette))
        if (four.isNotEmpty()) { layers += Layer.Rise(four); layers += Layer.Corners(four) }
        val greeting = text.trim()
        return Theme("custom", greeting.ifEmpty { "Celebration" }, four.firstOrNull() ?: "🎉", greeting.ifEmpty { "Let's celebrate!" },
            emptyList(), emptyList(), palette, layers, custom = true)
    }

    /** What someone typed, as a celebration: the listed one if we know it, otherwise one made from their words. */
    fun resolve(text: String): Theme {
        val t = match(text) ?: return custom(text)
        // Typed their own greeting with the festival in it ("Happy Diwali from the Shahs"): keep their words.
        val typed = text.trim()
        return if (typed.split(" ").filter { it.isNotEmpty() }.size > 2) t.copy(greeting = typed) else t
    }

    /** The theme a builder step's setting means: empty = the next one coming up. */
    fun forSetting(picked: String?, month: Int = LocalDate.now().monthValue): Theme {
        val p = picked.orEmpty().trim()
        if (p.isEmpty()) return comingUp(month).firstOrNull() ?: themes[0]
        return theme(p) ?: resolve(p)
    }

    /**
     * Where the words sit by default (their middle, 0…1 across and down): across the top unless a face is there,
     * then along the bottom. [faces] are boxes as (left, top, right, bottom), 0…1 with y down.
     */
    fun clearSpot(faces: List<FloatArray>): Pair<Float, Float> {
        val top = 0.5f to 0.16f; val bottom = 0.5f to 0.82f
        fun covers(y: Float) = faces.any { f -> f[1] < y + 0.12f && f[3] > y - 0.12f }
        if (!covers(top.second)) return top
        if (!covers(bottom.second)) return bottom
        return top
    }

    // Deterministic noise: the same particle always gets the same numbers (the iPhone's splitmix, bit for bit).
    fun r(i: Int, salt: Int): Float {
        var z = i.toLong() * 7919L + salt.toLong() * 104729L + 1L
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        z = z xor (z ushr 31)
        return (java.lang.Long.remainderUnsigned(z, 1_000_000L)).toFloat() / 1_000_000f
    }

    /** A looping 0…[span] position: start·span + speed·t, wrapping. */
    fun loop(start: Float, perSecond: Float, t: Double, span: Float = 1f): Float {
        val v = (start * span + perSecond * t.toFloat()) % span
        return if (v < 0) v + span else v
    }
}
