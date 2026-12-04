import XCTest

/// A picture of every redesigned screen on iPhone and in each iPhone Duo layout, against the bundled offline
/// fleet. It checks little; the pictures are for a person to compare with the design.
final class RedesignScreensUITests: XCTestCase {
    override func tearDown() {
        XCUIDevice.shared.orientation = .portrait
        super.tearDown()
    }

    @MainActor
    func testIPhoneBasic() {
        let app = launch(advanced: false)
        shoot("01 iPhone Basic · Chats", app)
        if let tile = firstChatRow(app) {
            tile.press(forDuration: 1.0)
            shoot("02 iPhone Basic · Hold a bot", app)
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.08)).tap()
        }
        tap(app.buttons["home-menu"], app)
        shoot("03 iPhone · Computer and workspace menu", app)
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.9)).tap()
        tap(app.buttons["home-new-chat"], app)
        shoot("04 iPhone · New menu", app)
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.9)).tap()
        tap(app.buttons["tab-inbox"], app)
        shoot("05 iPhone · Inbox", app)
        tap(app.buttons["tab-automations"], app)
        shoot("06 iPhone · Automations", app)
        tap(app.buttons["tab-chats"], app)
        tap(app.buttons["home-search"], app)
        shoot("07 iPhone · Search", app)
    }

    @MainActor
    func testIPhoneChatAndProfile() {
        let app = launch(advanced: false)
        guard let row = firstChatRow(app) else { return }
        row.tap()
        _ = app.descendants(matching: .any)["message-input"].waitForExistence(timeout: 8)
        shoot("08 iPhone Basic · Chat", app)
        let pill = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Open ")).firstMatch
        tap(pill, app)
        shoot("09 iPhone · Bot profile", app)
    }

    @MainActor
    func testIPhoneAdvanced() {
        let app = launch(advanced: true)
        shoot("10 iPhone Advanced · Chats", app)
        if let row = firstChatRow(app) {
            row.tap()
            _ = app.descendants(matching: .any)["message-input"].waitForExistence(timeout: 8)
            shoot("11 iPhone Advanced · Chat", app)
        }
    }

    @MainActor
    func testIPhonePages() {
        let app = launch(advanced: false)
        tap(app.buttons["home-profile"], app)
        shoot("12 iPhone · Settings", app)
        tap(app.buttons["Back"].firstMatch, app)
        tap(app.buttons["home-menu"], app)
        tap(app.buttons["Team map"], app)
        shoot("13 iPhone · Team map", app)
        tap(app.buttons["Back"].firstMatch, app)
        tap(app.buttons["home-menu"], app)
        tap(app.buttons["Computers"], app)
        shoot("14 iPhone · Computers", app)
    }

    @MainActor
    func testIPhoneLight() {
        let app = launch(advanced: false, look: "light")
        shoot("21 iPhone light · Chats", app)
        if let row = firstChatRow(app) {
            row.tap()
            _ = app.descendants(matching: .any)["message-input"].waitForExistence(timeout: 8)
            shoot("22 iPhone light · Chat", app)
        }
    }

    @MainActor
    func testDuoClosed() {
        let app = launch(advanced: false, form: "closed")
        shoot("15 Duo closed · Chats", app)
        tap(app.buttons["tab-inbox"], app)
        shoot("16 Duo closed · Inbox", app)
        tap(app.buttons["tab-chats"], app)
        if let row = firstChatRow(app) {
            row.tap()
            _ = app.descendants(matching: .any)["message-input"].waitForExistence(timeout: 8)
            shoot("17 Duo closed · Chat beside the rail", app)
        }
    }

    @MainActor
    func testDuoTall() {
        let app = launch(advanced: true, form: "tall")
        shoot("18 Duo tall · Chats", app)
    }

    @MainActor
    func testDuoOpen() {
        let app = launch(advanced: false, form: "open")
        XCUIDevice.shared.orientation = .landscapeLeft
        Thread.sleep(forTimeInterval: 2)
        _ = app.descendants(matching: .any)["message-input"].waitForExistence(timeout: 8)
        shoot("19 Duo open · List and chat", app)
        tap(app.buttons["tab-automations"], app)
        shoot("20 Duo open · Automations and chat", app)
    }

    @MainActor
    private func launch(advanced: Bool, form: String? = nil, look: String = "dark") -> XCUIApplication {
        continueAfterFailure = true
        let app = XCUIApplication()
        app.terminate()
        var arguments = [
            "-store-preview", "-threads-preview",
            "-companion.prefs.advancedMode", advanced ? "YES" : "NO",
            "-companion.prefs.appearance", look,
            "-AppleLanguages", "(en)", "-AppleLocale", "en_US",
            "-companion.prefs.islandIntro", "never",
            "-companion.onboarding.welcomeSeen", "YES",
            "-companion.onboarding.notificationsSeen", "YES"
        ]
        if let form { arguments += ["-duo-form", form] }
        app.launchArguments = arguments
        app.launch()
        if app.buttons["Connect computer"].exists {
            app.terminate()
            app.launch()
        }
        _ = app.buttons["tab-chats"].waitForExistence(timeout: 10)
        return app
    }

    @MainActor
    private func firstChatRow(_ app: XCUIApplication) -> XCUIElement? {
        let row = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@", "chat-row.")).firstMatch
        return row.waitForExistence(timeout: 5) ? row : nil
    }

    @MainActor
    private func tap(_ element: XCUIElement, _ app: XCUIApplication) {
        guard element.waitForExistence(timeout: 5), element.isHittable else { return }
        element.tap()
        _ = app.wait(for: .runningForeground, timeout: 1)
        Thread.sleep(forTimeInterval: 0.8)
    }

    @MainActor
    private func shoot(_ name: String, _ app: XCUIApplication) {
        Thread.sleep(forTimeInterval: 0.6)
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
