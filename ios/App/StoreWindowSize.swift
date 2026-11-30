#if DEBUG && targetEnvironment(macCatalyst)
import UIKit

/// `-store-window-frame <x>,<y>,<width>,<height>` gives each window one frame, so the Mac App Store
/// screenshots match from run to run. The values go to `UIWindowScene.GeometryPreferences.Mac`
/// unchanged: the origin is in screen points, the size in scene points.
enum StoreWindowSize {
    @MainActor static func apply(arguments: [String] = ProcessInfo.processInfo.arguments) {
        guard let index = arguments.firstIndex(of: "-store-window-frame"), index + 1 < arguments.count else { return }
        let numbers = arguments[index + 1].split(separator: ",").compactMap { Double($0) }
        guard numbers.count == 4, numbers[2] > 0, numbers[3] > 0 else { return }
        let frame = CGRect(x: numbers[0], y: numbers[1], width: numbers[2], height: numbers[3])
        for scene in UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }) {
            guard let limits = scene.sizeRestrictions else { continue }
            // Mac Catalyst reports a 1024x768 screen whatever the display is, so the frame is
            // not fitted to `scene.screen`.
            let minimum = limits.minimumSize
            let maximum = limits.maximumSize
            limits.minimumSize = frame.size
            limits.maximumSize = frame.size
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
