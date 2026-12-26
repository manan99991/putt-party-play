"""Builds the pure half of "what is this" on Linux, against the app's own source files, and prints its answers for the made set."""
import os, shutil, sys
E = 'ios/HandyTools/Engines/'; out = sys.argv[1]; src = out + '/Sources/lab'; os.makedirs(src, exist_ok=True)
read = lambda p: open(p, encoding='utf-8').read()
for f in ('WhatIsIt', 'WhatIsItModel', 'WhatIsItType', 'WhatIsItJobs', 'WhatIsItHints', 'MRZ'): open(f'{src}/{f}.swift', 'w').write(read(E + f + '.swift'))
open(src + '/main.swift', 'w').write(read('.github/what-lab/lab.swift'))
open(out + '/Package.swift', 'w').write('// swift-tools-version:5.9\nimport PackageDescription\nlet package = Package(name: "lab", targets: [.executableTarget(name: "lab")])\n')
