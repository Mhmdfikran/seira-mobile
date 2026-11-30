import CompanionCore
import SwiftUI

/// The words on an answer button.
///
/// The computer sends a permission request's options as the English words
/// "Allow" and "Deny", and the answer goes back as that same word. Only that
/// label is translated. A question's options are the bot's own text and show as sent.
enum OptionTitle {
    static func text(_ option: String, isPermission: Bool) -> Text {
        switch OptionCard.permissionLabel(for: option, isPermission: isPermission) {
        case .allow: Text("Allow")
        case .deny: Text("Deny")
        case nil: Text(verbatim: option)
        }
    }
}
