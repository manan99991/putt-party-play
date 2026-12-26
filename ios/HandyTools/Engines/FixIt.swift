import Foundation
import UIKit
#if canImport(FoundationModels)
import FoundationModels
#endif

/// Fix It (11 Dec, Manan: real-world tools a person interacts with to find the solution). Photograph the problem —
/// a dashboard warning light, an appliance error code, the router's lights, a stain, a sick plant — and get what it
/// means, how urgent it is, and the steps to fix it.
///
/// What it knows for sure is written down here (each answer is the plain, widely published meaning), so the common
/// cases are right every time, on every phone. A phone with Apple Intelligence (iOS 27+) also looks at the photo
/// itself to pick the right answer, and answers what isn't in the lists — always marked as its best guess, with the
/// maker's manual one tap away.
enum FixIt {

    enum Kind: String, CaseIterable, Identifiable, Codable {
        case car, appliance, router, stain, plant, laundry
        var id: String { rawValue }
        var title: String {
            switch self {
            case .car: return "Car warning light"
            case .appliance: return "Appliance error code"
            case .router: return "Wi‑Fi or router"
            case .stain: return "A stain"
            case .plant: return "A sick plant"
            case .laundry: return "Laundry label"
            }
        }
        var icon: String {
            switch self {
            case .car: return "car.fill"
            case .appliance: return "washer.fill"
            case .router: return "wifi.router.fill"
            case .stain: return "drop.fill"
            case .plant: return "leaf.fill"
            case .laundry: return "tshirt.fill"
            }
        }
        var hex: UInt32 {
            switch self {
            case .car: return 0xEF4444
            case .appliance: return 0x3B82F6
            case .router: return 0x8B5CF6
            case .stain: return 0xF59E0B
            case .plant: return 0x22C55E
            case .laundry: return 0x06B6D4
            }
        }
    }

    /// How soon to act. Red means stop, amber means soon, green means it's information.
    enum Urgency: String, Codable { case stopNow, soon, info
        var label: String {
            switch self {
            case .stopNow: return "Stop safely now"
            case .soon: return "Sort it out soon"
            case .info: return "Just letting you know"
            }
        }
        var hex: UInt32 { switch self { case .stopNow: 0xDC2626; case .soon: 0xF59E0B; case .info: 0x16A34A } }
    }

    struct Answer: Identifiable, Equatable, Codable {
        let id: String
        let title: String
        let meaning: String
        let urgency: Urgency
        let steps: [String]
        var icon: String = "exclamationmark.triangle.fill"
        /// True when Apple Intelligence wrote it rather than the lists below.
        var guessed = false
    }

    // MARK: - Car warning lights (the standard symbols on almost every car)

