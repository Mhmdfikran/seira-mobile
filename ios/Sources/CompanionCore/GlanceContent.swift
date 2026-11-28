import Foundation

/// Why a failed turn failed, as the Live Activity stores it.
public enum GlanceFailureKind: String, Codable, Hashable, Sendable {
    case limit, setup, other
}

/// One more bot in the crew form of the Live Activity: a row that opens its chat.
public struct GlanceOther: Codable, Hashable, Sendable {
    public var botId: String
    public var threadId: String
    public var name: String
    public var color: String?
    public var state: GlanceState
    public var line: String
    public var mascotBody: String?
    public var mascotFaceColor: String?
    public var mascotAccessories: [String]?

    /// A bot's row keeps its name and its line short: the whole state stays under 4 KB.
    public init(bot: GlanceBot) {
        botId = bot.botId
        threadId = bot.threadId
        name = Glance.short(bot.name, limit: Glance.otherNameLimit)
        color = bot.color
        state = bot.state
        switch bot.state {
        case .working: line = Glance.short(bot.line, limit: Glance.otherLineLimit)
        case .needs, .question: line = Glance.short(bot.ask?.title ?? "", limit: Glance.otherLineLimit)
        case .done: line = Glance.short(bot.summary, limit: Glance.otherLineLimit)
        case .failed: line = ""
        }
        mascotBody = bot.mascotBody
        mascotFaceColor = bot.mascotFaceColor
        mascotAccessories = bot.mascotAccessories.map { Array($0.prefix(GlanceContent.accessoryMax)) }
    }
}

/// What the Glance Live Activity shows, as one value the app writes and the widget reads.
/// ActivityKit limits a content state to 4 KB; the text fields below are all capped by `Glance`.
/// A field added after the first release is optional or has a default, so a stored state of an
/// earlier build still decodes.
public struct GlanceContent: Codable, Hashable, Sendable {
    /// The title and detail wrap to at most this many rows in the narrowest Live Activity view that
    /// offers Allow once: the lock screen on a 375 pt phone, 11 pt monospaced, with the head beside it. The widget measures the real layout again and
    /// hides Allow once when the text does not fit the 160 pt activity height.
    public static let budget = GlanceBudget(lineChars: 28, lines: 4)
    /// The most accessories of a head that the state carries.
    public static let accessoryMax = 4
    /// The most bots the crew form lists besides the focus.
    public static let othersMax = 2

    public var botId: String
    public var threadId: String
    public var name: String
    public var color: String?
    public var state: GlanceState
    /// The bot's own words; only while it works.
    public var line: String
    public var askKind: GlanceAskKind?
    public var requestId: String?
    public var title: String
    /// The whole approval text. Empty unless Allow once can show it whole.
    public var detail: String
    public var showsDeny: Bool
    public var showsAllow: Bool
    /// The last answer from the activity did not reach the computer.
    public var couldNotSend: Bool
    public var mascotBody: String?
    public var mascotFaceColor: String?
    public var mascotAccessories: [String]?
    /// When the running turn began, in ms; only while the bot works.
    public var startedAt: Int64?
    public var activity: GlanceActivity?
    public var stepsDone: Int?
    public var stepsTotal: Int?
    /// The answers a question offers as buttons: none, or 1 to 2 short ones.
    public var options: [String]
    public var failure: GlanceFailureKind?
    /// When the usage limit resets, in ms; only for `GlanceFailureKind.limit`.
    public var failureResetsAt: Int64?
    public var canRetry: Bool
    public var summary: String
    public var durationMs: Int64?
    public var filesChanged: Int?
    /// The other bots, up to `othersMax`. Not empty means the crew form.
    public var others: [GlanceOther]

    public init(
        entry: GlanceEntry, others: [GlanceBot] = [], budget: GlanceBudget = GlanceContent.budget,
        couldNotSend: Bool = false
    ) {
        let bot = entry.bot
        let ask = bot.ask
        let crew = !others.isEmpty
        let canAllow = ask?.canAllow(budget) == true && !crew
        botId = bot.botId
        threadId = bot.threadId
        name = bot.name
        color = bot.color
        state = bot.state
        line = bot.state == .working ? bot.line : ""
        askKind = ask?.kind
        requestId = ask?.requestId
        title = ask?.title ?? ""
        detail = canAllow ? ask?.detail ?? "" : ""
        showsDeny = ask?.canDeny == true && !couldNotSend
        showsAllow = canAllow && !couldNotSend
        self.couldNotSend = couldNotSend
        mascotBody = bot.mascotBody
        mascotFaceColor = bot.mascotFaceColor
        mascotAccessories = bot.mascotAccessories.map { Array($0.prefix(GlanceContent.accessoryMax)) }
        let working = bot.state == .working
        startedAt = working ? entry.startedAt : nil
        activity = working ? bot.activity : nil
        stepsDone = working ? bot.steps?.done : nil
        stepsTotal = working ? bot.steps?.total : nil
        options = bot.state == .question && !couldNotSend ? ask?.options ?? [] : []
        var reset: Int64?
        switch bot.failure {
        case .limit(let at)?:
            failure = .limit
            reset = at
        case .setup?: failure = .setup
        case .other?: failure = .other
        case nil: failure = nil
        }
        failureResetsAt = bot.state == .failed ? reset : nil
        if bot.state != .failed { failure = nil }
        self.canRetry = bot.state == .failed && bot.canRetry && !couldNotSend
        let done = bot.state == .done
        summary = done ? bot.summary : ""
        durationMs = done ? bot.durationMs : nil
        filesChanged = done ? bot.filesChanged : nil
        self.others = Array(others.prefix(GlanceContent.othersMax)).map(GlanceOther.init(bot:))
    }

