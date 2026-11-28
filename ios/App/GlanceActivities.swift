// One Live Activity for Glance: the bot that needs you most, then the one
// that failed, then the one that has worked longest. The model in
// CompanionCore picks the focus; this file keeps the system activity equal
// to it. The stream is foreground-only and there is no push path, so the
// activity is exact while the app is alive.
#if !targetEnvironment(macCatalyst)
import ActivityKit
import UIKit
#endif
import Combine
import CompanionCore
import Foundation

#if !targetEnvironment(macCatalyst)
/// ActivityKit's content API is iOS 16.2, so the coordinator is never built on anything older.
@available(iOS 16.2, *)
@MainActor
final class GlanceCoordinator {
    private typealias SystemActivity = Activity<GlanceActivityAttributes>

    /// A bot's streamed line changes on every window; one update per this many seconds is enough.
    private static let lineInterval: TimeInterval = 5
    /// While a bot works the system marks the activity stale this long after the last update.
    private static let staleInterval: TimeInterval = 120
    /// While the stream is live, a working activity is sent again at least this often.
    private static let renewInterval: TimeInterval = 60

    private var cancellable: AnyCancellable?
    private var statusCancellable: AnyCancellable?
    private weak var session: Session?
    private let authorization = ActivityAuthorizationInfo()
    private var activitiesEnabled = false
    private var enablementTask: Task<Void, Never>?
    private var memory = GlanceMemory()
    private var couldNotSend = Set<String>()
    private var sent: (content: GlanceContent, at: Date)?
    /// When the finished bot on show leaves the island.
    private var leaveAt: Date?
    private var due: Date?
    private var dueTask: Task<Void, Never>?
    #if DEBUG
    private var showsScene = false
    private var sceneReport: GlanceSceneReport?
    #endif

    func attach(to session: Session) {
        self.session = session
        activitiesEnabled = authorization.areActivitiesEnabled
        enablementTask?.cancel()
        enablementTask = Task { [weak self, authorization] in
            for await enabled in authorization.activityEnablementUpdates {
                self?.activitiesEnabled = enabled
            }
        }
        endPerBotActivities()
        GlanceAnswer.handler = { [weak self] botId, threadId, requestId, allow in
            await self?.answer(botId: botId, threadId: threadId, requestId: requestId, allow: allow)
        }
        GlanceAnswer.stopHandler = { [weak self] botId, threadId in
            await self?.stop(botId: botId, threadId: threadId)
        }
        GlanceAnswer.chooseHandler = { [weak self] botId, threadId, requestId, option in
            await self?.choose(botId: botId, threadId: threadId, requestId: requestId, option: option)
        }
        GlanceAnswer.retryHandler = { [weak self] botId, threadId in
            await self?.retry(botId: botId, threadId: threadId)
        }
        #if DEBUG
        if let scene = Self.requestedScene() {
            showsScene = true
            startScene(scene)
            return
        }
        #endif
        // A fixed window, so a bot that streams all the time cannot hold the first update back.
        cancellable = session.$state
            .collect(.byTime(DispatchQueue.main, .milliseconds(400)))
            .compactMap(\.last)
            .sink { [weak self] state in self?.sync(state) }
        statusCancellable = session.$status
            .removeDuplicates()
            .sink { [weak self] status in
                if status != .live { self?.handOffDone() }
            }
    }

    private func endPerBotActivities() {
        for activity in Activity<BotActivityAttributes>.activities {
            Task { await activity.end(nil, dismissalPolicy: .immediate) }
        }
    }

    private func isLive(_ activity: SystemActivity) -> Bool {
        activity.activityState == .active || activity.activityState == .stale
    }

