// FlashVoice iOS: QWERTY 键盘视图（布局读 ime-config/keyboard-layout.json，与 Android 同一文件）
import UIKit

enum FVShiftState { case off, single, lock }

final class KeyboardView: UIView {
    enum KeyAction {
        case letter, shift, backspace, space, enter, symToggle, backToMain, char
    }

    var onKey: ((KeyAction, String) -> Void)?
    var onShiftStateChange: ((FVShiftState) -> Void)?
    var hapticsEnabled = true

    private(set) var shiftState: FVShiftState = .off
    private var palette = ThemeStore.resolve()
    private var mainRows: [[KeySpec]] = []
    private var secondaryRows: [[KeySpec]] = []
    private var showingSecondary = false
    private var spaceLabels = [UIButton]()
    private var keyButtons = [(UIButton, KeySpec)]()
    private var backspaceTimer: Timer?

    struct KeySpec {
        var key: String
        var type: String
        var label: String
        var weight: Double
    }

    override init(frame: CGRect) {
        super.init(frame: frame)
        loadLayout()
    }

    required init?(coder: NSCoder) {
        super.init(coder: coder)
        loadLayout()
    }

    private func loadLayout() {
        guard
            let url = Bundle(for: KeyboardViewController.self)
                .url(forResource: "keyboard-layout", withExtension: "json", subdirectory: "ime-config"),
            let data = try? Data(contentsOf: url),
            let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        else { return }
        mainRows = parse(rows: root["rows"] as? [[String: Any]] ?? [])
        let secondary = root["secondary"] as? [String: Any]
        secondaryRows = parse(rows: secondary?["rows"] as? [[String: Any]] ?? [])
    }

    private func parse(rows: [[String: Any]]) -> [[KeySpec]] {
        rows.map { row in
            row.compactMap { spec in
                // 平台过滤：如麦克风键仅 Android（iOS 键盘扩展无麦克风权限）
                if let platforms = spec["platforms"] as? [String],
                   !platforms.contains("ios") {
                    return nil
                }
                let k = spec["k"] as? String ?? ""
                return KeySpec(
                    key: k,
                    type: spec["type"] as? String ?? "char",
                    label: spec["label"] as? String ?? k,
                    weight: spec["w"] as? Double ?? 1.0
                )
            }
        }
    }

    func applyTheme(_ p: FVPalette) {
        palette = p
        backgroundColor = p.keyboardBackground
        rebuild()
    }

    func cycleShift() {
        shiftState = switch shiftState {
        case .off: .single
        case .single: .lock
        case .lock: .off
        }
        refreshCaseLabels()
        onShiftStateChange?(shiftState)
    }

    func resetShift() {
        guard shiftState != .off else { return }
        shiftState = .off
        refreshCaseLabels()
    }

    func setSpaceLabel(_ label: String) {
        spaceLabels.forEach { $0.setTitle(label, for: .normal) }
    }

    func toggleSecondary() {
        showingSecondary.toggle()
        rebuild()
    }

    private func activeRows() -> [[KeySpec]] {
        showingSecondary ? secondaryRows : mainRows
    }

