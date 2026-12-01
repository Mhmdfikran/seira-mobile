import XCTest
final class BaseLaunchUITests: XCTestCase {
    @MainActor func testA() { check() }
    @MainActor func testB() { check() }
    @MainActor func testC() { check() }
    @MainActor func testD() { check() }
    @MainActor private func check() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.terminate()
        app.launchArguments = ["-AppleLanguages", "(en)", "-AppleLocale", "en_US"]
        app.launch()
        XCTAssertTrue(app.buttons["Connect my computer"].waitForExistence(timeout: 15))
        app.swipeUp()
    }
}
