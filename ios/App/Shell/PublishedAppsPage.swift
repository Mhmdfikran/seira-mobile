import CompanionCore
import SwiftUI

/// Everything the person's bots put online, with a way to open, ask about or delete each.
struct PublishedAppsPage: View {
    @EnvironmentObject private var session: Session
    @Environment(\.openURL) private var openURL
    @State private var list: PublishedAppsList?
    @State private var failed = false
    @State private var confirming: PublishedApp?
    @State private var deleting: String?
    /// The refusal reason under each app whose delete the computer refused, by app id.
    @State private var problems: [String: String] = [:]
    @State private var copied: Set<String> = []

    var body: some View {
        List {
            content
        }
        .navigationTitle("Published apps")
        .seiraPageChrome()
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .confirmationDialog(
            confirmTitle,
            isPresented: Binding(get: { confirming != nil }, set: { if !$0 { confirming = nil } }),
            titleVisibility: .visible,
            presenting: confirming
        ) { app in
            Button("Delete", role: .destructive) { Task { await delete(app) } }
            Button("Cancel", role: .cancel) {}
        } message: { _ in
            Text("Its link will stop working for everyone. This can't be undone.")
        }
        .accessibilityIdentifier("published-apps-screen")
    }

    private var confirmTitle: Text {
        Text("Delete “\(confirming?.title ?? "")”?")
    }

    @ViewBuilder private var content: some View {
        if let list {
            loadedSections(list)
        } else if failed {
            Section {
                Label("Your published apps couldn't be loaded.", systemImage: "exclamationmark.triangle")
                    .foregroundStyle(Color.seiraWarningText)
                Button("Try again") { Task { await load() } }
            }
            .accessibilityIdentifier("published-apps-failed")
        } else {
            Section { HStack { Spacer(); ProgressView(); Spacer() } }
        }
    }

    @ViewBuilder private func loadedSections(_ list: PublishedAppsList) -> some View {
        if let included = list.included {
            Section {
                Text("\(included.used) of \(included.max) apps included in your plan")
                    .font(.callout)
                    .foregroundStyle(Color.seiraInk2)
                    .accessibilityIdentifier("published-apps-included")
            }
        }
        if list.apps.isEmpty {
            Section {
                EmptyStateView(
                    String(localized: "Nothing published yet"),
                    systemImage: "globe",
                    description: Text("Sites and apps your bots put online show up here. Ask a bot to build a site or app and publish it.")
                )
            }
            .accessibilityIdentifier("published-apps-empty")
        } else {
            ForEach(list.apps) { app in
                appSection(app)
            }
        }
    }

    private func appSection(_ app: PublishedApp) -> some View {
        let chat = PublishedAppsRules.chat(for: app, bots: session.state.bots, rooms: session.state.rooms)
        return Section {
            PublishedAppHeader(app: app)
            linkRows(app)
            if let chat {
                NavigationLink(value: chat) {
                    Text("Ask \(app.bot?.name ?? "") to change it")
                }
                .accessibilityIdentifier("published-app-ask-\(app.id)")
            }
            manageRow(app)
            deleteRows(app)
        }
        .accessibilityIdentifier("published-app-\(app.id)")
    }

    @ViewBuilder private func linkRows(_ app: PublishedApp) -> some View {
        if PublishedAppsRules.online(app), PublishedAppsRules.openable(app.url), let url = URL(string: app.url) {
            // "Open" alone is already a catalog key for the open state, not the action.
            Button("Open app") { openURL(url) }
                .accessibilityIdentifier("published-app-open-\(app.id)")
            Button {
                PlatformBridge.copyToPasteboard(app.url)
                copied.insert(app.id)
            } label: {
                Text(copied.contains(app.id) ? LocalizedStringKey("Copied") : LocalizedStringKey("Copy link"))
            }
            .accessibilityIdentifier("published-app-copy-\(app.id)")
        }
    }

    @ViewBuilder private func manageRow(_ app: PublishedApp) -> some View {
        if let manage = app.manageUrl, PublishedAppsRules.openable(manage), let url = URL(string: manage) {
            Button("Manage on Netlify") { openURL(url) }
                .accessibilityIdentifier("published-app-manage-\(app.id)")
        }
    }

