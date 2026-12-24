"""Builds the sentence decision (Wish) on Linux with the planner's own rules, against the app's source files, and scores it on wishes.tsv and withfile.tsv."""
import os, re, sys, subprocess, glob
E = 'ios/HandyTools/Engines/'; out = sys.argv[1]
subprocess.run([sys.executable, '.github/planner-lab/build.py', out], check=True)
src = out + '/Sources/lab'; read = lambda p: open(p, encoding='utf-8').read()
for f in ('Requests', 'RuleRequests', 'Corpus', 'main', 'ShowOnce'):
    if os.path.exists(f'{src}/{f}.swift'): os.remove(f'{src}/{f}.swift')
for d in glob.glob(out + '/Tests'): subprocess.run(['rm', '-rf', d])
for f in ('Describe', 'PlanFill', 'PlanKeep', 'PlanProof', 'PlanSaid', 'PlanCheck', 'PlanComplete', 'PlanReader', 'ChainPlanner', 'RuleWords', 'Rx', 'SpeedWords', 'QuickAnswer', 'ReminderWords', 'NearTools', 'HomeShelves', 'MRZ', 'WhatIsIt', 'WhatIsItModel', 'WhatIsItType', 'WhatIsItJobs', 'Wish'):
    if os.path.exists(E + f + '.swift'): open(f'{src}/{f}.swift', 'w').write(read(E + f + '.swift'))
ms = read(E + 'MeaningSearch.swift'); i = ms.index('static func stem('); d = 0; k = ms.index('{', i)
while True:
    d += (ms[k] == '{') - (ms[k] == '}'); k += 1
    if d == 0: break
app = read('ios/HandyTools/App.swift'); tools = re.findall(r'^\s+Tool\(id: "(\w+)",\s*name: "([^"]*)",\s*blurb: "([^"]*)"', app, re.M)
ho = read(E + 'ToolHandoff.swift'); a = ho.index('nonisolated static func tools(for kind'); b = ho.index('\n    }\n', a) + 7
open(src + '/Stubs.swift', 'w').write('import Foundation\nenum MeaningSearch { ' + ms[i:k] + ' }\nstruct Tool { let id, name, blurb: String }\nlet TOOLS: [Tool] = [' + ', '.join('Tool(id: "%s", name: "%s", blurb: "%s")' % t for t in tools) + ']\n'
    'enum ToolHandoff { ' + ho[a:b].replace('nonisolated ', '') + ' }\nextension Chain { var unavailable: String? { nil } }\nextension Block { var unavailable: String? { nil } }\n')
open(src + '/main.swift', 'w').write(read('.github/what-lab/wish.swift'))
open(out + '/Package.swift', 'w').write('// swift-tools-version:5.9\nimport PackageDescription\nlet package = Package(name: "lab", targets: [.executableTarget(name: "lab")])\n')
