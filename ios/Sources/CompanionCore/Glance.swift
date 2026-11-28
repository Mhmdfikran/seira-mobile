import Foundation

/// A bot's state in Glance. A lower `rank` comes first.
public enum GlanceState: String, Codable, Hashable, Sendable {
    case needs, question, failed, working, done

    public var rank: Int {
        switch self {
        case .needs, .question: return 0
        case .failed: return 1
        case .working: return 2
        case .done: return 3
        }
    }
}

public enum GlanceAskKind: String, Codable, Hashable, Sendable {
    /// A plain tool permission. Glance can deny it, and allow it once next to its whole text.
    case approval
    /// The bot asks the person something. Glance only opens the chat.
    case question
    /// A skill, a send on the person's behalf, a team memory or a proposal. Only the chat can answer it.
    case review
}

public struct GlanceAsk: Hashable, Sendable {
    public var kind: GlanceAskKind
    public var requestId: String
    public var threadId: String
    public var title: String
    /// Security: the whole text that the approval covers, or empty. Never a cut text: a cut
    /// command can hide its tail. Only a `GlanceAskKind.approval` has one.
    public var detail: String
    public var at: Double
    /// A question's answers, at most `Glance.optionMax`, each at most `Glance.optionLimit`
    /// characters. Empty when any of them is longer: the chat then answers it.
    public var options: [String]

    public init(
        kind: GlanceAskKind, requestId: String, threadId: String, title: String, detail: String, at: Double,
        options: [String] = []
    ) {
        self.kind = kind
        self.requestId = requestId
        self.threadId = threadId
        self.title = title
        self.detail = detail
        self.at = at
        self.options = options
    }

    public var canDeny: Bool { kind == .approval }

    /// Security: Allow once shows only where the surface can show `title` and `detail` whole.
    public func canAllow(_ budget: GlanceBudget) -> Bool {
        kind == .approval && !detail.isEmpty && budget.fitsWhole(title.isEmpty ? detail : title + "\n" + detail)
    }
}

/// How much text one Glance surface shows without a cut: `lines` rows of `lineChars` narrow cells.
public struct GlanceBudget: Hashable, Sendable {
    public var lineChars: Int
    public var lines: Int

    public init(lineChars: Int, lines: Int) {
        self.lineChars = lineChars
        self.lines = lines
    }

    /// Security: an overestimate, so a text that fits is never cut on screen. Only printable ASCII,
    /// new lines and tabs qualify: other characters can draw much wider than one cell. Rows wrap
    /// greedily at spaces, a longer word breaks at the row end, and a tab takes 8 cells.
    /// A surface must still measure its real layout before it offers Allow once.
    public func fitsWhole(_ text: String) -> Bool {
        if text.isEmpty || lineChars <= 0 { return false }
        guard text.unicodeScalars.allSatisfy({ $0.value == 0x0a || $0.value == 0x09 || (0x20...0x7e).contains($0.value) }) else {
            return false
        }
        var used = 0
        for line in text.split(separator: "\n", omittingEmptySubsequences: false) {
            used += rows(line)
            if used > lines { return false }
        }
        return true
    }

    private func rows(_ line: Substring) -> Int {
        var rows = 1
        var column = 0
        for word in line.split(separator: " ", omittingEmptySubsequences: false) {
            let width = word.unicodeScalars.reduce(0) { $0 + ($1.value == 0x09 ? 8 : 1) }
            let gap = column == 0 ? 0 : 1
            if column + gap + width <= lineChars {
                column += gap + width
                continue
            }
            if column > 0 { rows += 1 }
            let extra = max(0, width - 1) / lineChars
            rows += extra
            column = width - extra * lineChars
        }
        return rows
    }
}

/// Why a turn failed, in the three ways Glance words it.
public enum GlanceFailure: Hashable, Sendable {
    /// The engine's usage limit; it resets at this time, in ms.
    case limit(resetsAt: Int64)
    /// Something must be installed or set up first. A retry would fail again.
    case setup
    case other
}

