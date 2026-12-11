import Foundation

/// What the Published apps page decides without drawing anything.
public enum PublishedAppsRules {
    /// Online: no status, and an address to open.
    public static func online(_ app: PublishedApp) -> Bool {
        app.status == nil && !app.url.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    /// Only a plain https address leaves the app for the browser.
    public static func openable(_ url: String?) -> Bool {
        guard let url, !url.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
              let components = URLComponents(string: url) else { return false }
        guard components.scheme?.lowercased() == "https" else { return false }
        guard let host = components.host, !host.trimmingCharacters(in: .whitespaces).isEmpty else { return false }
        return components.user == nil && components.password == nil
    }

    /// Where the bot's chat about this app opens: the conversation it was
    /// published in when the bot still has it, else the room that holds that
    /// conversation, else the bot's own chat. Nil when the bot is gone.
    public static func chat(for app: PublishedApp, bots: [Bot], rooms: [Room]) -> Chat? {
        let botId = app.bot?.id ?? ""
        let bot: Bot? = botId.isEmpty ? nil : bots.first(where: { $0.id == botId })
        let thread = app.threadId.flatMap { $0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : $0 }
        if let bot, let thread, let view = bot.projected(forThread: thread) {
            return .bot(view)
        }
        if let thread, let room = rooms.first(where: { room in
            room.threadId == thread || room.tasks?.contains(where: { $0.threadId == thread }) == true
        }) {
            return .room(room)
        }
        return bot.map { Chat.bot($0) }
    }

    /// The list after a delete the computer accepted: that app is gone at once, before the reload.
    public static func removing(_ id: String, from list: PublishedAppsList) -> PublishedAppsList {
        var next = list
        next.apps.removeAll { $0.id == id }
        return next
    }
}
