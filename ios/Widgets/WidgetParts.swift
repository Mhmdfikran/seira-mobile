// Pieces the Crew, Today, Quick task and Routines widgets share: the state colours, the activity
// words, the links, the head with its state ring, the elapsed clock and the result of a widget action.
import CompanionCore
import SwiftUI
import WidgetKit

enum WidgetTint {
    static let working = Color(hex: "#4f8dff")
    static let needs = Color(hex: "#f5a524")
    static let failed = Color(hex: "#ff5c6c")
    static let done = Color(hex: "#3ccf8e")

    static func color(for kind: ChatUpdate.Kind) -> Color {
        switch kind {
        case .needsYou: return needs
        case .working: return working
        case .toReview: return done
        }
    }
}

enum WidgetLinks {
    /// Opens the message field of the main bot. It sends nothing.
    static let newTask = URL(string: "seira://new-task")!
    /// Opens the app on the Live call screen. The call starts only when the person confirms.
    static let talk = URL(string: "seira://talk")!
}

extension GlanceActivity {
    /// What a working bot does, in plain words. Never the command, target or file.
    var phrase: LocalizedStringKey {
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

/// A link on iOS 17 and later, where a widget row may carry its own link. Below it the
/// whole-widget link carries the tap.
struct WidgetTapLink<Content: View>: View {
    let url: URL?
    @ViewBuilder let content: () -> Content

    var body: some View {
        if #available(iOS 17.0, *), let url {
            Link(destination: url) { content() }
        } else {
            content()
        }
    }
}

/// The head of a bot with a ring in the colour of its state.
struct StateRingHead: View {
    let look: SeiraLook
    let mood: CharacterMood
    let tint: Color
    let size: CGFloat

    var body: some View {
        ZStack {
            Circle().strokeBorder(tint, lineWidth: 2.5)
            SeiraPlateHead(look: look, mood: mood, size: size - 7)
        }
        .frame(width: size, height: size)
    }
}

extension StateRingHead {
    init(row: WidgetSnapshot.Row, size: CGFloat) {
        self.init(
            look: row.chat.seiraLook,
            mood: CharacterMood(rawValue: row.face) ?? .idle,
            tint: WidgetTint.color(for: row.kind),
            size: size
        )
    }
}

/// The running clock of a working bot. The system keeps it ticking between timeline reloads.
struct WidgetClock: View {
    let since: Date

    var body: some View {
        Text(timerInterval: since...since.addingTimeInterval(86_400), countsDown: false)
            .font(.system(size: 12, weight: .medium).monospacedDigit())
            .foregroundStyle(.tertiary)
            .multilineTextAlignment(.trailing)
    }
}

/// The line under a bot's name: the words for what it does while it works, else its own line.
struct WidgetRowLine: View {
    let row: WidgetSnapshot.Row

    var body: some View {
        if row.kind == .working, let activity = row.activity {
            Text(activity.phrase)
        } else {
            Text(verbatim: row.line)
        }
    }
}

/// The widgets that offer New task and the microphone.
struct WidgetComposeBar: View {
    var body: some View {
        HStack(spacing: 8) {
            WidgetTapLink(url: WidgetLinks.newTask) {
                Label("New task", systemImage: "plus")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(.primary)
                    .frame(maxWidth: .infinity)
                    .frame(height: 32)
                    .background(Capsule().fill(Color.secondary.opacity(0.16)))
            }
            WidgetTapLink(url: WidgetLinks.talk) {
                Image(systemName: "mic.fill")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(.primary)
                    .frame(width: 44, height: 32)
                    .background(Capsule().fill(Color.secondary.opacity(0.16)))
                    .accessibilityLabel("Talk to Seira")
            }
        }
    }
}

/// "Sent", "Started" or "Could not send", with a way to open the chat after a failure.
struct WidgetActionNotice: View {
    let result: WidgetActionResult

    var body: some View {
        HStack(spacing: 8) {
            message
            if result.kind == .couldNotSend, let url = result.threadId.flatMap(WidgetChatLink.url(threadId:)) {
                WidgetTapLink(url: url) {
                    Text("Open chat")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(WidgetTint.working)
                }
            }
        }
    }

    @ViewBuilder
    private var message: some View {
        switch result.kind {
        case .sent:
            Text("Sent").font(.system(size: 12, weight: .semibold)).foregroundStyle(WidgetTint.done)
        case .started:
            Text("Started").font(.system(size: 12, weight: .semibold)).foregroundStyle(WidgetTint.done)
        case .couldNotSend:
            Text("Could not send. Open the chat to answer.")
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(WidgetTint.failed)
                .lineLimit(2)
        }
    }
}

/// How old the picture is, owed only when it is stale.
struct WidgetAsOf: View {
    let state: WidgetSnapshotState

    var body: some View {
        if case let .stale(snapshot) = state {
            Text("As of \(snapshot.writtenAt.formatted(date: .omitted, time: .shortened))")
                .font(.system(size: 11))
                .foregroundStyle(.tertiary)
        }
    }
}

/// The widgets that read the snapshot only. Besides now it plans an entry for the moment the
/// snapshot turns stale, for each routine time, and for the end of a shown action result,
/// so a count or a notice never outlives its moment.
struct HomeSnapshotProvider: TimelineProvider {
    func placeholder(in context: Context) -> UpdatesSnapshotEntry {
        UpdatesSnapshotEntry(date: Date(), state: .quiet(WidgetSnapshot.empty()))
    }

    func getSnapshot(in context: Context, completion: @escaping (UpdatesSnapshotEntry) -> Void) {
        completion(UpdatesSnapshotEntry(date: Date(), state: Self.state(at: Date())))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<UpdatesSnapshotEntry>) -> Void) {
        let now = Date()
        let snapshot = WidgetSnapshotStore.makeAppGroupStore()?.read()
        var entries = [UpdatesSnapshotEntry(date: now, state: WidgetSnapshotState.classify(snapshot, now: now))]
        for moment in Self.moments(of: snapshot, after: now) {
            entries.append(UpdatesSnapshotEntry(date: moment, state: WidgetSnapshotState.classify(snapshot, now: moment)))
        }
        completion(Timeline(entries: entries, policy: .after(now.addingTimeInterval(30 * 60))))
    }

    private static func state(at date: Date) -> WidgetSnapshotState {
        WidgetSnapshotState.classify(WidgetSnapshotStore.makeAppGroupStore()?.read(), now: date)
    }

    private static func moments(of snapshot: WidgetSnapshot?, after now: Date) -> [Date] {
        guard let snapshot else { return [] }
        var found: [Date] = [snapshot.writtenAt.addingTimeInterval(WidgetSnapshotState.freshnessInterval)]
        for routine in snapshot.routines ?? [] { found.append(routine.nextRunAt) }
        if let action = snapshot.lastAction { found.append(action.at.addingTimeInterval(action.shownFor)) }
        let later = found.filter { $0 > now }.sorted()
        return Array(later.prefix(8))
    }
}