/// The numbers of one settled turn, from its digest message.
public struct GlanceDigest: Hashable, Sendable {
    public var reply: String
    public var durationMs: Int64?
    public var filesChanged: Int?
    /// When the digest was written, in ms.
    public var at: Double

    public init(reply: String, durationMs: Int64?, filesChanged: Int?, at: Double) {
        self.reply = reply
        self.durationMs = durationMs
        self.filesChanged = filesChanged
        self.at = at
    }
}

public struct GlanceBot: Hashable, Sendable {
    public var botId: String
    public var threadId: String
    public var name: String
    public var color: String?
    public var state: GlanceState
    /// The bot's own words while it works; empty in every other state.
    public var line: String
    public var ask: GlanceAsk?
    public var mascotBody: String?
    public var mascotFaceColor: String?
    public var mascotAccessories: [String]?
    /// What a working bot does now, as a word.
    public var activity: GlanceActivity?
    /// A working bot's task list, when it has 2 or more tasks.
    public var steps: GlanceSteps?
    /// When the computer says the running turn began, in ms.
    public var turnStartedAt: Int64?
    /// Why a failed bot failed.
    public var failure: GlanceFailure?
    /// A failed bot whose last message can be sent again.
    public var canRetry: Bool
    /// A finished bot's reply, cut to `Glance.summaryLimit`; empty when there is none.
    public var summary: String
    /// How long a finished bot's turn took, in ms.
    public var durationMs: Int64?
    /// How many files a finished bot's turn changed, added or deleted.
    public var filesChanged: Int?

    public init(
        botId: String, threadId: String, name: String, color: String?, state: GlanceState,
        line: String, ask: GlanceAsk?,
        mascotBody: String? = nil, mascotFaceColor: String? = nil, mascotAccessories: [String]? = nil,
        activity: GlanceActivity? = nil, steps: GlanceSteps? = nil, turnStartedAt: Int64? = nil,
        failure: GlanceFailure? = nil, canRetry: Bool = false,
        summary: String = "", durationMs: Int64? = nil, filesChanged: Int? = nil
    ) {
        self.botId = botId
        self.threadId = threadId
        self.name = name
        self.color = color
        self.state = state
        self.line = line
        self.ask = ask
        self.mascotBody = mascotBody
        self.mascotFaceColor = mascotFaceColor
        self.mascotAccessories = mascotAccessories
        self.activity = activity
        self.steps = steps
        self.turnStartedAt = turnStartedAt
        self.failure = failure
        self.canRetry = canRetry
        self.summary = summary
        self.durationMs = durationMs
        self.filesChanged = filesChanged
    }

    public var key: String { "\(botId)\n\(threadId)" }
}

public struct GlanceEntry: Hashable, Sendable {
    public var bot: GlanceBot
    /// When the model first saw this bot in this thread, in ms. Working bots rank by it.
    public var startedAt: Int64
    /// When a finished entry leaves, in ms; nil for every other state.
    public var until: Int64?

    public init(bot: GlanceBot, startedAt: Int64, until: Int64? = nil) {
        self.bot = bot
        self.startedAt = startedAt
        self.until = until
    }
}

public struct GlanceMemory: Hashable, Sendable {
    public struct Keyed: Hashable, Sendable {
        public var key: String
        public var entry: GlanceEntry
    }

    /// Kept in insertion order: ties in the view sort by it.
    public var seen: [Keyed]
    public var failedShown: Set<String>
    public var done: [Keyed]

    public init(seen: [Keyed] = [], failedShown: Set<String> = [], done: [Keyed] = []) {
        self.seen = seen
        self.failedShown = failedShown
        self.done = done
    }

    func seenEntry(_ key: String) -> GlanceEntry? { seen.first { $0.key == key }?.entry }

    /// The threads of every bot Glance remembers: where a finished turn's digest can be read.
    public var threadIds: Set<String> {
        Set(seen.map(\.entry.bot.threadId)).union(done.map(\.entry.bot.threadId))
    }
}