    static let carLights: [Answer] = [
        Answer(id: "car-oil", title: "Oil pressure (red oil can)", meaning: "The engine isn't getting enough oil pressure. Driving on can wreck the engine within minutes.",
               urgency: .stopNow, steps: ["Pull over where it's safe and turn the engine off.", "Wait 5 minutes, then check the oil level with the dipstick.", "Top up with the oil your handbook names if it's low.", "If the light comes back on, don't drive. Call for roadside help."], icon: "oilcan.fill"),
        Answer(id: "car-temp", title: "Engine temperature (red thermometer)", meaning: "The engine is overheating.",
               urgency: .stopNow, steps: ["Pull over safely and turn the engine off.", "Don't open the radiator or coolant cap while it's hot: it can spray boiling liquid.", "When it has cooled (30 minutes or more), check the coolant level and top up.", "If it overheats again, get it towed rather than driven."], icon: "thermometer.high"),
        Answer(id: "car-brake", title: "Brake warning (red (!) or BRAKE)", meaning: "The parking brake is on, or the brake fluid is low or the brakes have a fault.",
               urgency: .stopNow, steps: ["Make sure the parking brake is fully off.", "If the light stays on, stop safely and don't drive on.", "Check the brake fluid reservoir; low fluid often means a leak.", "Have the brakes checked before driving again."], icon: "exclamationmark.circle.fill"),
        Answer(id: "car-battery", title: "Battery or charging (red battery)", meaning: "The car isn't charging its battery. It will run until the battery is flat, then stop.",
               urgency: .stopNow, steps: ["Turn off what you can: heating fan, heated seats, radio, chargers.", "Drive straight to a garage or home, without stopping the engine if you can avoid it.", "The car may not restart once it's off. Have the alternator and belt checked."], icon: "minus.plus.batteryblock.fill"),
        Answer(id: "car-engine-flash", title: "Check engine, flashing", meaning: "A misfire bad enough to damage the catalytic converter.",
               urgency: .stopNow, steps: ["Slow down and avoid hard acceleration.", "Stop driving as soon as it's safe.", "Get it checked before driving far; a garage reads the fault code in minutes."], icon: "engine.combustion.fill"),
        Answer(id: "car-engine", title: "Check engine (amber engine)", meaning: "The engine or emissions system found a fault. Often minor, like a loose fuel cap.",
               urgency: .soon, steps: ["Check the fuel cap is tight; the light can take a few drives to go out.", "Drive gently and watch for it flashing (then stop).", "Book a check: any garage or parts shop can read the fault code."], icon: "engine.combustion"),
        Answer(id: "car-tyre", title: "Tyre pressure (horseshoe with !)", meaning: "One or more tyres are low on air.",
               urgency: .soon, steps: ["Look at all four tyres for one that's flat or damaged.", "At the next stop, check the pressures and inflate to the numbers on the driver's door sticker.", "If one keeps losing air, have it checked for a puncture."], icon: "tirepressure"),
        Answer(id: "car-abs", title: "ABS (amber ABS)", meaning: "The anti-lock brakes are off. Your normal brakes still work, but wheels can lock in a hard stop.",
               urgency: .soon, steps: ["Leave more distance and brake gently, especially in the wet.", "Have the ABS checked soon."], icon: "abs.brakesignal"),
        Answer(id: "car-airbag", title: "Airbag (person with circle)", meaning: "The airbag system has a fault and may not go off in a crash.",
               urgency: .soon, steps: ["Check nothing is stuck under the front seats or tugging at seat wiring.", "Have it checked soon; it's a safety system."], icon: "figure.seated.side.airbag.on"),
        Answer(id: "car-steer", title: "Power steering (steering wheel with !)", meaning: "Power steering has a fault; steering may feel much heavier.",
               urgency: .soon, steps: ["Drive slowly and carefully; you'll need more effort to turn.", "Have it checked soon."], icon: "steeringwheel.exclamationmark"),
        Answer(id: "car-traction", title: "Traction control (car with skid lines)", meaning: "Flashing: it's working, the road is slippery. Steady: it's off or has a fault.",
               urgency: .info, steps: ["Flashing: ease off the accelerator and drive gently.", "Steady: check it hasn't been switched off by a button; otherwise have it checked."], icon: "car.side.rear.and.collision.and.car.side.front"),
        Answer(id: "car-glow", title: "Glow plug (coil, diesels)", meaning: "On when starting: the engine is warming up. Flashing while driving: an engine fault.",
               urgency: .info, steps: ["When starting, wait for it to go out before you start the engine.", "If it flashes while driving, drive gently and have it checked."], icon: "bolt.fill"),
        Answer(id: "car-dpf", title: "Diesel particulate filter", meaning: "The exhaust filter is getting blocked with soot, usually from short trips.",
               urgency: .soon, steps: ["Drive at a steady 40+ mph (60+ km/h) for 15–20 minutes, where it's safe, to let it clean itself.", "If the light stays on after that, have it checked before it needs replacing."], icon: "aqi.medium"),
        Answer(id: "car-fuel", title: "Low fuel (fuel pump)", meaning: "You're on the reserve.", urgency: .soon, steps: ["Fill up soon; most cars have 30–50 miles left, less in older cars."], icon: "fuelpump.fill"),
        Answer(id: "car-washer", title: "Washer fluid low", meaning: "The windscreen washer fluid is low.", urgency: .info, steps: ["Top up with screenwash (not just water in freezing weather)."], icon: "windshield.front.and.fluid.and.spray"),
        Answer(id: "car-service", title: "Service due (spanner)", meaning: "The car is due its routine service.", urgency: .info, steps: ["Book a service; the car's handbook says how to reset the light afterwards."], icon: "wrench.and.screwdriver.fill"),
        Answer(id: "car-adblue", title: "AdBlue or DEF low (blue drop, diesels)", meaning: "The fluid that cleans the exhaust is running out. When it's empty, the car won't start again.",
               urgency: .soon, steps: ["Buy AdBlue or DEF at a fuel station and fill it into its own cap, usually blue.", "Never put it in the fuel tank. If that happens, don't start the engine and call a garage.", "The light can take a few miles to go out."], icon: "drop.fill"),
        Answer(id: "car-turtle", title: "Reduced power (turtle, electric cars)", meaning: "The car limits its power, mostly because the battery is very low, very cold or very hot.",
               urgency: .soon, steps: ["Drive gently to a charger.", "If the battery isn't low, let the car stand for a while, then try again.", "If it stays on, have it checked."], icon: "tortoise.fill"),
        Answer(id: "car-belt", title: "Seat belt", meaning: "Someone isn't buckled in, or a bag on a seat is being read as a person.", urgency: .info, steps: ["Buckle up, or move the heavy bag off the seat."], icon: "figure.seated.seatbelt"),
    ]

