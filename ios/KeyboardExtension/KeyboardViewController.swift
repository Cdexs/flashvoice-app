// FlashVoice iOS: 键盘扩展入口（与 Android FlashVoiceImeService 同交互规格）
import UIKit

final class KeyboardViewController: UIInputViewController {
    private let rime = RimeBridge()
    private var session: Int64 = 0

    private let candidateBar = CandidateBarView(frame: .zero)
    private let toolbar = KeyboardToolbarView(frame: .zero)
    private let keyboard = KeyboardView(frame: .zero)
    private var cachedConfigVersion = -1
    private var engineReady = false
    private var sizeConstraints: [NSLayoutConstraint] = []
    private var cachedSizeSig = ""

    override func viewDidLoad() {
        super.viewDidLoad()
        toolbar.translatesAutoresizingMaskIntoConstraints = false
        candidateBar.translatesAutoresizingMaskIntoConstraints = false
        keyboard.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(toolbar)
        view.addSubview(candidateBar)
        view.addSubview(keyboard)
        NSLayoutConstraint.activate([
            toolbar.topAnchor.constraint(equalTo: view.topAnchor),
            toolbar.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            toolbar.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            candidateBar.topAnchor.constraint(equalTo: toolbar.bottomAnchor),
            keyboard.topAnchor.constraint(equalTo: candidateBar.bottomAnchor),
            keyboard.bottomAnchor.constraint(equalTo: view.bottomAnchor),
        ])
        applyKeyboardSize()

        toolbar.onThemeToggle = { [weak self] in
            guard let self else { return }
            // 切换显式日夜模式（覆盖跟随系统），立即重着色
            ThemeStore.setThemeMode(
                UIScreen.main.traitCollection.userInterfaceStyle == .dark ? "light" : "dark")
            self.applyTheme()
        }
        toolbar.onTraditionalToggle = { [weak self] in
            guard let self else { return }
            let on = !ThemeStore.traditionalEnabled
            ThemeStore.setTraditionalEnabled(on)
            self.rime.setOption("traditionalization", value: on, session: self.session)
            self.toolbar.setTraditional(on)
        }
        toolbar.onSizeSettings = { [weak self] in self?.showSizeAlert() }
        toolbar.onSettings = { [weak self] in self?.showSettingsHint() }

        candidateBar.onCandidateClick = { [weak self] index in
            guard let self, self.rime.selectCandidate(index, session: self.session) else { return }
            self.refreshState()
        }
        candidateBar.onPage = { [weak self] backward in
            guard let self, self.rime.changePageBackward(backward, session: self.session) else { return }
            self.refreshState()
        }
        keyboard.onKey = { [weak self] action, label in
            self?.handleKey(action, label: label)
        }
    }

    // MARK: - 工具栏动作

    /// 键盘大小：预设档位（高度 40/46/54，宽度 85/92/100）
    private func showSizeAlert() {
        let alert = UIAlertController(title: "键盘大小", message: nil, preferredStyle: .actionSheet)
        let heights: [(String, CGFloat)] = [("高度·小", 40), ("高度·标准", 46), ("高度·大", 54)]
        let widths: [(String, CGFloat)] = [("宽度·85%", 85), ("宽度·92%", 92), ("宽度·100%", 100)]
        for (title, h) in heights {
            alert.addAction(UIAlertAction(title: "\(title)（\(Int(h))dp）", style: .default) { _ in
                ThemeStore.appGroup?.set(Int(h), forKey: "keyboardHeightDp")
                self.applyKeyboardSize(force: true)
            })
        }
        for (title, w) in widths {
            alert.addAction(UIAlertAction(title: title, style: .default) { _ in
                ThemeStore.appGroup?.set(Int(w), forKey: "keyboardWidthPct")
                self.applyKeyboardSize(force: true)
            })
        }
        alert.addAction(UIAlertAction(title: "取消", style: .cancel))
        present(alert, animated: true)
    }