public struct GlanceView: Hashable, Sendable {
    /// In rank order: the focus first.
    public var entries: [GlanceEntry]
    /// When a finished entry leaves and the view must be worked out again, in ms.
    public var nextAt: Int64?

    public init(entries: [GlanceEntry], nextAt: Int64?) {
        self.entries = entries
        self.nextAt = nextAt
    }

    public var focus: GlanceEntry? { entries.first }
}

/// What Glance shows, worked out from the phone's own state. The rules are the desktop's
/// (`electron/glance-model.mjs` in the Seira repository): a bot that needs the person or asks
/// comes first, then one that failed, then the one that works longest, then one that finished.
public enum Glance {
    public static let doneMs: Int64 = 8_000
    public static let nameLimit = 80
    public static let lineLimit = 160
    public static let titleLimit = 240
    public static let detailLimit = 400
    public static let summaryLimit = 160
    public static let optionLimit = 28
    public static let optionMax = 2
    /// Limits for a bot's row in the crew form, to keep a Live Activity under its 4 KB state limit.
    public static let otherNameLimit = 24
    public static let otherLineLimit = 40

    /// `digests` holds the newest digest of each thread, by thread id (`digests(_:threadIds:)`).
    public static func step(
        _ memory: GlanceMemory, bots: [GlanceBot], now: Int64, digests: [String: GlanceDigest] = [:]
    ) -> (GlanceMemory, GlanceView) {
        let present = Set(bots.map(\.key))
        var seen: [GlanceMemory.Keyed] = []
        var failedShown = Set<String>()
        for bot in bots {
            let before = memory.seenEntry(bot.key)
            let started = bot.state == .working ? bot.turnStartedAt : nil
            put(&seen, GlanceEntry(bot: bot, startedAt: started ?? before?.startedAt ?? now), key: bot.key)
            let failureIsNew = memory.failedShown.contains(bot.key) || (before != nil && before?.bot.state != .failed)
            if bot.state == .failed && failureIsNew { failedShown.insert(bot.key) }
        }
        var done: [GlanceMemory.Keyed] = []
        for item in memory.done where !present.contains(item.key) && (item.entry.until ?? 0) > now {
            put(&done, withDigest(item.entry, digests[item.entry.bot.threadId]), key: item.key)
        }
        for item in memory.seen where !present.contains(item.key) && item.entry.bot.state == .working {
            var finished = item.entry.bot
            finished.state = .done
            finished.line = ""
            finished.ask = nil
            finished.activity = nil
            finished.steps = nil
            finished.failure = nil
            finished.canRetry = false
            finished.durationMs = max(0, now - item.entry.startedAt)
            let entry = GlanceEntry(bot: finished, startedAt: item.entry.startedAt, until: now + doneMs)
            put(&done, withDigest(entry, digests[finished.threadId]), key: item.key)
        }
        let shown = seen.map(\.entry).filter { $0.bot.state != .failed || failedShown.contains($0.bot.key) }
        let entries = (shown + done.map(\.entry))
            .enumerated()
            .sorted { a, b in
                let (x, y) = (a.element, b.element)
                if x.bot.state.rank != y.bot.state.rank { return x.bot.state.rank < y.bot.state.rank }
                let xs = x.bot.state == .working ? x.startedAt : 0
                let ys = y.bot.state == .working ? y.startedAt : 0
                if xs != ys { return xs < ys }
                let xu = x.bot.state == .done ? x.until ?? 0 : 0
                let yu = y.bot.state == .done ? y.until ?? 0 : 0
                if xu != yu { return xu > yu }
                return a.offset < b.offset
            }
            .map(\.element)
        let next = done.compactMap(\.entry.until).min()
        return (GlanceMemory(seen: seen, failedShown: failedShown, done: done), GlanceView(entries: entries, nextAt: next))
    }

