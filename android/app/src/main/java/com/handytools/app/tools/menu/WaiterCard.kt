package com.handytools.app.tools.menu

import com.handytools.app.tools.menu.MenuReader.Diet

/**
 * What to show the waiter (twin of iOS `WaiterCard`): the order in the menu's own words, and what you can't eat, in their
 * language. The sentences are written here, not translated on the way, so an allergy never depends on a translation. Pure.
 */
object WaiterCard {
    val languages = listOf("en", "es", "fr", "de", "it", "pt", "ja", "zh", "ko", "hi")
    class Words(val order: String, val cant: String, val ask: String, val thanks: String, val not: Map<Diet, String>)

    val words: Map<String, Words> = mapOf(
        "en" to Words("I would like to order:", "I can't eat:", "Is any of this in these dishes, in the sauce or in the frying oil? Please ask the kitchen.", "Thank you!",
            mapOf(Diet.VEGETARIAN to "meat, fish or seafood", Diet.VEGAN to "meat, fish, seafood, eggs, milk, butter, cheese or honey", Diet.NO_PORK to "pork, ham, bacon or lard", Diet.NO_BEEF to "beef", Diet.NO_SHELLFISH to "shellfish (shrimp, crab, lobster, clams, oysters)", Diet.NO_NUTS to "nuts or peanuts", Diet.GLUTEN_FREE to "gluten (wheat, barley, rye, bread, noodles, soy sauce)", Diet.DAIRY_FREE to "milk, butter, cheese or cream")),
        "es" to Words("Quisiera pedir:", "No puedo comer:", "¿Alguno de estos platos lo lleva, en la salsa o en el aceite de freír? Por favor, pregunte en la cocina.", "¡Gracias!",
            mapOf(Diet.VEGETARIAN to "carne, pescado ni marisco", Diet.VEGAN to "carne, pescado, marisco, huevo, leche, mantequilla, queso ni miel", Diet.NO_PORK to "cerdo, jamón, tocino ni manteca de cerdo", Diet.NO_BEEF to "carne de res (ternera, vaca)", Diet.NO_SHELLFISH to "mariscos (gambas, cangrejo, langosta, almejas, ostras)", Diet.NO_NUTS to "frutos secos ni cacahuetes (maní)", Diet.GLUTEN_FREE to "gluten (trigo, cebada, centeno, pan, pasta, salsa de soja)", Diet.DAIRY_FREE to "leche, mantequilla, queso ni nata (crema)")),
        "fr" to Words("Je voudrais commander :", "Je ne peux pas manger :", "Y en a-t-il dans ces plats, dans la sauce ou dans l'huile de friture ? Merci de demander en cuisine.", "Merci !",
            mapOf(Diet.VEGETARIAN to "de viande, de poisson ni de fruits de mer", Diet.VEGAN to "de viande, de poisson, de fruits de mer, d'œufs, de lait, de beurre, de fromage ni de miel", Diet.NO_PORK to "de porc, de jambon, de lard ni de saindoux", Diet.NO_BEEF to "de bœuf", Diet.NO_SHELLFISH to "de crustacés ni de coquillages (crevettes, crabe, homard, palourdes, huîtres)", Diet.NO_NUTS to "de fruits à coque ni de cacahuètes", Diet.GLUTEN_FREE to "de gluten (blé, orge, seigle, pain, pâtes, sauce soja)", Diet.DAIRY_FREE to "de lait, de beurre, de fromage ni de crème")),
        "de" to Words("Ich möchte gern bestellen:", "Ich darf nicht essen:", "Ist davon etwas in diesen Gerichten, in der Soße oder im Frittieröl? Bitte fragen Sie in der Küche nach.", "Vielen Dank!",
            mapOf(Diet.VEGETARIAN to "Fleisch, Fisch oder Meeresfrüchte", Diet.VEGAN to "Fleisch, Fisch, Meeresfrüchte, Eier, Milch, Butter, Käse oder Honig", Diet.NO_PORK to "Schweinefleisch, Schinken, Speck oder Schmalz", Diet.NO_BEEF to "Rindfleisch", Diet.NO_SHELLFISH to "Krebs- und Weichtiere (Garnelen, Krabben, Hummer, Muscheln, Austern)", Diet.NO_NUTS to "Nüsse oder Erdnüsse", Diet.GLUTEN_FREE to "Gluten (Weizen, Gerste, Roggen, Brot, Nudeln, Sojasoße)", Diet.DAIRY_FREE to "Milch, Butter, Käse oder Sahne")),
        "it" to Words("Vorrei ordinare:", "Non posso mangiare:", "C'è qualcosa di questo in questi piatti, nella salsa o nell'olio per friggere? Per favore, chieda in cucina.", "Grazie!",
            mapOf(Diet.VEGETARIAN to "carne, pesce o frutti di mare", Diet.VEGAN to "carne, pesce, frutti di mare, uova, latte, burro, formaggio o miele", Diet.NO_PORK to "maiale, prosciutto, pancetta o strutto", Diet.NO_BEEF to "manzo", Diet.NO_SHELLFISH to "crostacei e molluschi (gamberi, granchio, aragosta, vongole, ostriche)", Diet.NO_NUTS to "frutta a guscio o arachidi", Diet.GLUTEN_FREE to "glutine (grano, orzo, segale, pane, pasta, salsa di soia)", Diet.DAIRY_FREE to "latte, burro, formaggio o panna")),
        "pt" to Words("Gostaria de pedir:", "Não posso comer:", "Algum destes pratos tem isso, no molho ou no óleo de fritura? Por favor, pergunte na cozinha.", "Obrigado!",
            mapOf(Diet.VEGETARIAN to "carne, peixe nem frutos do mar", Diet.VEGAN to "carne, peixe, frutos do mar, ovos, leite, manteiga, queijo nem mel", Diet.NO_PORK to "carne de porco, presunto, bacon nem banha", Diet.NO_BEEF to "carne bovina", Diet.NO_SHELLFISH to "crustáceos e moluscos (camarão, caranguejo, lagosta, mexilhão, ostras)", Diet.NO_NUTS to "castanhas, nozes nem amendoim", Diet.GLUTEN_FREE to "glúten (trigo, cevada, centeio, pão, massa, molho de soja)", Diet.DAIRY_FREE to "leite, manteiga, queijo nem creme de leite")),
        "ja" to Words("注文をお願いします：", "食べられないもの：", "これらの料理、ソース、揚げ油に入っていますか？厨房に確認をお願いします。", "ありがとうございます。",
            mapOf(Diet.VEGETARIAN to "肉、魚、魚介類（だしも含む）", Diet.VEGAN to "肉、魚、魚介類（だしも含む）、卵、牛乳、バター、チーズ、はちみつ", Diet.NO_PORK to "豚肉、ハム、ベーコン、ラード", Diet.NO_BEEF to "牛肉", Diet.NO_SHELLFISH to "甲殻類・貝類（えび、かに、ロブスター、あさり、かき）", Diet.NO_NUTS to "ナッツ類、ピーナッツ", Diet.GLUTEN_FREE to "グルテン（小麦、大麦、ライ麦、パン、麺、しょうゆ）", Diet.DAIRY_FREE to "牛乳、バター、チーズ、クリーム")),
        "zh" to Words("我想点：", "我不能吃：", "这些菜、酱汁或炸油里有这些东西吗？麻烦问一下厨房。", "谢谢！",
            mapOf(Diet.VEGETARIAN to "肉、鱼、海鲜（包括肉汤）", Diet.VEGAN to "肉、鱼、海鲜（包括肉汤）、鸡蛋、牛奶、黄油、奶酪、蜂蜜", Diet.NO_PORK to "猪肉、火腿、培根、猪油", Diet.NO_BEEF to "牛肉", Diet.NO_SHELLFISH to "甲壳类和贝类（虾、蟹、龙虾、蛤蜊、生蚝）", Diet.NO_NUTS to "坚果、花生", Diet.GLUTEN_FREE to "麸质（小麦、大麦、黑麦、面包、面条、酱油）", Diet.DAIRY_FREE to "牛奶、黄油、奶酪、奶油")),
        "ko" to Words("주문할게요:", "제가 못 먹는 것:", "이 음식이나 소스, 튀김 기름에 이 재료가 들어 있나요? 주방에 확인 부탁드립니다.", "감사합니다!",
            mapOf(Diet.VEGETARIAN to "고기, 생선, 해산물(육수 포함)", Diet.VEGAN to "고기, 생선, 해산물(육수 포함), 달걀, 우유, 버터, 치즈, 꿀", Diet.NO_PORK to "돼지고기, 햄, 베이컨, 돼지기름", Diet.NO_BEEF to "소고기", Diet.NO_SHELLFISH to "갑각류와 조개류(새우, 게, 랍스터, 조개, 굴)", Diet.NO_NUTS to "견과류, 땅콩", Diet.GLUTEN_FREE to "글루텐(밀, 보리, 호밀, 빵, 면, 간장)", Diet.DAIRY_FREE to "우유, 버터, 치즈, 크림")),
        "hi" to Words("मुझे यह चाहिए:", "मैं यह नहीं खा सकता/सकती:", "क्या इन व्यंजनों, चटनी या तलने के तेल में इनमें से कुछ है? कृपया रसोई में पूछें।", "धन्यवाद!",
            mapOf(Diet.VEGETARIAN to "मांस, मछली, समुद्री भोजन", Diet.VEGAN to "मांस, मछली, समुद्री भोजन, अंडा, दूध, घी, मक्खन, पनीर, शहद", Diet.NO_PORK to "सूअर का मांस, हैम, बेकन, चर्बी", Diet.NO_BEEF to "गाय का मांस (बीफ़)", Diet.NO_SHELLFISH to "झींगा, केकड़ा, लॉबस्टर, सीप", Diet.NO_NUTS to "मेवे, मूँगफली", Diet.GLUTEN_FREE to "ग्लूटेन (गेहूँ, जौ, राई, रोटी, नूडल्स, सोया सॉस)", Diet.DAIRY_FREE to "दूध, मक्खन, पनीर, क्रीम, घी")),
    )

