import XCTest

/// Photographs the Mac App Store listing in the Mac Catalyst app from the bundled ListingPreview
/// fleets. The workflow sets STORE_WINDOW_FRAME (`<x>,<y>,<width>,<height>`, see
/// `-store-window-frame`) through TEST_RUNNER_STORE_WINDOW_FRAME. Each attachment is named
/// `mac-<language>-<shot>` and holds the app window with its title bar.
///
/// The test does not click: on the 1x display of a CI Mac, XCUITest clicks did not reach the app
/// (Xcode 27.1). Launch arguments open each screen.
final class MacStoreScreenshotUITests: XCTestCase {
    private var windowFrame: String {
        ProcessInfo.processInfo.environment["STORE_WINDOW_FRAME"] ?? "240,90,1870,1169"
    }

    override func setUp() {
        continueAfterFailure = true
    }

    @MainActor func testEnglishListing() { photographListing(language: "en") }

    @MainActor func testIndonesianListing() { photographListing(language: "id") }

    @MainActor
    private func photographListing(language: String) {
        let home = launchFleet(language: language, advanced: true)
        capture("01-home", language: language, in: home)
        let screen = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        screen.name = "debug-mac-\(language)-screen"
        screen.lifetime = .keepAlways
        add(screen)
        home.terminate()

        let approval = launchFleet(language: language, advanced: true, route: ["-open-thread", "preview-thread-scout"])
        XCTAssertTrue(approval.buttons["Allow"].waitForExistence(timeout: 15), "Scout's approval card is open")
        pause(2)
        capture("02-approval", language: language, in: approval)
        approval.terminate()

        let live = launchFleet(language: language, advanced: true, route: ["-open-thread", "preview-thread-invoices"])
        XCTAssertTrue(
            live.staticTexts.containing(NSPredicate(format: "label CONTAINS 'INV-1042'")).firstMatch
                .waitForExistence(timeout: 15),
            "The invoices thread is open"
        )
        pause(2)
        capture("04-live", language: language, in: live)
        live.terminate()

        let look = launchFleet(language: language, route: ["-open-change-look", "preview-scout"])
        XCTAssertTrue(look.buttons["Hair"].waitForExistence(timeout: 15), "Change look is open on Hair")
        pause(2)
        capture("05-look", language: language, in: look)
        look.terminate()
    }

    @MainActor
    private func launchFleet(language: String, advanced: Bool = false, route: [String] = []) -> XCUIApplication {
        let app = XCUIApplication()
        app.terminate()
        var arguments = [
            "-AppleLanguages", "(en)", "-AppleLocale", "en_US",
            "-AppleInterfaceStyle", "Dark",
            "-ApplePersistenceIgnoreState", "YES",
            "-companion.prefs.appearance", "dark",
            "-companion.prefs.islandIntro", "never",
            "-companion.onboarding.welcomeSeen", "YES",
            "-companion.onboarding.notificationsSeen", "YES",
            "-store-preview", "-listing-preview", "-store-no-activities",
            "-store-window-frame", windowFrame
        ]
        if advanced { arguments += ["-companion.prefs.advancedMode", "YES"] }
        if language == "id" { arguments.append("-listing-id") }
        app.launchArguments = arguments + route
        app.launch()
        app.activate()
        XCTAssertTrue(app.windows.firstMatch.waitForExistence(timeout: 30), "The app has a window")
        pause(6)
        return app
    }

    private func pause(_ seconds: TimeInterval) {
        let wait = expectation(description: "pause")
        wait.isInverted = true
        waitForExpectations(timeout: seconds)
    }

    @MainActor
    private func capture(_ shot: String, language: String, in app: XCUIApplication) {
        let windows = app.windows.allElementsBoundByIndex.filter { $0.exists && !$0.frame.isEmpty }
        let window = windows.max { $0.frame.width * $0.frame.height < $1.frame.width * $1.frame.height }
            ?? app.windows.firstMatch
        let screenshot = window.screenshot()
        print("mac-\(language)-\(shot): window \(window.frame), image \(screenshot.image.size) at \(screenshot.image.scale)x")
        let attachment = XCTAttachment(screenshot: screenshot)
        attachment.name = "mac-\(language)-\(shot)"
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
