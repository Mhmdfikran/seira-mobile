// The home-screen widgets' data path: the app's own updates, published.
//
// A widget extension is a separate process on a system budget, so it cannot
// subscribe to the session. Instead the app freezes the same `updates` the
// pill reads into the App Group whenever they change — the same 400 ms
// window the Dynamic Island rides — and tells WidgetKit to reload only
// when the payload differs, or its unchanged timestamp needs a minute's
// renewal. A working row's streamed line alone is narration a widget
// cannot show live, so it republishes at most every 30 seconds
// (`WidgetSnapshot.workingLineInterval`); the write on the way to the
// background is exact. The snapshot also carries the next routines, the
// main bot and the texts the person sent from this phone. Routines refresh
// when the app becomes active, every 15 minutes while the stream is live,
// and after Run now. Once the app is gone the widgets age the last snapshot
// and say so.
import Combine
import CompanionCore
import Foundation
import UIKit
import WidgetKit

@MainActor
final class WidgetSyncBridge {
    private let writer: WidgetSnapshotWriter?
    private var cancellable: AnyCancellable?
    /// The per-chat elapsed clock, seeded from the last snapshot so work
    /// that began before this launch keeps its true start.
    private var sinceClock = WidgetSinceClock()
    private var clockConnectionID: String?
    private var backgroundWrite: UIBackgroundTaskIdentifier = .invalid
    private var flushGeneration = 0
    private weak var session: Session?
    private var statusCancellable: AnyCancellable?
    private var routineTimer: AnyCancellable?
    private var routineTask: Task<Void, Never>?
    /// Every routine from the last read, tagged with the connection it came from.
    private var routineList: (connectionID: String, all: [WidgetRoutine])?
    /// The snapshot on disk at launch. It gives the routines until the first read.
    private var routineSeed: WidgetSnapshot?
    private var prompts: [WidgetPrompt] = []
    private var latestState: CompanionState?
    private var latestConnectionID: String?

    /// How often the routines refresh while the stream is live.
    private static let routineInterval: TimeInterval = 15 * 60

    init(store: WidgetSnapshotStore?) {
        writer = store.map(WidgetSnapshotWriter.init(store:))
        let seed = store?.read()
        sinceClock = WidgetSinceClock(seed: seed)
        clockConnectionID = seed?.connectionID
        routineSeed = seed
        prompts = seed?.prompts ?? []
    }

    /// The bridge over the App Group container the widget extension reads.
    /// A nil store when the group is unavailable (unsigned previews) makes
    /// the whole bridge a no-op rather than a crash in a development build.
    static func makeAppGroupBridge() -> WidgetSyncBridge {
        let container = FileManager.default.containerURL(
            forSecurityApplicationGroupIdentifier: SeiraSharedConfiguration.appGroupIdentifier
        )
        return WidgetSyncBridge(store: container.map { WidgetSnapshotStore(directory: $0) })
    }

    func attach(to session: Session) {
        self.session = session
        session.onPersonSent = { [weak self] text, bot in
            self?.record(text, from: bot)
        }
        statusCancellable = session.$status
            .removeDuplicates()
            .sink { [weak self] status in
                if status == .live { self?.refreshRoutines() }
            }
        routineTimer = Timer.publish(every: Self.routineInterval, on: .main, in: .common)
            .autoconnect()
            .sink { [weak self] _ in self?.refreshRoutines() }
        // Both the fleet and the connection matter: an unpaired app must
        // clear the snapshot even when no state change would have said so.
        // A fixed window keeps startup's grace without waiting forever for
        // a busy fleet to go quiet. Empty windows publish nothing.
        cancellable = Publishers.CombineLatest(session.$state, session.$connection)
            .collect(.byTime(DispatchQueue.main, .milliseconds(400)))
            .compactMap(\.last)
            .sink { [weak self] state, connection in
                self?.sync(state, connectionID: connection?.id)
            }
    }

