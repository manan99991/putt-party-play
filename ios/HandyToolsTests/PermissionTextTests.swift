import XCTest
@testable import HandyTools

/// 22 Dec: a refused permission is said in the person's language, with the button that opens Tenzy's page in Settings.
@MainActor
final class PermissionTextTests: XCTestCase {
    private func inLanguage(_ code: String, _ work: () -> Void) {
        let before = Localizer.chosen
        Localizer.shared.use(code); defer { Localizer.shared.use(before) }
        work()
    }
    private let refused = ["Microphone access is off. Allow it in Settings to record.", "Location access is off. Allow it in Settings for parking, your location and speed.",
                           "Camera access is off — allow it in Settings, or pick a photo", "Allow Speech Recognition in Settings.",
                           "Tenzy isn't allowed to add to Photos. Turn it on in Settings › Apps › Tenzy › Photos — or save to Files instead.",
                           "Reminders access is off. Turn it on in Settings › Tenzy and tap again.", "Notifications are off for Tenzy. Turn them on in Settings to get the reminder.",
                           "Tenzy needs the microphone. Allow it in Settings › Tenzy › Microphone."]
    private let elsewhere = ["Couldn't run on-device dictation — your recording is fine. Turn on Dictation in Settings › General › Keyboard, let the language finish downloading, then try again.",
                             "Background App Refresh is off, so pages are only checked while Tenzy is open. Turn it on in Settings → General → Background App Refresh.",
                             "Don't see Gmail? Add it in Settings › Contacts › Accounts › Add Account › Google, and turn Contacts on.", "Those settings leave nothing to keep. Drag the handles further apart.",
                             "Saved to Photos", ""]

    func testARefusalComesWithTheWayToSettings() {
        for code in ["en", "es", "fr", "de", "it", "pt", "hi", "ja", "zh"] {
            inLanguage(code) {
                for line in refused {
                    XCTAssertTrue(SayText.opensSettings(line), "\(code): \(line)")
                    let said = L(line)
                    if code != "en" { XCTAssertNotEqual(said, line, "\(code): not translated: \(line)") }
                    XCTAssertTrue(SayText.opensSettings(said), "\(code): \(said)")   // a tool may hand over the translated line
                }
                for line in elsewhere { XCTAssertFalse(SayText.opensSettings(line), "\(code): \(line)"); XCTAssertFalse(SayText.opensSettings(L(line)), "\(code): \(L(line))") }
            }
        }
    }

    func testACallHoldingTheMicrophoneIsSaidInFullInEveryLanguage() {
        for code in ["es", "fr", "de", "it", "pt", "hi", "ja", "zh"] {
            inLanguage(code) {
                for p in [MicCheck.Problem.silent, .busy] {
                    let said = MicCheck.text(p, meanwhile: "just tap Good or Bad for now")
                    for english in ["Try again when", "Close it, then", "Or just tap"] { XCTAssertFalse(said.contains(english), "\(code): \(said)") }
                }
            }
        }
    }

    /// The first screen no longer waits for 4 MB of translations when the app is in English, and switching still works at once.
    func testSwitchingLanguageWorksStraightAway() {
        inLanguage("en") { XCTAssertEqual(L("Open Settings"), "Open Settings") }
        inLanguage("de") { XCTAssertNotEqual(L("Open Settings"), "Open Settings") }
        inLanguage("fr") { XCTAssertNotEqual(L("Open Settings"), "Open Settings") }
    }
}