    /// The newest digest of each of `threadIds`.
    public static func digests(_ state: CompanionState, threadIds: Set<String>) -> [String: GlanceDigest] {
        var found: [String: GlanceDigest] = [:]
        for threadId in threadIds {
            guard let message = state.transcript(forThread: threadId).last(where: { $0.kind == .digest && $0.digest != nil }),
                  let digest = message.digest else { continue }
            found[threadId] = GlanceDigest(
                reply: digest.reply ?? "",
                durationMs: digest.durationMs.flatMap(wholeMs),
                filesChanged: digest.files.map(\.count).flatMap { $0 > 0 ? $0 : nil },
                at: digest.at ?? message.at
            )
        }
        return found
    }

    /// A digest older than the turn belongs to an earlier turn and is left out.
    private static func withDigest(_ entry: GlanceEntry, _ digest: GlanceDigest?) -> GlanceEntry {
        guard let digest, digest.at >= Double(entry.startedAt) else { return entry }
        var bot = entry.bot
        bot.summary = clip(collapse(strip(dropFormat(digest.reply), keepLines: false, replacement: " ")), limit: summaryLimit)
        if let duration = digest.durationMs { bot.durationMs = duration }
        bot.filesChanged = digest.filesChanged
        return GlanceEntry(bot: bot, startedAt: entry.startedAt, until: entry.until)
    }

    private static func wholeMs(_ value: Double) -> Int64? {
        guard value.isFinite, value >= 0, value < 1e15 else { return nil }
        return Int64(value)
    }

    /// One entry per bot that works, waits on the person, asks, or failed, in fleet order.
    public static func bots(_ state: CompanionState) -> [GlanceBot] {
        let pending = state.pendingApprovals
        return state.bots.filter { $0.hidden != true }.compactMap { botOf(state, $0, pending) }
    }

    /// The ask Glance shows now for `requestId` of `botId`, or nil when the request changed or settled.
    public static func currentAsk(_ state: CompanionState, botId: String, requestId: String) -> GlanceAsk? {
        guard let bot = state.bot(botId), bot.hidden != true,
              let ask = botOf(state, bot, state.pendingApprovals)?.ask, ask.requestId == requestId else { return nil }
        return ask
    }

    /// Security: the card's whole text, for a plain permission card whose text has 1 to
    /// `detailLimit` characters. Empty for every other card and for a longer text.
    public static func approvalDetail(_ card: OptionCard) -> String {
        guard isPlainPermission(card) else { return "" }
        let lines = card.subtitle
            .replacingOccurrences(of: "\r\n", with: "\n")
            .replacingOccurrences(of: "\r", with: "\n")
        let text = dropFormat(strip(lines, keepLines: true))
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let count = text.unicodeScalars.count
        return (1...detailLimit).contains(count) ? text : ""
    }