    private func sync(_ state: CompanionState) {
        guard activitiesEnabled else { return }
        #if DEBUG
        if showsScene { return }
        #endif
        let now = Date()
        let digests = Glance.digests(state, threadIds: memory.threadIds)
        let (next, view) = Glance.step(
            memory, bots: Glance.bots(state), now: Int64(now.timeIntervalSince1970 * 1_000), digests: digests
        )
        memory = next
        var wake = view.nextAt.map { Date(timeIntervalSince1970: TimeInterval($0) / 1_000) }

        let all = SystemActivity.activities
        let running = all.filter(isLive)
        for extra in running.dropFirst() {
            Task { await extra.end(nil, dismissalPolicy: .immediate) }
        }
        guard let focus = view.focus else {
            sent = nil
            leaveAt = nil
            couldNotSend.removeAll()
            for activity in all where activity.activityState != .dismissed {
                Task { await activity.end(nil, dismissalPolicy: .immediate) }
            }
            schedule(at: wake)
            return
        }

        let keys = Self.sendKey(focus.bot).map { [$0] } ?? []
        couldNotSend = couldNotSend.filter { keys.contains($0) }
        let content = GlanceContent(
            entry: focus,
            others: view.entries.dropFirst().prefix(GlanceContent.othersMax).map(\.bot),
            couldNotSend: !couldNotSend.isEmpty
        )

        if focus.bot.state == .done {
            finish(content, until: focus.until, now: now, existing: running.first, wake: wake)
            return
        }
        leaveAt = nil
        for ended in all where ended.activityState == .ended {
            Task { await ended.end(nil, dismissalPolicy: .immediate) }
        }

        let live = content.state == .working && session?.status == .live
        let renewAt = live ? sent.map { $0.at.addingTimeInterval(Self.renewInterval) } : nil
        if let last = sent, running.first != nil {
            if last.content == content, renewAt.map({ $0 > now }) ?? true {
                schedule(at: Self.earliest(wake, renewAt))
                return
            }
            if isLineOnly(content, after: last.content) {
                let ready = last.at.addingTimeInterval(Self.lineInterval)
                if ready > now {
                    schedule(at: Self.earliest(wake, ready, renewAt))
                    return
                }
            }
        }
        let alert = isNewAsk(content, after: sent?.content)
        sent = (content, now)
        send(content, alert: alert, to: running.first, now: now)
        wake = Self.earliest(wake, live ? now.addingTimeInterval(Self.renewInterval) : nil)
        schedule(at: wake)
    }

    /// A finished bot shows in the island until `until`. The activity takes the done content, and
    /// the due timer ends it then. When the stream stops first, `handOffDone` ends it.
    private func finish(_ content: GlanceContent, until: Int64?, now: Date, existing: SystemActivity?, wake: Date?) {
        guard let existing else {
            schedule(at: wake)
            return
        }
        let leave = until.map { Date(timeIntervalSince1970: TimeInterval($0) / 1_000) } ?? now
        leaveAt = leave
        if sent?.content != content {
            sent = (content, now)
            Task { await existing.update(ActivityContent(state: content, staleDate: leave)) }
        }
        schedule(at: Self.earliest(wake, leave))
    }

    /// Without the stream the app can be suspended before the finished bot leaves. The activity
    /// ends now with the done content, and the system removes it when the bot leaves.
    private func handOffDone() {
        guard let last = sent, last.content.state == .done, let leave = leaveAt else { return }
        leaveAt = nil
        let ending = ActivityContent(state: last.content, staleDate: leave)
        let policy: ActivityUIDismissalPolicy = leave > Date() ? .after(leave) : .immediate
        for activity in SystemActivity.activities where isLive(activity) {
            Task { await activity.end(ending, dismissalPolicy: policy) }
        }
    }

    private static func earliest(_ dates: Date?...) -> Date? {
        dates.compactMap { $0 }.min()
    }

    /// What a failed send is remembered by: the request of an ask, else the thread and the action.
    private static func sendKey(_ bot: GlanceBot) -> String? {
        switch bot.state {
        case .needs, .question: return bot.ask?.requestId
        case .working: return "stop:\(bot.threadId)"
        case .failed: return "retry:\(bot.threadId)"
        case .done: return nil
        }
    }

    private func isLineOnly(_ content: GlanceContent, after previous: GlanceContent) -> Bool {
        guard content.state == .working, previous.state == .working, content.line != previous.line else { return false }
        var same = content
        same.line = previous.line
        return same == previous
    }

