package com.handytools.app.tools.fixit

import java.net.URLEncoder

/**
 * Fix It (twin of iOS FixIt): photograph the problem — a dashboard warning light, an appliance error code, the
 * router's lights, a stain, a sick plant, a laundry label — or pick it, and get what it means, how urgent it is and
 * the steps. The answers are written down here (the plain, widely published meanings), so the common cases are right
 * every time; error codes are read from the photo's text.
 */
object FixIt {

    enum class Kind(val title: String, val hex: Long) {
        Car("Car warning light", 0xFFEF4444), Appliance("Appliance error code", 0xFF3B82F6), Router("Wi‑Fi or router", 0xFF8B5CF6),
        Stain("A stain", 0xFFF59E0B), Plant("A sick plant", 0xFF22C55E), Laundry("Laundry label", 0xFF06B6D4),
    }

    /** How soon to act. Red means stop, amber means soon, green means it's information. */
    enum class Urgency(val label: String, val hex: Long) {
        StopNow("Stop safely now", 0xFFDC2626), Soon("Sort it out soon", 0xFFF59E0B), Info("Just letting you know", 0xFF16A34A),
    }

    data class Answer(val id: String, val title: String, val meaning: String, val urgency: Urgency, val steps: List<String>,
                      val icon: String = "exclamationmark.triangle.fill")

    data class Code(val brand: String, val codes: List<String>, val answer: Answer)

