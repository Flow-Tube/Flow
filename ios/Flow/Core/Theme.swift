import SwiftUI

struct FlowPalette {
    let accent: Color
    let background: Color?
    let colorScheme: ColorScheme?
    let isOLED: Bool

    static func forTheme(_ theme: FlowThemeID) -> FlowPalette {
        switch theme {
        case .system:
            return FlowPalette(
                accent: Color(red: 0.39, green: 0.40, blue: 0.95),
                background: nil,
                colorScheme: nil,
                isOLED: false
            )
        case .light:
            return FlowPalette(
                accent: Color(red: 0.39, green: 0.40, blue: 0.95),
                background: nil,
                colorScheme: .light,
                isOLED: false
            )
        case .dark:
            return FlowPalette(
                accent: Color(red: 0.49, green: 0.51, blue: 0.99),
                background: nil,
                colorScheme: .dark,
                isOLED: false
            )
        case .oled:
            return FlowPalette(
                accent: Color(red: 0.56, green: 0.58, blue: 1.0),
                background: .black,
                colorScheme: .dark,
                isOLED: true
            )
        case .oceanBlue:
            return FlowPalette(
                accent: Color(red: 0.05, green: 0.65, blue: 0.91),
                background: nil,
                colorScheme: .dark,
                isOLED: false
            )
        case .forestGreen:
            return FlowPalette(
                accent: Color(red: 0.13, green: 0.77, blue: 0.37),
                background: nil,
                colorScheme: .dark,
                isOLED: false
            )
        case .sunsetOrange:
            return FlowPalette(
                accent: Color(red: 0.98, green: 0.45, blue: 0.09),
                background: nil,
                colorScheme: .dark,
                isOLED: false
            )
        case .purpleNebula:
            return FlowPalette(
                accent: Color(red: 0.66, green: 0.33, blue: 0.97),
                background: nil,
                colorScheme: .dark,
                isOLED: false
            )
        case .midnightBlack:
            return FlowPalette(
                accent: Color(red: 0.38, green: 0.65, blue: 0.98),
                background: Color(red: 0.02, green: 0.03, blue: 0.07),
                colorScheme: .dark,
                isOLED: true
            )
        case .roseGold:
            return FlowPalette(
                accent: Color(red: 0.96, green: 0.45, blue: 0.58),
                background: nil,
                colorScheme: .dark,
                isOLED: false
            )
        case .arcticIce:
            return FlowPalette(
                accent: Color(red: 0.02, green: 0.71, blue: 0.83),
                background: nil,
                colorScheme: .light,
                isOLED: false
            )
        case .crimsonRed:
            return FlowPalette(
                accent: Color(red: 0.94, green: 0.27, blue: 0.27),
                background: nil,
                colorScheme: .dark,
                isOLED: false
            )
        }
    }

    static func sponsorColor(for category: String) -> Color {
        switch category {
        case SponsorBlockCategory.sponsor.rawValue: return .green
        case SponsorBlockCategory.intro.rawValue: return .cyan
        case SponsorBlockCategory.outro.rawValue: return .indigo
        case SponsorBlockCategory.selfpromo.rawValue: return .yellow
        case SponsorBlockCategory.interaction.rawValue: return .pink
        case SponsorBlockCategory.poiHighlight.rawValue: return .orange
        case SponsorBlockCategory.musicOfftopic.rawValue: return .orange
        case SponsorBlockCategory.filler.rawValue: return .purple
        case SponsorBlockCategory.preview.rawValue: return .blue
        case SponsorBlockCategory.hook.rawValue: return .teal
        default: return .gray
        }
    }
}
