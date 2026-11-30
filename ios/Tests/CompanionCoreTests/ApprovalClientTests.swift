import Foundation
import XCTest
@testable import CompanionCore

private final class ApprovalRequestStub: URLProtocol {
    static var capturedRequest: URLRequest?
    static var capturedBody: Data?
    static var responseBody = Data()

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        Self.capturedRequest = request
        Self.capturedBody = Self.readBody(from: request)
        let response = HTTPURLResponse(
            url: request.url!,
            statusCode: 200,
            httpVersion: "HTTP/1.1",
            headerFields: ["Content-Type": "application/json"]
        )!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: Self.responseBody)
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}

    private static func readBody(from request: URLRequest) -> Data? {
        if let body = request.httpBody { return body }
        guard let stream = request.httpBodyStream else { return nil }
        stream.open()
        defer { stream.close() }
        var data = Data()
        var buffer = [UInt8](repeating: 0, count: 1_024)
        while stream.hasBytesAvailable {
            let count = stream.read(&buffer, maxLength: buffer.count)
            guard count >= 0 else { return nil }
            if count == 0 { break }
            data.append(buffer, count: count)
        }
        return data
    }
}

final class ApprovalClientTests: XCTestCase {
    private var session: URLSession!
    private var client: CompanionClient!

    override func setUp() {
        super.setUp()
        ApprovalRequestStub.capturedRequest = nil
        ApprovalRequestStub.capturedBody = nil
        ApprovalRequestStub.responseBody = Data()
        let configuration = URLSessionConfiguration.ephemeral
        configuration.protocolClasses = [ApprovalRequestStub.self]
        session = URLSession(configuration: configuration)
        client = CompanionClient(
            connection: Connection(name: "Test", host: "127.0.0.1", port: 8810),
            token: "paired-token",
            session: session
        )
    }

    override func tearDown() {
        session?.invalidateAndCancel()
        session = nil
        client = nil
        super.tearDown()
    }

    func testSkillApprovalEchoesTheReviewedHash() async throws {
        let hash = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789"

        try await client.respond(
            threadId: "thread-1",
            requestId: "request-1",
            behavior: "allow",
            reviewedSha256: hash
        )

        XCTAssertEqual(ApprovalRequestStub.capturedRequest?.url?.path, "/api/threads/thread-1/respond")
        let body = try XCTUnwrap(ApprovalRequestStub.capturedBody)
        let object = try XCTUnwrap(JSONSerialization.jsonObject(with: body) as? [String: String])
        XCTAssertEqual(object["reviewedSha256"], hash)
        XCTAssertEqual(object["behavior"], "allow")
    }

    func testDenialDoesNotNeedAReviewedHash() async throws {
        try await client.respond(threadId: "thread-1", requestId: "request-1", behavior: "deny")

        let body = try XCTUnwrap(ApprovalRequestStub.capturedBody)
        let object = try XCTUnwrap(JSONSerialization.jsonObject(with: body) as? [String: String])
        XCTAssertNil(object["reviewedSha256"])
        XCTAssertEqual(object["behavior"], "deny")
    }

