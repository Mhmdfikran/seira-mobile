// The Today widget: three numbers and a timeline of what runs now and what runs next.
import CompanionCore
import SwiftUI
import WidgetKit

struct TodayWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "TodayWidget", provider: HomeSnapshotProvider()) { entry in
            TodayView(entry: entry)
                .widgetContainerBackground()
        }
        .configurationDisplayName("Today")
        .description("What is working, what waits for you and which routines run next.")
        .supportedFamilies([.systemLarge])
    }
}

enum RoutineWords {
    static func schedule(_ routine: WidgetRoutine) -> LocalizedStringKey {
        switch routine.scheduleKind {
        case "daily": return "Daily"
        case "once": return "Once"
        case "interval": return interval(routine.everyMinutes)
        default: return "Scheduled"
        }
    }

    private static func interval(_ minutes: Int?) -> LocalizedStringKey {
        guard let minutes, minutes > 0 else { return "Scheduled" }
        if minutes >= 60, minutes % 60 == 0 { return "Every \(minutes / 60) h" }
        return "Every \(minutes) min"
    }
}

private struct TodayCount: View {
    let value: Int
    let label: LocalizedStringKey
    let tint: Color

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(verbatim: String(value))
                .font(.system(size: 30, weight: .bold).monospacedDigit())
                .foregroundStyle(tint)
            Text(label)
                .font(.system(size: 11, weight: .medium))
                .foregroundStyle(.secondary)
                .lineLimit(2)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct TodayView: View {
    let entry: UpdatesSnapshotEntry

    private var snapshot: WidgetSnapshot? { entry.state.snapshot }

    var body: some View {
        Group {
            switch entry.state {
            case .unpaired:
                Placeholder(icon: "qrcode", message: "Open Seira to pair")
            default:
                content
            }
        }
        .widgetURL(WidgetLinks.newTask)
    }

    private var content: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .firstTextBaseline) {
                Text("Today")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundStyle(.secondary)
                Spacer()
                WidgetAsOf(state: entry.state)
            }
            counts
            Divider()
            timeline
            Spacer(minLength: 0)
            WidgetComposeBar()
        }
    }

    private var counts: some View {
        HStack(alignment: .top, spacing: 8) {
            TodayCount(value: snapshot?.workingCount ?? 0, label: "Working", tint: WidgetTint.working)
            TodayCount(value: snapshot?.waitingCount ?? 0, label: "Waiting for you", tint: WidgetTint.needs)
            TodayCount(
                value: snapshot?.routinesLeftToday(now: entry.date) ?? 0,
                label: "Routines left today",
                tint: WidgetTint.done
            )
        }
    }

    private var workingRows: [WidgetSnapshot.Row] {
        Array((snapshot?.rows ?? []).filter { $0.kind == .working }.prefix(3))
    }

    private var routines: [WidgetRoutine] {
        Array((snapshot?.routines ?? []).filter { $0.nextRunAt > entry.date }.prefix(5 - workingRows.count))
    }

    @ViewBuilder
    private var timeline: some View {
        if workingRows.isEmpty, routines.isEmpty {
            Text("All quiet")
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(.secondary)
        } else {
            VStack(alignment: .leading, spacing: 8) {
                ForEach(workingRows, id: \.chat) { row in
                    workingLine(row)
                }
                ForEach(routines, id: \.id) { routine in
                    routineLine(routine)
                }
            }
        }
    }

    private func workingLine(_ row: WidgetSnapshot.Row) -> some View {
        WidgetTapLink(url: WidgetChatLink.url(threadId: row.chat.threadId)) {
            HStack(spacing: 8) {
                StateRingHead(row: row, size: 24)
                Text(verbatim: row.chat.name)
                    .font(.system(size: 13, weight: .semibold))
                    .lineLimit(1)
                WidgetRowLine(row: row)
                    .font(.system(size: 12))
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                Spacer(minLength: 4)
                if let since = row.startedAt ?? row.since {
                    WidgetClock(since: since)
                }
            }
        }
    }

    private func routineLine(_ routine: WidgetRoutine) -> some View {
        WidgetTapLink(url: WidgetChatLink.url(threadId: routine.threadId)) {
            HStack(spacing: 8) {
                SeiraPlateHead(look: routine.look.look, mood: .idle, size: 24)
                Text(verbatim: routine.name)
                    .font(.system(size: 13, weight: .semibold))
                    .lineLimit(1)
                Spacer(minLength: 4)
                Text(routine.nextRunAt, style: .time)
                    .font(.system(size: 12, weight: .medium).monospacedDigit())
                    .foregroundStyle(.secondary)
            }
        }
    }
}