    /** A language code the phone found for the menu, when a card can be written in it; else English. */
    fun language(code: String?): String { val c = code?.substringBefore('-')?.lowercase() ?: "en"; return if (c in languages) c else "en" }

    fun text(order: List<Pair<String, Int>>, diets: Set<Diet>, extra: String = "", language: String): String {
        val w = words[language] ?: words.getValue("en"); val out = ArrayList<String>()
        if (order.isNotEmpty()) out += w.order + "\n" + order.joinToString("\n") { "${it.second} × ${it.first}" }
        val more = extra.trim()
        // "No meat" says the pork and the beef too; vegan says all of it.
        var d = diets
        if (Diet.VEGAN in d) d = d - setOf(Diet.VEGETARIAN, Diet.NO_PORK, Diet.NO_BEEF, Diet.NO_SHELLFISH, Diet.DAIRY_FREE)
        if (Diet.VEGETARIAN in d) d = d - setOf(Diet.NO_PORK, Diet.NO_BEEF, Diet.NO_SHELLFISH)
        val cant = Diet.values().filter { it in d }.mapNotNull { w.not[it] } + (if (more.isEmpty()) emptyList() else listOf(more))
        if (cant.isNotEmpty()) { out += w.cant + "\n" + cant.joinToString("\n") { "• $it" }; out += w.ask }
        return (out + w.thanks).joinToString("\n\n")
    }
}
