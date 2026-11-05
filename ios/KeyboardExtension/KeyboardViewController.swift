// FlashVoice iOS: 键盘扩展入口（与 Android FlashVoiceImeService 同交互规格）
import UIKit

final class KeyboardViewController: UIInputViewController {
    private let rime = RimeBridge()
    private var session: Int64 = 0

    private let candidateBar = CandidateBarView(frame: .zero)
    private let keyboard = KeyboardView(frame: .zero)
    private var cachedConfigVersion = -1
    private var engineReady = false
    private var sizeConstraints: [NSLayoutConstraint] = []
    private var cachedSizeSig = ""

    override func viewDidLoad() {
        super.viewDidLoad()
        candidateBar.translatesAutoresizingMaskIntoConstraints = false
        keyboard.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(candidateBar)
        view.addSubview(keyboard)
        NSLayoutConstraint.activate([
            candidateBar.topAnchor.constraint(equalTo: view.topAnchor),
            keyboard.topAnchor.constraint(equalTo: candidateBar.bottomAnchor),
            keyboard.bottomAnchor.constraint(equalTo: view.bottomAnchor),
        ])
        applyKeyboardSize()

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

    /// 键盘尺寸（宽高可调）：宽度按占屏百分比居中，高度 = 行高×4行 + 间距
    private func applyKeyboardSize() {
        let rowH = ThemeStore.keyboardRowHeight
        let pct = ThemeStore.keyboardWidthPct
        let sig = "\(rowH)|\(pct)"
        guard sig != cachedSizeSig else { return }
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
            keyboard.resetShift()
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
