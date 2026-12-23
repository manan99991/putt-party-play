#!/usr/bin/env python3
"""Fails on a new wait that could last for ever. Everything Tenzy waits for and doesn't control (Photos and iCloud, the network, maps, Vision,
Speech, Apple Intelligence, exports) goes through Deadline / PhotoFetch / ExportGuard / AIEngine.ask, which give up when nothing moves.
A wait for a person's own answer (a permission question) may take as long as it likes: mark that line  // waits: a person
Anything else that is safe for a reason of its own: say the reason after  // waits:"""
import pathlib, re, sys
root = pathlib.Path(__file__).resolve().parents[2] / "ios"
RULES = [
    ("a look at a picture without a limit: use .look([…])", r"\.perform\(\[", {"Deadline.swift"}, None),
    ("a Photos request of its own: use PhotoFetch or PhotoFinder", r"\.(requestImage|requestAVAsset|requestImageDataAndOrientation|requestExportSession|requestPlayerItem)\(", {"PhotoFinder.swift"}, None),
    ("an export without a limit: use ExportGuard.run or VideoEngine.run", r"\.export\(\)|\.export\(to:|exportAsynchronously", {"Deadline.swift"}, None),
    ("a question to the network or maps without a limit: use Deadline.wait(for: .network)", r"URLSession\.shared\.data\(|session\.data\(for|calculateETA\(\)|MKLocalSearch\([^)]*\)\.start\(\)|(reverseGeocodeLocation|geocodeAddressString)\(", set(), r"Deadline\."),
    ("a question to Apple Intelligence without a limit: use AIEngine.ask", r"session\.respond\(", {"AIEngine.swift"}, r"AIEngine\.ask"),
    ("a wait for a callback without a limit: put it in Deadline.wait or Deadline.moving", r"with(Unsafe|Checked)(Throwing)?Continuation", {"Deadline.swift", "PhotoFinder.swift"}, r"Deadline\."),
    ("a semaphore without a limit", r"\b(sem|done|semaphore|signal|crumbSignal)\.wait\(\)", set(), None),
    ("a race inside a task group waits for its loser: use Deadline.run", r"group\.addTask \{ try\? await Task\.sleep|g\.addTask \{ try await Task\.sleep", set(), None),
]
bad = []
for f in sorted(p for d in ("HandyTools", "ShareExtension", "Shared") for p in (root / d).rglob("*.swift")):
    lines = f.read_text().split("\n")
    for n, line in enumerate(lines):
        code = line.split("//")[0] if "waits:" not in line else line
        if "waits:" in line or line.lstrip().startswith("//"): continue
        for why, pat, home, ok in RULES:
            if f.name in home or not re.search(pat, code): continue
            if ok and re.search(ok, "\n".join(lines[max(0, n - 4): n + 1])): continue
            if n and "waits:" in lines[n - 1]: continue
            bad.append(f"{f.relative_to(root)}:{n + 1}: {why}\n    {line.strip()[:150]}")
print("\n".join(bad) if bad else "No endless waits: ok"); sys.exit(1 if bad else 0)
