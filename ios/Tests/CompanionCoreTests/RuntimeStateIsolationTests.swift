import Foundation
import XCTest
@testable import CompanionCore

/// The operations added in 1.2.0 (pin, mark unread, move to a department) fold their
/// answer into `CompanionState`. One answer must touch only the bot it names.
///
/// These tests do not cover the switch of computer. That binding logic is in the
/// `Session` class of the app target, which the package tests cannot load.
final class RuntimeStateIsolationTests: XCTestCase {
    private func bot(
        _ id: String,
        section: String? = nil,
        approvalMode: String? = nil,
        pinned: Bool? = nil
    ) throws -> Bot {
        let sectionField = section.map { #","section":"\#($0)""# } ?? ""
        let approvalField = approvalMode.map { #","approvalMode":"\#($0)""# } ?? ""
        let pinnedField = pinned.map { #","pinned":\#($0)"# } ?? ""
        let json = #"""
        {"id":"\#(id)","threadId":"t-\#(id)","name":"\#(id)","title":"","description":"",
         "notifications":true,"color":"blue","unread":false\#(sectionField)\#(approvalField)\#(pinnedField),
         "modelSelection":{"instanceId":"i","model":"m"},"createdAt":1}
        """#
        return try JSONDecoder().decode(Bot.self, from: Data(json.utf8))
    }

    func testAnAnswerForOneBotKeepsTheApprovalLevelOfEveryOtherBot() throws {
        var state = CompanionState()
        state.apply(.bot(try bot("b1", approvalMode: "ask")))
        state.apply(.bot(try bot("b2", approvalMode: "full")))

        state.apply(.bot(try bot("b1", approvalMode: "ask", pinned: true)))

        XCTAssertEqual(state.bot("b1")?.pinned, true)
        XCTAssertEqual(state.bot("b1")?.approvalMode, "ask")
        XCTAssertEqual(state.bot("b2")?.approvalMode, "full")
        XCTAssertNotEqual(state.bot("b2")?.pinned, true)
    }
}