    /// iOS 键盘扩展无法打开宿主 App（openURL 受限），给出引导提示
    private func showSettingsHint() {
        let alert = UIAlertController(
            title: "设置",
            message: "请打开 FlashVoice 主应用进行完整设置（语音网关、模糊音、主题等）",
            preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "知道了", style: .default))
        present(alert, animated: true)
    }

    /// 键盘尺寸（宽高可调）：宽度按占屏百分比居中，高度 = 行高×4行 + 间距
    private func applyKeyboardSize(force: Bool = false) {
        let rowH = ThemeStore.keyboardRowHeight
        let pct = ThemeStore.keyboardWidthPct
        let sig = "\(rowH)|\(pct)"
        guard force || sig != cachedSizeSig else { return }
        cachedSizeSig = sig

        NSLayoutConstraint.deactivate(sizeConstraints)
        let keyboardHeight = rowH * 4 + 30  // 4 行 + 行间距 18 + 上下留白 12
        sizeConstraints = [
            keyboard.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            keyboard.widthAnchor.constraint(
                equalTo: view.widthAnchor, multiplier: pct / 100.0),
            keyboard.heightAnchor.constraint(equalToConstant: keyboardHeight),
            candidateBar.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            candidateBar.widthAnchor.constraint(
                equalTo: view.widthAnchor, multiplier: pct / 100.0),
        ]
        NSLayoutConstraint.activate(sizeConstraints)
        view.layoutIfNeeded()
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        keyboard.resetShift()
        applyTheme()
        applyKeyboardSize()
        ensureEngine()
        if engineReady {
            // 恢复用户运行时选项（简繁）
            rime.setOption("traditionalization",
                           value: ThemeStore.traditionalEnabled, session: session)
            toolbar.setTraditional(ThemeStore.traditionalEnabled)
            rime.clearComposition(session)
            refreshState()
        }
    }

    override func viewWillDisappear(_ animated: Bool) {
        rime.clearComposition(session)
        candidateBar.clear()
        super.viewWillDisappear(animated)
    }

    // MARK: - 引擎初始化

    /// iOS 布局：shared data 在扩展 bundle 内（只读），user data 在 App Group 容器。
    /// 部署（编译词库）由主 App 完成；扩展内只消费。若未初始化则提示。
    private func ensureEngine() {
        guard !engineReady else { return }
        guard let shared = Bundle(for: KeyboardViewController.self)
            .path(forResource: "rime_ice", ofType: "schema.yaml", inDirectory: "ime-data")
            .map({ URL(fileURLWithPath: $0).deletingLastPathComponent().path })
        else {
            candidateBar.showHint("缺少词库资源（ime-data）")
            return
        }
        guard
            let group = FileManager.default.containerURL(
                forSecurityApplicationGroupIdentifier: "group.com.flashvoice.shared"),
            FileManager.default.fileExists(
                atPath: group.appendingPathComponent("rime/user/rime_ice.table.bin").path)
        else {
            candidateBar.showHint("请先打开 FlashVoice 应用完成初始化")
            return
        }
        let user = group.appendingPathComponent("rime/user").path
        let log = group.appendingPathComponent("rime/log").path
        rime.setup(sharedDataDir: shared, userDataDir: user, logDir: log)
        session = rime.createSession()
        engineReady = true
    }

    private func applyTheme() {
        let palette = ThemeStore.resolve()
        candidateBar.applyTheme(palette)
        keyboard.applyTheme(palette)
        keyboard.hapticsEnabled = ThemeStore.appGroup?.object(forKey: "haptics") as? Bool ?? true
    }

    // MARK: - 按键处理（与 Android 同语义）

    private func handleKey(_ action: KeyboardView.KeyAction, label: String) {
        let state = rime.contextForSession(session)
        let composing = state?.composing ?? false
        let hasCandidates = !(state?.candidates.isEmpty ?? true)
        switch action {
        case .letter:
            onLetter(label)
        case .space:
            if composing {
                _ = rime.processKey(0x0020, mask: 0, session: session)
            } else if hasCandidates {
                // 联想态：空格上屏首选联想词
                _ = rime.selectCandidate(0, session: session)
            } else {
                textDocumentProxy.insertText(" ")
            }
        case .backspace:
            if composing {
                _ = rime.processKey(0xFF08, mask: 0, session: session)
            } else if hasCandidates {
                // 联想态：清除联想候选，不删已上屏文字
                rime.clearComposition(session)
            } else {
                textDocumentProxy.deleteBackward()
            }
        case .enter:
            if composing {
                _ = rime.processKey(0xFF0D, mask: 0, session: session)
            } else if hasCandidates {
                // 联想态：回车取消联想
                rime.clearComposition(session)
            } else {
                textDocumentProxy.insertText("\n")
            }
        case .symToggle, .backToMain:
            keyboard.toggleSecondary()
        case .shift:
            break  // KeyboardView 内部已处理三态
        case .char:
            onChar(label)
        }
        refreshState()
    }

    private func onLetter(_ label: String) {
        guard let c = label.first else { return }
        if c.isUppercase {
            textDocumentProxy.insertText(String(c))
            // 只有单次大写回落；锁定大写要保持
            if keyboard.shiftState == .single { keyboard.resetShift() }
            return
        }
        _ = rime.processKey(Int(c.asciiValue ?? 0), mask: 0, session: session)
    }

    private func onChar(_ label: String) {
        guard let c = label.first else { return }
        if !rime.processKey(Int(c.asciiValue ?? 0), mask: 0, session: session) {
            textDocumentProxy.insertText(label)
        }
    }

    /// 上屏 commit buffer + 刷新候选栏/空格键
    private func refreshState() {
        if let commit = rime.peekCommit(session) {
            textDocumentProxy.insertText(commit)
        }
        guard let ctx = rime.contextForSession(session) else { return }
        candidateBar.update(
            input: ctx.input,
            candidates: ctx.candidates,
            highlighted: ctx.highlighted,
            pageNo: ctx.pageNo,
            isLastPage: ctx.isLastPage,
            composing: ctx.composing)
        keyboard.setSpaceLabel(
            (!(ctx.candidates.isEmpty)) ? ctx.candidates[0] : "空格")
    }
}
