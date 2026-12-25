"""Lifts the planner (plain Swift, no Apple frameworks) out of the app so its scores can be had on a Linux machine in a
minute, instead of a 40-minute Mac run. The app's own test (PlannerCorpusTests) stays the judge."""
import re, os, sys
E = 'ios/HandyTools/Engines/'
out = sys.argv[1]; os.makedirs(out + '/Sources/lab', exist_ok=True)
read = lambda p: open(p, encoding='utf-8').read()
cr = read(E + 'ChainRunner.swift')
def block(src, start):
    """The declaration beginning at `start`, up to its closing brace (braces inside strings are balanced in these files)."""
    i = src.index(start); d = 0; j = src.index('{', i); k = j
    while True:
        c = src[k]
        if c == '{': d += 1
        if c == '}':
            d -= 1
            if d == 0: return src[i:k + 1]
        k += 1
def line(src, start):
    i = src.index(start); return src[i:src.index('\n', i)]
def array(src, start):
    i = src.index(start); return src[i:src.index('\n    ]', i) + 6]
parts = [cr[cr.index('/// What flows between blocks.'):cr.index('enum ChainRunner {')], block(cr, 'enum ChainTemplates {')]
parts[0] = re.sub(r'enum ShareEnding \{.*?\n\}\n', '', parts[0], flags=re.S)
t = 'enum ChainText {\n' + array(cr, 'static let languages: [(code') + '\n' + line(cr, 'static func languageCode(') + '\n' + 'static func ownLanguageName(_ code: String) -> String { L(languages.first { $0.code == code }?.name ?? code) }\n' + line(cr, 'static let faceEmojis') + '\n' + line(cr, 'static let voices') + '\n'
for f in ('static func autoName(', 'private static func fits(', 'private static func sameChoices(', 'static func outdated(', 'static func sentence(', 'private static func ownSentence(', 'static func displayName(', 'static func toolName(', 'static func savedName('): t += block(cr, f) + '\n'
parts.append(t + '}')
parts.append('enum ChainImage {\n' + block(cr, 'static func pixels(_ s: String)') + '\n}')
pp = read(E + 'PassportPhoto.swift')
specs = re.findall(r'Spec\(id: "([a-z]+)", name: "([^"]+)"', pp)
parts.append('enum PassportPhoto { struct Spec { let id: String; let name: String }\n static let specs: [Spec] = [' + ', '.join(f'Spec(id: "{a}", name: "{b}")' for a, b in specs) + '] }')
ce = read(E + 'Celebrate.swift')
th = re.findall(r'Theme\(id: "([a-z0-9-]+)",\s*name: "([^"]+)".*?keywords: \[([^\]]*)\]', ce, flags=re.S)
parts.append('enum Celebrate { struct Theme { let id: String; let keywords: [String] }\n static let themes: [Theme] = [' + ', '.join(f'Theme(id: "{a}", keywords: ["{b}", {k}])' if k.strip() else f'Theme(id: "{a}", keywords: ["{b}"])' for a, b, k in th) + ']\n'
             ' static func match(_ t: String) -> Theme? { let s = " " + t.lowercased() + " "; return themes.first { $0.keywords.contains { s.contains(" " + $0.lowercased()) } } } }')