    // MARK: - Appliance error codes (the most common makers' washer and dishwasher codes)

    struct Code: Equatable { let brand: String; let codes: [String]; let answer: Answer }

    static let codes: [Code] = {
        func a(_ id: String, _ title: String, _ meaning: String, _ steps: [String], _ u: Urgency = .soon) -> Answer {
            Answer(id: id, title: title, meaning: meaning, urgency: u, steps: steps, icon: "washer.fill")
        }
        let noWater = ["Check both water taps behind the machine are fully on.", "Make sure the inlet hose isn't kinked or squashed.", "Turn the water off, unscrew the hose at the machine and clean the little mesh filter inside.", "Run the cycle again."]
        let noDrain = ["Turn the machine off and unplug it.", "Check the drain hose isn't kinked or pushed too far down the pipe.", "Open the little door at the bottom front, drain the water into a tray, and clean out the pump filter (coins, hair, socks).", "Run a rinse and spin."]
        let unbalanced = ["Open the door and spread the load out evenly.", "Big single items (a bath mat, a duvet) need a few towels with them to balance.", "Check the machine stands level and doesn't rock.", "Run the spin again."]
        let door = ["Close the door firmly until it clicks.", "Check nothing (a sleeve, the seal) is caught in the door.", "If it still shows, turn the machine off for 10 minutes, then try again."]
        let suds = ["Too much soap: the machine is waiting for the foam to settle, which can take a while.", "Use less detergent next time, and only HE (low-suds) detergent.", "Run a rinse with no detergent to clear the foam."]
        return [
            Code(brand: "Samsung", codes: ["4C", "4E", "4C2", "4E2"], answer: a("sam-4c", "Samsung 4C / 4E: no water coming in", "The washer can't fill with water.", noWater)),
            Code(brand: "Samsung", codes: ["5C", "5E", "ND", "SE"], answer: a("sam-5c", "Samsung 5C / 5E / nd: not draining", "The water isn't draining out.", noDrain)),
            Code(brand: "Samsung", codes: ["UE", "UB", "UC", "UL"], answer: a("sam-ue", "Samsung UE / Ub: load is unbalanced", "The load is lopsided, so it won't spin fast.", unbalanced, .info)),
            Code(brand: "Samsung", codes: ["DC", "DE", "DL", "DC1", "DE1"], answer: a("sam-dc", "Samsung dC / dE: door isn't locked", "The door isn't shut or the lock can't latch.", door)),
            Code(brand: "Samsung", codes: ["SUD", "SUDS", "SD", "5D"], answer: a("sam-sud", "Samsung Sud: too many suds", "There's too much foam inside.", suds, .info)),
            Code(brand: "Samsung", codes: ["LE", "LC", "LE1", "LC1"], answer: a("sam-le", "Samsung LE / LC: water leak", "The machine detected water where it shouldn't be.", ["Turn the machine off and the water taps off.", "Look for a leak at the hoses, the door seal and the pump filter cap.", "Wipe dry under the machine. If it comes back, call for a repair."], .stopNow)),
            Code(brand: "LG", codes: ["IE"], answer: a("lg-ie", "LG IE: no water coming in", "The washer can't fill with water.", noWater)),
            Code(brand: "LG", codes: ["OE"], answer: a("lg-oe", "LG OE: not draining", "The water isn't draining out.", noDrain)),
            Code(brand: "LG", codes: ["UE"], answer: a("lg-ue", "LG UE: load is unbalanced", "The load is lopsided, so it won't spin fast.", unbalanced, .info)),
            Code(brand: "LG", codes: ["DE", "DE1", "DE2"], answer: a("lg-de", "LG dE: door isn't locked", "The door isn't shut or the lock can't latch.", door)),
            Code(brand: "LG", codes: ["SUD"], answer: a("lg-sud", "LG Sud: too many suds", "There's too much foam inside.", suds, .info)),
            Code(brand: "LG", codes: ["FE"], answer: a("lg-fe", "LG FE: too much water", "The washer has overfilled.", ["Turn it off and unplug it.", "Turn the water taps off.", "If it shows again when restarted, the water valve needs a repair."], .stopNow)),
            Code(brand: "LG", codes: ["CL"], answer: a("lg-cl", "LG CL: child lock is on", "Not a fault: the buttons are locked.", ["Hold the Child Lock button (often marked with a lock, or two buttons together) for 3 seconds."], .info)),
            Code(brand: "Bosch", codes: ["E15"], answer: a("bosch-e15", "Bosch E15: water in the base", "The leak sensor in the base found water, so it stopped.", ["Turn it off and unplug it.", "Tip it back gently (or soak up the water in the base tray) so the float drops.", "Use less detergent and check the door seal and hoses for leaks.", "Leave it a few hours to dry, then try again."], .stopNow)),
            Code(brand: "Bosch", codes: ["E24", "E25"], answer: a("bosch-e24", "Bosch E24 / E25: not draining", "The water can't drain out.", ["Turn it off.", "Take out the filter at the bottom of the tub and rinse it.", "Lift the little cover beside the filter and clear anything stuck in the pump.", "Check the drain hose isn't kinked, and the sink drain it goes into isn't blocked."])),
            Code(brand: "Bosch", codes: ["E22"], answer: a("bosch-e22", "Bosch E22: filter blocked", "The filter at the bottom of the tub is clogged.", ["Twist out the filter, rinse it under the tap and scrub the mesh.", "Put it back firmly and run the cycle again."])),
            Code(brand: "Whirlpool", codes: ["F8E1", "LOFL", "LF", "LO"], answer: a("whi-f8e1", "Whirlpool F8 E1 / LO FL: not enough water", "The water comes in too slowly or not at all.", noWater)),
            Code(brand: "Whirlpool", codes: ["F9E1"], answer: a("whi-f9e1", "Whirlpool F9 E1: draining too slowly", "The water takes too long to drain out.", noDrain)),
            Code(brand: "Whirlpool", codes: ["F5E2"], answer: a("whi-f5e2", "Whirlpool F5 E2: door isn't locked", "The door isn't shut or the lock can't latch.", door)),
            Code(brand: "Whirlpool", codes: ["SUD", "SD"], answer: a("whi-sud", "Whirlpool Sud: too many suds", "There's too much foam inside.", suds, .info)),
            Code(brand: "Whirlpool", codes: ["LOC", "LC"], answer: a("whi-lc", "Whirlpool LC: controls are locked", "Not a fault: the buttons are locked.", ["Hold the button with the lock on it for 3 seconds."], .info)),
            Code(brand: "Miele", codes: ["F11"], answer: a("mie-f11", "Miele F11: not draining", "The water can't drain out.", ["Turn the machine off.", "Straighten the drain hose if it's kinked.", "Take out the filters, rinse them, and clear anything from under them.", "Put them back firmly and run the cycle again."])),
            Code(brand: "Miele", codes: ["F12", "F13", "F132"], answer: a("mie-f13", "Miele F12 / F13: no water coming in", "The machine can't fill with water.", noWater)),
            Code(brand: "Miele", codes: ["F33"], answer: a("mie-f33", "Miele F33: door isn't closed", "Something keeps the door from closing.", door)),
            Code(brand: "Miele", codes: ["F70"], answer: a("mie-f70", "Miele F70: leak protection", "The waterproof system found water and stopped the machine.", ["Turn the machine off and close the water tap.", "Look for water under it and at the hoses.", "Don't use it again until it has been repaired."], .stopNow)),
        ]
    }()

