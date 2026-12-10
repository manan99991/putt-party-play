"""The reminder and price readers, with their corpus tests, compiled and run on Linux (see run.sh). Writes the sources to argv[1]."""
import os, re, sys
HERE = os.path.dirname(os.path.abspath(__file__)); I = os.path.join(HERE, "..", "..", "ios") + "/"; W = sys.argv[1]
os.makedirs(W, exist_ok=True)
strip = lambda s: re.sub(r"^import (Vision|UIKit|SwiftUI|CoreGraphics)\n", "", s, flags=re.M)
app = [strip(open(I + "HandyTools/Engines/ReminderWords.swift").read()), strip(open(I + "HandyTools/Engines/PriceBrain.swift").read()).replace("Locale.current.currency?.identifier", "Optional<String>.none"),
       strip(open(I + "HandyTools/Engines/ScamAnalyzer.swift").read()).replace(
           "guard let det = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.link.rawValue) else { return [] }\n        let ns = text as NSString",
           # Linux has no link detector: a regex stand-in that finds the same web addresses Apple's does in these messages.
           "let ns = text as NSString\n        let det = try! NSRegularExpression(pattern: #\"(?i)(?<![@\\w.])((?:https?://)?(?:[a-z0-9-]+\\.)+(?:com|net|org|info|co|us|io|top|xyz|click|link|vip|cc|me|app|site|online|gov|uk|ly|gl|gd|ru|cn|tk|ml|gq|cf|buzz|zip|mov|shop|live|support|help|bit)(?:/[^\\s]*)?)(?![\\w])\"#)").replace(
           "guard let u = m.url,", "guard let u = URL(string: { let t = ns.substring(with: m.range).trimmingCharacters(in: CharacterSet(charactersIn: \".,)\")); return t.contains(\"://\") ? t : \"http://\" + t }()),"), strip(open(I + "HandyTools/Engines/DataGrab.swift").read()),
       strip(open(I + "HandyTools/Engines/ReceiptAI.swift").read()), strip(open(I + "HandyTools/Engines/RxLabel.swift").read()),
       strip(open(I + "HandyTools/Engines/PriceMath.swift").read()),
       *[strip(open(I + "HandyTools/Engines/" + e + ".swift").read()) for e in ["ThinkingEngine", "ThinkingActions", "UntanglePlan", "RoutePlan", "MRZ"]], '''
struct ChainSchedule: Codable, Equatable { var hour: Int = 9; var minute: Int = 0; var days: [Int] = [] }
struct OwnReminder: Codable, Identifiable, Equatable { var id = UUID().uuidString; var text: String; var schedule = ChainSchedule(); var once = false; var onceAt: Date?; var opens: String? }
enum OwnReminders {
    static func next(hour: Int, minute: Int, after now: Date = Date(), calendar: Calendar = .current) -> Date {
        let today = calendar.date(bySettingHour: hour, minute: minute, second: 0, of: now) ?? now
        return today > now ? today : (calendar.date(byAdding: .day, value: 1, to: today) ?? today)
    }
}
''']
med = open(I + "HandyTools/Engines/MedReminders.swift").read()
med = med[med.index("struct TimeOfDay"):med.index("enum MedSchedule")]
app.append(re.sub(r"var label: String \{.*?\n    \}", 'var label: String { "\\(hour):\\(minute)" }', med, flags=re.S))
ve = strip(open(I + "HandyTools/Engines/VaultExpiry.swift").read()).replace("import UserNotifications", "")
ve = ve[:ve.index("    static func schedule(")] + "}\n" + ve[ve.index("/// The travel pack"):]
app.append(ve)
app.append(open(os.path.join(HERE, "ios_stubs.swift")).read())
open(os.path.join(W, "app.swift"), "w").write("\n".join(app))
tests, runner = [], []
# Written dates like "02 Mar 2031" come from Apple's data detector, which Linux doesn't have.
NEEDS_PHONE = {"testPassportExpiryIsReadFromTheLabelledLine"}
for f in ["ReminderWordsTests", "ReminderCorpusTests", "PriceCorpusTests", "ScamCorpusTests", "ReceiptAITests", "RxLabelTests", "PriceMathSplitTests", "PlannerSplitTests", "MRZTests", "VaultExpiryTests", "CardReadingTests"]:
    t = open(I + "HandyToolsTests/" + f + ".swift").read().replace("@testable import HandyTools", "").replace("import XCTest", "")
    tests.append(t)
    cls = re.search(r"final class (\w+): XCTestCase", t).group(1)
    for n in re.findall(r"^    func (test\w+)\(\)", t, re.M):
        if n in NEEDS_PHONE: continue
        runner.append('run("%s.%s") { try %s().%s() }' % (cls, n, cls, n))
open(os.path.join(W, "tests.swift"), "w").write("import Foundation\n" + "\n".join(tests))
open(os.path.join(W, "main.swift"), "w").write("import Foundation\n" + "\n".join(runner) + '\nprint("passed \\(passed) failed \\(failures.count)")\nfor f in failures { print("FAIL", f) }\n')
import shutil; shutil.copy(os.path.join(HERE, "ios_shim.swift"), os.path.join(W, "shim.swift"))
print(len(runner), "reader tests")
