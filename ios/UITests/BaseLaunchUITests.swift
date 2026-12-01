import XCTest
final class BaseLaunchUITests: XCTestCase {
    @MainActor func testA() { run() }
    @MainActor func testB() { run() }
    @MainActor func testC() { run() }
    @MainActor func testD() { run() }
    @MainActor private func run() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.terminate()
        app.launchArguments = ["-AppleLanguages", "(en)", "-AppleLocale", "en_US"]
        app.launch()
        XCTAssertTrue(app.buttons["Connect my computer"].waitForExistence(timeout: 15))
        app.swipeUp()
    }
}