    val carLights: List<Answer> = listOf(
        Answer(id = "car-oil", title = "Oil pressure (red oil can)", meaning = "The engine isn't getting enough oil pressure. Driving on can wreck the engine within minutes.",
               urgency = Urgency.StopNow, steps = listOf("Pull over where it's safe and turn the engine off.", "Wait 5 minutes, then check the oil level with the dipstick.", "Top up with the oil your handbook names if it's low.", "If the light comes back on, don't drive. Call for roadside help."), icon = "oilcan.fill"),
        Answer(id = "car-temp", title = "Engine temperature (red thermometer)", meaning = "The engine is overheating.",
               urgency = Urgency.StopNow, steps = listOf("Pull over safely and turn the engine off.", "Don't open the radiator or coolant cap while it's hot: it can spray boiling liquid.", "When it has cooled (30 minutes or more), check the coolant level and top up.", "If it overheats again, get it towed rather than driven."), icon = "thermometer.high"),
        Answer(id = "car-brake", title = "Brake warning (red (!) or BRAKE)", meaning = "The parking brake is on, or the brake fluid is low or the brakes have a fault.",
               urgency = Urgency.StopNow, steps = listOf("Make sure the parking brake is fully off.", "If the light stays on, stop safely and don't drive on.", "Check the brake fluid reservoir; low fluid often means a leak.", "Have the brakes checked before driving again."), icon = "exclamationmark.circle.fill"),
        Answer(id = "car-battery", title = "Battery or charging (red battery)", meaning = "The car isn't charging its battery. It will run until the battery is flat, then stop.",
               urgency = Urgency.StopNow, steps = listOf("Turn off what you can: heating fan, heated seats, radio, chargers.", "Drive straight to a garage or home, without stopping the engine if you can avoid it.", "The car may not restart once it's off. Have the alternator and belt checked."), icon = "minus.plus.batteryblock.fill"),
        Answer(id = "car-engine-flash", title = "Check engine, flashing", meaning = "A misfire bad enough to damage the catalytic converter.",
               urgency = Urgency.StopNow, steps = listOf("Slow down and avoid hard acceleration.", "Stop driving as soon as it's safe.", "Get it checked before driving far; a garage reads the fault code in minutes."), icon = "engine.combustion.fill"),
        Answer(id = "car-engine", title = "Check engine (amber engine)", meaning = "The engine or emissions system found a fault. Often minor, like a loose fuel cap.",
               urgency = Urgency.Soon, steps = listOf("Check the fuel cap is tight; the light can take a few drives to go out.", "Drive gently and watch for it flashing (then stop).", "Book a check: any garage or parts shop can read the fault code."), icon = "engine.combustion"),
        Answer(id = "car-tyre", title = "Tire pressure (horseshoe with !)", meaning = "One or more tires are low on air.",
               urgency = Urgency.Soon, steps = listOf("Look at all four tires for one that's flat or damaged.", "At the next stop, check the pressures and inflate to the numbers on the driver's door sticker.", "If one keeps losing air, have it checked for a puncture."), icon = "tirepressure"),
        Answer(id = "car-abs", title = "ABS (amber ABS)", meaning = "The anti-lock brakes are off. Your normal brakes still work, but wheels can lock in a hard stop.",
               urgency = Urgency.Soon, steps = listOf("Leave more distance and brake gently, especially in the wet.", "Have the ABS checked soon."), icon = "abs.brakesignal"),
        Answer(id = "car-airbag", title = "Airbag (person with circle)", meaning = "The airbag system has a fault and may not go off in a crash.",
               urgency = Urgency.Soon, steps = listOf("Check nothing is stuck under the front seats or tugging at seat wiring.", "Have it checked soon; it's a safety system."), icon = "figure.seated.side.airbag.on"),
        Answer(id = "car-steer", title = "Power steering (steering wheel with !)", meaning = "Power steering has a fault; steering may feel much heavier.",
               urgency = Urgency.Soon, steps = listOf("Drive slowly and carefully; you'll need more effort to turn.", "Have it checked soon."), icon = "steeringwheel.exclamationmark"),
        Answer(id = "car-traction", title = "Traction control (car with skid lines)", meaning = "Flashing: it's working, the road is slippery. Steady: it's off or has a fault.",
               urgency = Urgency.Info, steps = listOf("Flashing: ease off the accelerator and drive gently.", "Steady: check it hasn't been switched off by a button; otherwise have it checked."), icon = "car.side.rear.and.collision.and.car.side.front"),
        Answer(id = "car-glow", title = "Glow plug (coil, diesels)", meaning = "On when starting: the engine is warming up. Flashing while driving: an engine fault.",
               urgency = Urgency.Info, steps = listOf("When starting, wait for it to go out before you start the engine.", "If it flashes while driving, drive gently and have it checked."), icon = "bolt.fill"),
        Answer(id = "car-dpf", title = "Diesel particulate filter", meaning = "The exhaust filter is getting blocked with soot, usually from short trips.",
               urgency = Urgency.Soon, steps = listOf("Drive at a steady 40+ mph (60+ km/h) for 15–20 minutes, where it's safe, to let it clean itself.", "If the light stays on after that, have it checked before it needs replacing."), icon = "aqi.medium"),
        Answer(id = "car-fuel", title = "Low fuel (fuel pump)", meaning = "You're on the reserve.", urgency = Urgency.Soon, steps = listOf("Fill up soon; most cars have 30–50 miles left, less in older cars."), icon = "fuelpump.fill"),
        Answer(id = "car-washer", title = "Washer fluid low", meaning = "The windscreen washer fluid is low.", urgency = Urgency.Info, steps = listOf("Top up with screenwash (not just water in freezing weather)."), icon = "windshield.front.and.fluid.and.spray"),
        Answer(id = "car-service", title = "Service due (spanner)", meaning = "The car is due its routine service.", urgency = Urgency.Info, steps = listOf("Book a service; the car's handbook says how to reset the light afterwards."), icon = "wrench.and.screwdriver.fill"),
        Answer(id = "car-adblue", title = "AdBlue or DEF low (blue drop, diesels)", meaning = "The fluid that cleans the exhaust is running out. When it's empty, the car won't start again.",
               urgency = Urgency.Soon, steps = listOf("Buy AdBlue or DEF at a fuel station and fill it into its own cap, usually blue.", "Never put it in the fuel tank. If that happens, don't start the engine and call a garage.", "The light can take a few miles to go out."), icon = "drop.fill"),
        Answer(id = "car-turtle", title = "Reduced power (turtle, electric cars)", meaning = "The car limits its power, mostly because the battery is very low, very cold or very hot.",
               urgency = Urgency.Soon, steps = listOf("Drive gently to a charger.", "If the battery isn't low, let the car stand for a while, then try again.", "If it stays on, have it checked."), icon = "tortoise.fill"),
        Answer(id = "car-belt", title = "Seat belt", meaning = "Someone isn't buckled in, or a bag on a seat is being read as a person.", urgency = Urgency.Info, steps = listOf("Buckle up, or move the heavy bag off the seat."), icon = "figure.seated.seatbelt"),
    )