    static let brands = ["Samsung", "LG", "Bosch", "Whirlpool", "Miele"]

    /// Error codes and makers the camera read on a display or a sticker.
    static func codes(in text: String) -> (brand: String?, matches: [Code]) {
        let up = text.uppercased()
        let brand = brands.first { up.contains($0.uppercased()) }
        let tokens = Set(up.components(separatedBy: CharacterSet.alphanumerics.inverted).filter { !$0.isEmpty && $0.count <= 4 })
        // Displays mix up 0/O and 5/S: "OE" can read as "0E", "5UD" as "SUD".
        var seen = tokens
        // "F8 E1" is shown in two halves.
        let row = up.components(separatedBy: CharacterSet.alphanumerics.inverted).filter { !$0.isEmpty }
        for (a, b) in zip(row, row.dropFirst()) where a.count + b.count <= 4 && a.count >= 2 && b.count >= 2 { seen.insert(a + b) }
        for t in tokens { seen.insert(t.replacingOccurrences(of: "0", with: "O")); seen.insert(t.replacingOccurrences(of: "O", with: "0")); seen.insert(t.replacingOccurrences(of: "5", with: "S")) }
        var found = codes.filter { c in c.codes.contains { seen.contains($0) } }
        if let brand { let mine = found.filter { $0.brand == brand }; if !mine.isEmpty { found = mine } }
        return (brand, found)
    }

