// The parts of the Glance Live Activity that sit in the Dynamic Island's compact and minimal forms,
// and the marks the expanded form and the lock screen share.
#if !targetEnvironment(macCatalyst)
import CompanionCore
import SwiftUI

struct GlanceHead: View {
    let content: GlanceContent
    let size: CGFloat

    var body: some View {
        SeiraPlateHead(look: content.look, mood: content.mood, size: size)
    }
}

struct GlanceOtherHead: View {
    let other: GlanceOther
    let size: CGFloat

    var body: some View {
        SeiraPlateHead(look: other.look, mood: other.mood, size: size)
            .overlay(Circle().stroke(Color.black, lineWidth: 1.5))
    }
}

/// Compact leading: one head, or up to 3 overlapping heads for a crew.
struct GlanceCompactLeading: View {
    let content: GlanceContent

    var body: some View {
        if content.isCrew {
            HStack(spacing: -9) {
                GlanceHead(content: content, size: 22)
                ForEach(content.others, id: \.threadId) { other in
                    GlanceOtherHead(other: other, size: 22)
                }
            }
        } else {
            GlanceHead(content: content, size: 24)
        }
    }
}

/// Compact trailing: the running clock while the bot works, else a mark and one short word.
struct GlanceCompactTrailing: View {
    let content: GlanceContent
    let stale: Bool

    var body: some View {
        if content.isCrew {
            GlanceDots(content: content)
        } else if stale {
            Image(systemName: "clock.badge.exclamationmark").font(.system(size: 12)).foregroundStyle(.white.opacity(0.7))
        } else {
            GlanceCompactMark(content: content)
        }
    }
}

private struct GlanceCompactMark: View {
    let content: GlanceContent

    var body: some View {
        switch content.state {
        case .working:
            GlanceClock(startedAt: content.startedAt, compact: true)
        case .needs:
            GlanceSymbolWord(symbol: "hand.raised.fill", word: content.showsApproval ? LocalizedStringKey("Allow?") : nil, tint: content.accent)
        case .question:
            GlanceSymbolWord(symbol: "bubble.left.fill", word: "Asks", tint: content.accent)
        case .done:
            GlanceDoneMark(content: content)
        case .failed:
            GlanceSymbolWord(symbol: "exclamationmark.triangle.fill", word: "Failed", tint: content.accent)
        }
    }
}

private struct GlanceSymbolWord: View {
    let symbol: String
    let word: LocalizedStringKey?
    let tint: Color

    var body: some View {
        HStack(spacing: 3) {
            Image(systemName: symbol).font(.system(size: 12, weight: .semibold))
            if let word {
                Text(word).font(.system(size: 12, weight: .semibold)).lineLimit(1)
            }
        }
        .foregroundStyle(tint)
    }
}

private struct GlanceDoneMark: View {
    let content: GlanceContent

    var body: some View {
        HStack(spacing: 3) {
            Image(systemName: "checkmark.circle.fill").font(.system(size: 12, weight: .semibold))
            if let ms = content.durationMs {
                Text(verbatim: GlanceFormat.duration(ms: ms, compact: true))
                    .font(.system(size: 12, weight: .semibold))
                    .monospacedDigit()
                    .lineLimit(1)
            }
        }
        .foregroundStyle(content.accent)
    }
}

/// Compact trailing of a crew: one dot in the colour of each bot's state.
private struct GlanceDots: View {
    let content: GlanceContent

    var body: some View {
        HStack(spacing: 3) {
            Circle().fill(content.accent).frame(width: 7, height: 7)
            ForEach(content.others, id: \.threadId) { other in
                Circle().fill(other.state.accent).frame(width: 7, height: 7)
            }
        }
    }
}

/// Minimal: a ring in the colour of the state around the head.
struct GlanceMinimal: View {
    let content: GlanceContent

    var body: some View {
        ZStack {
            Circle().strokeBorder(content.accent, lineWidth: 2)
            SeiraPlateHead(look: content.look, mood: content.mood, size: 18)
        }
    }
}

/// The turn's running time. The system draws it, so it counts without an update from the app.
struct GlanceClock: View {
    let startedAt: Int64?
    let compact: Bool

    var body: some View {
        if let startedAt {
            let now = Date()
            let start = min(Date(timeIntervalSince1970: TimeInterval(startedAt) / 1_000), now)
            Text(timerInterval: start...start.addingTimeInterval(8 * 3_600), pauseTime: nil, countsDown: false, showsHours: !compact)
                .font(.system(size: compact ? 12 : 15, weight: .semibold))
                .monospacedDigit()
                .foregroundStyle(compact ? GlanceState.working.accent : Color.white)
                .multilineTextAlignment(.trailing)
                .lineLimit(1)
                .frame(width: compact ? 46 : 64, alignment: .trailing)
        }
    }
}

/// The right end of the expanded header and the lock screen header.
struct GlanceHeaderMark: View {
    let content: GlanceContent
    let stale: Bool

    var body: some View {
        if stale {
            EmptyView()
        } else if content.state == .working {
            GlanceClock(startedAt: content.startedAt, compact: false)
        } else {
            Image(systemName: content.state.symbol)
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(content.accent)
        }
    }
}

/// The head and the name of the focus bot.
struct GlanceNameplate: View {
    let content: GlanceContent
    var size: CGFloat = 32

    var body: some View {
        HStack(spacing: 8) {
            GlanceHead(content: content, size: size)
            Text(content.name)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(.white)
                .lineLimit(1)
        }
    }
}
#endif
