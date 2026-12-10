"""Regenerate the iOS and Android corpus tests from corpus.json:  python3 tools/scamcheck/make_tests.py"""
import json, os
HERE = os.path.dirname(os.path.abspath(__file__)); ROOT = os.path.join(HERE, "..", "..")
a = json.load(open(os.path.join(HERE, "corpus.json"), encoding="utf-8"))
def esc(s): return s.replace('\\', '\\\\').replace('"', '\\"').replace('\n', '\\n').replace('$', '\\$')
def sw(s): return s.replace('\\', '\\\\').replace('"', '\\"').replace('\n', '\\n')
swift_cases = ",\n".join(f'        ("{c["kind"]}", "{c["expect"]}", "{sw(c["text"])}")' for c in a)
open(os.path.join(ROOT, "ios/HandyToolsTests/ScamCorpusTests.swift"), "w", encoding="utf-8").write(f'''import XCTest
@testable import HandyTools

/// Real-world scam and everyday messages (10 Dec audit). Generated from tools/scamcheck/corpus.json by
/// tools/scamcheck/make_tests.py. "scam" must read Likely a scam; "flag" at least Suspicious; "ok" must not read Likely a scam.
final class ScamCorpusTests: XCTestCase {{
    static let cases: [(String, String, String)] = [
{swift_cases}
    ]

    func testEveryRealMessage() {{
        var wrong: [String] = []
        for (kind, expect, text) in Self.cases {{
            let r = ScamAnalyzer.analyze(text)
            let good: Bool
            switch expect {{
            case "scam": good = r.verdict == .likelyScam
            case "flag": good = r.verdict != .lowRisk
            default: good = r.verdict != .likelyScam
            }}
            if !good {{ wrong.append("\\(kind): wanted \\(expect), got \\(r.verdict.rawValue) (\\(r.score)) \\(r.findings.map(\\.title))") }}
        }}
        XCTAssertTrue(wrong.isEmpty, "\\(wrong.count) of \\(Self.cases.count) wrong:\\n" + wrong.joined(separator: "\\n"))
    }}
}}
''')
kt_cases = ",\n".join(f'        Triple("{c["kind"]}", "{c["expect"]}", "{esc(c["text"])}")' for c in a)
os.makedirs(os.path.join(ROOT, "android/app/src/test/java/com/handytools/app/tools/shield"), exist_ok=True)
open(os.path.join(ROOT, "android/app/src/test/java/com/handytools/app/tools/shield/ScamCorpusTest.kt"), "w", encoding="utf-8").write(f'''package com.handytools.app.tools.shield

import org.junit.Assert.assertTrue
import org.junit.Test

/** Real-world scam and everyday messages (10 Dec audit), the same set the iPhone runs. Generated from
 *  tools/scamcheck/corpus.json by tools/scamcheck/make_tests.py. */
class ScamCorpusTest {{
    private val cases = listOf(
{kt_cases}
    )

    @Test fun everyRealMessage() {{
        val wrong = cases.mapNotNull {{ (kind, expect, text) ->
            val r = ScamAnalyzer.analyze(text)
            val good = when (expect) {{
                "scam" -> r.verdict == ScamAnalyzer.Verdict.LIKELY_SCAM
                "flag" -> r.verdict != ScamAnalyzer.Verdict.LOW_RISK
                else -> r.verdict != ScamAnalyzer.Verdict.LIKELY_SCAM
            }}
            if (good) null else "$kind: wanted $expect, got ${{r.verdict}} (${{r.score}}) ${{r.findings.map {{ it.title }}}}"
        }}
        assertTrue("${{wrong.size}} of ${{cases.size}} wrong:\\n" + wrong.joinToString("\\n"), wrong.isEmpty())
    }}
}}
''')
print(len(a), "cases written")