    public init(from decoder: any Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        botId = try c.decode(String.self, forKey: .botId)
        threadId = try c.decode(String.self, forKey: .threadId)
        name = try c.decode(String.self, forKey: .name)
        color = try c.decodeIfPresent(String.self, forKey: .color)
        state = try c.decode(GlanceState.self, forKey: .state)
        line = try c.decode(String.self, forKey: .line)
        askKind = try c.decodeIfPresent(GlanceAskKind.self, forKey: .askKind)
        requestId = try c.decodeIfPresent(String.self, forKey: .requestId)
        title = try c.decode(String.self, forKey: .title)
        detail = try c.decode(String.self, forKey: .detail)
        showsDeny = try c.decode(Bool.self, forKey: .showsDeny)
        showsAllow = try c.decode(Bool.self, forKey: .showsAllow)
        couldNotSend = try c.decode(Bool.self, forKey: .couldNotSend)
        mascotBody = try c.decodeIfPresent(String.self, forKey: .mascotBody)
        mascotFaceColor = try c.decodeIfPresent(String.self, forKey: .mascotFaceColor)
        mascotAccessories = try c.decodeIfPresent([String].self, forKey: .mascotAccessories)
        startedAt = try? c.decodeIfPresent(Int64.self, forKey: .startedAt)
        activity = try? c.decodeIfPresent(GlanceActivity.self, forKey: .activity)
        stepsDone = try? c.decodeIfPresent(Int.self, forKey: .stepsDone)
        stepsTotal = try? c.decodeIfPresent(Int.self, forKey: .stepsTotal)
        options = (try? c.decodeIfPresent([String].self, forKey: .options)) ?? []
        failure = try? c.decodeIfPresent(GlanceFailureKind.self, forKey: .failure)
        failureResetsAt = try? c.decodeIfPresent(Int64.self, forKey: .failureResetsAt)
        self.canRetry = (try? c.decodeIfPresent(Bool.self, forKey: .canRetry)) ?? false
        summary = (try? c.decodeIfPresent(String.self, forKey: .summary)) ?? ""
        durationMs = try? c.decodeIfPresent(Int64.self, forKey: .durationMs)
        filesChanged = try? c.decodeIfPresent(Int.self, forKey: .filesChanged)
        others = (try? c.decodeIfPresent([GlanceOther].self, forKey: .others)) ?? []
    }

    /// A stale activity hides what can be out of date: the clock, the buttons and the text. The
    /// content of a finished bot does not change, so a stale done activity keeps its summary.
    public func isOutdated(stale: Bool) -> Bool {
        stale && state != .done
    }

    /// The steps of a working bot, when it has them.
    public var steps: GlanceSteps? {
        guard let stepsDone, let stepsTotal else { return nil }
        return GlanceSteps(plan: stepsDone, of: stepsTotal)
    }

    /// Security: an answer from the activity goes out only for the approval that Glance shows now.
    /// Allow once also needs the whole text on the surface; a stale tap sends nothing.
    public static func canAnswer(
        state: CompanionState, botId: String, requestId: String, allow: Bool,
        budget: GlanceBudget = GlanceContent.budget
    ) -> Bool {
        guard let ask = Glance.currentAsk(state, botId: botId, requestId: requestId), ask.kind == .approval else {
            return false
        }
        return allow ? ask.canAllow(budget) : ask.canDeny
    }

    /// An answer from a button goes out only while the question that Glance shows now offers it.
    public static func canChoose(state: CompanionState, botId: String, requestId: String, option: String) -> Bool {
        guard let ask = Glance.currentAsk(state, botId: botId, requestId: requestId), ask.kind == .question else {
            return false
        }
        return ask.options.contains(option)
    }

    /// Stop goes out only for a bot that Glance shows as working in this thread.
    public static func canStop(state: CompanionState, botId: String, threadId: String) -> Bool {
        Glance.bots(state).contains { $0.botId == botId && $0.threadId == threadId && $0.state == .working }
    }

    /// Try again goes out only for a bot that Glance shows as failed in this thread, with a message to send again.
    public static func canRetry(state: CompanionState, botId: String, threadId: String) -> Bool {
        Glance.bots(state).contains { $0.botId == botId && $0.threadId == threadId && $0.state == .failed && $0.canRetry }
    }
}
