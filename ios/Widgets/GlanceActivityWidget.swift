// The Glance Live Activity: the one bot that needs you most, on the lock
// screen and in the Dynamic Island. The head is the bot's own mascot; the
// colour of the state is the only count of attention, never a number.
#if !targetEnvironment(macCatalyst)
import ActivityKit
import CompanionCore
import SwiftUI
import WidgetKit

struct GlanceActivityWidget: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: GlanceActivityAttributes.self) { context in
            GlanceLockScreen(content: context.state, stale: glanceIsStale(context))
                .activityBackgroundTint(.black)
                .activitySystemActionForegroundColor(.white)
                .widgetURL(GlanceLink.chat(threadId: context.state.threadId))
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    GlanceNameplate(content: context.state)
                        .padding(.leading, 2)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    GlanceHeaderMark(content: context.state, stale: glanceIsStale(context))
                }
                DynamicIslandExpandedRegion(.bottom) {
                    GlanceBody(content: context.state, stale: glanceIsStale(context))
                        .padding(.top, 2)
                }
            } compactLeading: {
                GlanceCompactLeading(content: context.state)
            } compactTrailing: {
                GlanceCompactTrailing(content: context.state, stale: glanceIsStale(context))
            } minimal: {
                GlanceMinimal(content: context.state)
            }
            .keylineTint(context.state.accent)
            .widgetURL(GlanceLink.chat(threadId: context.state.threadId))
        }
    }
}

/// `ActivityViewContext.isStale` needs iOS 16.2; before that an activity never reads as stale.
private func glanceIsStale(_ context: ActivityViewContext<GlanceActivityAttributes>) -> Bool {
    if #available(iOS 16.2, *) { return context.state.isOutdated(stale: context.isStale) }
    return false
}

/// The lock screen draws what the expanded island draws: the header, then the body of the state.
private struct GlanceLockScreen: View {
    let content: GlanceContent
    let stale: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                GlanceNameplate(content: content, size: 30)
                Spacer(minLength: 8)
                GlanceHeaderMark(content: content, stale: stale)
            }
            GlanceBody(content: content, stale: stale)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
    }
}
#endif
