"""Runs the app's own tests of its plain-logic engines on a Linux machine, against the real source files and the real
translations. Only what needs no Apple framework: small stand-ins below cover the few names those files mention. The same tests
run in the iPhone simulator in the full check, which stays the judge."""
import os, re, shutil, sys
E, T = 'ios/HandyTools/Engines/', 'ios/HandyToolsTests/'
out = sys.argv[1]; src, tst = out + '/Sources/HandyTools', out + '/Tests/EngineTests'
for d in (src, tst, out + '/Sources/UserNotifications', out + '/Sources/CoreLocation'): os.makedirs(d, exist_ok=True)
read = lambda p: open(p, encoding='utf-8').read()
def put(name, s): open(f'{src}/{name}.swift', 'w').write(s)
NET = 'import Foundation\n#if canImport(FoundationNetworking)\nimport FoundationNetworking\n#endif\n'

for f in ('NumberWatch', 'Trip', 'UntanglePlan', 'Amount'): put(f, read(E + f + '.swift'))
p = read(E + 'PriceWatch.swift').replace('import Foundation\n', NET, 1)
put('PriceWatch', re.sub(r'\n[^\n]*allowsExpensiveNetworkAccess[^\n]*', '', p))
m = read(E + 'ParkingMeter.swift').replace('import ActivityKit\n', '')
put('ParkingMeter', m[:m.index('/// The meter counting down on the Lock Screen')])
b = read(E + 'DailyBrief.swift').replace('import Contacts\n', '')
put('DailyBrief', b[:b.index('    // MARK: - Gathering (on the phone)')] + '}\n')
a = read(E + 'AskStuff.swift')
put('AskStuff', a[:a.index('    // MARK: what there is')] + '}\n')
v = read('ios/HandyTools/Tools/AskStuffView.swift')
put('AskStuffView', 'enum AskStuffView { ' + re.search(r'static let tries = \[.*?\]', v)[0] + ' }\n')
put('Localizer', '''import Foundation
func L(_ english: String) -> String { Localizer.shared.translate(english) }
/// The app's translator, reading the same file.
final class Localizer: @unchecked Sendable {
    static let shared = Localizer()
    nonisolated(unsafe) static var chosen = "en"
    let table: [String: [String: String]] = (try? JSONSerialization.jsonObject(with: Data(contentsOf: URL(fileURLWithPath: ProcessInfo.processInfo.environment["TENZY_TRANSLATIONS"]!)))) as! [String: [String: String]]
    var language: String { Self.chosen.isEmpty ? "en" : Self.chosen }
    func use(_ c: String) { Self.chosen = c }
    var locale: Locale { Locale(identifier: language == "en" ? "en_US" : language) }
    func translate(_ e: String) -> String { language == "en" ? e : table[e]?[language] ?? e }
}
''')
put('Stand', '''import Foundation
struct Chain { var id = "", name = ""; var watch: NumberWatch? }
enum NotifyPermission { enum S { case allowed, off }; static func state() async -> S { .off } }
enum ParkingLive { static func start(ends: Date, note: String) async {}; static func end() async {} }
enum SafeList { static func decode<T: Decodable>(_ t: [T].Type, from d: Data) throws -> [T] { try JSONDecoder().decode(t, from: d) } }
''')
open(out + '/Sources/UserNotifications/U.swift', 'w').write('''import Foundation
public final class UNNotificationSound: @unchecked Sendable { public static let `default` = UNNotificationSound() }
public class UNNotificationContent { public var title = "", body = ""; public var sound: UNNotificationSound?; public var userInfo: [AnyHashable: Any] = [:]; public init() {} }
public final class UNMutableNotificationContent: UNNotificationContent {}
public class UNNotificationTrigger {}
public final class UNTimeIntervalNotificationTrigger: UNNotificationTrigger { public init(timeInterval: Double, repeats: Bool) {} }
public final class UNCalendarNotificationTrigger: UNNotificationTrigger { public init(dateMatching: DateComponents, repeats: Bool) {} }
public final class UNNotificationRequest { public init(identifier: String, content: UNNotificationContent, trigger: UNNotificationTrigger?) {} }
public final class UNUserNotificationCenter: @unchecked Sendable {
    public static func current() -> UNUserNotificationCenter { UNUserNotificationCenter() }
    public func add(_ r: UNNotificationRequest) {}
    public func add(_ r: UNNotificationRequest) async throws {}
    public func removePendingNotificationRequests(withIdentifiers: [String]) {}
}
''')
open(out + '/Sources/CoreLocation/C.swift', 'w').write('''public struct CLLocationCoordinate2D: Sendable { public var latitude: Double, longitude: Double; public init(latitude: Double, longitude: Double) { self.latitude = latitude; self.longitude = longitude } }
''')
WHOLE = ('PriceWatchOutputTests', 'EverydayOutputTests', 'AskStuffTests')
for f in WHOLE: shutil.copy(T + f + '.swift', tst)
def fn(s, name):
    i = s.index(name); k = s.index('{', i); d = 0
    while True:
        if s[k] == '{': d += 1
        if s[k] == '}':
            d -= 1
            if d == 0: return s[i:k + 1]
        k += 1
c = read(T + 'CodeReviewFixTests.swift')
parts = [fn(c, x) for x in ('private func words(', 'func testNobodyWellIsToldTheyAreUnwell', 'func testSomeoneUnwellStillGetsTheGentlePlan', 'func testATaskWithColdInItIsKept')]
open(tst + '/Unwell.swift', 'w').write('import XCTest\n@testable import HandyTools\nfinal class CodeReviewUnwellTests: XCTestCase {\n' + '\n'.join(parts) + '\n}\n')
shutil.copy('ios/HandyTools/translations.json', out)
open(out + '/Package.swift', 'w').write('''// swift-tools-version:5.9
import PackageDescription
let package = Package(name: "engines", targets: [.target(name: "UserNotifications"), .target(name: "CoreLocation"),
  .target(name: "HandyTools", dependencies: ["UserNotifications", "CoreLocation"]), .testTarget(name: "EngineTests", dependencies: ["HandyTools", "CoreLocation"])])
''')