    /// The last line the bot wrote in its running turn, without markup or code.
    public static func line(_ streaming: String?) -> String {
        guard let streaming, !streaming.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return "" }
        var prose: [String] = []
        var inFence = false
        for raw in streaming.split(omittingEmptySubsequences: false, whereSeparator: \.isNewline) {
            let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed.hasPrefix("```") || trimmed.hasPrefix("~~~") {
                inFence.toggle()
                continue
            }
            if !inFence { prose.append(trimmed) }
        }
        guard let last = prose.last(where: { !$0.isEmpty }) else { return "" }
        var plain = replace(listMark, in: last, with: "")
        plain = replace(markup, in: plain, with: "")
        plain = collapse(strip(dropFormat(plain), keepLines: false))
        return clip(plain, limit: lineLimit, fromEnd: true)
    }

    /// Security: the chat's own classifier must also draw the card as an approval; a proposal never qualifies.
    public static func isPlainPermission(_ card: OptionCard) -> Bool {
        card.isPermission
            && card.presentation == .approval
            && card.requestType != "question"
            && card.skillRequest == nil
            && card.questionRequest == nil
            && card.outboundRequest == nil
            && card.teamMemoryRequest == nil
            && card.quotaSwitch == nil
    }

    private static func botOf(
        _ state: CompanionState, _ bot: Bot, _ pending: [(threadId: String, message: Message)]
    ) -> GlanceBot? {
        let threads = threadsOf(bot)
        let threadIds = Set(threads.map(\.threadId)).union([bot.threadId])
        let ask = pending
            .filter { threadIds.contains($0.threadId) }
            .compactMap { approval in approval.message.card.flatMap { askOf($0, approval) } }
            .enumerated()
            .sorted { a, b in
                let ak = a.element.kind == .question ? 1 : 0
                let bk = b.element.kind == .question ? 1 : 0
                if ak != bk { return ak < bk }
                if a.element.at != b.element.at { return a.element.at < b.element.at }
                return a.offset < b.offset
            }
            .first?.element
        let name = clip(collapse(strip(dropFormat(bot.name), keepLines: false, replacement: " ")), limit: nameLimit)
        func entry(_ threadId: String, _ state: GlanceState, line: String = "", ask: GlanceAsk? = nil) -> GlanceBot {
            GlanceBot(
                botId: bot.id, threadId: threadId, name: name, color: bot.color, state: state, line: line, ask: ask,
                mascotBody: bot.mascotBody, mascotFaceColor: bot.mascotFaceColor, mascotAccessories: bot.mascotAccessories
            )
        }
        if let ask {
            return entry(ask.threadId, ask.kind == .question ? .question : .needs, ask: ask)
        }
        if let waiting = threads.first(where: { $0.activity == "waiting-on-you" }) {
            return entry(waiting.threadId, .needs)
        }
        let working = threads.first { $0.isWorking && !$0.isWaitingOnTeammate }?.threadId
            ?? (bot.busy == true && bot.waitingOnTeammate != true ? bot.threadId : nil)
        if let working {
            var found = entry(working, .working, line: line(state.streaming[working]))
            let progress = state.progress[working]
            found.activity = progress?.activity
            found.steps = progress?.steps
            found.turnStartedAt = threads.first { $0.threadId == working }?.turnStartedAt.flatMap(wholeMs)
            return found
        }
        for task in threads where task.unread == true {
            let messages = state.visibleTranscript(forThread: task.threadId)
            guard lastTurnFailed(in: messages) else { continue }
            var found = entry(task.threadId, .failed)
            let failure = failureOf(messages)
            found.failure = failure
            found.canRetry = failure == .other && retryOfferMessageId(in: messages) != nil
                && lastUserMessage(in: messages) != nil
            return found
        }
        return nil
    }

    /// Reads the newest failed turn's row. A limit needs the reset time the engine gave.
    private static func failureOf(_ messages: [Message]) -> GlanceFailure {
        guard let tool = messages.last(where: { isFailedTurn($0) && $0.tool?.partial != true })?.tool else { return .other }
        if let reset = tool.limitResetsAt.flatMap(wholeMs), reset > 0 { return .limit(resetsAt: reset) }
        return tool.setup == true ? .setup : .other
    }

    private static func threadsOf(_ bot: Bot) -> [BotTask] {
        guard bot.tasks != nil else {
            return [BotTask(
                threadId: bot.threadId, title: "", createdAt: bot.createdAt,
                modelSelection: bot.modelSelection, busy: bot.busy, activity: bot.activity,
                waitingForTeammates: bot.waitingForTeammates, unread: bot.unread,
                approvalMode: bot.approvalMode, autoApprove: bot.autoApprove, alwaysAllow: bot.alwaysAllow
            )]
        }
        return bot.visibleTasks.map { task in
            guard task.threadId == bot.threadId else { return task }
            var merged = task
            merged.activity = task.activity ?? bot.activity
            merged.busy = task.busy ?? bot.busy
            merged.unread = task.unread ?? bot.unread
            return merged
        }
    }

    private static func askOf(_ card: OptionCard, _ approval: (threadId: String, message: Message)) -> GlanceAsk? {
        guard let requestId = card.requestId else { return nil }
        let kind: GlanceAskKind
        if card.requestType == "question" || card.questionRequest != nil {
            kind = .question
        } else if isPlainPermission(card) {
            kind = .approval
        } else {
            kind = .review
        }
        let detail = kind == .approval ? approvalDetail(card) : ""
        return GlanceAsk(
            kind: kind, requestId: requestId, threadId: approval.threadId,
            title: clip(collapse(strip(dropFormat(card.title), keepLines: false, replacement: " ")), limit: titleLimit),
            detail: detail, at: approval.message.at,
            options: kind == .question ? optionsOf(card) : []
        )
    }

    /// The first `optionMax` answers of a pending question. One answer over `optionLimit`
    /// characters, or an empty one, gives none: an answer that was changed or cut could send what the person did not read.
    private static func optionsOf(_ card: OptionCard) -> [String] {
        let all = Array(ChatUpdate.answerOptions(kind: .needsYou, card: card).prefix(optionMax))
        let plain = all.map { collapse(strip(dropFormat($0), keepLines: false, replacement: " ")) }
        guard !all.isEmpty, plain == all, plain.allSatisfy({ !$0.isEmpty && $0.unicodeScalars.count <= optionLimit }) else {
            return []
        }
        return all
    }

    private static func put(_ list: inout [GlanceMemory.Keyed], _ entry: GlanceEntry, key: String) {
        if let index = list.firstIndex(where: { $0.key == key }) {
            list[index].entry = entry
        } else {
            list.append(GlanceMemory.Keyed(key: key, entry: entry))
        }
    }

    /// `text` on one row without control or format characters, cut to `limit` characters.
    public static func short(_ text: String, limit: Int) -> String {
        clip(collapse(strip(dropFormat(text), keepLines: false, replacement: " ")), limit: limit)
    }

    private static func clip(_ text: String, limit: Int, fromEnd: Bool = false) -> String {
        let scalars = Array(text.unicodeScalars)
        guard scalars.count > limit else { return text }
        func string(_ slice: ArraySlice<Unicode.Scalar>) -> String {
            var view = String.UnicodeScalarView()
            view.append(contentsOf: slice)
            return String(view)
        }
        if fromEnd {
            let tail = string(scalars.suffix(limit - 1))
            return "…" + String(tail.drop { $0.isWhitespace })
        }
        let head = string(scalars.prefix(limit - 1))
        return head.trimmingCharacters(in: .whitespacesAndNewlines) + "…"
    }

    /// Replaces control, bidi and zero-width scalars with `replacement`. `keepLines` keeps tab, line feed and carriage return.
    private static func strip(_ text: String, keepLines: Bool, replacement: String = "") -> String {
        var out = String.UnicodeScalarView()
        for scalar in text.unicodeScalars {
            let v = scalar.value
            let kept = keepLines && (v == 0x09 || v == 0x0a || v == 0x0d)
            let control = v <= 0x1f || (0x7f...0x9f).contains(v) || (0x200b...0x200f).contains(v)
                || (0x2028...0x202e).contains(v) || (0x2060...0x2069).contains(v) || v == 0xfeff
            if control && !kept {
                out.append(contentsOf: replacement.unicodeScalars)
            } else {
                out.append(scalar)
            }
        }
        return String(out)
    }

    private static func dropFormat(_ text: String) -> String {
        var out = String.UnicodeScalarView()
        out.append(contentsOf: text.unicodeScalars.filter { $0.properties.generalCategory != .format })
        return String(out)
    }

    private static func collapse(_ text: String) -> String {
        text.split(whereSeparator: { $0 == " " || $0 == "\t" || $0 == "\n" || $0 == "\r" || $0 == "\u{0B}" || $0 == "\u{0C}" })
            .joined(separator: " ")
    }

    private static func replace(_ expression: NSRegularExpression, in text: String, with template: String) -> String {
        expression.stringByReplacingMatches(
            in: text, range: NSRange(text.startIndex..., in: text), withTemplate: template
        )
    }

    private static let listMark = try! NSRegularExpression(pattern: "^(?:#{1,6}\\s+|>\\s*|[-*+]\\s+|\\d+[.)]\\s+)")
    private static let markup = try! NSRegularExpression(pattern: "\\*+|`+|~~")
}