    /// The last write before suspension. The current window may not yet
    /// have published the newest state, and a snapshot one ask behind is the
    /// difference between answering from the home screen and opening a
    /// chat that has already moved on.
    func flush(_ state: CompanionState, connectionID: String?) {
        guard writer != nil else { return }
        flushGeneration &+= 1
        let generation = flushGeneration
        if backgroundWrite == .invalid {
            backgroundWrite = UIApplication.shared.beginBackgroundTask(withName: "widget.snapshot") { [weak self] in
                self?.endBackgroundWrite()
            }
        }
        sync(state, connectionID: connectionID, flushGeneration: generation)
    }

    /// Reads the routines again and publishes them. Nothing happens off a live stream.
    func refreshRoutines() {
        guard let session, session.status == .live, let connectionID = session.connection?.id else { return }
        routineTask?.cancel()
        routineTask = Task { [weak self] in
            guard let list = await session.widgetRoutines() else { return }
            guard !Task.isCancelled, let self, session.connection?.id == connectionID else { return }
            let all = WidgetRoutine.next(from: list, bots: session.state.bots, limit: .max)
            self.routineList = (connectionID: connectionID, all: all)
            self.republish()
        }
    }

    private func record(_ text: String, from bot: Bot) {
        prompts = WidgetPrompt.recording(text, botId: bot.id, botName: bot.name, threadId: bot.threadId, in: prompts)
        republish()
    }

    private func republish() {
        guard let latestState else { return }
        sync(latestState, connectionID: latestConnectionID)
    }

    private func sync(_ state: CompanionState, connectionID: String?, flushGeneration: Int? = nil) {
        guard writer != nil else { return }
        latestState = state
        latestConnectionID = connectionID
        guard let connectionID else {
            // Unpaired: no snapshot at all beats a stale one claiming a
            // connection that no longer exists — the widgets fall back to
            // their pairing placeholder.
            // The clock dies with the session it measured: a re-paired
            // computer's work starts when it starts, not when the last
            // one did.
            sinceClock = WidgetSinceClock()
            clockConnectionID = nil
            routineList = nil
            routineSeed = nil
            prompts = []
            publish(nil, flushGeneration: flushGeneration)
            return
        }
        if clockConnectionID != connectionID {
            sinceClock = WidgetSinceClock()
            clockConnectionID = connectionID
            prompts = []
        }
        let now = Date()
        let routines: [WidgetRoutine]
        let routinesLeftToday: Int?
        if let routineList, routineList.connectionID == connectionID {
            routines = WidgetRoutine.kept(routineList.all, now: now)
            routinesLeftToday = WidgetRoutine.leftToday(in: routineList.all, now: now)
        } else if let routineSeed, routineSeed.connectionID == connectionID {
            routines = WidgetRoutine.kept(routineSeed.routines ?? [], now: now)
            routinesLeftToday = routineSeed.countedRoutinesLeftToday(at: now)
        } else {
            routines = []
            routinesLeftToday = nil
        }
        let snapshot = state.widgetSnapshot(
            connectionID: connectionID,
            detail: .stored,
            now: now,
            routines: routines,
            prompts: prompts,
            routinesLeftToday: routinesLeftToday
        ) { chat in
            CharacterMood.forChat(chat, in: state).rawValue
        } since: { update in
            sinceClock.stamp(for: update.chat, kind: update.kind)
        }
        sinceClock.forget(absentFrom: snapshot.rows.map(\.chat))
        publish(snapshot, flushGeneration: flushGeneration)
    }

    private func publish(_ snapshot: WidgetSnapshot?, flushGeneration: Int?) {
        // A flush is the last write before suspension: no later window may
        // come to carry a held-back working line, so it lands now.
        writer?.publish(snapshot, exact: flushGeneration != nil) { [weak self] changed in
            Task { @MainActor in
                if changed { WidgetCenter.shared.reloadAllTimelines() }
                if let flushGeneration, self?.flushGeneration == flushGeneration {
                    self?.endBackgroundWrite()
                }
            }
        }
    }

    private func endBackgroundWrite() {
        guard backgroundWrite != .invalid else { return }
        UIApplication.shared.endBackgroundTask(backgroundWrite)
        backgroundWrite = .invalid
    }
}
