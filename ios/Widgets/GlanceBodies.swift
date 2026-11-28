// What the Glance Live Activity says below the header, in each state. The expanded island and the lock
// screen draw the same bodies.
#if !targetEnvironment(macCatalyst)
import CompanionCore
import SwiftUI

/// One body for the state of the focus bot. An outdated activity shows no buttons and no clock: its
/// content may be wrong. A stale done activity is not outdated.
struct GlanceBody: View {
    let content: GlanceContent
    let stale: Bool

    var body: some View {
        if stale {
            GlanceStaleBody()
        } else if content.isCrew {
            GlanceCrewBody(content: content)
        } else {
            GlanceStateBody(content: content)
        }
    }
}

private struct GlanceStateBody: View {
    let content: GlanceContent

    var body: some View {
        switch content.state {
        case .working: GlanceWorkingBody(content: content)
        case .needs: GlanceFittedApproval(content: content)
        case .question: GlanceQuestionBody(content: content)
        case .done: GlanceDoneBody(content: content)
        case .failed: GlanceFailedBody(content: content)
        }
    }
}

private struct GlanceStaleBody: View {
    var body: some View {
        Text("Open Seira to see the latest.")
            .font(.system(size: 13))
            .foregroundStyle(.white.opacity(0.7))
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

private struct GlanceCouldNotSend: View {
    var body: some View {
        Text("Could not send. Open the chat to answer.")
            .font(.system(size: 13))
            .foregroundStyle(.white.opacity(0.85))
            .fixedSize(horizontal: false, vertical: true)
    }
}

// MARK: Working

private struct GlanceWorkingBody: View {
    let content: GlanceContent

    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            if content.showsLine {
                Text(content.line)
                    .font(.system(size: 13))
                    .foregroundStyle(.white)
                    .lineLimit(content.steps == nil ? 2 : 1)
            }
            if content.activity != nil || content.steps != nil {
                GlanceWorkingProgress(content: content)
            }
            if content.couldNotSend { GlanceCouldNotSend() }
            GlanceWorkingButtons(content: content)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// ActivityKit cuts the expanded island at 160 pt. One row and thin segments keep Stop and Open chat in it.
private struct GlanceWorkingProgress: View {
    let content: GlanceContent

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 8) {
                if let activity = content.activity {
                    Text(activity.words).lineLimit(1)
                }
                Spacer(minLength: 0)
                if let steps = content.steps {
                    Text("Step \(steps.current) of \(steps.total)").lineLimit(1).fixedSize()
                }
            }
            .font(.system(size: 12))
            .foregroundStyle(.white.opacity(0.6))
            if let steps = content.steps, steps.total <= 8 {
                GlanceStepSegments(steps: steps, tint: content.accent)
            }
        }
    }
}

private struct GlanceStepSegments: View {
    let steps: GlanceSteps
    let tint: Color

    var body: some View {
        HStack(spacing: 3) {
            ForEach(0..<steps.total, id: \.self) { index in
                Capsule().fill(fill(index)).frame(height: 3)
            }
        }
    }

    private func fill(_ index: Int) -> Color {
        if index < steps.done { return tint }
        return index == steps.done ? tint.opacity(0.5) : Color.white.opacity(0.2)
    }
}

// MARK: Approval

/// Security: Allow once shows only when the whole text fits the height the system gives. If it
/// does not, the second layout shows the title and Deny / Open chat.
private struct GlanceFittedApproval: View {
    let content: GlanceContent

    var body: some View {
        if content.showsAllow {
            ViewThatFits(in: .vertical) {
                GlanceApprovalBody(content: content, full: true)
                GlanceApprovalBody(content: content, full: false)
            }
        } else {
            GlanceApprovalBody(content: content, full: true)
        }
    }
}

/// The approval's title and its whole text, then the buttons. With `full` false the text is
/// left out and so is Allow once: a person never allows text that the screen may cut.
private struct GlanceApprovalBody: View {
    let content: GlanceContent
    let full: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            if content.showsApproval && !content.title.isEmpty {
                Text(content.title)
                    .font(.system(size: 11, weight: .medium))
                    .foregroundStyle(.white.opacity(0.85))
                    .lineLimit(nil)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if full && content.showsDetail {
                GlanceDetailBox(text: content.detail)
            }
            if content.couldNotSend { GlanceCouldNotSend() }
            GlanceApprovalButtons(content: content, allowOnce: full)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

private struct GlanceDetailBox: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.system(size: 11, design: .monospaced))
            .foregroundStyle(.white)
            .lineLimit(nil)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 8)
            .padding(.vertical, 5)
            .background(RoundedRectangle(cornerRadius: 7).fill(Color.white.opacity(0.12)))
    }
}

