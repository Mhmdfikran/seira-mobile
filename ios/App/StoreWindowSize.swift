#if DEBUG && targetEnvironment(macCatalyst)
import UIKit

/// `-store-window-size <width>x<height>` gives each window one size in scene points, centred on
/// its screen, so the Mac App Store screenshots match from run to run. A size larger than the
/// screen shrinks with the same aspect ratio.
enum StoreWindowSize {
    @MainActor static func apply(arguments: [String] = ProcessInfo.processInfo.arguments) {
        guard let index = arguments.firstIndex(of: "-store-window-size"), index + 1 < arguments.count else { return }
        let numbers = arguments[index + 1].split(separator: "x").compactMap { Double($0) }
        guard numbers.count == 2, numbers[0] > 0, numbers[1] > 0 else { return }
        for scene in UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }) {
            guard let limits = scene.sizeRestrictions else { continue }
            let screen = scene.screen.bounds.size
            let fit = min(1, (screen.width - 80) / numbers[0], (screen.height - 120) / numbers[1])
            let size = CGSize(width: (numbers[0] * fit).rounded(), height: (numbers[1] * fit).rounded())
            let frame = CGRect(
                x: ((screen.width - size.width) / 2).rounded(),
                y: ((screen.height - size.height) / 2).rounded(),
                width: size.width,
                height: size.height
            )
            let minimum = limits.minimumSize
            let maximum = limits.maximumSize
            limits.minimumSize = size
            limits.maximumSize = size
            scene.requestGeometryUpdate(.Mac(systemFrame: frame))
            // Mac Catalyst resizes a window only within these limits. Equal limits make the
            // window fixed-size, and macOS then disables its zoom button, so free them again.
            Task { @MainActor in
                try? await Task.sleep(nanoseconds: 1_000_000_000)
                limits.minimumSize = minimum
                limits.maximumSize = maximum
            }
        }
    }
}
#endif
