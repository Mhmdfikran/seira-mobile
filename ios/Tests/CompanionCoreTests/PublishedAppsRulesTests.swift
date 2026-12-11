import Foundation
import XCTest
@testable import CompanionCore

final class PublishedAppsRulesTests: XCTestCase {
    func testOnlineNeedsNoStatusAndAnAddress() throws {
        XCTAssertTrue(PublishedAppsRules.online(try app(#"{"id":"a","url":"https://x.seira.page/"}"#)))
        XCTAssertFalse(PublishedAppsRules.online(try app(#"{"id":"a","url":"  "}"#)))
        XCTAssertFalse(PublishedAppsRules.online(try app(#"{"id":"a","url":"https://x.seira.page/","status":"taken_down"}"#)))
    }

    func testOnlyAPlainHttpsAddressOpens() {
        XCTAssertTrue(PublishedAppsRules.openable("https://abc.seira.page/"))
        XCTAssertTrue(PublishedAppsRules.openable("HTTPS://app.netlify.com/projects/x"))
        XCTAssertFalse(PublishedAppsRules.openable(nil))
        XCTAssertFalse(PublishedAppsRules.openable(""))
        XCTAssertFalse(PublishedAppsRules.openable("http://abc.seira.page/"))
        XCTAssertFalse(PublishedAppsRules.openable("javascript:alert(1)"))
        XCTAssertFalse(PublishedAppsRules.openable("https://user:pass@abc.seira.page/"))
        XCTAssertFalse(PublishedAppsRules.openable("https:///path"))
    }

    func testAskOpensThePublishingConversationWhenTheBotStillHasIt() throws {
        var owner = bot()
        owner.tasks = [try task(#"{"threadId":"t2","title":"Menu","createdAt":2}"#)]
        let chat = PublishedAppsRules.chat(for: try app(#"{"id":"a","bot":{"id":"b","name":"Ada"},"threadId":"t2"}"#), bots: [owner], rooms: [])
        XCTAssertEqual(chat?.destination, .bot(id: "b", threadId: "t2"))
    }

    func testAskFallsBackToTheRoomThenToTheBotsOwnChat() throws {
        let inRoom = PublishedAppsRules.chat(
            for: try app(#"{"id":"a","bot":{"id":"b","name":"Ada"},"threadId":"rt"}"#), bots: [bot()], rooms: [room()]
        )
        XCTAssertEqual(inRoom?.destination, .room(id: "r", threadId: "rt"))

        let gone = PublishedAppsRules.chat(
            for: try app(#"{"id":"a","bot":{"id":"b","name":"Ada"},"threadId":"deleted"}"#), bots: [bot()], rooms: [room()]
        )
        XCTAssertEqual(gone?.destination, .bot(id: "b", threadId: "t"))
    }

    func testAskIsAbsentWhenTheBotIsGoneAndNoRoomHoldsTheConversation() throws {
        let orphan = try app(#"{"id":"a","bot":{"id":"","name":""},"threadId":"t"}"#)
        XCTAssertNil(PublishedAppsRules.chat(for: orphan, bots: [bot()], rooms: [room()]))
    }

    func testRemovingDropsOnlyThatApp() throws {
        let list = try JSONDecoder().decode(PublishedAppsList.self, from: Data(#"{"apps":[{"id":"a"},{"id":"b"}],"included":{"used":2,"max":3}}"#.utf8))
        let next = PublishedAppsRules.removing("a", from: list)
        XCTAssertEqual(next.apps.map(\.id), ["b"])
        XCTAssertEqual(next.included?.used, 2)
    }

    private func app(_ json: String) throws -> PublishedApp {
        try JSONDecoder().decode(PublishedApp.self, from: Data(json.utf8))
    }

    private func task(_ json: String) throws -> BotTask {
        try JSONDecoder().decode(BotTask.self, from: Data(json.utf8))
    }

    private func bot() -> Bot {
        Bot(
            id: "b", threadId: "t", name: "Ada", title: "", description: "", notifications: true,
            color: "blue", unread: false, modelSelection: ModelSelection(instanceId: "i", model: "m"), createdAt: 1
        )
    }

    private func room() -> Room {
        Room(
            id: "r", threadId: "rt", name: "Channel", memberIds: [],
            defaultResponder: GroupResponder(kind: "all"), bulletin: "", unread: false, createdAt: 1,
            tasks: []
        )
    }
}
