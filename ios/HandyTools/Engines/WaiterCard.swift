import Foundation

/// What to show the waiter: the order in the menu's own words, and what you can't eat, in their language. The sentences are written here, not
/// translated on the way, so an allergy never depends on a translation. Pure.
enum WaiterCard {
    static let languages = ["en", "es", "fr", "de", "it", "pt", "ja", "zh", "ko", "hi"]
    struct Words { let order, cant, ask, thanks: String; let not: [MenuReader.Diet: String] }

    static let words: [String: Words] = [
        "en": Words(order: "I would like to order:", cant: "I can't eat:", ask: "Is any of this in these dishes, in the sauce or in the frying oil? Please ask the kitchen.", thanks: "Thank you!",
                    not: [.vegetarian: "meat, fish or seafood", .vegan: "meat, fish, seafood, eggs, milk, butter, cheese or honey", .noPork: "pork, ham, bacon or lard", .noBeef: "beef", .noShellfish: "shellfish (shrimp, crab, lobster, clams, oysters)", .noNuts: "nuts or peanuts", .glutenFree: "gluten (wheat, barley, rye, bread, noodles, soy sauce)", .dairyFree: "milk, butter, cheese or cream"]),
        "es": Words(order: "Quisiera pedir:", cant: "No puedo comer:", ask: "¿Alguno de estos platos lo lleva, en la salsa o en el aceite de freír? Por favor, pregunte en la cocina.", thanks: "¡Gracias!",
                    not: [.vegetarian: "carne, pescado ni marisco", .vegan: "carne, pescado, marisco, huevo, leche, mantequilla, queso ni miel", .noPork: "cerdo, jamón, tocino ni manteca de cerdo", .noBeef: "carne de res (ternera, vaca)", .noShellfish: "mariscos (gambas, cangrejo, langosta, almejas, ostras)", .noNuts: "frutos secos ni cacahuetes (maní)", .glutenFree: "gluten (trigo, cebada, centeno, pan, pasta, salsa de soja)", .dairyFree: "leche, mantequilla, queso ni nata (crema)"]),
        "fr": Words(order: "Je voudrais commander :", cant: "Je ne peux pas manger :", ask: "Y en a-t-il dans ces plats, dans la sauce ou dans l'huile de friture ? Merci de demander en cuisine.", thanks: "Merci !",
                    not: [.vegetarian: "de viande, de poisson ni de fruits de mer", .vegan: "de viande, de poisson, de fruits de mer, d'œufs, de lait, de beurre, de fromage ni de miel", .noPork: "de porc, de jambon, de lard ni de saindoux", .noBeef: "de bœuf", .noShellfish: "de crustacés ni de coquillages (crevettes, crabe, homard, palourdes, huîtres)", .noNuts: "de fruits à coque ni de cacahuètes", .glutenFree: "de gluten (blé, orge, seigle, pain, pâtes, sauce soja)", .dairyFree: "de lait, de beurre, de fromage ni de crème"]),
        "de": Words(order: "Ich möchte gern bestellen:", cant: "Ich darf nicht essen:", ask: "Ist davon etwas in diesen Gerichten, in der Soße oder im Frittieröl? Bitte fragen Sie in der Küche nach.", thanks: "Vielen Dank!",
                    not: [.vegetarian: "Fleisch, Fisch oder Meeresfrüchte", .vegan: "Fleisch, Fisch, Meeresfrüchte, Eier, Milch, Butter, Käse oder Honig", .noPork: "Schweinefleisch, Schinken, Speck oder Schmalz", .noBeef: "Rindfleisch", .noShellfish: "Krebs- und Weichtiere (Garnelen, Krabben, Hummer, Muscheln, Austern)", .noNuts: "Nüsse oder Erdnüsse", .glutenFree: "Gluten (Weizen, Gerste, Roggen, Brot, Nudeln, Sojasoße)", .dairyFree: "Milch, Butter, Käse oder Sahne"]),
        "it": Words(order: "Vorrei ordinare:", cant: "Non posso mangiare:", ask: "C'è qualcosa di questo in questi piatti, nella salsa o nell'olio per friggere? Per favore, chieda in cucina.", thanks: "Grazie!",
                    not: [.vegetarian: "carne, pesce o frutti di mare", .vegan: "carne, pesce, frutti di mare, uova, latte, burro, formaggio o miele", .noPork: "maiale, prosciutto, pancetta o strutto", .noBeef: "manzo", .noShellfish: "crostacei e molluschi (gamberi, granchio, aragosta, vongole, ostriche)", .noNuts: "frutta a guscio o arachidi", .glutenFree: "glutine (grano, orzo, segale, pane, pasta, salsa di soia)", .dairyFree: "latte, burro, formaggio o panna"]),
        "pt": Words(order: "Gostaria de pedir:", cant: "Não posso comer:", ask: "Algum destes pratos tem isso, no molho ou no óleo de fritura? Por favor, pergunte na cozinha.", thanks: "Obrigado!",
                    not: [.vegetarian: "carne, peixe nem frutos do mar", .vegan: "carne, peixe, frutos do mar, ovos, leite, manteiga, queijo nem mel", .noPork: "carne de porco, presunto, bacon nem banha", .noBeef: "carne bovina", .noShellfish: "crustáceos e moluscos (camarão, caranguejo, lagosta, mexilhão, ostras)", .noNuts: "castanhas, nozes nem amendoim", .glutenFree: "glúten (trigo, cevada, centeio, pão, massa, molho de soja)", .dairyFree: "leite, manteiga, queijo nem creme de leite"]),
        "ja": Words(order: "注文をお願いします：", cant: "食べられないもの：", ask: "これらの料理、ソース、揚げ油に入っていますか？厨房に確認をお願いします。", thanks: "ありがとうございます。",
                    not: [.vegetarian: "肉、魚、魚介類（だしも含む）", .vegan: "肉、魚、魚介類（だしも含む）、卵、牛乳、バター、チーズ、はちみつ", .noPork: "豚肉、ハム、ベーコン、ラード", .noBeef: "牛肉", .noShellfish: "甲殻類・貝類（えび、かに、ロブスター、あさり、かき）", .noNuts: "ナッツ類、ピーナッツ", .glutenFree: "グルテン（小麦、大麦、ライ麦、パン、麺、しょうゆ）", .dairyFree: "牛乳、バター、チーズ、クリーム"]),
        "zh": Words(order: "我想点：", cant: "我不能吃：", ask: "这些菜、酱汁或炸油里有这些东西吗？麻烦问一下厨房。", thanks: "谢谢！",
                    not: [.vegetarian: "肉、鱼、海鲜（包括肉汤）", .vegan: "肉、鱼、海鲜（包括肉汤）、鸡蛋、牛奶、黄油、奶酪、蜂蜜", .noPork: "猪肉、火腿、培根、猪油", .noBeef: "牛肉", .noShellfish: "甲壳类和贝类（虾、蟹、龙虾、蛤蜊、生蚝）", .noNuts: "坚果、花生", .glutenFree: "麸质（小麦、大麦、黑麦、面包、面条、酱油）", .dairyFree: "牛奶、黄油、奶酪、奶油"]),
        "ko": Words(order: "주문할게요:", cant: "제가 못 먹는 것:", ask: "이 음식이나 소스, 튀김 기름에 이 재료가 들어 있나요? 주방에 확인 부탁드립니다.", thanks: "감사합니다!",
                    not: [.vegetarian: "고기, 생선, 해산물(육수 포함)", .vegan: "고기, 생선, 해산물(육수 포함), 달걀, 우유, 버터, 치즈, 꿀", .noPork: "돼지고기, 햄, 베이컨, 돼지기름", .noBeef: "소고기", .noShellfish: "갑각류와 조개류(새우, 게, 랍스터, 조개, 굴)", .noNuts: "견과류, 땅콩", .glutenFree: "글루텐(밀, 보리, 호밀, 빵, 면, 간장)", .dairyFree: "우유, 버터, 치즈, 크림"]),
        "hi": Words(order: "मुझे यह चाहिए:", cant: "मैं यह नहीं खा सकता/सकती:", ask: "क्या इन व्यंजनों, चटनी या तलने के तेल में इनमें से कुछ है? कृपया रसोई में पूछें।", thanks: "धन्यवाद!",
                    not: [.vegetarian: "मांस, मछली, समुद्री भोजन", .vegan: "मांस, मछली, समुद्री भोजन, अंडा, दूध, घी, मक्खन, पनीर, शहद", .noPork: "सूअर का मांस, हैम, बेकन, चर्बी", .noBeef: "गाय का मांस (बीफ़)", .noShellfish: "झींगा, केकड़ा, लॉबस्टर, सीप", .noNuts: "मेवे, मूँगफली", .glutenFree: "ग्लूटेन (गेहूँ, जौ, राई, रोटी, नूडल्स, सोया सॉस)", .dairyFree: "दूध, मक्खन, पनीर, क्रीम, घी"]),
    ]

