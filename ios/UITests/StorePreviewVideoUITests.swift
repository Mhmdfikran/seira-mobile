import XCTest

/// Plays the App Store preview take from the bundled ListingPreview fleets with `-listing-demo`.
/// The workflow records the simulator screen while the test runs and sets STORE_DEVICE
/// (`iphone` or `ipad`) through TEST_RUNNER_STORE_DEVICE. Each clip of the take is a pair of
/// attachments `mark-<device>-<language>-in` and `-out` that hold the Unix time in seconds.
/// `ios/AppStore/tools/previews.mjs` cuts the recording at those times.
final class StorePreviewVideoUITests: XCTestCase {
    private var device: String {
        ProcessInfo.processInfo.environment["STORE_DEVICE"] ?? "iphone"
    }

    private var isPad: Bool { device == "ipad" }

    override func setUpWithError() throws {
        try XCTSkipIf(
            ProcessInfo.processInfo.environment["STORE_DEVICE"] == nil,
            "Only the store-previews job records the take; it is too slow for the UI test run."
        )
        continueAfterFailure = false
        XCUIDevice.shared.orientation = .portrait
    }

    @MainActor func testEnglishPreview() { recordTake(language: "en") }

    @MainActor func testIndonesianPreview() { recordTake(language: "id") }

    @MainActor
    private func recordTake(language: String) {
        allowLiveActivities(language: language)

        let app = launch(language: language, demo: true)
        let scout = app.buttons["chat-row.preview-scout"].firstMatch
        let input = app.descendants(matching: .any)["message-input"]
        pause(4)

        mark("in", language)
        pause(isPad ? 3 : 2)
        // A tap can be lost on a busy simulator: tap again until the chat shows, at most three times.
        for _ in 0..<3 where !input.exists {
            if scout.exists { scout.tap() }
            _ = input.waitForExistence(timeout: 4)
        }
        XCTAssertTrue(input.exists, "Scout's chat opened")
        let allow = app.buttons["Allow"].firstMatch
        XCTAssertTrue(allow.waitForExistence(timeout: 20), "The approval card arrived")
        pause(1.5)
        allow.tap()
        let table = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'INV-1043'")).firstMatch
        XCTAssertTrue(table.waitForExistence(timeout: 20), "The reply with the table arrived")
        pause(2.5)
        mark("out", language)

        XCUIDevice.shared.press(.home)
        pause(1)
        // iPhone simulator, iOS 27.2: the Lock Screen still showed the Live Activity prompt after
        // the warm-up, and recordVideo stopped updating after the wake. The iPhone take ends on the island.
        if isPad {
            pressSideButton()
            pause(2)
            pressSideButton()
            pause(1.5)
            mark("in", language)
            pause(4.5)
            mark("out", language)
        } else {
            mark("in", language)
            pause(1.5)
            let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
            springboard.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.035)).press(forDuration: 1.5)
            pause(2.5)
            mark("out", language)
        }
        XCUIDevice.shared.press(.home)
        app.terminate()
    }

    /// The first Live Activity of an install asks for permission. A take without the
    /// prompt needs one earlier launch that answers it.
    @MainActor
    private func allowLiveActivities(language: String) {
        let app = launch(language: language, demo: false)
        pause(5)
        XCUIDevice.shared.press(.home)
        pause(2)
        tapAllowOnSpringboard()
        pressSideButton()
        pause(2)
        pressSideButton()
        pause(2)
        tapAllowOnSpringboard()
        XCUIDevice.shared.press(.home)
        pause(1)
        app.terminate()
    }

    private func tapAllowOnSpringboard() {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for label in ["Always Allow", "Allow"] {
            let button = springboard.buttons.matching(identifier: label).firstMatch
            if button.waitForExistence(timeout: 2) {
                button.tap()
                return
            }
        }
    }

    @MainActor
    private func launch(language: String, demo: Bool) -> XCUIApplication {
        let app = XCUIApplication()
        app.terminate()
        app.launchArguments = [
            "-AppleLanguages", "(en)", "-AppleLocale", "en_US",
            "-companion.prefs.islandIntro", "never",
            "-companion.onboarding.welcomeSeen", "YES",
            "-companion.onboarding.notificationsSeen", "YES",
            "-companion.prefs.advancedMode", "YES",
            "-companion.thread.lastOpened.15:preview-currentpreview-scout", "preview-thread-scout",
            "-store-preview", "-listing-preview"
        ]
        if demo { app.launchArguments.append("-listing-demo") }
        if language == "id" { app.launchArguments.append("-listing-id") }
        app.launch()
        if app.buttons["Connect computer"].exists {
            app.terminate()
            app.launch()
        }
        XCTAssertTrue(app.buttons["chat-row.preview-scout"].firstMatch.waitForExistence(timeout: 20), "Scout is on the roster")
        return app
    }

    private func pressSideButton() {
        let lock = NSSelectorFromString("pressLockButton")
        if XCUIDevice.shared.responds(to: lock) {
            _ = XCUIDevice.shared.perform(lock)
        }
    }

    private func pause(_ seconds: TimeInterval) {
        let wait = expectation(description: "pause")
        wait.isInverted = true
        waitForExpectations(timeout: seconds)
    }

    private func mark(_ edge: String, _ language: String) {
        let attachment = XCTAttachment(string: String(format: "%.3f", Date().timeIntervalSince1970))
        attachment.name = "mark-\(device)-\(language)-\(edge)"
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
