// Colours, words and formats shared by the Glance Live Activity views.
#if !targetEnvironment(macCatalyst)
import CompanionCore
import SwiftUI

extension GlanceState {
    /// The colour of a state is the only count of attention: never a number.
    var accent: Color {
        switch self {
        case .working: return Color(hex: "#4f8dff")
        case .needs, .question: return Color(hex: "#f5a524")
        case .failed: return Color(hex: "#ff5c6c")
        case .done: return Color(hex: "#3ccf8e")
        }
    }

    var word: LocalizedStringKey {
        switch self {
        case .working: return "Working"
        case .needs: return "Needs you"
        case .question: return "Has a question"
        case .failed: return "Failed"
        case .done: return "Finished"
        }
    }

    var symbol: String {
        switch self {
        case .working: return "clock"
        case .needs: return "hand.raised.fill"
        case .question: return "bubble.left.fill"
        case .failed: return "exclamationmark.triangle.fill"
        case .done: return "checkmark.circle.fill"
        }
    }
}

extension GlanceContent {
    var accent: Color { state.accent }
    var showsLine: Bool { state == .working && !line.isEmpty }
    var showsDetail: Bool { showsAllow && !detail.isEmpty }
    var showsApproval: Bool { askKind == .approval }
    var isCrew: Bool { !others.isEmpty }
}

extension GlanceActivity {
    /// What a working bot does, in plain words. Never the command, target or file.
    var words: LocalizedStringKey {
        switch self {
        case .write: return "Writing a file"
        case .edit: return "Editing a file"
        case .command: return "Running a command"
        case .web: return "Searching the web"
        case .read: return "Reading a file"
        case .fetch: return "Reading a page"
        case .search: return "Searching files"
        case .tool: return "Using a tool"
        }
    }
}

enum GlanceFormat {
    /// "42s", "1m", "2h" with `compact`; "42s", "1m 14s", "2h 5m" without.
    static func duration(ms: Int64, compact: Bool) -> String {
        let formatter = DateComponentsFormatter()
        formatter.unitsStyle = .abbreviated
        formatter.allowedUnits = [.hour, .minute, .second]
        formatter.maximumUnitCount = compact ? 1 : 2
        return formatter.string(from: max(1, TimeInterval(ms) / 1_000)) ?? ""
    }

    /// The time of day, with the date when it is not today.
    static func time(ms: Int64) -> String {
        let date = Date(timeIntervalSince1970: TimeInterval(ms) / 1_000)
        if Calendar.current.isDateInToday(date) { return date.formatted(date: .omitted, time: .shortened) }
        return date.formatted(date: .abbreviated, time: .shortened)
    }
}

enum GlanceLink {
    static func chat(threadId: String) -> URL? { WidgetChatLink.url(threadId: threadId) }

    /// The chat, with the cursor in its message field. It sends nothing.
    static func compose(threadId: String) -> URL? {
        guard let base = chat(threadId: threadId),
              var components = URLComponents(url: base, resolvingAgainstBaseURL: false) else { return nil }
        components.queryItems = [URLQueryItem(name: "compose", value: "1")]
        return components.url
    }
}
#endif