    @ViewBuilder private func deleteRows(_ app: PublishedApp) -> some View {
        if app.canDelete {
            Button("Delete", role: .destructive) {
                problems[app.id] = nil
                confirming = app
            }
            .disabled(deleting == app.id)
            .accessibilityIdentifier("published-app-delete-\(app.id)")
        }
        if let reason = problems[app.id] {
            Text(Self.refusalText(reason))
                .font(.callout)
                .foregroundStyle(Color.seiraDangerText)
                .accessibilityIdentifier("published-app-problem-\(app.id)")
        }
    }

    private func load() async {
        failed = false
        if let loaded = await session.loadPublishedApps() {
            list = loaded
        } else {
            failed = list == nil
        }
    }

    private func delete(_ app: PublishedApp) async {
        guard deleting == nil else { return }
        deleting = app.id
        let result = await session.deletePublishedApp(id: app.id)
        deleting = nil
        switch result {
        case .deleted:
            if let list { self.list = PublishedAppsRules.removing(app.id, from: list) }
            await load()
        case let .refused(reason, _):
            problems[app.id] = reason
        }
    }

    private static func refusalText(_ reason: String) -> LocalizedStringKey {
        switch reason {
        case "forbidden": return "This app isn't yours to delete."
        case "no_token": return "This app can't be deleted from here: there is no saved Netlify token to use. Delete it on Netlify instead."
        case "token_refused": return "This app can't be deleted from here: Netlify refused the saved token. Delete it on Netlify instead."
        default: return "This app couldn't be deleted. Try again."
        }
    }
}

/// The app's title, its bot and when it was published, where it is hosted, and who can open it.
private struct PublishedAppHeader: View {
    let app: PublishedApp
    @Environment(\.locale) private var locale

    private var facts: String? {
        let name = app.bot?.name.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let time = app.publishedAt > 0
            ? Date(timeIntervalSince1970: app.publishedAt / 1_000).formatted(Date.RelativeFormatStyle(presentation: .named, locale: locale))
            : nil
        let parts = [name.isEmpty ? nil : name, time].compactMap { $0 }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(verbatim: app.title)
                .font(.headline)
                .foregroundStyle(Color.seiraInk)
                .lineLimit(2)
            if let facts {
                Text(verbatim: facts)
                    .font(.callout)
                    .foregroundStyle(Color.seiraInk2)
            }
            pills
        }
        .padding(.vertical, 4)
    }

    private var pills: some View {
        HStack(spacing: 6) {
            if let source = Self.sourceText(app.source) {
                PublishedAppPill(text: source, danger: false)
            }
            if let status = Self.statusText(app.status) {
                PublishedAppPill(text: status, danger: true)
            } else if let access = Self.accessText(app.access) {
                PublishedAppPill(text: access, danger: false)
            }
        }
    }

    private static func sourceText(_ source: String) -> LocalizedStringKey? {
        switch source {
        case "included": return "Included hosting"
        case "netlify": return "Your Netlify"
        case "page": return "Seira page"
        default: return nil
        }
    }

    private static func statusText(_ status: String?) -> LocalizedStringKey? {
        switch status ?? "" {
        case "taken_down": return "Taken down"
        case "not_live": return "Not online yet"
        default: return nil
        }
    }

    private static func accessText(_ access: String) -> LocalizedStringKey? {
        switch access {
        case "public": return "Public"
        case "netlify-team": return "Only your Netlify team"
        case "link": return "Anyone with the link"
        default: return nil
        }
    }
}

private struct PublishedAppPill: View {
    let text: LocalizedStringKey
    let danger: Bool

    var body: some View {
        let color: Color = danger ? .seiraDangerText : .seiraInk2
        Text(text)
            .font(.caption)
            .foregroundStyle(color)
            .padding(.horizontal, 8)
            .padding(.vertical, 2)
            .background(Color.seiraS2, in: Capsule())
    }
}
