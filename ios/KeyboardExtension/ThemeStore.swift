// FlashVoice iOS: 主题与设置存取
// 色板单一事实源 = bundle 内 ime-config/theme.json（与 Android assets 同一文件）
import UIKit

struct FVPalette {
    let keyboardBackground: UIColor
    let keyBackground: UIColor
    let keyBackgroundPressed: UIColor
    let keyText: UIColor
    let keySecondaryText: UIColor
    let specialKeyBackground: UIColor
    let specialKeyText: UIColor
    let candidateBarBackground: UIColor
    let candidateText: UIColor
    let candidateHighlighted: UIColor
    let composingText: UIColor
    let divider: UIColor
}

enum ThemeStore {
    /// App Group 共享存储（与主 App 同步，键名与 Android SharedPreferences 一致）
    static let appGroup = UserDefaults(suiteName: "group.com.flashvoice.shared")

    static var themeMode: String {
        appGroup?.string(forKey: "themeMode") ?? "system"
    }

    /// 工具栏日夜切换：写显式模式（light/dark）
    static func setThemeMode(_ mode: String) {
        appGroup?.set(mode, forKey: "themeMode")
    }

    /// 简繁切换（RIME traditionalization 运行时选项），默认简体
    static var traditionalEnabled: Bool {
        appGroup?.bool(forKey: "traditionalEnabled") ?? false
    }

    static func setTraditionalEnabled(_ on: Bool) {
        appGroup?.set(on, forKey: "traditionalEnabled")
    }

    /// 键盘键区行高（36-64，默认46，与 Android SettingsStore 同键名同范围）
    static var keyboardRowHeight: CGFloat {
        let h = appGroup?.integer(forKey: "keyboardHeightDp")
        return CGFloat((h == 0 ? 46 : h).clamped(36...64))
    }

    /// 键盘面板宽度占屏百分比（80-100，默认100）
    static var keyboardWidthPct: CGFloat {
        let w = appGroup?.integer(forKey: "keyboardWidthPct")
        return CGFloat((w == 0 ? 100 : w).clamped(80...100))
    }

    static func resolve() -> FVPalette {
        let dark: Bool
        switch themeMode {
        case "dark": dark = true
        case "light": dark = false
        default:
            dark = UIScreen.main.traitCollection.userInterfaceStyle == .dark
        }
        guard
            let url = Bundle(for: KeyboardViewController.self)
                .url(forResource: "theme", withExtension: "json", subdirectory: "ime-config"),
            let data = try? Data(contentsOf: url),
            let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
            let palette = root[dark ? "dark" : "light"] as? [String: String]
        else { return .fallback(dark: dark) }
        func c(_ name: String) -> UIColor {
            UIColor(hex: palette[name] ?? "#000000")
        }
        return FVPalette(
            keyboardBackground: c("keyboardBackground"),
            keyBackground: c("keyBackground"),
            keyBackgroundPressed: c("keyBackgroundPressed"),
            keyText: c("keyText"),
            keySecondaryText: c("keySecondaryText"),
            specialKeyBackground: c("specialKeyBackground"),
            specialKeyText: c("specialKeyText"),
            candidateBarBackground: c("candidateBarBackground"),
            candidateText: c("candidateText"),
            candidateHighlighted: c("candidateHighlighted"),
            composingText: c("composingText"),
            divider: c("divider")
        )
    }
}

extension UIColor {
    convenience init(hex: String) {
        var value: UInt64 = 0
        Scanner(string: hex.replacingOccurrences(of: "#", with: ""))
            .scanHexInt64(&value)
        self.init(
            red: CGFloat((value >> 16) & 0xFF) / 255,
            green: CGFloat((value >> 8) & 0xFF) / 255,
            blue: CGFloat(value & 0xFF) / 255,
            alpha: 1
        )
    }
}

private extension Int {
    func clamped(_ range: ClosedRange<Int>) -> Int {
        Swift.min(Swift.max(self, range.lowerBound), range.upperBound)
    }
}

extension FVPalette {
    /// 主题 JSON 缺失时的兜底（不应常态出现）
    static func fallback(dark: Bool) -> FVPalette {
        dark
            ? FVPalette(
                keyboardBackground: UIColor(hex: "#1B1E24"), keyBackground: UIColor(hex: "#2A2E37"),
                keyBackgroundPressed: UIColor(hex: "#454B58"), keyText: UIColor(hex: "#E8EAED"),
                keySecondaryText: UIColor(hex: "#9AA0AA"), specialKeyBackground: UIColor(hex: "#23262D"),
                specialKeyText: UIColor(hex: "#C6CBD4"), candidateBarBackground: UIColor(hex: "#171A1F"),
                candidateText: UIColor(hex: "#E8EAED"), candidateHighlighted: UIColor(hex: "#8AB4F8"),
                composingText: UIColor(hex: "#8AB4F8"), divider: UIColor(hex: "#2A2E37"))
            : FVPalette(
                keyboardBackground: UIColor(hex: "#EFF1F5"), keyBackground: UIColor(hex: "#FFFFFF"),
                keyBackgroundPressed: UIColor(hex: "#C9D2DE"), keyText: UIColor(hex: "#1A1D23"),
                keySecondaryText: UIColor(hex: "#5A6072"), specialKeyBackground: UIColor(hex: "#DDE2EA"),
                specialKeyText: UIColor(hex: "#2A2E38"), candidateBarBackground: UIColor(hex: "#F7F8FA"),
                candidateText: UIColor(hex: "#1A1D23"), candidateHighlighted: UIColor(hex: "#1A73E8"),
                composingText: UIColor(hex: "#1A73E8"), divider: UIColor(hex: "#D8DCE3"))
    }
}