    func testRespondReturnsTheOutcomeTheServerReports() async throws {
        ApprovalRequestStub.responseBody = Data(#"{"ok":true,"outcome":"unavailable"}"#.utf8)

        let outcome = try await client.respond(threadId: "thread-1", requestId: "request-1", behavior: "deny")

        XCTAssertEqual(outcome, "unavailable")
    }

    func testRespondReadsBodiesWithoutAnOutcomeAsAnswered() async throws {
        ApprovalRequestStub.responseBody = Data(#"{"resolved":true}"#.utf8)

        let outcome = try await client.respond(
            threadId: "thread-1",
            requestId: "request-1",
            behavior: "answer",
            message: "Ship it"
        )

        XCTAssertNil(outcome)
    }

    func testConversationActionsKeepTheCapturedThread() async throws {
        func assertTarget(_ path: String) throws {
            XCTAssertEqual(ApprovalRequestStub.capturedRequest?.url?.path, path)
            let data = try XCTUnwrap(ApprovalRequestStub.capturedBody)
            let body = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: String])
            XCTAssertEqual(body["threadId"], "thread-a")
        }
        // The server's selected thread may have moved to B. None of these
        // requests is allowed to resolve its destination from that pointer.
        try await client.send(text: "hello", toBot: "bot-1", threadId: "thread-a")
        try assertTarget("/api/bots/bot-1/messages")
        try await client.interrupt(botId: "bot-1", threadId: "thread-a")
        try assertTarget("/api/bots/bot-1/interrupt")
        // A room's Stop names its own thread too (MOCA-148).
        try await client.interrupt(groupId: "room-1", threadId: "thread-a")
        try assertTarget("/api/groups/room-1/interrupt")
        try await client.markRead(botId: "bot-1", threadId: "thread-a")
        try assertTarget("/api/bots/bot-1/read")
        try await client.alwaysAllow(botId: "bot-1", key: "Bash:ls", threadId: "thread-a")
        try assertTarget("/api/bots/bot-1/always-allow")
        try await client.edit(botId: "bot-1", messageId: "message-a", text: "edit", threadId: "thread-a")
        try assertTarget("/api/bots/bot-1/messages/message-a/edit")
        ApprovalRequestStub.responseBody = Data(#"{"activeLeafId":"message-a"}"#.utf8)
        _ = try await client.setActiveBranch(botId: "bot-1", messageId: "message-a", threadId: "thread-a")
        try assertTarget("/api/bots/bot-1/active-branch")
    }

    // MARK: - The option a person taps

    private func sentAnswer() throws -> [String: String] {
        let body = try XCTUnwrap(ApprovalRequestStub.capturedBody)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: body) as? [String: String])
    }

    /// In Indonesian the buttons read Izinkan and Tolak. Each button still
    /// holds the card's own option, and the computer gets "allow" or "deny".
    func testATranslatedPermissionButtonSendsTheCardsOwnAnswer() async throws {
        var card = OptionCard(title: "Approval needed", subtitle: "Send the reminder email", options: ["Allow", "Deny"])
        card.requestId = "request-permission"
        card.tool = "send_email"
        card.requestType = "permission"
        let expected: [(option: String, label: OptionCard.PermissionLabel, behavior: String)] = [
            ("Allow", .allow, "allow"),
            ("Deny", .deny, "deny")
        ]

        for (option, label, behavior) in expected {
            XCTAssertEqual(OptionCard.permissionLabel(for: option, isPermission: card.isPermission), label)
            try await client.answer(
                option: option,
                isPermission: card.isPermission,
                threadId: "thread-1",
                requestId: "request-permission",
                behavior: card.responseBehavior(for: option)
            )
            XCTAssertEqual(ApprovalRequestStub.capturedRequest?.url?.path, "/api/threads/thread-1/respond")
            XCTAssertEqual(try sentAnswer(), ["requestId": "request-permission", "behavior": behavior])
        }
    }

    /// A question can offer the words "Allow" and "Deny". They are the bot's
    /// own text: the buttons show them as sent, and the answer is that text.
    func testAQuestionsAllowAndDenyAnswerWithTheirOwnWords() async throws {
        var card = OptionCard(title: "Your bot has a question", subtitle: "Which rule should the filter use?", options: ["Allow", "Deny"])
        card.requestId = "request-question"
        card.requestType = "question"

        for option in card.options {
            XCTAssertNil(OptionCard.permissionLabel(for: option, isPermission: card.isPermission), "\(option) shows as sent")
            try await client.answer(
                option: option,
                isPermission: card.isPermission,
                threadId: "thread-1",
                requestId: "request-question",
                behavior: card.responseBehavior(for: option)
            )
            XCTAssertEqual(try sentAnswer(), ["requestId": "request-question", "behavior": "answer", "message": option])
        }
    }

    /// A Live Activity button has only the ids and the option, not the card.
    /// It sends the same answers as the chat.
    func testALiveActivityAnswerSendsWhatTheChatSends() async throws {
        let hash = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789"

        try await client.answer(option: "Allow", isPermission: true, threadId: "thread-1", requestId: "request-1", reviewedSha256: hash)
        XCTAssertEqual(try sentAnswer(), ["requestId": "request-1", "behavior": "allow", "reviewedSha256": hash])

        try await client.answer(option: "Deny", isPermission: true, threadId: "thread-1", requestId: "request-1", reviewedSha256: hash)
        XCTAssertEqual(try sentAnswer(), ["requestId": "request-1", "behavior": "deny"])

        try await client.answer(option: "Allow", isPermission: false, threadId: "thread-1", requestId: "request-2")
        XCTAssertEqual(try sentAnswer(), ["requestId": "request-2", "behavior": "answer", "message": "Allow"])
    }
}