    private func rebuild() {
        subviews.forEach { $0.removeFromSuperview() }
        keyButtons.removeAll()
        spaceLabels.removeAll()

        var rowViews: [UIStackView] = []
        for rowSpecs in activeRows() {
            let stack = UIStackView()
            stack.axis = .horizontal
            stack.distribution = .fillEqually
            stack.spacing = 4
            for spec in rowSpecs {
                let b = makeButton(spec)
                keyButtons.append((b, spec))
                if spec.type == "space" { spaceLabels.append(b) }
                stack.addArrangedSubview(b)
            }
            rowViews.append(stack)
        }
        // 布局：各行等高，按权重不精确区分（fillEqually 近似，P1 可接受；
        // 键宽权重通过每行末尾 spacer 微调暂不实现）
        let rowsStack = UIStackView(arrangedSubviews: rowViews)
        rowsStack.axis = .vertical
        rowsStack.distribution = .fillEqually
        rowsStack.spacing = 6
        rowsStack.translatesAutoresizingMaskIntoConstraints = false
        addSubview(rowsStack)
        NSLayoutConstraint.activate([
            rowsStack.topAnchor.constraint(equalTo: topAnchor, constant: 6),
            rowsStack.bottomAnchor.constraint(equalTo: bottomAnchor, constant: -6),
            rowsStack.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 2),
            rowsStack.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -2),
        ])
        refreshCaseLabels()
    }

    private func makeButton(_ spec: KeySpec) -> UIButton {
        let b = UIButton(type: .system)
        let action = actionFor(spec)
        // 特殊键在布局 JSON 里没有 label，需要给固定符号，否则整行只有字母键有文字
        switch action {
        case .shift: b.setTitle("⇧", for: .normal)
        case .backspace: b.setTitle("⌫", for: .normal)
        default: b.setTitle(spec.label, for: .normal)
        }
        b.titleLabel?.font = .systemFont(
            ofSize: action == .letter ? 22 : 15,
            weight: action == .letter ? .regular : .semibold)
        b.layer.cornerRadius = 6
        b.layer.masksToBounds = true
        b.addTarget(self, action: #selector(keyTouchDown(_:)), for: .touchDown)
        b.addTarget(self, action: #selector(keyTouchUp(_:)), for: .touchUpInside)
        b.addTarget(self, action: #selector(keyTouchCancel(_:)), for: [.touchCancel, .touchUpOutside])
        if action == .backspace {
            // 长按连删
            let longPress = UILongPressGestureRecognizer(
                target: self, action: #selector(backspaceLongPress(_:)))
            longPress.minimumPressDuration = 0.4
            b.addGestureRecognizer(longPress)
        }
        b.accessibilityIdentifier = spec.type
        return b
    }

    private func actionFor(_ spec: KeySpec) -> KeyAction {
        switch spec.type {
        case "shift": return .shift
        case "backspace": return .backspace
        case "space": return .space
        case "enter": return .enter
        case "sym": return .symToggle
        case "backToMain": return .backToMain
        default:
            return spec.key.count == 1 && spec.key.first!.isLetter && spec.key <= "z"
                ? .letter : .char
        }
    }

    private func style(_ b: UIButton, spec: KeySpec, pressed: Bool) {
        let action = actionFor(spec)
        b.backgroundColor = pressed
            ? palette.keyBackgroundPressed
            : (action == .letter ? palette.keyBackground : palette.specialKeyBackground)
        b.setTitleColor(
            action == .letter ? palette.keyText : palette.specialKeyText,
            for: .normal)
    }

    @objc private func keyTouchDown(_ sender: UIButton) {
        guard let idx = keyButtons.firstIndex(where: { $0.0 === sender }) else { return }
        style(sender, spec: keyButtons[idx].1, pressed: true)
        if hapticsEnabled {
            UIImpactFeedbackGenerator(style: .light).impactOccurred()
        }
    }

    @objc private func keyTouchUp(_ sender: UIButton) {
        guard let idx = keyButtons.firstIndex(where: { $0.0 === sender }) else { return }
        let spec = keyButtons[idx].1
        style(sender, spec: spec, pressed: false)
        backspaceTimer?.invalidate()
        backspaceTimer = nil
        fire(spec)
    }

    @objc private func keyTouchCancel(_ sender: UIButton) {
        guard let idx = keyButtons.firstIndex(where: { $0.0 === sender }) else { return }
        style(sender, spec: keyButtons[idx].1, pressed: false)
        backspaceTimer?.invalidate()
        backspaceTimer = nil
    }

    @objc private func backspaceLongPress(_ g: UILongPressGestureRecognizer) {
        guard g.state == .began else { return }
        backspaceTimer = Timer.scheduledTimer(withTimeInterval: 0.05, repeats: true) { [weak self] _ in
            guard let self else { return }
            self.onKey?(.backspace, "")
        }
    }

    private func fire(_ spec: KeySpec) {
        let action = actionFor(spec)
        if action == .letter && shiftState == .single {
            onKey?(.letter, spec.key.uppercased())
        } else {
            onKey?(action, spec.label)
        }
        if action == .shift { cycleShift() }
    }

    private func refreshCaseLabels() {
        let upper = shiftState != .off
        for (b, spec) in keyButtons {
            if actionFor(spec) == .letter {
                b.setTitle(upper ? spec.key.uppercased() : spec.key, for: .normal)
            }
            style(b, spec: spec, pressed: false)
            if actionFor(spec) == .shift {
                b.setTitleColor(
                    shiftState == .off ? palette.keySecondaryText : palette.candidateHighlighted,
                    for: .normal)
            }
        }
    }
}
