// The Crew widget: the bots that need you, work or have finished, with
// the reach to keep itself current after the app is gone. It keeps the kind
// "WorkingMonitorWidget" so a widget already on a home screen stays there.
//
// The other widgets age honestly — they keep the snapshot and say how
// old it is. This one earns the budget WidgetKit grants a widget whose
// subject is always moving: when it wakes to a stale snapshot (the app
// has been gone fifteen minutes), the provider performs the same
// miniature hydration a widget answer does — pairing registry, shared
// token, one route loop — and republishes the snapshot before the
// timeline is built. A computer that cannot be reached changes nothing:
// the aged snapshot stands and the footer says how old it is.
//
// The rows are the drawer's working rows: face, name, the line the bot
// is on, and the elapsed clock that began when the work did — the same
// interval the island and the per-bot widget run, kept ticking by the
// system between timeline reloads.
import CompanionCore
import SwiftUI
import WidgetKit

struct WorkingMonitorWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "WorkingMonitorWidget", provider: WorkingMonitorProvider()) { entry in
            WorkingMonitorView(entry: entry)
                .widgetContainerBackground()
        }
        .configurationDisplayName("Crew")
        .description("Your bots at a glance: who needs you, who is working and who has finished.")
        .supportedFamilies([.systemMedium, .systemLarge])
    }
}

// MARK: - Timeline

/// One rendered moment of the working section. Relevance is the arc's
/// own score for work in progress, 0.6 — this widget is never about
/// the asks, so it never claims their 1.0.
struct WorkingMonitorEntry: TimelineEntry {
    let date: Date
    let state: WidgetSnapshotState

    var rows: [WidgetSnapshot.Row] {
        state.snapshot?.rows ?? []
    }

    var relevance: TimelineEntryRelevance? {
        TimelineEntryRelevance(score: rows.isEmpty ? 0.2 : 0.6)
    }
}

/// Reads the published snapshot — and, when it has gone stale, replaces
/// it first. The network reach is deliberately this provider's alone:
/// the needs-you widgets speak for moments the app witnessed, where a
/// budgeted poll would under-represent; this widget's subject is work
/// that outlives the app, which is exactly what the reach is for.
struct WorkingMonitorProvider: TimelineProvider {
    func placeholder(in context: Context) -> WorkingMonitorEntry {
        WorkingMonitorEntry(date: Date(), state: .quiet(WidgetSnapshot.empty()))
    }

    func getSnapshot(in context: Context, completion: @escaping (WorkingMonitorEntry) -> Void) {
        completion(WorkingMonitorEntry(date: Date(), state: current(now: Date())))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<WorkingMonitorEntry>) -> Void) {
        Task { completion(await timeline(now: Date())) }
    }

    private func timeline(now: Date) async -> Timeline<WorkingMonitorEntry> {
        var state = current(now: now)
        // The app has been gone fifteen minutes — ask the computer
        // ourselves, then read once more. The trigger is the written
        // age, not the rendered case — classification only relabels
        // what was written, and work that started after the app left
        // would otherwise stay invisible until the next app write.
        // Best effort by design: a refresh that cannot reach
        // the computer leaves the aged snapshot standing, and the view
        // says how old it is.
        if isAged(now: now) {
            await refreshFromNetwork()
            state = current(now: now)
        }
        var entries = [WorkingMonitorEntry(date: now, state: state)]
        if case let .fresh(snapshot) = state {
            entries.append(
                WorkingMonitorEntry(
                    date: snapshot.writtenAt.addingTimeInterval(WidgetSnapshotState.freshnessInterval),
                    state: .stale(snapshot)
                )
            )
        }
        return Timeline(entries: entries, policy: .after(now.addingTimeInterval(30 * 60)))
    }

    private func current(now: Date) -> WidgetSnapshotState {
        WidgetSnapshotState.classify(WidgetSnapshotStore.makeAppGroupStore()?.read(), now: now)
    }

    /// Whether the published snapshot has crossed the freshness line —
    /// read from the file rather than the classified state, because the
    /// quiet case carries no age with it.
    private func isAged(now: Date) -> Bool {
        guard let snapshot = WidgetSnapshotStore.makeAppGroupStore()?.read() else { return false }
        return now.timeIntervalSince(snapshot.writtenAt) >= WidgetSnapshotState.freshnessInterval
    }

    /// The Share extension's reach in miniature — registry, shared
    /// token, one route loop — wrapped in the same best-effort silence
    /// the post-answer refresh keeps. A locked keychain or a missing
    /// pairing simply means no refresh this cycle.
    private func refreshFromNetwork() async {
        guard
            let store = WidgetSnapshotStore.makeAppGroupStore(),
            let snapshot = store.read(),
            let connection = SeiraSharedConnectionStore.loadRegistry()
                .connection(id: snapshot.connectionID),
            let token = try? SeiraSharedKeychain.token(for: connection.id)
        else { return }
        await WidgetSnapshotRefresh.refresh(connection: connection, token: token, store: store)
    }
}

// MARK: - View

struct WorkingMonitorView: View {
    @Environment(\.widgetFamily) private var family
    let entry: WorkingMonitorEntry

    private var capacity: Int { family == .systemLarge ? 5 : 3 }

    private var shown: [WidgetSnapshot.Row] {
        Array(entry.rows.prefix(capacity))
    }

    private var isStale: Bool {
        if case .stale = entry.state { return true }
        return false
    }

    var body: some View {
        Group {
            switch entry.state {
            case .unpaired:
                Placeholder(icon: "qrcode", message: "Open Seira to pair")
            case .quiet:
                Placeholder(icon: "checkmark.circle", message: "All quiet")
            case .fresh, .stale:
                if shown.isEmpty {
                    Placeholder(icon: "checkmark.circle", message: "All quiet")
                } else {
                    crew
                }
            }
        }
        .widgetURL(entry.rows.first.flatMap { WidgetChatLink.url(threadId: $0.chat.threadId) })
    }

    private var crew: some View {
        VStack(alignment: .leading, spacing: 8) {
            header
            ForEach(shown, id: \.chat) { row in
                rowView(row)
            }
            Spacer(minLength: 0)
            if family == .systemLarge {
                WidgetComposeBar()
            }
        }
        .opacity(isStale ? 0.7 : 1)
    }

    private var header: some View {
        HStack(alignment: .firstTextBaseline) {
            Text("Crew")
                .font(.system(size: 12, weight: .bold))
                .foregroundStyle(.secondary)
            Spacer()
            WidgetAsOf(state: entry.state)
        }
    }

    private func rowView(_ row: WidgetSnapshot.Row) -> some View {
        WidgetTapLink(url: WidgetChatLink.url(threadId: row.chat.threadId)) {
            HStack(spacing: 10) {
                StateRingHead(row: row, size: 30)
                VStack(alignment: .leading, spacing: 1) {
                    Text(row.chat.name)
                        .font(.system(size: 13, weight: .semibold))
                        .lineLimit(1)
                    WidgetRowLine(row: row)
                        .font(.system(size: 11))
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                Spacer(minLength: 4)
                trailing(row)
            }
        }
    }

    @ViewBuilder
    private func trailing(_ row: WidgetSnapshot.Row) -> some View {
        if row.kind == .working, let since = row.startedAt ?? row.since {
            WidgetClock(since: since)
        }
    }
}
