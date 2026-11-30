// The buttons of the Glance Live Activity. A button that answers needs the interactive widgets of
// iOS 17 and runs in the app's own process; below that, and for every ask only the chat can answer,
// Open chat is the one control.
#if !targetEnvironment(macCatalyst)
import AppIntents
import CompanionCore
import SwiftUI

struct GlancePill: View {
    static let regularHeight: CGFloat = 30
    static let compactHeight: CGFloat = 24

    let title: LocalizedStringKey
    let fill: Color
    var height: CGFloat = GlancePill.regularHeight

    var body: some View {
        Text(title)
            .font(.system(size: 13, weight: .semibold))
            .foregroundStyle(.white)
            .lineLimit(1)
            .minimumScaleFactor(0.8)
            .frame(maxWidth: .infinity)
            .frame(height: height)
            .background(Capsule().fill(fill))
    }
}

/// A pill that is as wide as its text and never shrinks or cuts it. An answer needs this: a person
/// must read the whole answer.
struct GlanceNaturalPill: View {
    let title: Text
    let fill: Color

    var body: some View {
        title
            .font(.system(size: 13, weight: .semibold))
            .foregroundStyle(.white)
            .lineLimit(1)
            .fixedSize(horizontal: true, vertical: false)
            .padding(.horizontal, 14)
            .frame(height: 30)
            .background(Capsule().fill(fill))
    }
}

struct GlanceOpenChat: View {
    let content: GlanceContent
    var natural = false
    var height: CGFloat = GlancePill.regularHeight

    var body: some View {
        if let url = GlanceLink.chat(threadId: content.threadId) {
            Link(destination: url) {
                if natural {
                    GlanceNaturalPill(title: Text("Open chat"), fill: Color.white.opacity(0.16))
                } else {
                    GlancePill(title: "Open chat", fill: Color.white.opacity(0.16), height: height)
                }
            }
        }
    }
}

/// A link that looks like a pill.
struct GlanceLinkPill: View {
    let url: URL?
    let title: LocalizedStringKey
    let fill: Color

    var body: some View {
        if let url {
            Link(destination: url) { GlancePill(title: title, fill: fill) }
        }
    }
}

/// Deny and Allow once. Allow once shows only with `allowOnce` and a text that fits whole.
struct GlanceApprovalButtons: View {
    let content: GlanceContent
    let allowOnce: Bool

    var body: some View {
        if #available(iOS 17.0, *) {
            GlanceInteractiveApproval(content: content, allowOnce: allowOnce)
        } else {
            GlanceOpenChat(content: content)
        }
    }
}

@available(iOS 17.0, *)
private struct GlanceInteractiveApproval: View {
    let content: GlanceContent
    let allowOnce: Bool

    var body: some View {
        HStack(spacing: 8) {
            if content.showsDeny, let requestId = content.requestId {
                Button(intent: GlanceDenyIntent(botId: content.botId, threadId: content.threadId, requestId: requestId)) {
                    GlancePill(title: "Deny", fill: Color.white.opacity(0.16))
                }
                .buttonStyle(.plain)
            }
            if allowOnce && content.showsAllow, let requestId = content.requestId {
                Button(intent: GlanceAllowOnceIntent(botId: content.botId, threadId: content.threadId, requestId: requestId)) {
                    GlancePill(title: "Allow once", fill: content.accent)
                }
                .buttonStyle(.plain)
            }
            GlanceOpenChat(content: content)
        }
    }
}

/// Stop and Open chat while a bot works, in compact pills.
struct GlanceWorkingButtons: View {
    let content: GlanceContent

    var body: some View {
        if content.couldNotSend {
            GlanceOpenChat(content: content, height: GlancePill.compactHeight)
        } else if #available(iOS 17.0, *) {
            GlanceInteractiveStop(content: content)
        } else {
            GlanceOpenChat(content: content, height: GlancePill.compactHeight)
        }
    }
}

@available(iOS 17.0, *)
private struct GlanceInteractiveStop: View {
    let content: GlanceContent

    var body: some View {
        HStack(spacing: 8) {
            Button(intent: GlanceStopIntent(botId: content.botId, threadId: content.threadId)) {
                GlancePill(title: "Stop", fill: Color.white.opacity(0.16), height: GlancePill.compactHeight)
            }
            .buttonStyle(.plain)
            GlanceOpenChat(content: content, height: GlancePill.compactHeight)
        }
    }
}

/// Up to 2 answers and Open chat. When the row is too narrow for the whole answers, only Open chat shows.
struct GlanceQuestionButtons: View {
    let content: GlanceContent

    var body: some View {
        if content.options.isEmpty {
            GlanceOpenChat(content: content)
        } else if #available(iOS 17.0, *) {
            ViewThatFits(in: .horizontal) {
                GlanceInteractiveAnswers(content: content, withChat: true)
                GlanceInteractiveAnswers(content: content, withChat: false)
                GlanceOpenChat(content: content)
            }
        } else {
            GlanceOpenChat(content: content)
        }
    }
}

@available(iOS 17.0, *)
private struct GlanceInteractiveAnswers: View {
    let content: GlanceContent
    let withChat: Bool

    var body: some View {
        HStack(spacing: 8) {
            if let requestId = content.requestId {
                ForEach(content.options, id: \.self) { option in
                    Button(intent: GlanceAnswerIntent(
                        botId: content.botId, threadId: content.threadId, requestId: requestId, option: option
                    )) {
                        GlanceNaturalPill(title: OptionTitle.text(option), fill: content.accent.opacity(0.9))
                    }
                    .buttonStyle(.plain)
                }
            }
            if withChat { GlanceOpenChat(content: content, natural: true) }
        }
    }
}

/// Try again and Open chat after a failure.
struct GlanceFailedButtons: View {
    let content: GlanceContent

    var body: some View {
        if !content.canRetry {
            GlanceOpenChat(content: content)
        } else if #available(iOS 17.0, *) {
            GlanceInteractiveRetry(content: content)
        } else {
            GlanceOpenChat(content: content)
        }
    }
}

@available(iOS 17.0, *)
private struct GlanceInteractiveRetry: View {
    let content: GlanceContent

    var body: some View {
        HStack(spacing: 8) {
            Button(intent: GlanceRetryIntent(botId: content.botId, threadId: content.threadId)) {
                GlancePill(title: "Try again", fill: content.accent)
            }
            .buttonStyle(.plain)
            GlanceOpenChat(content: content)
        }
    }
}
#endif