    // MARK: - Router lights

    static let router: [Answer] = [
        Answer(id: "router-internet", title: "Internet light red, orange or off", meaning: "The router can't reach your provider. The problem is the line or the provider, not your phone.",
               urgency: .soon, steps: ["Check your provider's outage page or app (use mobile data).", "Turn the router (and modem, if separate) off at the wall for 30 seconds.", "Turn the modem on first, wait 2 minutes, then the router.", "Check the cable from the wall socket is pushed in firmly at both ends.", "Still red after 10 minutes? Call your provider with the light colours to hand."], icon: "globe"),
        Answer(id: "router-wifi", title: "Wi‑Fi light off, or no network to join", meaning: "The router's Wi‑Fi radio is off or the router is still starting.",
               urgency: .soon, steps: ["Look for a Wi‑Fi or WLAN button on the router and press it once.", "Restart the router at the wall and give it 3 minutes.", "Your network name and password are usually on a sticker on the router's back."], icon: "wifi.slash"),
        Answer(id: "router-slow", title: "All green but slow or dropping", meaning: "The connection works, but something is slowing it down.",
               urgency: .info, steps: ["Restart the router; it clears most slowdowns.", "Move the router up high and out of cupboards, away from microwaves and fish tanks.", "Try a cable to a computer: if that's fast, the Wi‑Fi signal is the problem, not the line.", "Pause big downloads, backups and game updates on other devices."], icon: "tortoise.fill"),
        Answer(id: "router-power", title: "Power light blinking or red", meaning: "The router is starting up, updating, or has a fault.",
               urgency: .soon, steps: ["Give it 5 minutes; it may be updating. Don't unplug it during an update.", "If it never settles, restart it at the wall.", "Still blinking red: hold the reset pin for 10 seconds (this wipes its settings), or call your provider."], icon: "power"),
    ]

    // MARK: - Stains (blot, never rub; cold water first; no heat until it's gone)