    val router: List<Answer> = listOf(
        Answer(id = "router-internet", title = "Internet light red, orange or off", meaning = "The router can't reach your provider. The problem is the line or the provider, not your phone.",
               urgency = Urgency.Soon, steps = listOf("Check your provider's outage page or app (use mobile data).", "Turn the router (and modem, if separate) off at the wall for 30 seconds.", "Turn the modem on first, wait 2 minutes, then the router.", "Check the cable from the wall socket is pushed in firmly at both ends.", "Still red after 10 minutes? Call your provider with the light colors to hand."), icon = "globe"),
        Answer(id = "router-wifi", title = "Wi‑Fi light off, or no network to join", meaning = "The router's Wi‑Fi radio is off or the router is still starting.",
               urgency = Urgency.Soon, steps = listOf("Look for a Wi‑Fi or WLAN button on the router and press it once.", "Restart the router at the wall and give it 3 minutes.", "Your network name and password are usually on a sticker on the router's back."), icon = "wifi.slash"),
        Answer(id = "router-slow", title = "All green but slow or dropping", meaning = "The connection works, but something is slowing it down.",
               urgency = Urgency.Info, steps = listOf("Restart the router; it clears most slowdowns.", "Move the router up high and out of cupboards, away from microwaves and fish tanks.", "Try a cable to a computer: if that's fast, the Wi‑Fi signal is the problem, not the line.", "Pause big downloads, backups and game updates on other devices."), icon = "tortoise.fill"),
        Answer(id = "router-power", title = "Power light blinking or red", meaning = "The router is starting up, updating, or has a fault.",
               urgency = Urgency.Soon, steps = listOf("Give it 5 minutes; it may be updating. Don't unplug it during an update.", "If it never settles, restart it at the wall.", "Still blinking red: hold the reset pin for 10 seconds (this wipes its settings), or call your provider."), icon = "power"),
    )

