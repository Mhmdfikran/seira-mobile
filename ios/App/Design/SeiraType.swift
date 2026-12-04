import SwiftUI
import UIKit

enum SeiraWeight {
    case regular, medium, semibold

    fileprivate var systemWeight: Font.Weight {
        switch self {
        case .regular: return .regular
        case .medium: return .medium
        case .semibold: return .semibold
        }
    }
}

extension Font {
    /// The system face (SF Pro) at `size`, scaled with Dynamic Type relative to `style`.
    static func seira(
        _ size: CGFloat,
        _ weight: SeiraWeight = .regular,
        relativeTo style: Font.TextStyle = .body
    ) -> Font {
        .system(size: UIFontMetrics(forTextStyle: style.uiKit).scaledValue(for: size), weight: weight.systemWeight)
    }

    /// Titles: SF Pro Display, semibold and expanded.
    static func seiraDisplay(_ size: CGFloat, relativeTo style: Font.TextStyle = .largeTitle) -> Font {
        .system(size: UIFontMetrics(forTextStyle: style.uiKit).scaledValue(for: size), weight: .semibold)
            .width(.expanded)
    }
}

private extension Font.TextStyle {
    var uiKit: UIFont.TextStyle {
        switch self {
        case .largeTitle: return .largeTitle
        case .title: return .title1
        case .title2: return .title2
        case .title3: return .title3
        case .headline: return .headline
        case .subheadline: return .subheadline
        case .callout: return .callout
        case .footnote: return .footnote
        case .caption: return .caption1
        case .caption2: return .caption2
        default: return .body
        }
    }
}