    private func isNewAsk(_ content: GlanceContent, after previous: GlanceContent?) -> Bool {
        guard content.requestId != nil else { return false }
        return previous?.requestId != content.requestId || previous?.threadId != content.threadId
    }

    private func send(_ content: GlanceContent, alert: Bool, to existing: SystemActivity?, now: Date) {
        var alertConfiguration: AlertConfiguration?
        if alert {
            let body: LocalizedStringResource = content.state == .question ? "Has a question" : "Needs you"
            alertConfiguration = AlertConfiguration(
                title: LocalizedStringResource(stringLiteral: content.name), body: body, sound: .default
            )
        }
        let stale = content.state == .working ? now.addingTimeInterval(Self.staleInterval) : nil
        let fresh = ActivityContent(state: content, staleDate: stale)
        if let existing {
            Task { await existing.update(fresh, alertConfiguration: alertConfiguration) }
            return
        }
        guard let created = try? SystemActivity.request(
            attributes: GlanceActivityAttributes(), content: fresh, pushType: nil
        ) else { return }
        if let alertConfiguration {
            Task { await created.update(fresh, alertConfiguration: alertConfiguration) }
        }
    }

    /// One more step when a finished bot is due to leave, a held line is due to show, or a working
    /// activity is due for its renewal.
    private func schedule(at date: Date?) {
        guard date != due else { return }
        dueTask?.cancel()
        due = date
        guard let date else {
            dueTask = nil
            return
        }
        dueTask = Task { [weak self] in
            let wait = max(0, date.timeIntervalSinceNow)
            do { try await Task.sleep(nanoseconds: UInt64(wait * 1_000_000_000)) } catch { return }
            guard let self else { return }
            self.dueTask = nil
            self.due = nil
            if let state = self.session?.state { self.sync(state) }
        }
    }

    /// Security: the answer goes out only when `GlanceContent.canAnswer` still holds on the
    /// current state, and it never remembers the permission.
    private func answer(botId: String, threadId: String, requestId: String, allow: Bool) async {
        guard let session,
              GlanceContent.canAnswer(state: session.state, botId: botId, requestId: requestId, allow: allow),
              let ask = Glance.currentAsk(session.state, botId: botId, requestId: requestId),
              let choice = choice(for: ask, allow: allow, in: session.state)
        else { return }
        await attempt(requestId, in: session) {
            await session.answer(threadId: ask.threadId, requestId: requestId, choice: choice, isPermission: true)
        }
    }

    /// An answer from a button: the option goes out as the person's words, only while the question
    /// is still the one Glance shows and still offers that option.
    private func choose(botId: String, threadId: String, requestId: String, option: String) async {
        guard let session,
              GlanceContent.canChoose(state: session.state, botId: botId, requestId: requestId, option: option),
              let ask = Glance.currentAsk(session.state, botId: botId, requestId: requestId)
        else { return }
        await attempt(requestId, in: session) {
            await session.answer(threadId: ask.threadId, requestId: requestId, choice: option, isPermission: false)
        }
    }

    private func stop(botId: String, threadId: String) async {
        guard let session,
              GlanceContent.canStop(state: session.state, botId: botId, threadId: threadId),
              let bot = session.state.bot(forThread: threadId), bot.id == botId
        else { return }
        await attempt("stop:\(threadId)", in: session) { await session.interrupt(bot: bot) }
    }

    private func retry(botId: String, threadId: String) async {
        guard let session, GlanceContent.canRetry(state: session.state, botId: botId, threadId: threadId) else { return }
        await attempt("retry:\(threadId)", in: session) {
            await session.retryLast(botId: botId, threadId: threadId)
        }
    }

    /// Runs one action. When it fails the activity says so and offers the chat instead of the button.
    private func attempt(_ key: String, in session: Session, _ action: () async -> Void) async {
        session.actionError = nil
        await action()
        if session.actionError != nil || session.status == .unauthorized {
            couldNotSend.insert(key)
            session.actionError = nil
            sync(session.state)
        }
    }

