// The Quick task widget: a New task link, a microphone link and the last prompts as chips.
// A chip sends its text again, to the bot that got it first, without opening the app.
import AppIntents
import CompanionCore
import SwiftUI
import WidgetKit

@available(iOS 17.0, *)
struct QuickTaskWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "QuickTaskWidget", provider: HomeSnapshotProvider()) { entry in
            QuickTaskView(entry: entry)
                .widgetContainerBackground()
        }
        .configurationDisplayName("Quick task")
        .description("Start a task, or send one of your last prompts again.")
        .supportedFamilies([.systemMedium])
    }
}

@available(iOS 17.0, *)
struct QuickTaskView: View {
    let entry: UpdatesSnapshotEntry

    private var snapshot: WidgetSnapshot? { entry.state.snapshot }

    private var prompts: [WidgetPrompt] {
        Array((snapshot?.prompts ?? []).prefix(WidgetPrompt.limit))
    }

    private var notice: WidgetActionResult? {
        guard let result = snapshot?.lastAction, result.isShown(at: entry.date) else { return nil }
        return result
    }

    var body: some View {
        switch entry.state {
        case .unpaired:
            Placeholder(icon: "qrcode", message: "Open Seira to pair")
        default:
            content
        }
    }

    private var content: some View {
        VStack(alignment: .leading, spacing: 8) {
            WidgetComposeBar()
            if let notice {
                WidgetActionNotice(result: notice)
            }
            chips
            Spacer(minLength: 0)
        }
    }

    @ViewBuilder
    private var chips: some View {
        if prompts.isEmpty {
            Text("Your last prompts show here.")
                .font(.system(size: 12))
                .foregroundStyle(.secondary)
        } else {
            VStack(spacing: 6) {
                ForEach(prompts, id: \.self) { prompt in
                    chip(prompt)
                }
            }
        }
    }

    private func chip(_ prompt: WidgetPrompt) -> some View {
        Button(intent: QuickTaskSendIntent(text: prompt.text, botId: prompt.botId)) {
            HStack(spacing: 6) {
                Image(systemName: "arrow.up.circle.fill")
                    .foregroundStyle(WidgetTint.working)
                Text(verbatim: prompt.chipText)
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(.primary)
                    .lineLimit(1)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 10)
            .frame(height: 26)
            .background(Capsule().fill(Color.secondary.opacity(0.12)))
        }
        .buttonStyle(.plain)
    }
}