    static let stains: [Answer] = {
        let last = ["Check the care label first, and test anything new on a hidden seam.", "Don't put it in the dryer or iron it until the stain is gone: heat sets it for good."]
        func s(_ id: String, _ title: String, _ steps: [String]) -> Answer {
            Answer(id: id, title: title, meaning: "Act fast: a fresh stain lifts far more easily than a set one.", urgency: .info, steps: steps + last, icon: "drop.fill")
        }
        return [
            s("stain-wine", "Red wine", ["Blot with a clean cloth; don't rub.", "Rinse from the back with cold water.", "Cover with salt or baking soda for a few minutes to draw it out, then rinse.", "Rub in a little liquid detergent and wash cold."]),
            s("stain-coffee", "Coffee or tea", ["Rinse from the back with cold water.", "Rub in liquid detergent and leave 5 minutes.", "Wash in the warmest water the label allows."]),
            s("stain-grease", "Grease, oil or butter", ["Blot off what you can.", "Sprinkle baking soda or cornflour, leave 15 minutes, brush off.", "Work in a drop of washing-up liquid, then wash in the warmest water the label allows."]),
            s("stain-blood", "Blood", ["Use cold water only: hot water cooks it into the fabric.", "Rinse from the back, then rub with soap or a little hydrogen peroxide on white fabric only.", "Wash cold."]),
            s("stain-grass", "Grass", ["Rub in liquid detergent (an enzyme or 'bio' one works best).", "Leave 15 minutes, or dab with white vinegar.", "Wash as warm as the label allows."]),
            s("stain-ink", "Ink (ballpoint)", ["Put a paper towel under it.", "Dab rubbing alcohol or hand sanitiser on with a cotton ball; the ink moves into the towel.", "Keep moving to a clean bit of towel, then rinse and wash."]),
            s("stain-makeup", "Makeup or foundation", ["Dab on micellar water or a drop of washing-up liquid.", "Work it in gently with your finger, rinse cold.", "Wash as usual."]),
            s("stain-tomato", "Tomato sauce or ketchup", ["Scrape off the excess with a spoon.", "Rinse from the back with cold water.", "Rub in liquid detergent, leave 10 minutes, wash."]),
            s("stain-chocolate", "Chocolate", ["Let it harden, then scrape off what you can.", "Rinse from the back with cold water.", "Rub in detergent and wash."]),
            s("stain-sweat", "Yellow sweat marks", ["Mix baking soda with a little water into a paste.", "Rub it in and leave an hour.", "Wash warm; repeat if needed."]),
            s("stain-mud", "Mud", ["Let it dry fully, then brush off as much as you can.", "Rub in liquid detergent and wash."]),
        ]
    }()

    // MARK: - Plants (what the leaves are telling you)

    static let plants: [Answer] = [
        Answer(id: "plant-yellow", title: "Leaves turning yellow", meaning: "Most often too much water. Old bottom leaves yellowing one at a time is normal.", urgency: .soon,
               steps: ["Push a finger into the soil: if it's damp 3 cm down, don't water.", "Water only when the top few cm are dry, and empty the saucer after.", "Make sure the pot has a drainage hole."], icon: "leaf.fill"),
        Answer(id: "plant-crispy", title: "Brown, crispy tips", meaning: "Dry air, not enough water, or too much fertiliser.", urgency: .info,
               steps: ["Water deeply when the top of the soil is dry.", "Move it away from radiators and air conditioning.", "Flush the pot with plenty of water once to wash out fertiliser salts.", "Trim the brown tips with clean scissors."], icon: "leaf.fill"),
        Answer(id: "plant-droop-dry", title: "Drooping, soil dry", meaning: "Thirsty.", urgency: .soon,
               steps: ["Water slowly until it runs out of the bottom.", "Very dry soil: stand the pot in a bowl of water for 20 minutes.", "It should perk up within a day."], icon: "drop.fill"),
        Answer(id: "plant-droop-wet", title: "Drooping, soil wet", meaning: "The roots may be rotting from too much water.", urgency: .soon,
               steps: ["Ease it out of the pot and look at the roots: healthy ones are firm and pale.", "Cut off brown, mushy roots with clean scissors.", "Repot in fresh, dry potting mix with a drainage hole, and water less."], icon: "exclamationmark.triangle.fill"),
        Answer(id: "plant-powder", title: "White powder on leaves", meaning: "Powdery mildew, a fungus that likes still, damp air.", urgency: .soon,
               steps: ["Remove the worst leaves.", "Give it more air and light; water the soil, not the leaves.", "Spray with 1 teaspoon of baking soda and a drop of washing-up liquid in 1 litre of water, weekly."], icon: "aqi.low"),
        Answer(id: "plant-bugs", title: "Sticky leaves or tiny bugs", meaning: "Aphids, scale or mealybugs.", urgency: .soon,
               steps: ["Move it away from your other plants.", "Wipe leaves (tops and undersides) with soapy water on a cloth.", "Dab white fluffy bugs with rubbing alcohol on a cotton bud.", "Repeat every few days for 2 weeks."], icon: "ant.fill"),
        Answer(id: "plant-leggy", title: "Long, pale, stretched stems", meaning: "Not enough light.", urgency: .info,
               steps: ["Move it closer to a bright window (not in harsh midday sun for most houseplants).", "Turn the pot a quarter each week so it grows evenly.", "Trim the long stems to make it bushier."], icon: "sun.max.fill"),
        Answer(id: "plant-spots", title: "Brown spots with yellow rings", meaning: "Leaf spot, a fungal or bacterial infection.", urgency: .soon,
               steps: ["Cut off the spotted leaves and throw them away.", "Water the soil, not the leaves, in the morning.", "Give it more space and air around it."], icon: "circle.dotted"),
    ]