    /// The menu's language, when a card can be written in it.
    static func language(for names: [String]) -> String {
        let code = MenuReader.language(of: names)?.languageCode?.identifier ?? "en"; return languages.contains(code) ? code : "en"
    }
    static func text(order: [(name: String, count: Int)], diets: Set<MenuReader.Diet>, extra: String = "", language: String) -> String {
        let w = words[language] ?? words["en"]!; var out: [String] = []
        if !order.isEmpty { out.append(w.order + "\n" + order.map { "\($0.count) × \($0.name)" }.joined(separator: "\n")) }
        let more = extra.trimmingCharacters(in: .whitespacesAndNewlines)
        // "No meat" says the pork and the beef too; vegan says all of it.
        var d = diets; if d.contains(.vegan) { d.subtract([.vegetarian, .noPork, .noBeef, .noShellfish, .dairyFree]) }; if d.contains(.vegetarian) { d.subtract([.noPork, .noBeef, .noShellfish]) }
        let cant = MenuReader.Diet.allCases.filter(d.contains).compactMap { w.not[$0] } + (more.isEmpty ? [] : [more])
        if !cant.isEmpty { out.append(w.cant + "\n" + cant.map { "• " + $0 }.joined(separator: "\n")); out.append(w.ask) }
        return (out + [w.thanks]).joined(separator: "\n\n")
    }
}
