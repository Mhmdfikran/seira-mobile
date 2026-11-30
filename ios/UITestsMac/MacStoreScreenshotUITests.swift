import XCTest

/// Photographs the Mac App Store listing in the Mac Catalyst app from the bundled ListingPreview
/// fleets. The workflow sets STORE_WINDOW (`<width>x<height>` in scene points) through
/// TEST_RUNNER_STORE_WINDOW. Each attachment is named `mac-<language>-<shot>` and holds the app
/// window with its title bar.
final class MacStoreScreenshotUITests: XCTestCase {
    private var windowSize: String {
        ProcessInfo.processInfo.environment["STORE_WINDOW"] ?? "1870x1169"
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

        let approval = launchFleet(language: language, advanced: true)
        openChat("Scout", in: approval)
        selectThread("preview-thread-scout", in: approval)
        _ = approval.buttons["Allow"].waitForExistence(timeout: 10)
        pause(1)
        capture("02-approval", language: language, in: approval)

        if selectThread("preview-thread-invoices", in: approval) {
            _ = approval.staticTexts.containing(NSPredicate(format: "label CONTAINS 'INV-1042'")).firstMatch
                .waitForExistence(timeout: 10)
            pause(2)
            capture("04-live", language: language, in: approval)
        }
        approval.terminate()

        let look = launchFleet(language: language)
        openChangeLook("Scout", in: look)
        pause(2)
        capture("05-look", language: language, in: look)
        look.terminate()
    }

    @MainActor
    private func launchFleet(language: String, advanced: Bool = false) -> XCUIApplication {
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
            "-store-window-size", windowSize
        ]
        if advanced { arguments += ["-companion.prefs.advancedMode", "YES"] }
        if language == "id" { arguments.append("-listing-id") }
        app.launchArguments = arguments
        app.launch()
        app.activate()
        XCTAssertTrue(app.buttons["chat-row.preview-scout"].waitForExistence(timeout: 30), "Scout is on the roster")
        pause(6)
        return app
    }

    @MainActor
    private func openChat(_ name: String, in app: XCUIApplication) {
        let input = app.descendants(matching: .any)["message-input"]
        let row = app.buttons["chat-row.preview-\(name.lowercased())"]
        for _ in 0..<3 where !input.exists {
            if row.exists { row.tap() }
            _ = input.waitForExistence(timeout: 4)
        }
        XCTAssertTrue(input.exists, "\(name)'s chat opened")
    }

    /// The chat has no thread switcher: go Home, open Scout's threads from the
    /// chevron of its Advanced row, then open the thread.
    @MainActor @discardableResult
    private func selectThread(_ id: String, in app: XCUIApplication) -> Bool {
        let thread = app.buttons["thread.\(id)"]
        let toggle = app.buttons["row-threads-toggle.preview-scout"]
        if !toggle.exists, app.buttons["Back"].waitForExistence(timeout: 10) {
            app.buttons["Back"].tap()
        }
        guard toggle.waitForExistence(timeout: 10) else {
            XCTFail("Scout has no threads chevron")
            return false
        }
        if !thread.exists { toggle.tap() }
        guard thread.waitForExistence(timeout: 5) else {
            XCTFail("\(id) is not in the thread list")
            return false
        }
        thread.tap()
        pause(2)
        return true
    }

    /// On a Mac the context menu of a home tile opens with a secondary click, as a menu.
    @MainActor
    private func openChangeLook(_ name: String, in app: XCUIApplication) {
        let tile = app.buttons["chat-row.preview-\(name.lowercased())"]
        guard tile.waitForExistence(timeout: 10) else {
            XCTFail("\(name) is not on the home list")
            return
        }
        let menuItem = app.menuItems["Change look"]
        let button = app.buttons["Change look"]
        for _ in 0..<3 where !menuItem.exists && !button.exists {
            tile.rightClick()
            _ = menuItem.waitForExistence(timeout: 5)
        }
        if menuItem.exists {
            menuItem.click()
        } else if button.exists {
            button.tap()
        } else {
            XCTFail("The context menu has no Change look")
            return
        }
        let hair = app.buttons["Hair"]
        if hair.waitForExistence(timeout: 5) { hair.tap() }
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
