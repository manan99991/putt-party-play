package com.handytools.app.tools.power

/**
 * What a photo mainly is, decided before any label is shown — the Android twin of the iPhone's Identifier rules
 * (26 Dec, Manan: a woman in a green sari came back "Plant 82%" with "About this breed"). Pure logic, unit-tested.
 */
object WhatIsThis {
    enum class Subject { OBJECT, ANIMAL, PERSON, PEOPLE }
    enum class Kind { PLANT, ANIMAL, FOOD, PRODUCT, VEHICLE, PLACE, ART, MONEY, OBJECT, PERSON }

    data class Signals(
        val faces: Int = 0,
        val faceArea: Double = 0.0,      // biggest face, share of the frame
        val personPixels: Double = 0.0,  // share of the frame the person cut-out marks
        val animal: Boolean = false,
        val barcode: Boolean = false,
    )

    /** Person first: a person is never called a plant or a breed; a barcode makes it a product. */
    fun mainSubject(s: Signals): Subject {
        if (s.barcode) return Subject.OBJECT
        // The cut-out alone isn't proof (the Mac lab, 26 Dec: 43% of a cow, 61% of a sunflower). Android has no body
        // finder, so without a face it must be a big share of the frame and nothing names an animal.
        val personThere = (s.faces > 0 && s.faceArea >= 0.002 && s.personPixels >= 0.04) || s.faceArea >= 0.02 || (s.personPixels >= 0.35 && !s.animal)
        if (s.animal && !(s.faces > 0 && s.personPixels >= 0.35)) return Subject.ANIMAL
        if (!personThere) return Subject.OBJECT
        return if (s.faces >= 3) Subject.PEOPLE else Subject.PERSON
    }

    private fun words(label: String): Set<String> = label.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        .flatMap { if (it.endsWith("s") && it.length > 3) listOf(it, it.dropLast(1)) else listOf(it) }.toSet()

    private val PERSON = listOf("person", "people", "man", "woman", "child", "boy", "girl", "baby", "selfie", "smile", "beard", "crowd")
    private val ANIMAL = listOf("dog", "cat", "bird", "fish", "horse", "rabbit", "hamster", "reptile", "snake", "lizard", "turtle", "spider", "insect", "bee", "butterfly", "moths", "beetle", "frog", "ant", "animal", "mammal", "cow", "cattle", "sheep", "goat", "elephant", "lion", "tiger", "bear", "deer", "monkey", "squirrel", "duck", "parrot", "owl", "pigeon", "chicken", "pig", "pet", "puppy", "kitten")
    private val PLANT = listOf("plant", "flower", "tree", "leaf", "succulent", "fern", "cactus", "rose", "orchid", "houseplant", "shrub", "moss", "bonsai", "mushroom", "fungus", "ivy", "palm", "conifer", "pine", "bush", "foliage", "blossom", "petal", "sunflower", "lily", "grass", "herb", "vine", "bamboo", "garden")
    private val FOOD = listOf("food", "dish", "cake", "pizza", "bread", "fruit", "vegetable", "meal", "dessert", "soup", "salad", "burger", "sandwich", "coffee", "sushi", "pasta", "rice", "noodle", "cheese", "pie", "cookie", "drink", "juice")
    private val VEHICLE = listOf("car", "truck", "motorcycle", "bicycle", "bike", "vehicle", "van", "bus", "scooter", "train", "boat", "airplane", "wheel")
    private val PLACE = listOf("building", "landmark", "tower", "bridge", "monument", "church", "temple", "castle", "statue", "skyscraper", "mountain", "architecture", "palace", "cathedral", "lighthouse", "mosque", "ruins", "city", "skyline")
    private val ART = listOf("painting", "sculpture", "artwork", "drawing", "mural", "art")
    private val MONEY = listOf("coin", "currency", "money", "cash", "stamp", "medal")
    private val PRODUCT = listOf("phone", "laptop", "computer", "camera", "headphone", "watch", "appliance", "gadget", "bottle", "shoe", "sneaker", "bag", "handbag", "furniture", "chair", "couch", "lamp", "tool", "keyboard", "speaker", "television", "monitor", "guitar", "musical", "jacket", "glasses")

    /** Whole words only: "plant" holds "ant", "elephant" holds "ant". */
    fun kindFor(label: String?, animal: Boolean = false, barcode: Boolean = false): Kind {
        if (animal) return Kind.ANIMAL
        if (barcode) return Kind.PRODUCT
        val w = words(label ?: "")
        fun has(l: List<String>) = l.any { it in w }
        return when {
            has(PERSON) -> Kind.PERSON
            has(ANIMAL) -> Kind.ANIMAL
            has(PLANT) -> Kind.PLANT
            has(FOOD) -> Kind.FOOD
            has(VEHICLE) -> Kind.VEHICLE
            has(PLACE) -> Kind.PLACE
            has(ART) -> Kind.ART
            has(MONEY) -> Kind.MONEY
            has(PRODUCT) -> Kind.PRODUCT
            else -> Kind.OBJECT
        }
    }

    /** Labels that describe nearly any photo; never the answer when something better is there. */
    val GENERIC = setOf("grass", "sky", "road", "fence", "rock", "snow", "water", "person", "people", "smile", "selfie", "fun", "event", "sky", "cool", "pattern", "room", "leisure", "vacation", "jacket", "sleeve", "hand", "beard", "hair", "eyelash", "flesh", "textile", "fabric", "musical")

    /** The best kind across the labels: the first label that has a kind other than OBJECT/PERSON, else the top one's. */
    fun kindOf(labels: List<String>): Kind {
        val specific = labels.filter { it.lowercase() !in GENERIC }
        for (l in specific) { val k = kindFor(l); if (k != Kind.OBJECT && k != Kind.PERSON) return k }
        return kindFor(specific.firstOrNull() ?: labels.firstOrNull())
    }

    private val BREEDY = listOf("dog", "cat", "horse", "puppy", "kitten", "rabbit", "pet")
    data class Step(val title: String, val query: String, val maps: Boolean = false)

    /** The next step on the card, chosen by what the card decided the thing is. */
    fun steps(label: String, kind: Kind, text: String? = null): List<Step> = when (kind) {
        Kind.PLANT -> listOf(Step("Care & is it pet-safe", "$label plant care toxic to pets"))
        Kind.ANIMAL -> if (BREEDY.any { it in words(label) }) listOf(Step("About this breed", "$label breed facts temperament")) else listOf(Step("About this animal", "$label animal facts"))
        Kind.FOOD -> listOf(Step("What it is & recipe", "$label recipe"))
        Kind.PRODUCT -> listOf(Step("Where to buy", listOfNotNull(text, label).joinToString(" ") + " buy price"))
        Kind.VEHICLE -> listOf(Step("About this", listOfNotNull(text, label).joinToString(" ")))
        Kind.PLACE -> listOf(Step("Open in Maps", label, maps = true), Step("Facts", label))
        Kind.MONEY -> listOf(Step("Identify & value", "$label value"))
        Kind.ART -> listOf(Step("About this work", label))
        Kind.OBJECT, Kind.PERSON -> emptyList()
    }
}
