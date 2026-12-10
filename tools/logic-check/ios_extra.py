"""The reminder and price readers, with their corpus tests, compiled and run on Linux (see run.sh). Writes the sources to argv[1]."""
import os, re, sys
HERE = os.path.dirname(os.path.abspath(__file__)); I = os.path.join(HERE, "..", "..", "ios") + "/"; W = sys.argv[1]
os.makedirs(W, exist_ok=True)
strip = lambda s: re.sub(r"^import (Vision|UIKit|SwiftUI)\n", "", s, flags=re.M)
app = [strip(open(I + "HandyTools/Engines/ReminderWords.swift").read()), strip(open(I + "HandyTools/Engines/PriceBrain.swift").read()).replace("Locale.current.currency?.identifier", "Optional<String>.none"), '''
struct ChainSchedule: Codable, Equatable { var hour: Int = 9; var minute: Int = 0; var days: [Int] = [] }
struct OwnReminder: Codable, Identifiable, Equatable { var id = UUID().uuidString; var text: String; var schedule = ChainSchedule(); var once = false; var onceAt: Date?; var opens: String? }
enum OwnReminders {
    static func next(hour: Int, minute: Int, after now: Date = Date(), calendar: Calendar = .current) -> Date {
        let today = calendar.date(bySettingHour: hour, minute: minute, second: 0, of: now) ?? now
        return today > now ? today : (calendar.date(byAdding: .day, value: 1, to: today) ?? today)
    }
}
''']
open(os.path.join(W, "app.swift"), "w").write("\n".join(app))
tests, runner = [], []
for f in ["ReminderWordsTests", "ReminderCorpusTests", "PriceCorpusTests"]:
    t = open(I + "HandyToolsTests/" + f + ".swift").read().replace("@testable import HandyTools", "").replace("import XCTest", "")
    tests.append(t)
    cls = re.search(r"final class (\w+): XCTestCase", t).group(1)
    for n in re.findall(r"^    func (test\w+)\(\)", t, re.M):
        runner.append('run("%s.%s") { try %s().%s() }' % (cls, n, cls, n))
open(os.path.join(W, "tests.swift"), "w").write("import Foundation\n" + "\n".join(tests))
open(os.path.join(W, "main.swift"), "w").write("import Foundation\n" + "\n".join(runner) + '\nprint("passed \\(passed) failed \\(failures.count)")\nfor f in failures { print("FAIL", f) }\n')
import shutil; shutil.copy(os.path.join(HERE, "ios_shim.swift"), os.path.join(W, "shim.swift"))
print(len(runner), "reader tests")