    private func choice(for ask: GlanceAsk, allow: Bool, in state: CompanionState) -> String? {
        let card = state.pendingApprovals.first { $0.message.card?.requestId == ask.requestId }?.message.card
        let options = card?.options ?? []
        if allow {
            return options.first { $0.trimmingCharacters(in: .whitespaces).caseInsensitiveCompare("Allow") == .orderedSame }
                ?? options.first { $0.trimmingCharacters(in: .whitespaces).caseInsensitiveCompare("Allow once") == .orderedSame }
        }
        return options.first { OptionCard.isRefusal($0) } ?? "Deny"
    }

    #if DEBUG
    /// `-glance-scene <name>`: shows one fixed activity and nothing else, so the screenshot test can
    /// reach every state without a paired computer. Names: working, approval, question, done,
    /// failed, crew, stale.
    private static func requestedScene() -> String? {
        let arguments = ProcessInfo.processInfo.arguments
        guard let index = arguments.firstIndex(of: "-glance-scene"), arguments.indices.contains(index + 1) else { return nil }
        return arguments[index + 1]
    }

    private func startScene(_ name: String) {
        let report = sceneReport ?? GlanceSceneReport()
        sceneReport = report
        guard authorization.areActivitiesEnabled else {
            report.add("\(name): Live Activities are off")
            return
        }
        let (content, stale) = GlancePreviewScene.content(name, now: Date())
        let state = ActivityContent(state: content, staleDate: stale)
        Task {
            await Self.waitUntilActive()
            for old in SystemActivity.activities { await old.end(nil, dismissalPolicy: .immediate) }
            for attempt in 1...3 {
                do {
                    let created = try SystemActivity.request(attributes: GlanceActivityAttributes(), content: state, pushType: nil)
                    report.add("\(name): started")
                    self.watch(created, scene: name, report: report)
                    return
                } catch {
                    report.add("\(name): request \(attempt) failed: \(String(reflecting: error)) \(error.localizedDescription)")
                    try? await Task.sleep(nanoseconds: 2_000_000_000)
                }
            }
        }
    }

    /// ActivityKit starts an activity only for an app in the foreground. At the first `onAppear` the
    /// app can still be inactive.
    private static func waitUntilActive() async {
        var tries = 0
        while UIApplication.shared.applicationState != .active && tries < 50 {
            tries += 1
            try? await Task.sleep(nanoseconds: 100_000_000)
        }
    }

    private func watch(_ activity: SystemActivity, scene: String, report: GlanceSceneReport) {
        Task {
            for await state in activity.activityStateUpdates {
                report.add("\(scene): \(state)")
            }
        }
    }
    #endif
}

#if DEBUG
/// What each `-glance-scene` request did, on screen. The scene UI test reads it by its identifier.
@MainActor
private final class GlanceSceneReport {
    private var window: UIWindow?
    private var label: UILabel?
    private var lines: [String] = []

    func add(_ line: String) {
        lines.append(line)
        let label = self.label ?? makeLabel()
        label?.text = lines.joined(separator: "\n")
    }

    private func makeLabel() -> UILabel? {
        guard let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first else { return nil }
        let label = UILabel()
        label.numberOfLines = 0
        label.font = .monospacedSystemFont(ofSize: 11, weight: .regular)
        label.textColor = .white
        label.backgroundColor = UIColor.black.withAlphaComponent(0.75)
        label.accessibilityIdentifier = "glance-scene-report"
        label.translatesAutoresizingMaskIntoConstraints = false
        let controller = UIViewController()
        controller.view.backgroundColor = .clear
        controller.view.addSubview(label)
        let guide = controller.view.safeAreaLayoutGuide
        NSLayoutConstraint.activate([
            label.leadingAnchor.constraint(equalTo: guide.leadingAnchor, constant: 8),
            label.trailingAnchor.constraint(equalTo: guide.trailingAnchor, constant: -8),
            label.bottomAnchor.constraint(equalTo: guide.bottomAnchor, constant: -8),
        ])
        let window = GlancePassThroughWindow(windowScene: scene)
        window.windowLevel = UIWindow.Level(rawValue: UIWindow.Level.alert.rawValue + 1)
        window.backgroundColor = .clear
        window.rootViewController = controller
        window.isHidden = false
        self.window = window
        self.label = label
        return label
    }
}

