// The Glance Live Activity's contract, compiled into the app and the widget
// extension. One activity shows the focus bot; the bot lives in the content
// state, so the activity never has to be replaced when the focus changes.
import CompanionCore
import Foundation
#if !targetEnvironment(macCatalyst)
import ActivityKit
import AppIntents

struct GlanceActivityAttributes: ActivityAttributes {
    public typealias ContentState = GlanceContent
}

/// Where the intents below reach the app. A `LiveActivityIntent` runs in the
/// app's own process, so the app sets `handler` at launch and the widget copy
/// of this type never answers anything itself.
enum GlanceAnswer {
    typealias Handler = (_ botId: String, _ threadId: String, _ requestId: String, _ allow: Bool) async -> Void
    typealias StopHandler = (_ botId: String, _ threadId: String) async -> Void
    typealias ChooseHandler = (_ botId: String, _ threadId: String, _ requestId: String, _ option: String) async -> Void
    typealias RetryHandler = (_ botId: String, _ threadId: String) async -> Void

    nonisolated(unsafe) static var handler: Handler?
    nonisolated(unsafe) static var stopHandler: StopHandler?
    nonisolated(unsafe) static var chooseHandler: ChooseHandler?
    nonisolated(unsafe) static var retryHandler: RetryHandler?
}

struct GlanceDenyIntent: LiveActivityIntent {
    static var title: LocalizedStringResource = "Deny"
    static var isDiscoverable = false

    @Parameter(title: "Bot") var botId: String
    @Parameter(title: "Thread") var threadId: String
    @Parameter(title: "Request") var requestId: String

    init() {}
    init(botId: String, threadId: String, requestId: String) {
        self.botId = botId
        self.threadId = threadId
        self.requestId = requestId
    }

    func perform() async throws -> some IntentResult {
        await GlanceAnswer.handler?(botId, threadId, requestId, false)
        return .result()
    }
}

struct GlanceAllowOnceIntent: LiveActivityIntent {
    static var title: LocalizedStringResource = "Allow once"
    static var isDiscoverable = false
    /// Security: Allow once runs a command, so the phone must be unlocked.
    static var authenticationPolicy: IntentAuthenticationPolicy = .requiresAuthentication

    @Parameter(title: "Bot") var botId: String
    @Parameter(title: "Thread") var threadId: String
    @Parameter(title: "Request") var requestId: String

    init() {}
    init(botId: String, threadId: String, requestId: String) {
        self.botId = botId
        self.threadId = threadId
        self.requestId = requestId
    }

    func perform() async throws -> some IntentResult {
        await GlanceAnswer.handler?(botId, threadId, requestId, true)
        return .result()
    }
}

struct GlanceStopIntent: LiveActivityIntent {
    static var title: LocalizedStringResource = "Stop"
    static var isDiscoverable = false

    @Parameter(title: "Bot") var botId: String
    @Parameter(title: "Thread") var threadId: String

    init() {}
    init(botId: String, threadId: String) {
        self.botId = botId
        self.threadId = threadId
    }

    func perform() async throws -> some IntentResult {
        await GlanceAnswer.stopHandler?(botId, threadId)
        return .result()
    }
}

/// Answers a question with one of its own options. The app checks that the question is still the one
/// Glance shows before it sends anything.
struct GlanceAnswerIntent: LiveActivityIntent {
    static var title: LocalizedStringResource = "Answer"
    static var isDiscoverable = false
    /// Security: this makes the bot answer or run again, so the phone must be unlocked.
    static var authenticationPolicy: IntentAuthenticationPolicy = .requiresAuthentication

    @Parameter(title: "Bot") var botId: String
    @Parameter(title: "Thread") var threadId: String
    @Parameter(title: "Request") var requestId: String
    @Parameter(title: "Answer") var option: String

    init() {}
    init(botId: String, threadId: String, requestId: String, option: String) {
        self.botId = botId
        self.threadId = threadId
        self.requestId = requestId
        self.option = option
    }

    func perform() async throws -> some IntentResult {
        await GlanceAnswer.chooseHandler?(botId, threadId, requestId, option)
        return .result()
    }
}

struct GlanceRetryIntent: LiveActivityIntent {
    static var title: LocalizedStringResource = "Try again"
    static var isDiscoverable = false
    /// Security: this makes the bot answer or run again, so the phone must be unlocked.
    static var authenticationPolicy: IntentAuthenticationPolicy = .requiresAuthentication

    @Parameter(title: "Bot") var botId: String
    @Parameter(title: "Thread") var threadId: String

    init() {}
    init(botId: String, threadId: String) {
        self.botId = botId
        self.threadId = threadId
    }

    func perform() async throws -> some IntentResult {
        await GlanceAnswer.retryHandler?(botId, threadId)
        return .result()
    }
}

#endif

extension GlanceContent {
    var look: SeiraLook {
        SeiraLook(
            hair: mascotBody ?? SeiraLookCatalog.defaultHair,
            color: SeiraLookCatalog.color(color),
            faceInk: mascotFaceColor,
            accessories: mascotAccessories ?? []
        )
    }

    var mood: CharacterMood {
        switch state {
        case .working: return .working
        case .needs: return .alerting
        case .question: return .curious
        case .failed: return .sad
        case .done: return .happy
        }
    }
}

extension GlanceOther {
    var look: SeiraLook {
        SeiraLook(
            hair: mascotBody ?? SeiraLookCatalog.defaultHair,
            color: SeiraLookCatalog.color(color),
            faceInk: mascotFaceColor,
            accessories: mascotAccessories ?? []
        )
    }

    var mood: CharacterMood {
        switch state {
        case .working: return .working
        case .needs: return .alerting
        case .question: return .curious
        case .failed: return .sad
        case .done: return .happy
        }
    }
}
