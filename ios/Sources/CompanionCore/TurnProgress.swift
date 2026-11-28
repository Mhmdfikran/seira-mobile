import Foundation

/// What a running turn does, as a word. It names no command, no target and no file.
public enum GlanceActivity: String, Codable, Hashable, Sendable {
    case write, edit, command, web, read, fetch, search, tool

    /// A word this build does not know reads as `tool`.
    public init(wire: String) {
        self = GlanceActivity(rawValue: wire) ?? .tool
    }
}

/// The task list of a running turn: tasks done, and tasks in all.
public struct GlanceSteps: Codable, Hashable, Sendable {
    public var done: Int
    public var total: Int

    public init(done: Int, total: Int) {
        self.done = done
        self.total = total
    }

    /// Steps exist only for a list of 2 or more tasks, with `0 <= done <= total`.
    public init?(plan done: Int?, of total: Int?) {
        guard let done, let total, total >= 2, done >= 0, done <= total else { return nil }
        self.init(done: done, total: total)
    }

    /// The number shown as "Step n of m".
    public var current: Int { min(done + 1, total) }
}

/// What the phone knows about a running turn from the stream alone, per thread.
public struct TurnProgress: Codable, Hashable, Sendable {
    public var activity: GlanceActivity?
    public var stepsDone: Int?
    public var stepsTotal: Int?

    public init(activity: GlanceActivity? = nil, stepsDone: Int? = nil, stepsTotal: Int? = nil) {
        self.activity = activity
        self.stepsDone = stepsDone
        self.stepsTotal = stepsTotal
    }

    public var steps: GlanceSteps? { GlanceSteps(plan: stepsDone, of: stepsTotal) }
}
