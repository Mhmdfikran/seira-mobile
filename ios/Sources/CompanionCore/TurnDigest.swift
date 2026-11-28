import Foundation

/// The paths a settled turn touched: `files` of the computer's turn digest.
public struct DigestFiles: Codable, Hashable, Sendable {
    public var changed: [String]
    public var added: [String]
    public var deleted: [String]

    public init(changed: [String] = [], added: [String] = [], deleted: [String] = []) {
        self.changed = changed
        self.added = added
        self.deleted = deleted
    }

    public init(from decoder: any Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        changed = (try? container.decode([String].self, forKey: .changed)) ?? []
        added = (try? container.decode([String].self, forKey: .added)) ?? []
        deleted = (try? container.decode([String].self, forKey: .deleted)) ?? []
    }

    public var count: Int { changed.count + added.count + deleted.count }
}

/// What the computer records about a settled turn (`digest` of a digest message). Glance reads
/// the reply, the time and the files. Every field is optional and a value of the wrong kind
/// reads as absent, so a digest this build cannot read never fails the message around it.
public struct TurnDigest: Codable, Hashable, Sendable {
    public var at: Double?
    public var durationMs: Double?
    public var reply: String?
    public var files: DigestFiles?

    public init(at: Double? = nil, durationMs: Double? = nil, reply: String? = nil, files: DigestFiles? = nil) {
        self.at = at
        self.durationMs = durationMs
        self.reply = reply
        self.files = files
    }

    public init(from decoder: any Decoder) throws {
        guard let container = try? decoder.container(keyedBy: CodingKeys.self) else { return }
        at = try? container.decodeIfPresent(Double.self, forKey: .at)
        durationMs = try? container.decodeIfPresent(Double.self, forKey: .durationMs)
        reply = try? container.decodeIfPresent(String.self, forKey: .reply)
        files = try? container.decodeIfPresent(DigestFiles.self, forKey: .files)
    }
}