    // MARK: - Laundry labels

    static let laundry: [Answer] = [
        Answer(id: "lab-tub", title: "Tub with water (dots or a number)", meaning: "Machine washable. The number or dots is the most heat it takes: 1 dot about 30 °C, 2 dots 40 °C, 3 dots 50 °C. A hand in the tub means hand wash; a cross means don't wash.", urgency: .info, steps: ["Lines under the tub mean a gentler cycle: one line synthetics, two lines delicates or wool."], icon: "drop.fill"),
        Answer(id: "lab-triangle", title: "Triangle", meaning: "Bleach. Plain triangle: any bleach. Two stripes inside: only colour-safe, non-chlorine bleach. Crossed out: no bleach.", urgency: .info, steps: [], icon: "triangle"),
        Answer(id: "lab-square-circle", title: "Square with a circle", meaning: "Tumble dryer. Dots inside are the heat: one dot low, two dots normal. Crossed out: don't tumble dry.", urgency: .info, steps: [], icon: "square"),
        Answer(id: "lab-square-lines", title: "Square with lines, no circle", meaning: "Dry it naturally. A curved line at the top: hang on a line. Three lines down: drip dry. One flat line across: dry flat (knits).", urgency: .info, steps: [], icon: "square.split.1x2"),
        Answer(id: "lab-iron", title: "Iron", meaning: "Dots are the heat: one dot low (silk, synthetics), two dots medium (wool), three dots hot (cotton, linen). Crossed out: don't iron.", urgency: .info, steps: [], icon: "flame"),
        Answer(id: "lab-circle", title: "Plain circle (often with a letter)", meaning: "Dry clean only. A crossed-out circle means don't dry clean.", urgency: .info, steps: [], icon: "circle"),
    ]

    static func answers(_ k: Kind) -> [Answer] {
        switch k {
        case .car: return carLights
        case .appliance: return codes.map(\.answer)
        case .router: return router
        case .stain: return stains
        case .plant: return plants
        case .laundry: return laundry
        }
    }

    static func answer(id: String) -> Answer? {
        for k in Kind.allCases { if let a = answers(k).first(where: { $0.id == id }) { return a } }
        return nil
    }

    /// A web search for the maker's own page, for anything the lists don't cover.
    static func searchURL(_ q: String) -> URL {
        var c = URLComponents(string: "https://www.google.com/search")!
        c.queryItems = [URLQueryItem(name: "q", value: q)]
        return c.url!
    }

    // MARK: - Reading the photo

    struct Read: Equatable {
        var kind: Kind?
        var picked: [Answer] = []
        var text = ""
        var brand: String?
        var note: String?
    }

