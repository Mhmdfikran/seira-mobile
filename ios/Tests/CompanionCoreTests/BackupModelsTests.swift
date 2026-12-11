import Foundation
import XCTest
@testable import CompanionCore

final class BackupModelsTests: XCTestCase {
    private func decode<T: Decodable>(_ type: T.Type, _ json: String) throws -> T {
        try JSONDecoder().decode(T.self, from: Data(json.utf8))
    }

    private func bot(_ fallback: String = "") throws -> Bot {
        try decode(Bot.self, ##"{"id":"b1","threadId":"t1","name":"Scout","title":"","description":"","notifications":true,"color":"#000000","unread":false,"createdAt":1.0,"modelSelection":{"instanceId":"claude","model":"opus"}"## + fallback + "}")
    }

    private func instance(_ id: String, _ driver: String, _ options: String, access: String? = nil) throws -> Instance {
        try decode(Instance.self, #"{"instanceId":""# + id + #"","driverKind":""# + driver + #"","snapshot":{"state":"available","authenticated":true},"models":{"default":"opus","options":["# + options + "]}" + (access.map { #","access":""# + $0 + #"""# } ?? "") + "}")
    }

    func testANewBackupNeverRepeatsTheMainModel() throws {
        let claude = try instance("claude", "claudeAgent", #"{"id":"opus","label":"Opus"},{"id":"sonnet","label":"Sonnet"},{"id":"x","label":"X","orgBlocked":true}"#)
        XCTAssertEqual(BackupModels.adding(try bot(), instanceId: "claude", [claude]), [BackupModel(instanceId: "claude", model: "sonnet")])
        let full = try bot(#","fallback":[{"instanceId":"claude","model":"sonnet"}]"#)
        XCTAssertNil(BackupModels.adding(full, instanceId: "claude", [claude]))
        XCTAssertEqual(BackupModels.models(for: full, at: 0, [claude]).map(\.id), ["sonnet"])
    }

    func testRemovingAndSwitchingKeepTheOtherBackups() throws {
        let two = try bot(#","fallback":[{"instanceId":"codex","model":"gpt"},{"instanceId":"claude","model":"sonnet"}]"#)
        XCTAssertEqual(BackupModels.removing(two, at: 0), [BackupModel(instanceId: "claude", model: "sonnet")])
        XCTAssertEqual(BackupModels.removing(two, at: 5).count, 2)
        XCTAssertEqual(
            BackupModels.withModel(two, at: 1, model: "haiku"),
            [BackupModel(instanceId: "codex", model: "gpt"), BackupModel(instanceId: "claude", model: "haiku")]
        )
    }

    func testKeepWarmReadsOffWhenTheWorkspaceOmitsIt() throws {
        XCTAssertEqual(try decode(ConfigStatus.self, #"{"cacheKeepWarm":{"enabled":true}}"#).cacheKeepWarm?.enabled, true)
        XCTAssertEqual(try decode(ConfigStatus.self, #"{"cacheKeepWarm":{}}"#).cacheKeepWarm?.enabled, false)
        XCTAssertNil(try decode(ConfigStatus.self, "{}").cacheKeepWarm)
    }

    func testNotesFollowDesktop() throws {
        let main = try instance("claude", "claudeAgent", #"{"id":"opus","label":"Opus"}"#)
        let other = try instance("claude2", "claudeAgent", #"{"id":"opus","label":"Opus"}"#)
        let api = try instance("claude3", "claudeAgent", #"{"id":"opus","label":"Opus"}"#, access: "api")
        XCTAssertEqual(BackupModels.note(main: main, backup: main), .sameAccount)
        XCTAssertEqual(BackupModels.note(main: main, backup: other), .otherSignIn)
        XCTAssertNil(BackupModels.note(main: main, backup: api))
    }
}
