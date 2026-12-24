"""Builds the sentence decision (Wish) on Linux with the planner's own rules, against the app's source files, and prints its answers for wishes.tsv
and withfile.tsv. What only draws or words a plan (Describe, PlanFill) is a small stand-in here; the app's own run is the judge."""
import os, re, sys, subprocess, glob
E = 'ios/HandyTools/Engines/'; out = sys.argv[1]
subprocess.run([sys.executable, '.github/planner-lab/build.py', out], check=True)
src = out + '/Sources/lab'; read = lambda p: open(p, encoding='utf-8').read()
for f in glob.glob(src + '/*.swift'):
    if not f.endswith('/Model.swift'): os.remove(f)
subprocess.run(['rm', '-rf', out + '/Tests'])
for f in 'PlanKeep PlanProof PlanSaid PlanCheck PlanComplete PlanReader ChainPlanner RuleWords Rx SpeedWords QuickAnswer NearTools HomeShelves MRZ WhatIsIt WhatIsItModel WhatIsItType WhatIsItJobs Wish'.split():
    open(f'{src}/{f}.swift', 'w').write(read(E + f + '.swift'))
def block(s, start):
    i = s.index(start); d = 0; k = s.index('{', i)
    while True:
        d += (s[k] == '{') - (s[k] == '}'); k += 1
        if d == 0: return s[i:k]
def decl(s, start):
    """A one-line or bracketed `static let`."""
    i = s.index(start); e = s.index('\n', i); t = s[i:e]
    if t.count('[') > t.count(']'): e = s.index('\n    ]', i) + 6
    return s[i:e]
cr = read(E + 'ChainRunner.swift'); m = read(src + '/Model.swift'); more = ''
for name in ('sizes', 'speedRate', 'languageName'):
    if f'static func {name}(' not in m[m.index('enum ChainText {'):]: more += block(cr, f'static func {name}(') + '\n'
if 'static let speeds' not in m: more += decl(cr, 'static let speeds') + '\n'
m = m.replace('enum ChainText {\n', 'enum ChainText {\n' + more, 1).replace('enum ChainImage {\n', 'enum ChainImage {\n' + block(cr, 'static func limitLabel(') + '\n', 1)
open(src + '/Model.swift', 'w').write(m)
ms = read(E + 'MeaningSearch.swift'); app = read('ios/HandyTools/App.swift'); tools = re.findall(r'^\s+Tool\(id: "(\w+)",\s*name: "([^"]*)",\s*blurb: "([^"]*)"', app, re.M)
open(src + '/Stubs.swift', 'w').write('import Foundation\nenum MeaningSearch { ' + block(ms, 'static func stem(') + ' }\nstruct Tool { let id, name, blurb: String }\nlet TOOLS: [Tool] = [' + ', '.join('Tool(id: "%s", name: "%s", blurb: "%s")' % t for t in tools) + ']\n'
    'enum ToolHandoff { ' + block(read(E + 'ToolHandoff.swift'), 'static func tools(for kind') + ' }\nextension Chain { var unavailable: String? { nil }\n    var ends: ChainKind? { steps.isEmpty ? nil : steps.reduce(startsWith ?? .image) { k, s in s.gives(from: k) ?? s.block.gives } } }\n'
    'enum ReminderWords { ' + block(read(E + 'ReminderWords.swift'), 'static func isReminder(') + ' }\nenum Respeed { static func limited(_ r: Double) -> Double { r } }\nenum SpeedRows { static func words(_ r: Double) -> String { "\\(r)" } }\n' + '''
enum Describe {
    struct Ask { let question: String; let first: (String, String); let second: (String, String) }
    struct Plan { var chain: Chain; var sure: Bool; var not: [String] = []; var elsewhere: String? = nil; var unlocks = false; var near: [String] = []; var more: [String] = [] }
    indirect enum Said { case ask(Ask), plan(Plan), own(String, not: [String], near: [String], steps: Plan?), none(cannot: [String], near: [String], maybe: Plan?) }
    struct Line { let text: String }
    static func lines(_ c: Chain) -> [Line] { c.steps.map { Line(text: $0.block.title) } }
    static func defaults(_ b: Block) -> [String: String] { [:] }
    static func read(_ s: String) -> Said { .none(cannot: [], near: [], maybe: nil) }
}
enum PlanFill {
    static func words(_ s: String) -> String? { nil }
    static func tongue(_ s: String) -> String? { nil }
    static func put(_ c: Chain, _ s: ChainStep) -> Chain? { var n = c; n.steps.append(s); return n }
    static func more(_ ask: String, _ c: Chain, _ not: [String]) -> [String] { [] }
}
''')
open(src + '/main.swift', 'w').write(read('.github/what-lab/wish.swift'))
open(out + '/Package.swift', 'w').write('// swift-tools-version:5.9\nimport PackageDescription\nlet package = Package(name: "lab", targets: [.executableTarget(name: "lab")])\n')