    val plants: List<Answer> = listOf(
        Answer(id = "plant-yellow", title = "Leaves turning yellow", meaning = "Most often too much water. Old bottom leaves yellowing one at a time is normal.", urgency = Urgency.Soon,
               steps = listOf("Push a finger into the soil: if it's damp 3 cm down, don't water.", "Water only when the top few cm are dry, and empty the saucer after.", "Make sure the pot has a drainage hole."), icon = "leaf.fill"),
        Answer(id = "plant-crispy", title = "Brown, crispy tips", meaning = "Dry air, not enough water, or too much fertilizer.", urgency = Urgency.Info,
               steps = listOf("Water deeply when the top of the soil is dry.", "Move it away from radiators and air conditioning.", "Flush the pot with plenty of water once to wash out fertilizer salts.", "Trim the brown tips with clean scissors."), icon = "leaf.fill"),
        Answer(id = "plant-droop-dry", title = "Drooping, soil dry", meaning = "Thirsty.", urgency = Urgency.Soon,
               steps = listOf("Water slowly until it runs out of the bottom.", "Very dry soil: stand the pot in a bowl of water for 20 minutes.", "It should perk up within a day."), icon = "drop.fill"),
        Answer(id = "plant-droop-wet", title = "Drooping, soil wet", meaning = "The roots may be rotting from too much water.", urgency = Urgency.Soon,
               steps = listOf("Ease it out of the pot and look at the roots: healthy ones are firm and pale.", "Cut off brown, mushy roots with clean scissors.", "Repot in fresh, dry potting mix with a drainage hole, and water less."), icon = "exclamationmark.triangle.fill"),
        Answer(id = "plant-powder", title = "White powder on leaves", meaning = "Powdery mildew, a fungus that likes still, damp air.", urgency = Urgency.Soon,
               steps = listOf("Remove the worst leaves.", "Give it more air and light; water the soil, not the leaves.", "Spray with 1 teaspoon of baking soda and a drop of washing-up liquid in 1 liter of water, weekly."), icon = "aqi.low"),
        Answer(id = "plant-bugs", title = "Sticky leaves or tiny bugs", meaning = "Aphids, scale or mealybugs.", urgency = Urgency.Soon,
               steps = listOf("Move it away from your other plants.", "Wipe leaves (tops and undersides) with soapy water on a cloth.", "Dab white fluffy bugs with rubbing alcohol on a cotton bud.", "Repeat every few days for 2 weeks."), icon = "ant.fill"),
        Answer(id = "plant-leggy", title = "Long, pale, stretched stems", meaning = "Not enough light.", urgency = Urgency.Info,
               steps = listOf("Move it closer to a bright window (not in harsh midday sun for most houseplants).", "Turn the pot a quarter each week so it grows evenly.", "Trim the long stems to make it bushier."), icon = "sun.max.fill"),
        Answer(id = "plant-spots", title = "Brown spots with yellow rings", meaning = "Leaf spot, a fungal or bacterial infection.", urgency = Urgency.Soon,
               steps = listOf("Cut off the spotted leaves and throw them away.", "Water the soil, not the leaves, in the morning.", "Give it more space and air around it."), icon = "circle.dotted"),
    )

    val laundry: List<Answer> = listOf(
        Answer(id = "lab-tub", title = "Tub with water (dots or a number)", meaning = "Machine washable. The number or dots is the most heat it takes: 1 dot about 30 °C, 2 dots 40 °C, 3 dots 50 °C. A hand in the tub means hand wash; a cross means don't wash.", urgency = Urgency.Info, steps = listOf("Lines under the tub mean a gentler cycle: one line synthetics, two lines delicates or wool."), icon = "drop.fill"),
        Answer(id = "lab-triangle", title = "Triangle", meaning = "Bleach. Plain triangle: any bleach. Two stripes inside: only color-safe, non-chlorine bleach. Crossed out: no bleach.", urgency = Urgency.Info, steps = listOf(), icon = "triangle"),
        Answer(id = "lab-square-circle", title = "Square with a circle", meaning = "Tumble dryer. Dots inside are the heat: one dot low, two dots normal. Crossed out: don't tumble dry.", urgency = Urgency.Info, steps = listOf(), icon = "square"),
        Answer(id = "lab-square-lines", title = "Square with lines, no circle", meaning = "Dry it naturally. A curved line at the top: hang on a line. Three lines down: drip dry. One flat line across: dry flat (knits).", urgency = Urgency.Info, steps = listOf(), icon = "square.split.1x2"),
        Answer(id = "lab-iron", title = "Iron", meaning = "Dots are the heat: one dot low (silk, synthetics), two dots medium (wool), three dots hot (cotton, linen). Crossed out: don't iron.", urgency = Urgency.Info, steps = listOf(), icon = "flame"),
        Answer(id = "lab-circle", title = "Plain circle (often with a letter)", meaning = "Dry clean only. A crossed-out circle means don't dry clean.", urgency = Urgency.Info, steps = listOf(), icon = "circle"),
    )

