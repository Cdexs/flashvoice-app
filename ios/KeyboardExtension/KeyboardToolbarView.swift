// FlashVoice iOS: 输入面板顶部工具栏（日夜/设置/简繁/键盘大小，小图标按钮）
import UIKit

final class KeyboardToolbarView: UIView {
    var onThemeToggle: (() -> Void)?
    var onSettings: (() -> Void)?
    var onTraditionalToggle: (() -> Void)?
    var onSizeSettings: (() -> Void)?

    private let themeButton = UIButton(type: .system)
    private let settingsButton = UIButton(type: .system)
    private let tradButton = UIButton(type: .system)
    private let sizeButton = UIButton(type: .system)
    private var palette = ThemeStore.resolve()

    private var dark: Bool {
        switch ThemeStore.themeMode {
        case "dark": return true
        case "light": return false
        default: return UIScreen.main.traitCollection.userInterfaceStyle == .dark
        }
    }

    override init(frame: CGRect) {
        super.init(frame: frame)
        let buttons = [themeButton, settingsButton, tradButton, sizeButton]
        let stack = UIStackView(arrangedSubviews: buttons)
        stack.axis = .horizontal
        stack.alignment = .center
        stack.distribution = .fillEqually
        stack.translatesAutoresizingMaskIntoConstraints = false
        addSubview(stack)
        NSLayoutConstraint.activate([
            stack.topAnchor.constraint(equalTo: topAnchor),
            stack.bottomAnchor.constraint(equalTo: bottomAnchor),
            stack.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -4),
            stack.leadingAnchor.constraint(greaterThanOrEqualTo: leadingAnchor),
            heightAnchor.constraint(equalToConstant: 30),
        ])
        for b in buttons {
            b.titleLabel?.font = .systemFont(ofSize: 14)
            b.addTarget(self, action: #selector(buttonTapped(_:)), for: .touchUpInside)
        }
        themeButton.accessibilityLabel = "切换日夜模式"
        settingsButton.accessibilityLabel = "设置"
        tradButton.accessibilityLabel = "简繁切换"
        sizeButton.accessibilityLabel = "键盘大小"
        update()
    }

    required init?(coder: NSCoder) { fatalError() }

    @objc private func buttonTapped(_ sender: UIButton) {
        switch sender {
        case themeButton: onThemeToggle?()
        case settingsButton: onSettings?()
        case tradButton: onTraditionalToggle?()
        case sizeButton: onSizeSettings?()
        default: break
        }
    }

    func applyTheme(_ p: FVPalette) {
        palette = p
        backgroundColor = p.candidateBarBackground
        update()
    }

    func setTraditional(_ on: Bool) {
        tradButton.setTitle(on ? "繁" : "简", for: .normal)
        tradButton.setTitleColor(on ? palette.candidateHighlighted : palette.keySecondaryText, for: .normal)
        tradButton.titleLabel?.font = .systemFont(ofSize: 13, weight: on ? .bold : .regular)
    }

    private func update() {
        themeButton.setImage(
            UIImage(systemName: dark ? "sun.max.fill" : "moon.fill"),
            for: .normal)
        settingsButton.setImage(UIImage(systemName: "gearshape.fill"), for: .normal)
        sizeButton.setImage(
            UIImage(systemName: "arrow.up.left.and.arrow.down.right"),
            for: .normal)
        for b in [themeButton, settingsButton, sizeButton] {
            b.setTitleColor(palette.keySecondaryText, for: .normal)
            b.tintColor = palette.keySecondaryText
        }
        setTraditional(ThemeStore.traditionalEnabled)
    }
}
