// FlashVoice iOS: 候选栏（与 Android CandidateBarView 同交互）
import UIKit

final class CandidateBarView: UIView {
    var onCandidateClick: ((Int) -> Void)?
    var onPage: ((Bool) -> Void)?

    private let preeditLabel = UILabel()
    private let scrollView = UIScrollView()
    private let row = UIStackView()
    private let prevButton = UIButton(type: .system)
    private let nextButton = UIButton(type: .system)
    private var palette = ThemeStore.resolve()
    private var candidates: [String] = []
    private var highlighted = 0

    override init(frame: CGRect) {
        super.init(frame: frame)
        addSubview(preeditLabel)
        addSubview(scrollView)
        addSubview(prevButton)
        addSubview(nextButton)

        preeditLabel.font = .systemFont(ofSize: 14)
        preeditLabel.isHidden = true
        preeditLabel.translatesAutoresizingMaskIntoConstraints = false

        scrollView.translatesAutoresizingMaskIntoConstraints = false
        scrollView.showsHorizontalScrollIndicator = false
        row.axis = .horizontal
        row.alignment = .center
        row.spacing = 0
        row.translatesAutoresizingMaskIntoConstraints = false
        scrollView.addSubview(row)

        prevButton.setTitle("◂", for: .normal)
        nextButton.setTitle("▸", for: .normal)
        prevButton.isHidden = true
        nextButton.isHidden = true
        prevButton.translatesAutoresizingMaskIntoConstraints = false
        nextButton.translatesAutoresizingMaskIntoConstraints = false
        prevButton.addTarget(self, action: #selector(tapPrev), for: .touchUpInside)
        nextButton.addTarget(self, action: #selector(tapNext), for: .touchUpInside)

        NSLayoutConstraint.activate([
            heightAnchor.constraint(equalToConstant: 46),
            preeditLabel.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 12),
            preeditLabel.centerYAnchor.constraint(equalTo: centerYAnchor),
            scrollView.leadingAnchor.constraint(equalTo: leadingAnchor),
            scrollView.trailingAnchor.constraint(equalTo: trailingAnchor),
            scrollView.topAnchor.constraint(equalTo: topAnchor),
            scrollView.bottomAnchor.constraint(equalTo: bottomAnchor),
            row.leadingAnchor.constraint(equalTo: scrollView.contentLayoutGuide.leadingAnchor),
            row.trailingAnchor.constraint(equalTo: scrollView.contentLayoutGuide.trailingAnchor),
            row.topAnchor.constraint(equalTo: scrollView.contentLayoutGuide.topAnchor),
            row.bottomAnchor.constraint(equalTo: scrollView.contentLayoutGuide.bottomAnchor),
            row.heightAnchor.constraint(equalTo: scrollView.frameLayoutGuide.heightAnchor),
            prevButton.trailingAnchor.constraint(equalTo: scrollView.leadingAnchor, constant: 24),
            prevButton.centerYAnchor.constraint(equalTo: centerYAnchor),
            prevButton.widthAnchor.constraint(equalToConstant: 24),
            nextButton.leadingAnchor.constraint(equalTo: scrollView.trailingAnchor, constant: -24),
            nextButton.centerYAnchor.constraint(equalTo: centerYAnchor),
            nextButton.widthAnchor.constraint(equalToConstant: 24),
        ])
    }

    required init?(coder: NSCoder) { fatalError() }

    func applyTheme(_ p: FVPalette) {
        palette = p
        backgroundColor = p.candidateBarBackground
        preeditLabel.textColor = p.composingText
        prevButton.setTitleColor(p.keySecondaryText, for: .normal)
        nextButton.setTitleColor(p.keySecondaryText, for: .normal)
        rebuild()
    }

    func update(input: String, candidates: [String], highlighted: Int,
                pageNo: Int, isLastPage: Bool, composing: Bool) {
        self.candidates = candidates
        self.highlighted = highlighted
        if composing && !input.isEmpty {
            preeditLabel.text = input
            preeditLabel.isHidden = false
        } else {
            preeditLabel.isHidden = true
        }
        prevButton.isHidden = pageNo <= 0
        nextButton.isHidden = isLastPage || candidates.isEmpty
        rebuild()
    }

    func clear() {
        candidates = []
        preeditLabel.isHidden = true
        prevButton.isHidden = true
        nextButton.isHidden = true
        rebuild()
    }

    func showHint(_ text: String) {
        candidates = [text]
        highlighted = -1
        preeditLabel.isHidden = true
        prevButton.isHidden = true
        nextButton.isHidden = true
        rebuild()
    }

    @objc private func tapPrev() { onPage?(true) }
    @objc private func tapNext() { onPage?(false) }

    private func rebuild() {
        row.arrangedSubviews.forEach { $0.removeFromSuperview() }
        for (i, text) in candidates.enumerated() {
            let b = UIButton(type: .system)
            b.setTitle(text, for: .normal)
            b.titleLabel?.font = .systemFont(
                ofSize: i == 0 ? 17 : 16, weight: i == 0 ? .semibold : .regular)
            b.setTitleColor(
                (i == highlighted && highlighted >= 0)
                    ? palette.candidateHighlighted : palette.candidateText,
                for: .normal)
            b.contentEdgeInsets = UIEdgeInsets(top: 0, left: 14, bottom: 0, right: 14)
            if highlighted >= 0 {
                b.addAction(UIAction { [weak self] _ in
                    self?.onCandidateClick?(i)
                }, for: .touchUpInside)
            }
            row.addArrangedSubview(b)
        }
    }
}