// MARK: Question

private struct GlanceQuestionBody: View {
    let content: GlanceContent

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if !content.title.isEmpty {
                Text(content.title)
                    .font(.system(size: 14))
                    .foregroundStyle(.white)
                    .lineLimit(2)
            }
            if content.couldNotSend { GlanceCouldNotSend() }
            GlanceQuestionButtons(content: content)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

// MARK: Done

private struct GlanceDoneBody: View {
    let content: GlanceContent

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if !content.summary.isEmpty {
                Text(content.summary)
                    .font(.system(size: 14))
                    .foregroundStyle(.white)
                    .lineLimit(2)
            }
            GlanceDoneFacts(content: content)
            HStack(spacing: 8) {
                GlanceLinkPill(url: GlanceLink.chat(threadId: content.threadId), title: "Read reply", fill: Color.white.opacity(0.16))
                GlanceLinkPill(url: GlanceLink.compose(threadId: content.threadId), title: "Next task", fill: content.accent)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// How long the turn took and how many files it changed.
private struct GlanceDoneFacts: View {
    let content: GlanceContent

    var body: some View {
        HStack(spacing: 6) {
            if let ms = content.durationMs {
                Text(verbatim: GlanceFormat.duration(ms: ms, compact: false)).monospacedDigit()
            }
            if let files = content.filesChanged, files > 0 {
                Text("\(files) files changed")
            }
        }
        .font(.system(size: 12))
        .foregroundStyle(.white.opacity(0.6))
        .lineLimit(1)
    }
}

// MARK: Failed

private struct GlanceFailedBody: View {
    let content: GlanceContent

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            GlanceFailureText(content: content)
                .font(.system(size: 14))
                .foregroundStyle(.white)
                .lineLimit(3)
                .fixedSize(horizontal: false, vertical: true)
            if content.couldNotSend { GlanceCouldNotSend() }
            GlanceFailedButtons(content: content)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// The cause in one sentence a person can act on. It names no error and no tool.
private struct GlanceFailureText: View {
    let content: GlanceContent

    var body: some View {
        switch content.failure {
        case .limit?:
            if let reset = content.failureResetsAt {
                Text("You reached your usage limit. It resets at \(GlanceFormat.time(ms: reset)).")
            } else {
                Text("You reached your usage limit.")
            }
        case .setup?:
            Text("Something must be set up before this can run. Open the chat to see what.")
        case .other?, nil:
            Text("The task stopped before it finished.")
        }
    }
}

// MARK: Crew

/// The focus in short form, then one row for each other bot. Each row opens that bot's chat.
private struct GlanceCrewBody: View {
    let content: GlanceContent

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            GlanceCrewFocus(content: content)
            ForEach(content.others, id: \.threadId) { other in
                GlanceCrewRow(other: other)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

private struct GlanceCrewFocus: View {
    let content: GlanceContent

    var body: some View {
        Text(verbatim: short)
            .font(.system(size: 13))
            .foregroundStyle(.white.opacity(0.85))
            .lineLimit(1)
    }

    private var short: String {
        switch content.state {
        case .working: return content.line
        case .needs, .question: return content.title
        case .done: return content.summary
        case .failed: return ""
        }
    }
}

private struct GlanceCrewRow: View {
    let other: GlanceOther

    var body: some View {
        if let url = GlanceLink.chat(threadId: other.threadId) {
            Link(destination: url) { label }
        } else {
            label
        }
    }

    private var label: some View {
        HStack(spacing: 8) {
            GlanceOtherHead(other: other, size: 22)
            Text(verbatim: other.name)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(.white)
                .lineLimit(1)
            Spacer(minLength: 4)
            GlanceCrewRowState(other: other)
            Circle().fill(other.state.accent).frame(width: 7, height: 7)
        }
        .frame(height: 28)
    }
}

private struct GlanceCrewRowState: View {
    let other: GlanceOther

    var body: some View {
        if other.line.isEmpty {
            Text(other.state.word)
                .font(.system(size: 12))
                .foregroundStyle(.white.opacity(0.6))
                .lineLimit(1)
        } else {
            Text(verbatim: other.line)
                .font(.system(size: 12))
                .foregroundStyle(.white.opacity(0.6))
                .lineLimit(1)
        }
    }
}
#endif
