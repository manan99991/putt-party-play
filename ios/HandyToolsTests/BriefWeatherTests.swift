import XCTest
@testable import HandyTools

/// 25 Dec: the morning alert says the day's weather and what to wear, word for word, in °C or °F by the phone's region.
final class BriefWeatherTests: XCTestCase {
    private let uk = Locale(identifier: "en_GB"), us = Locale(identifier: "en_US")
    typealias D = BriefWeather.Day

    func testColdRain() {
        XCTAssertEqual(BriefWeather.line(D(sky: .rain, lowC: 4, highC: 9, rainChance: 0.8, windKph: 12, uv: 1), locale: uk),
                       "Rainy, 4–9°C — wear a warm coat and take an umbrella.")
        XCTAssertEqual(BriefWeather.line(D(sky: .rain, lowC: 4, highC: 9, rainChance: 0.8, windKph: 12, uv: 1), locale: us),
                       "Rainy, 39–48°F — wear a warm coat and take an umbrella.")
    }
    func testHotSun() {
        XCTAssertEqual(BriefWeather.line(D(sky: .sun, lowC: 22, highC: 31, rainChance: 0, windKph: 8, uv: 9), locale: uk),
                       "Sunny, 22–31°C — wear light, loose clothes and sunscreen and sunglasses.")
    }
    func testWindy() {
        XCTAssertEqual(BriefWeather.line(D(sky: .wind, lowC: 9, highC: 13, rainChance: 0.35, windKph: 50, uv: 2), locale: uk),
                       "Windy, 9–13°C — wear a jacket, a compact umbrella just in case and something windproof.")
    }
    func testSnow() {
        XCTAssertEqual(BriefWeather.line(D(sky: .snow, lowC: -6, highC: -1, rainChance: 0.9, windKph: 10, uv: 0), locale: uk),
                       "Snowy, -6–-1°C — wear a heavy coat, hat and gloves and boots with good grip.")
    }
    func testTheAlertCarriesTheWeatherAndFallsBackWithoutIt() {
        var cal = Calendar(identifier: .gregorian); cal.timeZone = TimeZone(identifier: "UTC")!
        let day = cal.date(from: DateComponents(year: 2026, month: 12, day: 26, hour: 7))!
        var f = DailyBrief.Facts(); f.weather = D(sky: .rain, lowC: 4, highC: 9, rainChance: 0.8, windKph: 12, uv: 1)
        let b = DailyBrief.compose(f, for: day, cal: cal)
        XCTAssertTrue(b.body.hasPrefix("Rainy, "), b.body); XCTAssertFalse(b.body.contains("Tap for the weather"))
        XCTAssertTrue(DailyBrief.compose(DailyBrief.Facts(), for: day, cal: cal).body.hasPrefix("Nothing pressing today"), "no forecast: the plain line as before")
        // Booked ahead with the words already in it: it fires at its time with no network.
        XCTAssertEqual(DailyBrief.morning(0, facts: f, for: day, cal: cal).body, b.body)
    }
}