    /// The camera's text first (error codes are text), then Apple Intelligence on the photo when the phone has it.
    static func read(_ image: UIImage, hint: Kind?) async -> Read {
        let text = await AIEngine.recognizeText(image)
        var r = Read(kind: hint, text: text)
        var c = codes(in: text)
        // Without a maker's name or the person saying it's an appliance, letter-only codes (DE, SE, CL…) are too
        // likely to be ordinary words on some other photo; only codes with a digit (4C, E15) count then.
        if c.brand == nil, hint != .appliance {
            let up = Set(text.uppercased().components(separatedBy: CharacterSet.alphanumerics.inverted))
            c.matches = c.matches.filter { m in m.codes.contains { code in up.contains(code) && code.contains(where: \.isNumber) } }
        }
        if !c.matches.isEmpty, hint == nil || hint == .appliance {
            r.kind = .appliance; r.brand = c.brand; r.picked = c.matches.map(\.answer); return r
        }
        r.brand = c.brand
        #if canImport(FoundationModels)
        if #available(iOS 27.0, *), let ai = await lookWithAI(image, text: text, hint: hint) { return ai }
        #endif
        return r
    }

    #if canImport(FoundationModels)
    @available(iOS 27.0, *)
    @Generable struct AIRead {
        @Guide(description: "car, appliance, router, stain, plant, laundry or other") var kind: String
        @Guide(description: "For a car dashboard: the id of the warning light from the list given, or empty. For anything else: the id from the list that matches best, or empty") var listId: String
        @Guide(description: "If nothing in the list fits: a short title for what it is") var title: String
        @Guide(description: "If nothing in the list fits: what it means, in one plain sentence") var meaning: String
        @Guide(description: "If nothing in the list fits: up to 5 short steps to fix it, safest first") var steps: [String]
        @Guide(description: "stop, soon or info") var urgency: String
    }

    @available(iOS 27.0, *)
    static func lookWithAI(_ image: UIImage, text: String, hint: Kind?) async -> Read? {
        guard case .available = SystemLanguageModel.default.availability, let cg = image.normalizedUp().cgImage else { return nil }
        let catalog = Kind.allCases.flatMap { k in answers(k).map { "\($0.id): \($0.title)" } }.joined(separator: "\n")
        let session = LanguageModelSession(instructions: """
        You help someone fix a problem from a photo: a car dashboard warning light, an appliance display, router lights, \
        a stain on fabric, a houseplant, or a laundry care label. First pick the matching id from this list when one fits:
        \(catalog)
        Only if none fits, write a short title, a one-sentence meaning and up to five safe, practical steps. Never guess \
        about brakes, gas, electrics or anything dangerous: say to stop and call a professional.
        """)
        var ask: String = ""
        if let h = hint { ask = "It's a " + h.title.lowercased() + ". " }
        ask += "What is the problem in this photo?"
        if !text.isEmpty { ask += " Text the camera read: " + String(text.prefix(600)) }
        // Photos to the model need Xcode 27's SDK (Swift 6.4); an older Xcode builds the rest and reads without the model.
        #if compiler(>=6.4)
        do {
            let out = try await AIEngine.ask(25) { () -> Result<AIRead, Error>? in do { return .success(try await session.respond(generating: AIRead.self, options: GenerationOptions(samplingMode: .greedy)) { ask; Attachment(cg) }.content) } catch { return .failure(error) } }?.get()
            guard let out else { return nil }
            var r = Read(kind: Kind(rawValue: out.kind.lowercased()) ?? hint, text: text)
            if let a = answer(id: out.listId.trimmingCharacters(in: .whitespaces)) { r.picked = [a]; r.kind = Kind.allCases.first { answers($0).contains(a) } ?? r.kind; return r }
            let steps = out.steps.map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }.prefix(5)
            guard !out.title.isEmpty, !out.meaning.isEmpty else { return nil }
            let u: Urgency = out.urgency.lowercased().hasPrefix("stop") ? .stopNow : out.urgency.lowercased().hasPrefix("soon") ? .soon : .info
            r.picked = [Answer(id: "ai", title: out.title, meaning: out.meaning, urgency: u, steps: Array(steps), guessed: true)]
            return r
        } catch { return nil }
        #else
        _ = (session, ask, cg); return nil
        #endif
    }
    #endif
}
