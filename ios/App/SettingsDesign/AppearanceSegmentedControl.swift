import SwiftUI

struct AppearanceSegmentedControl: View {
    @AppStorage(PrefKey.appearance) private var stored = AppearanceChoice.auto.rawValue
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Namespace private var haloSpace
    @State private var bodyFrames: [AppearanceChoice: CGRect] = [:]
    @State private var pressed: AppearanceChoice?

    private var selected: AppearanceChoice { AppearanceChoice(rawValue: stored) ?? .auto }

    private var haloAnimation: Animation {
        reduceMotion
            ? Animation.easeOut(duration: SeiraMotion.fast)
            : Animation.spring(response: 0.32, dampingFraction: 0.67)
    }

    private var bodyAnimation: Animation {
        reduceMotion
            ? Animation.easeOut(duration: SeiraMotion.fast)
            : Animation.spring(response: 0.32, dampingFraction: 0.75)
    }

    var body: some View {
        HStack(spacing: 20) {
            ForEach(AppearanceChoice.allCases) { choice in
                tile(choice)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 14)
        .padding(.bottom, 8)
        .animation(haloAnimation, value: stored)
        .onPreferenceChange(AppearanceBodyFrames.self) { bodyFrames = $0 }
        .background(Color.seiraSegment, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .feedback(.selection, trigger: stored)
        .accessibilityElement(children: .contain)
    }

    private func tile(_ choice: AppearanceChoice) -> some View {
        let isSelected = choice == selected
        let ink: Color = isSelected ? .seiraInk : .seiraInk3
        let pressBinding = Binding<Bool>(
            get: { pressed == choice },
            set: { isDown in
                if isDown {
                    pressed = choice
                } else if pressed == choice {
                    pressed = nil
                }
            }
        )
        return Button {
            select(choice)
        } label: {
            VStack(spacing: 9) {
                glyphStage(choice, isSelected: isSelected)
                Text(choice.title)
                    .font(.seira(13, isSelected ? .medium : .regular, relativeTo: .footnote))
                    .foregroundStyle(ink)
            }
            .frame(minWidth: 64, minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(AppearancePressStyle(pressed: pressBinding))
        .accessibilityLabel(choice.title)
        .accessibilityAddTraits(isSelected ? [.isButton, .isSelected] : [.isButton])
    }

    private func glyphStage(_ choice: AppearanceChoice, isSelected: Bool) -> some View {
        let isPressed = pressed == choice
        let scale: CGFloat = isPressed ? 0.94 : (isSelected ? 1 : 0.92)
        return AppearanceBody(choice: choice, playing: isSelected && !reduceMotion)
            .saturation(isSelected ? 1 : 0.5)
            .colorMultiply(Color(white: isSelected ? 1 : 0.9))
            .background {
                Circle()
                    .fill(Color.black.opacity(0.5))
                    .frame(width: 48, height: 48)
                    .blur(radius: 8)
                    .offset(y: 8)
            }
            .overlay { Circle().stroke(Color.seiraLine2, lineWidth: 1).padding(-0.5) }
            .scaleEffect(scale)
            .animation(bodyAnimation, value: scale)
            .animation(bodyAnimation, value: isSelected)
            .frame(width: 64, height: 64)
            .background {
                if isSelected {
                    halo.matchedGeometryEffect(id: "halo", in: haloSpace)
                }
            }
            .background(frameReader(choice))
            .accessibilityHidden(true)
    }

    private var halo: some View {
        ZStack {
            Circle()
                .fill(Color.seiraAcc.opacity(0.45))
                .blur(radius: 13)
                .mask {
                    Rectangle()
                        .fill(Color.black)
                        .frame(width: 240, height: 240)
                        .overlay {
                            Circle()
                                .fill(Color.black)
                                .frame(width: 80, height: 80)
                                .blendMode(.destinationOut)
                        }
                        .compositingGroup()
                }
            Circle()
                .fill(RadialGradient(
                    stops: [
                        .init(color: Color.seiraAcc.opacity(0.28), location: 0),
                        .init(color: Color.seiraAcc.opacity(0.28), location: 0.55),
                        .init(color: Color.seiraAcc.opacity(0), location: 1)
                    ],
                    center: .center,
                    startRadius: 0,
                    endRadius: 40
                ))
            Circle().strokeBorder(Color.seiraAcc.opacity(0.65), lineWidth: 1.5)
        }
        .frame(width: 80, height: 80)
    }

    private func frameReader(_ choice: AppearanceChoice) -> some View {
        GeometryReader { proxy in
            Color.clear.preference(
                key: AppearanceBodyFrames.self,
                value: [choice: proxy.frame(in: .global)]
            )
        }
    }

    @MainActor private func select(_ choice: AppearanceChoice) {
        guard choice != selected else { return }
        if let frame = bodyFrames[choice] {
            AppearanceReveal.origin = CGPoint(x: frame.midX, y: frame.midY)
        }
        stored = choice.rawValue
    }
}

private struct AppearanceBodyFrames: PreferenceKey {
    static var defaultValue: [AppearanceChoice: CGRect] = [:]

    static func reduce(value: inout [AppearanceChoice: CGRect], nextValue: () -> [AppearanceChoice: CGRect]) {
        value.merge(nextValue(), uniquingKeysWith: { _, next in next })
    }
}

private struct AppearancePressStyle: ButtonStyle {
    @Binding var pressed: Bool

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .onValueChange(of: configuration.isPressed) { isDown in pressed = isDown }
    }
}

private struct AppearanceBody: View {
    let choice: AppearanceChoice
    let playing: Bool

    var body: some View {
        if playing {
            TimelineView(.animation) { context in
                AppearanceOrb(
                    choice: choice,
                    time: context.date.timeIntervalSinceReferenceDate,
                    playing: true
                )
            }
        } else {
            AppearanceOrb(choice: choice, time: 0, playing: false)
        }
    }
}

private func orbColour(_ hex: UInt32, _ alpha: Double = 1) -> Color {
    Color(
        .sRGB,
        red: Double((hex >> 16) & 0xFF) / 255,
        green: Double((hex >> 8) & 0xFF) / 255,
        blue: Double(hex & 0xFF) / 255,
        opacity: alpha
    )
}

private func cycle(_ time: Double, _ seconds: Double) -> Double {
    let wrapped = time.truncatingRemainder(dividingBy: seconds)
    return (wrapped < 0 ? wrapped + seconds : wrapped) / seconds
}

private func orbCircle(_ x: Double, _ y: Double, _ radius: Double) -> Path {
    Path(ellipseIn: CGRect(x: x - radius, y: y - radius, width: radius * 2, height: radius * 2))
}

private struct AppearanceOrb: View {
    let choice: AppearanceChoice
    let time: Double
    let playing: Bool

    var body: some View {
        Canvas { context, size in
            var layer = context
            let factor = size.width / 64
            layer.scaleBy(x: factor, y: factor)
            switch choice {
            case .light: drawLight(&layer)
            case .dark: drawDark(&layer)
            case .auto: drawAuto(&layer)
            }
            layer.stroke(
                orbCircle(32, 32, 31),
                with: .color(Color.white.opacity(0.3)),
                lineWidth: 1
            )
        }
        .frame(width: 64, height: 64)
        .clipShape(Circle())
    }

    private func plate(_ layer: inout GraphicsContext, _ from: UInt32, _ to: UInt32, vertical: Bool) {
        layer.fill(
            orbCircle(32, 32, 32),
            with: .linearGradient(
                Gradient(colors: [orbColour(from), orbColour(to)]),
                startPoint: CGPoint(x: vertical ? 32 : 0, y: 0),
                endPoint: CGPoint(x: vertical ? 32 : 64, y: 64)
            )
        )
    }

    private func drawLight(_ layer: inout GraphicsContext) {
        plate(&layer, 0xFFF8E4, 0xFFE0A0, vertical: false)
        var rays = layer
        rays.translateBy(x: 32, y: 32)
        rays.rotate(by: .degrees(playing ? cycle(time, 22) * 360 : 0))
        var path = Path()
        for index in 0..<12 {
            let angle = Double(index) * 30 * Double.pi / 180
            let outer: Double = index % 2 == 1 ? 22 : 25
            path.move(to: CGPoint(x: 17 * cos(angle), y: 17 * sin(angle)))
            path.addLine(to: CGPoint(x: outer * cos(angle), y: outer * sin(angle)))
        }
        rays.stroke(
            path,
            with: .color(orbColour(0xF2A93B)),
            style: StrokeStyle(lineWidth: 2.2, lineCap: .round)
        )
        layer.fill(
            orbCircle(32, 32, 11.5),
            with: .radialGradient(
                Gradient(stops: [
                    .init(color: orbColour(0xFFFDF4), location: 0),
                    .init(color: orbColour(0xFFE9A8), location: 0.55),
                    .init(color: orbColour(0xF5B13C), location: 1)
                ]),
                center: CGPoint(x: 29.7, y: 28.55),
                startRadius: 0,
                endRadius: 17.25
            )
        )
    }

    private func drawDark(_ layer: inout GraphicsContext) {
        plate(&layer, 0x1B2146, 0x090C1F, vertical: false)
        var crescent = layer
        crescent.clip(to: orbCircle(38.5, 28, 14), options: .inverse)
        crescent.fill(
            orbCircle(29, 34, 16),
            with: .linearGradient(
                Gradient(colors: [orbColour(0xF7F8FF), orbColour(0xA9B2D4)]),
                startPoint: CGPoint(x: 0, y: 0),
                endPoint: CGPoint(x: 64, y: 64)
            )
        )
        let crater = orbColour(0x6E78A5, 0.45)
        layer.fill(orbCircle(21, 38, 2.1), with: .color(crater))
        layer.fill(orbCircle(25, 45, 1.6), with: .color(crater))
        layer.fill(orbCircle(19, 29, 1.4), with: .color(crater))
        let stars: [(x: Double, y: Double, delay: Double)] = [
            (46, 17, 0), (52, 31, 0.8), (47, 47, 1.5), (36, 13, 0.4)
        ]
        for star in stars {
            var opacity = 0.85
            var scale = 1.0
            if playing {
                let wave = 0.5 - 0.5 * cos(2 * Double.pi * cycle(time - star.delay, 2.4))
                opacity = 0.25 + 0.75 * wave
                scale = 0.7 + 0.55 * wave
            }
            layer.fill(
                orbCircle(star.x, star.y, 1.1 * scale),
                with: .color(Color.white.opacity(opacity))
            )
        }
    }

    private func drawAuto(_ layer: inout GraphicsContext) {
        plate(&layer, 0x5B4B8A, 0xF7B267, vertical: true)
        layer.fill(
            orbCircle(32, 32, 22),
            with: .radialGradient(
                Gradient(stops: [
                    .init(color: orbColour(0xFF789A, 0), location: 0.55),
                    .init(color: orbColour(0xFF789A, 0.85), location: 0.72),
                    .init(color: orbColour(0xC42A4D, 0.35), location: 0.88),
                    .init(color: orbColour(0xC42A4D, 0), location: 1)
                ]),
                center: CGPoint(x: 32, y: 32),
                startRadius: 0,
                endRadius: 22
            )
        )
        layer.fill(
            orbCircle(32, 32, 12.5),
            with: .radialGradient(
                Gradient(stops: [
                    .init(color: orbColour(0xFFFFFF), location: 0),
                    .init(color: orbColour(0xFFD9A0), location: 0.5),
                    .init(color: orbColour(0xFF7A8F), location: 1)
                ]),
                center: CGPoint(x: 32, y: 32),
                startRadius: 0,
                endRadius: 12.5
            )
        )
        var ring = layer
        ring.opacity = 0.9
        ring.stroke(
            orbCircle(32, 32, 15.5),
            with: .linearGradient(
                Gradient(colors: [orbColour(0xFF3D67), orbColour(0xFFFFFF)]),
                startPoint: CGPoint(x: 16.5, y: 16.5),
                endPoint: CGPoint(x: 47.5, y: 47.5)
            ),
            lineWidth: 1.3
        )
        let drift = playing ? -8 * cos(2 * Double.pi * cycle(time + 2, 8)) : 0
        var moon = layer
        moon.translateBy(x: drift, y: 0)
        moon.fill(
            orbCircle(32, 32, 12),
            with: .radialGradient(
                Gradient(colors: [orbColour(0x2A2D38), orbColour(0x07080C)]),
                center: CGPoint(x: 29.6, y: 28.4),
                startRadius: 0,
                endRadius: 19.2
            )
        )
        moon.stroke(
            orbCircle(32, 32, 11.6),
            with: .color(orbColour(0xFFCDDC, 0.4)),
            lineWidth: 0.9
        )
    }
}
