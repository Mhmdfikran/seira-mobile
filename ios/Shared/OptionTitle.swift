import SwiftUI

/// The words on an answer button.
///
/// The computer sends a permission request's options as the English words
/// "Allow" and "Deny", and the answer goes back as that same word. Only the
/// label is translated. Any other option is the bot's own text and shows as sent.
enum OptionTitle {
    static func text(_ option: String) -> Text {
        switch option.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
        case "allow": Text("Allow")
        case "deny": Text("Deny")
        default: Text(verbatim: option)
        }
    }
}