parts.append('''func L(_ s: String) -> String { s }
func LF(_ s: String, _ v: CVarArg...) -> String { String(format: s, arguments: v) }
struct NumberWatch: Codable, Equatable { var on = true }
enum RunningList { static let defaultName = "Expenses {month}" }
struct StampPlan { static let standard = StampPlan(); var text = "signature:0.7,0.85,0.3" }
enum ChainMedia { static func unavailable(_ b: Block) -> String? { nil } }
enum ListFormatter { static func localizedString(byJoining a: [String]) -> String { a.joined(separator: ", ") } }''')
open(out + '/Sources/lab/Model.swift', 'w').write('import Foundation\n' + '\n\n'.join(parts))
for f in ('ChainPlanner', 'PlanCheck', 'PlanComplete', 'PlanReader', 'RuleWords', 'ShowOnce'): open(f'{out}/Sources/lab/{f}.swift', 'w').write(read(E + f + '.swift'))
# conditions: exact steps and rules
strip = lambda s: re.sub(r'^(@testable )?import (XCTest|HandyTools)\n', '', s, flags=re.M)
open(out + '/Sources/lab/Requests.swift', 'w').write(strip(read('ios/HandyToolsTests/PlannerRequests.swift')))
open(out + '/Sources/lab/RuleRequests.swift', 'w').write(strip(read('ios/HandyToolsTests/RuleRequests.swift')))
ct = strip(read('ios/HandyToolsTests/PlannerCorpusTests.swift'))
i = ct.index('final class PlannerCorpusTests'); ct = ct[:i] + ct[i:].replace('final class PlannerCorpusTests: XCTestCase {', 'enum Corpus {', 1)
a = ct.index('    func testDescribeItUnderstandsEverydayRequests'); b = ct.index('    /// What a person gets from the rules alone'); c = ct.index('    /// The bars are what')
open(out + '/Sources/lab/Corpus.swift', 'w').write('import Foundation\n' + ct[:a] + ct[b:c] + '}\n')
open(out + '/Sources/lab/main.swift', 'w').write('''import Foundation
let old = Corpus.cases.map { PlannerRequests.Case(ask: $0.ask, needs: $0.needs.map { [$0] }, ends: $0.ends, cannot: false) }
for (name, set) in [("first set", old), ("working", PlannerRequests.working)] {
    let m = set.compactMap(Corpus.miss)
    print("LAB \\(name) \\(set.count - m.count)/\\(set.count) = \\(Int(100 * Double(set.count - m.count) / Double(set.count)))%")
    m.forEach { print("LAB   \\($0)") }
}
for a in ["make my voice sound like a robot", "translate this pdf to spanish", "summarize my meeting recording and email it", "make my video smaller for whatsapp", "make a png from this heic", "turn this photo into a pencil sketch", "shrink a photo to 500 kb", "translate this menu into french", "shrink my photo if it's over 2 MB and email it", "blur the faces on every page of this pdf"] { if let c = ChainPlanner.guess(a)?.chain { print("LAB name \(a) => \(c.name) \(c.steps.map { $0.block.rawValue + " " + $0.settings.sorted { $0.key < $1.key }.map { $0.key + "=" + $0.value }.joined(separator: ",") })") } }
for r in RuleRequests.all { let got = ChainPlanner.guess(r.ask).map { RuleRequests.told($0.chain) } ?? "nothing"; print("LAB rule \(got == r.want ? "ok  " : "MISS") \(r.ask) -> \(got)") }
let h = PlannerRequests.heldOut, w = h.filter { Corpus.miss($0) != nil }.count
print("LAB held out \\(h.count - w)/\\(h.count) = \\(Int(100 * Double(h.count - w) / Double(h.count)))% (its misses are never printed)")
''')
open(out + '/Package.swift', 'w').write('''// swift-tools-version:5.9
import PackageDescription
let package = Package(name: "lab", targets: [.executableTarget(name: "lab")])
''')

# The app's older planner tests, lifted the same way: each test function that asks the planner something and needs nothing else.
def match(src, i):
    d = 0; k = src.index('{', i); s = False
    while True:
        c = src[k]
        if s:
            if c == '\\': k += 1
            elif c == '"': s = False
        elif c == '"': s = True
        elif src.startswith('//', k): k = src.index('\n', k); continue
        elif c == '{': d += 1
        elif c == '}':
            d -= 1
            if d == 0: return k + 1
        k += 1
tests, skipped = [], []
T = 'ios/HandyToolsTests/'
for f in ('ChainRunnerTests.swift', 'EngineTests.swift', 'PlanCompleteTests.swift'):
    src = read(T + f)
    for m in re.finditer(r'^(?:@MainActor )?(?:final )?class (\w+): XCTestCase', src, flags=re.M):
        body = src[m.start():match(src, m.start())]
        helpers = ''.join(body[h.start():match(body, h.start())] + '\n' for h in re.finditer(r'^    private (?:static )?func \w+', body, flags=re.M) if re.search(r'ChainPlanner|PlanCheck|PlanComplete|Block|Chain', body[h.start():match(body, h.start())]) and not re.search(r'UIImage|SampleAssets|Data\(|URL|ChainPayload', body[h.start():match(body, h.start())]))
        fs = []
        for h in re.finditer(r'^    (?:@MainActor )?func (test\w+)', body, flags=re.M):
            b = body[h.start():match(body, h.start())]
            if not re.search(r'ChainPlanner\.|PlanCheck\.|PlanComplete\.', b) and f != 'PlanCompleteTests.swift': continue
            if re.search(r'SampleAssets|UIImage|PDFDocument|ChainPayload|Chain\.imported|shareText|ChainRunner\.|ChainExtras|SmartRuns|ToolSchedules|ChainStore|ThinkingEngine|TextTidy|DataGrab|ChainMedia|Understand\.|TOOLS|ChainShare|PhotoFinder|RunningList\.[^d]|ReminderMaker|ChainText\.(?!savedName|toolName|autoName|sentence|displayName|languages|faceEmojis)', b): skipped.append(h.group(1)); continue
            fs.append(b)
        if fs: tests.append(f'final class {m.group(1)}: XCTestCase {{\n{helpers}{chr(10).join(fs)}\n}}')
os.makedirs(out + '/Tests/labTests', exist_ok=True)
open(out + '/Tests/labTests/ShowOnce.swift', 'w').write(read(T + 'ShowOnceReadTests.swift').replace('@testable import HandyTools', '@testable import lab'))
open(out + '/Tests/labTests/Old.swift', 'w').write('import XCTest\n@testable import lab\n\n' + '\n\n'.join(tests))
open(out + '/Package.swift', 'w').write('''// swift-tools-version:5.9
import PackageDescription
let package = Package(name: "lab", targets: [.executableTarget(name: "lab"), .testTarget(name: "labTests", dependencies: ["lab"])])
''')
print('LAB old tests lifted:', sum(t.count('func test') for t in tests), 'skipped (need the app):', ', '.join(skipped))
