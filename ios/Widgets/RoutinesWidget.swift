// The Routines widget: the next routine with a countdown that the system keeps running,
// a Run now button, and the routines after it.
import AppIntents
import CompanionCore
import SwiftUI
import WidgetKit

@available(iOS 17.0, *)
struct RoutinesWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "RoutinesWidget", provider: HomeSnapshotProvider()) { entry in
            RoutinesView(entry: entry)
                .widgetContainerBackground()
        }
        .configurationDisplayName("Routines")
        .description("The next routine, how long until it runs, and a button to run it now.")
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

@available(iOS 17.0, *)
struct RoutinesView: View {
    @Environment(\.widgetFamily) private var family
    let entry: UpdatesSnapshotEntry

    private var upcoming: [WidgetRoutine] {
        (entry.state.snapshot?.routines ?? []).filter { $0.nextRunAt > entry.date }
    }

    private var notice: WidgetActionResult? {
        guard let result = entry.state.snapshot?.lastAction, result.isShown(at: entry.date) else { return nil }
        return result
    }

    var body: some View {
        switch entry.state {
        case .unpaired:
            Placeholder(icon: "qrcode", message: "Open Seira to pair")
        default:
            if let next = upcoming.first {
                filled(next)
            } else {
                Placeholder(icon: "clock", message: "No routines scheduled")
            }
        }
    }

    private func filled(_ next: WidgetRoutine) -> some View {
        HStack(alignment: .top, spacing: 12) {
            primary(next)
            if family == .systemMedium {
                others
            }
        }
    }

    private func primary(_ next: WidgetRoutine) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            WidgetTapLink(url: WidgetChatLink.url(threadId: next.threadId)) {
                HStack(spacing: 6) {
                    SeiraPlateHead(look: next.look.look, mood: .idle, size: 22)
                    Text(verbatim: next.name)
                        .font(.system(size: 13, weight: .semibold))
                        .lineLimit(1)
                }
            }
            Text(timerInterval: entry.date...next.nextRunAt, countsDown: true)
                .font(.system(size: 26, weight: .bold).monospacedDigit())
                .minimumScaleFactor(0.7)
                .lineLimit(1)
            ProgressView(timerInterval: entry.date...next.nextRunAt, countsDown: false) { EmptyView() } currentValueLabel: { EmptyView() }
                .tint(WidgetTint.working)
            Spacer(minLength: 0)
            action(next)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    @ViewBuilder
    private func action(_ next: WidgetRoutine) -> some View {
        if let notice {
            WidgetActionNotice(result: notice)
        } else {
            Button(intent: RoutineRunNowIntent(routineId: next.id)) {
                Label("Run now", systemImage: "play.fill")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(.primary)
                    .frame(maxWidth: .infinity)
                    .frame(height: 28)
                    .background(Capsule().fill(Color.secondary.opacity(0.16)))
            }
            .buttonStyle(.plain)
        }
    }

    private var others: some View {
        VStack(alignment: .leading, spacing: 8) {
            ForEach(Array(upcoming.dropFirst().prefix(3)), id: \.id) { routine in
                otherLine(routine)
            }
            Spacer(minLength: 0)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func otherLine(_ routine: WidgetRoutine) -> some View {
        WidgetTapLink(url: WidgetChatLink.url(threadId: routine.threadId)) {
            VStack(alignment: .leading, spacing: 1) {
                Text(verbatim: routine.name)
                    .font(.system(size: 12, weight: .semibold))
                    .lineLimit(1)
                HStack(spacing: 4) {
                    Text(routine.nextRunAt, style: .time)
                        .monospacedDigit()
                    Text(RoutineWords.schedule(routine))
                }
                .font(.system(size: 11))
                .foregroundStyle(.secondary)
                .lineLimit(1)
            }
        }
    }
}
