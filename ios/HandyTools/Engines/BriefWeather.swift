import Foundation
import CoreLocation
import WeatherKit

/// 25 Dec (Manan): the morning "Your day" alert says the day's weather and what to wear in the alert itself — "Rainy, 4–9°C — wear a
/// warm coat and take an umbrella." — not "Tap for the weather". The forecast is fetched when the mornings are written (on opening Tenzy
/// and in the background), from the phone's last known place; the place is never kept. Each alert is booked ahead, so it fires on time
/// with no network. No forecast → the plain line as before.
enum BriefWeather {
    struct Day: Equatable {
        enum Sky: Equatable { case snow, rain, wind, sun, cloud }
        var sky: Sky
        var lowC: Double, highC: Double
        var rainChance: Double
        var windKph: Double
        var uv: Int
    }

    /// The alert's weather line, in the person's language and units. Pure, so every kind of day is tested word for word.
    static func line(_ d: Day, locale: Locale = Localizer.shared.locale) -> String {
        let sky: String
        switch d.sky {
        case .snow: sky = L("Snowy"); case .rain: sky = L("Rainy"); case .wind: sky = L("Windy"); case .sun: sky = L("Sunny"); case .cloud: sky = L("Cloudy")
        }
        let wear: String
        switch d.highC {
        case ..<0: wear = L("a heavy coat, hat and gloves")
        case 0..<10: wear = L("a warm coat")
        case 10..<15: wear = L("a jacket")
        case 15..<21: wear = L("a light jacket")
        case 21..<27: wear = L("a T-shirt")
        default: wear = L("light, loose clothes")
        }
        var extra: [String] = []
        if d.sky == .snow { extra.append(L("boots with good grip")) }
        if d.rainChance >= 0.5 && d.sky != .snow { extra.append(L("take an umbrella")) }
        else if d.rainChance >= 0.3 && d.sky != .snow { extra.append(L("a compact umbrella just in case")) }
        if d.windKph >= 35 { extra.append(L("something windproof")) }
        if d.uv >= 6 { extra.append(L("sunscreen and sunglasses")) }
        let and = L("and")
        let tail = extra.isEmpty ? "" : (extra.count == 1 ? " \(and) " + extra[0] : ", " + extra.dropLast().joined(separator: ", ") + " \(and) " + extra.last!)
        return "\(sky), \(range(d.lowC, d.highC, locale: locale)) — " + LF("wear %@", wear) + tail + "."
    }

    /// "4–9°C", or "39–48°F" where the phone uses Fahrenheit.
    static func range(_ lowC: Double, _ highC: Double, locale: Locale) -> String {
        let f = fahrenheit(locale)
        func n(_ c: Double) -> Int { Int((f ? c * 9 / 5 + 32 : c).rounded()) }
        return "\(n(lowC))–\(n(highC))°" + (f ? "F" : "C")
    }
    static func fahrenheit(_ l: Locale) -> Bool {
        if #available(iOS 16, *) { return l.measurementSystem == .us }
        return !l.usesMetricSystem
    }

    static func sky(_ c: WeatherCondition, rain: Double, windKph: Double, uv: Int) -> Day.Sky {
        switch c {
        case .snow, .heavySnow, .flurries, .blizzard, .blowingSnow, .sleet, .freezingRain, .freezingDrizzle, .wintryMix: return .snow
        case .rain, .heavyRain, .drizzle, .sunShowers, .thunderstorms, .isolatedThunderstorms, .scatteredThunderstorms, .strongStorms, .tropicalStorm, .hurricane: return .rain
        default:
            if rain >= 0.5 { return .rain }
            if windKph >= 35 || c == .windy || c == .breezy { return .wind }
            if c == .clear || c == .mostlyClear || c == .hot || uv >= 6 { return .sun }
            return .cloud
        }
    }

    /// The coming days' forecasts by day start, from where the phone last was. Never asks for the place, never keeps it; nil when there's none.
    static func forecast(days: Int, cal: Calendar = .current) async -> [Date: Day]? {
        let m = CLLocationManager()
        guard [.authorizedWhenInUse, .authorizedAlways].contains(m.authorizationStatus), let loc = m.location else { return nil }
        let got = await Deadline.wait(for: .network, 15) { () async -> [Date: Day]? in
            guard let w = try? await WeatherService.shared.weather(for: loc, including: .daily) else { return nil }
            var out: [Date: Day] = [:]
            for d in w.forecast.prefix(days + 1) {
                let lo = d.lowTemperature.converted(to: .celsius).value, hi = d.highTemperature.converted(to: .celsius).value
                let wind = d.wind.speed.converted(to: .kilometersPerHour).value
                out[cal.startOfDay(for: d.date)] = Day(sky: sky(d.condition, rain: d.precipitationChance, windKph: wind, uv: d.uvIndex.value), lowC: lo, highC: hi,
                                                       rainChance: d.precipitationChance, windKph: wind, uv: d.uvIndex.value)
            }
            return out
        }
        return got ?? nil
    }
}