    val codes: List<Code> = buildList {
        fun a(id: String, title: String, meaning: String, steps: List<String>, u: Urgency = Urgency.Soon) = Answer(id, title, meaning, u, steps, "washer.fill")
        val noWater = listOf("Check both water taps behind the machine are fully on.", "Make sure the inlet hose isn't kinked or squashed.", "Turn the water off, unscrew the hose at the machine and clean the little mesh filter inside.", "Run the cycle again.")
        val noDrain = listOf("Turn the machine off and unplug it.", "Check the drain hose isn't kinked or pushed too far down the pipe.", "Open the little door at the bottom front, drain the water into a tray, and clean out the pump filter (coins, hair, socks).", "Run a rinse and spin.")
        val unbalanced = listOf("Open the door and spread the load out evenly.", "Big single items (a bath mat, a duvet) need a few towels with them to balance.", "Check the machine stands level and doesn't rock.", "Run the spin again.")
        val door = listOf("Close the door firmly until it clicks.", "Check nothing (a sleeve, the seal) is caught in the door.", "If it still shows, turn the machine off for 10 minutes, then try again.")
        val suds = listOf("Too much soap: the machine is waiting for the foam to settle, which can take a while.", "Use less detergent next time, and only HE (low-suds) detergent.", "Run a rinse with no detergent to clear the foam.")
        add(Code("Samsung", listOf("4C", "4E", "4C2", "4E2"), a("sam-4c", "Samsung 4C / 4E: no water coming in", "The washer can't fill with water.", noWater)))
        add(Code("Samsung", listOf("5C", "5E", "ND", "SE"), a("sam-5c", "Samsung 5C / 5E / nd: not draining", "The water isn't draining out.", noDrain)))
        add(Code("Samsung", listOf("UE", "UB", "UC", "UL"), a("sam-ue", "Samsung UE / Ub: load is unbalanced", "The load is lopsided, so it won't spin fast.", unbalanced, Urgency.Info)))
        add(Code("Samsung", listOf("DC", "DE", "DL", "DC1", "DE1"), a("sam-dc", "Samsung dC / dE: door isn't locked", "The door isn't shut or the lock can't latch.", door)))
        add(Code("Samsung", listOf("SUD", "SUDS", "SD", "5D"), a("sam-sud", "Samsung Sud: too many suds", "There's too much foam inside.", suds, Urgency.Info)))
        add(Code("Samsung", listOf("LE", "LC", "LE1", "LC1"), a("sam-le", "Samsung LE / LC: water leak", "The machine detected water where it shouldn't be.", listOf("Turn the machine off and the water taps off.", "Look for a leak at the hoses, the door seal and the pump filter cap.", "Wipe dry under the machine. If it comes back, call for a repair."), Urgency.StopNow)))
        add(Code("LG", listOf("IE"), a("lg-ie", "LG IE: no water coming in", "The washer can't fill with water.", noWater)))
        add(Code("LG", listOf("OE"), a("lg-oe", "LG OE: not draining", "The water isn't draining out.", noDrain)))
        add(Code("LG", listOf("UE"), a("lg-ue", "LG UE: load is unbalanced", "The load is lopsided, so it won't spin fast.", unbalanced, Urgency.Info)))
        add(Code("LG", listOf("DE", "DE1", "DE2"), a("lg-de", "LG dE: door isn't locked", "The door isn't shut or the lock can't latch.", door)))
        add(Code("LG", listOf("SUD"), a("lg-sud", "LG Sud: too many suds", "There's too much foam inside.", suds, Urgency.Info)))
        add(Code("LG", listOf("FE"), a("lg-fe", "LG FE: too much water", "The washer has overfilled.", listOf("Turn it off and unplug it.", "Turn the water taps off.", "If it shows again when restarted, the water valve needs a repair."), Urgency.StopNow)))
        add(Code("LG", listOf("CL"), a("lg-cl", "LG CL: child lock is on", "Not a fault: the buttons are locked.", listOf("Hold the Child Lock button (often marked with a lock, or two buttons together) for 3 seconds."), Urgency.Info)))
        add(Code("Bosch", listOf("E15"), a("bosch-e15", "Bosch E15: water in the base", "The leak sensor in the base found water, so it stopped.", listOf("Turn it off and unplug it.", "Tip it back gently (or soak up the water in the base tray) so the float drops.", "Use less detergent and check the door seal and hoses for leaks.", "Leave it a few hours to dry, then try again."), Urgency.StopNow)))
        add(Code("Bosch", listOf("E24", "E25"), a("bosch-e24", "Bosch E24 / E25: not draining", "The water can't drain out.", listOf("Turn it off.", "Take out the filter at the bottom of the tub and rinse it.", "Lift the little cover beside the filter and clear anything stuck in the pump.", "Check the drain hose isn't kinked, and the sink drain it goes into isn't blocked."))))
        add(Code("Bosch", listOf("E22"), a("bosch-e22", "Bosch E22: filter blocked", "The filter at the bottom of the tub is clogged.", listOf("Twist out the filter, rinse it under the tap and scrub the mesh.", "Put it back firmly and run the cycle again."))))
        add(Code("Whirlpool", listOf("F8E1", "LOFL", "LF", "LO"), a("whi-f8e1", "Whirlpool F8 E1 / LO FL: not enough water", "The water comes in too slowly or not at all.", noWater)))
        add(Code("Whirlpool", listOf("F9E1"), a("whi-f9e1", "Whirlpool F9 E1: draining too slowly", "The water takes too long to drain out.", noDrain)))
        add(Code("Whirlpool", listOf("F5E2"), a("whi-f5e2", "Whirlpool F5 E2: door isn't locked", "The door isn't shut or the lock can't latch.", door)))
        add(Code("Whirlpool", listOf("SUD", "SD"), a("whi-sud", "Whirlpool Sud: too many suds", "There's too much foam inside.", suds, Urgency.Info)))
        add(Code("Whirlpool", listOf("LOC", "LC"), a("whi-lc", "Whirlpool LC: controls are locked", "Not a fault: the buttons are locked.", listOf("Hold the button with the lock on it for 3 seconds."), Urgency.Info)))
        add(Code("Miele", listOf("F11"), a("mie-f11", "Miele F11: not draining", "The water can't drain out.", listOf("Turn the machine off.", "Straighten the drain hose if it's kinked.", "Take out the filters, rinse them, and clear anything from under them.", "Put them back firmly and run the cycle again."))))
        add(Code("Miele", listOf("F12", "F13", "F132"), a("mie-f13", "Miele F12 / F13: no water coming in", "The machine can't fill with water.", noWater)))
        add(Code("Miele", listOf("F33"), a("mie-f33", "Miele F33: door isn't closed", "Something keeps the door from closing.", door)))
        add(Code("Miele", listOf("F70"), a("mie-f70", "Miele F70: leak protection", "The waterproof system found water and stopped the machine.", listOf("Turn the machine off and close the water tap.", "Look for water under it and at the hoses.", "Don't use it again until it has been repaired."), Urgency.StopNow)))
    }
    val stains: List<Answer> = run {
        val last = listOf("Check the care label first, and test anything new on a hidden seam.", "Don't put it in the dryer or iron it until the stain is gone: heat sets it for good.")
        fun s(id: String, title: String, steps: List<String>) = Answer(id, title, "Act fast: a fresh stain lifts far more easily than a set one.", Urgency.Info, steps + last, "drop.fill")
        listOf(
            s("stain-wine", "Red wine", listOf("Blot with a clean cloth; don't rub.", "Rinse from the back with cold water.", "Cover with salt or baking soda for a few minutes to draw it out, then rinse.", "Rub in a little liquid detergent and wash cold.")),
            s("stain-coffee", "Coffee or tea", listOf("Rinse from the back with cold water.", "Rub in liquid detergent and leave 5 minutes.", "Wash in the warmest water the label allows.")),
            s("stain-grease", "Grease, oil or butter", listOf("Blot off what you can.", "Sprinkle baking soda or cornflour, leave 15 minutes, brush off.", "Work in a drop of washing-up liquid, then wash in the warmest water the label allows.")),
            s("stain-blood", "Blood", listOf("Use cold water only: hot water cooks it into the fabric.", "Rinse from the back, then rub with soap or a little hydrogen peroxide on white fabric only.", "Wash cold.")),
            s("stain-grass", "Grass", listOf("Rub in liquid detergent (an enzyme or 'bio' one works best).", "Leave 15 minutes, or dab with white vinegar.", "Wash as warm as the label allows.")),
            s("stain-ink", "Ink (ballpoint)", listOf("Put a paper towel under it.", "Dab rubbing alcohol or hand sanitizer on with a cotton ball; the ink moves into the towel.", "Keep moving to a clean bit of towel, then rinse and wash.")),
            s("stain-makeup", "Makeup or foundation", listOf("Dab on micellar water or a drop of washing-up liquid.", "Work it in gently with your finger, rinse cold.", "Wash as usual.")),
            s("stain-tomato", "Tomato sauce or ketchup", listOf("Scrape off the excess with a spoon.", "Rinse from the back with cold water.", "Rub in liquid detergent, leave 10 minutes, wash.")),
            s("stain-chocolate", "Chocolate", listOf("Let it harden, then scrape off what you can.", "Rinse from the back with cold water.", "Rub in detergent and wash.")),
            s("stain-sweat", "Yellow sweat marks", listOf("Mix baking soda with a little water into a paste.", "Rub it in and leave an hour.", "Wash warm; repeat if needed.")),
            s("stain-mud", "Mud", listOf("Let it dry fully, then brush off as much as you can.", "Rub in liquid detergent and wash.")),
        )
    }

