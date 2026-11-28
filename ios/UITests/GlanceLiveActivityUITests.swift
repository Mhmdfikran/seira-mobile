import XCTest

/// Runs against the bundled ApprovalPreview fleet with `-glance-preview`: one bot asks to run a
/// short command. The app starts the Glance Live Activity; the test sends the app to the Home
/// screen and photographs the Dynamic Island and the lock screen. Nothing is answered.
final class GlanceLiveActivityUITests: XCTestCase {
    @MainActor
    func testGlanceShowsOneActivityInTheIslandAndOnTheLockScreen() {
        continueAfterFailure = true
        let app = XCUIApplication()
        app.terminate()
        app.launchArguments = [
            "-store-preview", "-approval-preview", "-glance-preview",
            "-AppleLanguages", "(en)", "-AppleLocale", "en_US",
            "-companion.prefs.islandIntro", "never",
            "-companion.onboarding.welcomeSeen", "YES",
            "-companion.onboarding.notificationsSeen", "YES"
        ]
        app.launch()
        XCTAssertTrue(app.buttons["chat-row.preview-mochi"].waitForExistence(timeout: 15), "the preview bot is on the roster")
        pause(6)
        capture("In the app")

        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        XCUIDevice.shared.press(.home)
        allowLiveActivities(on: springboard, wait: 3)
        pause(3)
        capture("Dynamic Island compact")

        springboard.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.035)).press(forDuration: 1.5)
        pause(2)
        capture("Dynamic Island expanded")

        XCUIDevice.shared.press(.home)
        pause(1)
        pressSideButton()
        pause(2)
        pressSideButton()
        pause(3)
        allowLiveActivities(on: springboard, wait: 3)
        capture("Lock screen")
        XCUIDevice.shared.press(.home)
    }

    /// Launches once for each fixed scene (`-glance-scene`), so no paired computer is needed, and
    /// photographs the compact island, the expanded island and the lock screen for it. The minimal
    /// form shows only beside another app's activity and cannot be reached alone. The app writes what
    /// each activity request did into `glance-scene-report`, and the test attaches that text.
    @MainActor
    func testGlanceShowsEveryStateInEveryForm() {
        continueAfterFailure = true
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let scenes = ["working", "approval", "question", "done", "failed", "crew", "stale"]
        for (index, scene) in scenes.enumerated() {
            let first = index == 0
            let app = XCUIApplication()
            app.terminate()
            app.launchArguments = [
                "-store-preview", "-approval-preview", "-glance-scene", scene,
                "-AppleLanguages", "(en)", "-AppleLocale", "en_US",
                "-companion.prefs.islandIntro", "never",
                "-companion.onboarding.welcomeSeen", "YES",
                "-companion.onboarding.notificationsSeen", "YES"
            ]
            app.launch()
            XCTAssertTrue(app.buttons["chat-row.preview-mochi"].waitForExistence(timeout: 15), "the preview bot is on the roster")
            pause(5)
            attachReport(of: scene, in: app)

            XCUIDevice.shared.press(.home)
            allowLiveActivities(on: springboard, wait: first ? 3 : 0)
            pause(6)
            capture("Glance \(scene): compact")

            springboard.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.035)).press(forDuration: 1.5)
            pause(2)
            capture("Glance \(scene): expanded")

            XCUIDevice.shared.press(.home)
            pause(1)
            pressSideButton()
            pause(2)
            pressSideButton()
            pause(3)
            allowLiveActivities(on: springboard, wait: first ? 3 : 0)
            capture("Glance \(scene): lock screen")
            XCUIDevice.shared.press(.home)
        }
    }

    /// The system asks once whether the app may show Live Activities. Springboard shows the
    /// question on the lock screen or over the Home screen.
    @MainActor
    private func allowLiveActivities(on springboard: XCUIApplication, wait: TimeInterval) {
        let allow = springboard.buttons.matching(NSPredicate(format: "label IN %@", ["Allow", "Always Allow"])).firstMatch
        let shown = wait > 0 ? allow.waitForExistence(timeout: wait) : allow.exists
        guard shown, allow.isHittable else { return }
        allow.tap()
        pause(2)
    }

    @MainActor
    private func attachReport(of scene: String, in app: XCUIApplication) {
        let report = app.staticTexts["glance-scene-report"]
        guard report.waitForExistence(timeout: 2) else { return }
        let text = report.label
        let attachment = XCTAttachment(string: text)
        attachment.name = "Glance \(scene): report"
        attachment.lifetime = .keepAlways
        add(attachment)
        XCTContext.runActivity(named: "Glance \(scene) report: \(text)") { _ in }
    }

    /// The first press turns the screen off. The second press wakes it on the lock screen.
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

    private func capture(_ name: String) {
        let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