/// Every touch goes to the app below.
private final class GlancePassThroughWindow: UIWindow {
    override func hitTest(_ point: CGPoint, with event: UIEvent?) -> UIView? { nil }
}
#endif

#endif

#if DEBUG
/// The fixed content of each `-glance-scene`, built through the same initializer the app uses.
enum GlancePreviewScene {
    static func content(_ name: String, now: Date) -> (GlanceContent, stale: Date?) {
        let nowMs = Int64(now.timeIntervalSince1970 * 1_000)
        func bot(
            _ state: GlanceState, id: String = "scene-mochi", name: String = "Mochi", line: String = "",
            ask: GlanceAsk? = nil
        ) -> GlanceBot {
            GlanceBot(botId: id, threadId: "\(id)-thread", name: name, color: "blue", state: state, line: line, ask: ask)
        }
        func entry(_ bot: GlanceBot, started: Int64 = 0, until: Int64? = nil) -> GlanceEntry {
            GlanceEntry(bot: bot, startedAt: started, until: until)
        }
        var working = bot(.working, line: "Running the test suite")
        working.activity = .command
        working.steps = GlanceSteps(done: 2, total: 5)
        switch name {
        case "approval":
            let ask = GlanceAsk(
                kind: .approval, requestId: "scene", threadId: "scene-mochi-thread",
                title: "Run a command in the shop folder", detail: "npm test --filter login", at: Double(nowMs)
            )
            return (GlanceContent(entry: entry(bot(.needs, ask: ask))), nil)
        case "question":
            let ask = GlanceAsk(
                kind: .question, requestId: "scene", threadId: "scene-mochi-thread",
                title: "Which logo goes on the invoice?", detail: "", at: Double(nowMs), options: ["Blue logo", "Green logo"]
            )
            return (GlanceContent(entry: entry(bot(.question, ask: ask))), nil)
        case "done":
            var done = bot(.done)
            done.summary = "Deployed to staging. All 42 tests passed."
            done.durationMs = 74_000
            done.filesChanged = 3
            return (GlanceContent(entry: entry(done, until: nowMs + 3_600_000)), nil)
        case "failed":
            var failed = bot(.failed)
            failed.failure = .other
            failed.canRetry = true
            return (GlanceContent(entry: entry(failed)), nil)
        case "crew":
            let ask = GlanceAsk(
                kind: .approval, requestId: "scene", threadId: "scene-pip-thread",
                title: "Run a command in the shop folder", detail: "", at: Double(nowMs)
            )
            let others = [
                bot(.needs, id: "scene-pip", name: "Pip", ask: ask),
                bot(.working, id: "scene-nori", name: "Nori", line: "Writing the release notes"),
            ]
            return (GlanceContent(entry: entry(working, started: nowMs - 74_000), others: others), nil)
        case "stale":
            // The iOS 26 simulator did not redraw the activity at a future stale date.
            return (GlanceContent(entry: entry(working, started: nowMs - 74_000)), now.addingTimeInterval(-60))
        default:
            return (GlanceContent(entry: entry(working, started: nowMs - 74_000)), nil)
        }
    }
}
#endif

#if DEBUG
extension CompanionState {
    /// `-glance-preview`: one bot asks to run a short command, so Glance shows an approval.
    mutating func applyGlancePreview() {
        bots.removeAll { $0.id != "preview-mochi" }
        guard let threadId = bots.first?.threadId,
              let index = messages[threadId]?.lastIndex(where: { $0.card?.isPending == true }) else { return }
        guard var card = messages[threadId]?[index].card else { return }
        card.title = "Approval needed"
        card.subtitle = "git push origin fix/sidebar-search-collapse"
        card.options = ["Allow", "Deny"]
        card.requestId = "preview-glance"
        card.tool = "Bash"
        card.requestType = "permission"
        card.questionRequest = nil
        card.held = nil
        messages[threadId]?[index].card = card
    }
}
#endif