    val brands = listOf("Samsung", "LG", "Bosch", "Whirlpool", "Miele")

    fun answers(k: Kind): List<Answer> = when (k) {
        Kind.Car -> carLights
        Kind.Appliance -> codes.map { it.answer }
        Kind.Router -> router
        Kind.Stain -> stains
        Kind.Plant -> plants
        Kind.Laundry -> laundry
    }

    fun answer(id: String): Answer? = Kind.entries.firstNotNullOfOrNull { k -> answers(k).firstOrNull { it.id == id } }

    /** Error codes and makers the camera read on a display or a sticker. Displays mix up 0/O and 5/S. */
    fun codes(text: String): Pair<String?, List<Code>> {
        val up = text.uppercase()
        val brand = brands.firstOrNull { up.contains(it.uppercase()) }
        val tokens = up.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() && it.length <= 4 }.toSet()
        val seen = tokens.toMutableSet()
        // "F8 E1" is shown in two halves.
        val row = up.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        for ((a, b) in row.zipWithNext()) if (a.length + b.length <= 4 && a.length >= 2 && b.length >= 2) seen += a + b
        for (t in tokens) { seen += t.replace("0", "O"); seen += t.replace("O", "0"); seen += t.replace("5", "S") }
        var found = codes.filter { c -> c.codes.any { it in seen } }
        if (brand != null) { val mine = found.filter { it.brand == brand }; if (mine.isNotEmpty()) found = mine }
        return brand to found
    }

    data class Read(val kind: Kind?, val picked: List<Answer> = emptyList(), val text: String = "", val brand: String? = null)

    /** What the photo's text says. Without a maker's name or the person saying it's an appliance, only codes with a
     *  digit (4C, E15) count: letter-only ones (DE, SE, CL) are too likely to be ordinary words on another photo. */
    fun read(text: String, hint: Kind?): Read {
        var (brand, matches) = codes(text)
        if (brand == null && hint != Kind.Appliance) {
            val up = text.uppercase().split(Regex("[^\\p{L}\\p{N}]+")).toSet()
            matches = matches.filter { m -> m.codes.any { code -> code in up && code.any { it.isDigit() } } }
        }
        if (matches.isNotEmpty() && (hint == null || hint == Kind.Appliance)) return Read(Kind.Appliance, matches.map { it.answer }, text, brand)
        return Read(hint, emptyList(), text, brand)
    }

    /** A web search for the maker's own page, for anything the lists don't cover. */
    fun searchUrl(q: String): String = "https://www.google.com/search?q=" + URLEncoder.encode(q, "UTF-8")
}
