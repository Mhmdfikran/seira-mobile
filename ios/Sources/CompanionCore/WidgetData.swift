// The parts of the widget snapshot beyond the chat rows: the next routines,
// the chief bot, the prompts the person sent from this phone, and the result
// of the last widget action. Every part is optional in the snapshot, so a
// snapshot written by an older build still decodes.
import Foundation

/// A bot's look as plain fields, so a widget can draw it without a live state.
public struct WidgetLook: Codable, Equatable, Sendable {
    public let hair: String
    public let color: String
    public let faceInk: String?
    public let expression: String?
    public let accessories: [String]

    public init(_ look: SeiraLook) {
        hair = look.hair
        color = look.color
        faceInk = look.faceInk
        expression = look.expression
        accessories = look.accessories
    }

    public var look: SeiraLook {
        SeiraLook(hair: hair, color: color, faceInk: faceInk, expression: expression, accessories: accessories)
    }
}

/// One enabled routine and the time of its next run.
public struct WidgetRoutine: Codable, Equatable, Sendable, Identifiable {
    public static let limit = 4

    public let id: String
    public let name: String
    public let botId: String
    public let botName: String
    public let threadId: String
    public let look: WidgetLook
    public let nextRunAt: Date
    /// `once`, `daily`, `interval` or `unknown`. The widget words it, because the words are localized.
    public let scheduleKind: String
    public let everyMinutes: Int?

    /// The next enabled routines that have not run yet, soonest first.
    public static func next(
        from routines: [Routine],
        bots: [Bot],
        now: Date = Date(),
        limit: Int = WidgetRoutine.limit
    ) -> [WidgetRoutine] {
        var byId: [String: Bot] = [:]
        for bot in bots where byId[bot.id] == nil { byId[bot.id] = bot }
        var found: [WidgetRoutine] = []
        for routine in routines where routine.enabled {
            guard let milliseconds = routine.nextRunAt, let bot = byId[routine.botId] else { continue }
            let at = Date(timeIntervalSince1970: milliseconds / 1_000)
            guard at >= now else { continue }
            found.append(
                WidgetRoutine(
                    id: routine.id,
                    name: routine.name,
                    botId: bot.id,
                    botName: bot.name,
                    threadId: bot.threadId,
                    look: WidgetLook(SeiraLook(bot: bot)),
                    nextRunAt: at,
                    scheduleKind: routine.schedule.type.rawValue,
                    everyMinutes: routine.schedule.everyMinutes
                )
            )
        }
        found.sort { left, right in
            left.nextRunAt == right.nextRunAt ? left.id < right.id : left.nextRunAt < right.nextRunAt
        }
        return Array(found.prefix(max(0, limit)))
    }
}

/// The main bot, the one a New task opens.
public struct WidgetChief: Codable, Equatable, Sendable {
    public let botId: String
    public let name: String
    public let threadId: String
    public let look: WidgetLook

    public init(bot: Bot) {
        botId = bot.id
        name = bot.name
        threadId = bot.threadId
        look = WidgetLook(SeiraLook(bot: bot))
    }
}

/// A text the person sent from this phone, with the bot that got it.
public struct WidgetPrompt: Codable, Hashable, Sendable {
    public static let limit = 3
    public static let maximumLength = 500
    public static let displayLength = 80

    public let text: String
    public let botId: String
    public let botName: String
    public let threadId: String

    /// What a chip shows: the first `displayLength` characters, and an ellipsis when the text is longer.
    /// The chip sends the full `text`.
    public var chipText: String {
        guard text.count > Self.displayLength else { return text }
        let start = text.prefix(Self.displayLength).trimmingCharacters(in: .whitespacesAndNewlines)
        return start + "\u{2026}"
    }

    /// The list after one more send, newest first. A text that is empty or longer than
    /// `maximumLength` is not kept, because a chip must send the full text.
    /// A text the list already holds for the same bot moves to the front.
    public static func recording(
        _ text: String,
        botId: String,
        botName: String,
        threadId: String,
        in list: [WidgetPrompt]
    ) -> [WidgetPrompt] {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed.count <= maximumLength else { return list }
        let added = WidgetPrompt(text: trimmed, botId: botId, botName: botName, threadId: threadId)
        let rest = list.filter { !($0.text == trimmed && $0.botId == botId) }
        return Array(([added] + rest).prefix(limit))
    }
}

/// What the last widget action did. The widget shows it for a few seconds.
public struct WidgetActionResult: Codable, Equatable, Sendable {
    public enum Kind: String, Codable, Sendable {
        case sent
        case started
        case couldNotSend
    }

    public let kind: Kind
    public let at: Date
    /// The chat that Open chat opens after a failure.
    public let threadId: String?

    public init(kind: Kind, at: Date = Date(), threadId: String? = nil) {
        self.kind = kind
        self.at = at
        self.threadId = threadId
    }

    /// How long the result shows. A failure stays longer, because it asks for the person.
    public var shownFor: TimeInterval { kind == .couldNotSend ? 30 : 8 }

    public func isShown(at now: Date) -> Bool {
        let age = now.timeIntervalSince(at)
        return age >= 0 && age < shownFor
    }
}

extension WidgetRoutine {
    /// The routines in `list` whose next run is later on the day of `now`. A routine counts once.
    public static func leftToday(in list: [WidgetRoutine], now: Date = Date(), calendar: Calendar = .current) -> Int {
        list.filter { $0.nextRunAt > now && calendar.isDate($0.nextRunAt, inSameDayAs: now) }.count
    }

    /// The first routines of a list from `next` that have not run at `now`.
    public static func kept(_ list: [WidgetRoutine], now: Date = Date(), limit: Int = WidgetRoutine.limit) -> [WidgetRoutine] {
        Array(list.filter { $0.nextRunAt >= now }.prefix(max(0, limit)))
    }
}

extension WidgetSnapshot {
    public var workingCount: Int { rows.filter { $0.kind == .working }.count }
    public var waitingCount: Int { rows.filter { $0.kind == .needsYou }.count }

    /// `routinesLeftToday` at `now`, less the kept routines that ran after the write.
    /// Nil when the writer did not count, or when the count is from another day.
    public func countedRoutinesLeftToday(at now: Date, calendar: Calendar = .current) -> Int? {
        guard let counted = routinesLeftToday, calendar.isDate(writtenAt, inSameDayAs: now) else { return nil }
        let ran = (routines ?? []).filter { $0.nextRunAt > writtenAt && $0.nextRunAt <= now }.count
        return max(0, counted - ran)
    }

    /// The routines left later today, for the Today widget.
    public func routinesLeft(at now: Date = Date(), calendar: Calendar = .current) -> Int {
        let kept = WidgetRoutine.leftToday(in: routines ?? [], now: now, calendar: calendar)
        guard let counted = countedRoutinesLeftToday(at: now, calendar: calendar) else { return kept }
        return max(kept, counted)
    }
}
