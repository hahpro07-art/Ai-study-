import SwiftUI
#if KNOWRA_NATIVE
import KnowraCore
#endif

enum CardRating: Int, CaseIterable {
    case again = 1, hard = 3, good = 4, easy = 5
    var title: String {
        switch self {
        case .again: return "أعد"
        case .hard: return "صعب"
        case .good: return "جيد"
        case .easy: return "سهل"
        }
    }
}

struct ReviewCard: Codable, Identifiable, Equatable {
    var id = UUID()
    let question: StudyQuestion
    var due = Date()
    var ease: Float = 2.5
    var interval = 0
    var repetitions = 0

    mutating func rate(_ rating: CardRating, now: Date = Date()) {
        #if KNOWRA_NATIVE
        let quality: RecallQuality
        switch rating {
        case .again: quality = .again
        case .hard: quality = .hard
        case .good: quality = .good
        case .easy: quality = .easy
        }
        let result = Sm2Scheduler.shared.schedule(currentEaseFactor: ease, currentIntervalDays: Int32(clamping: interval),
            currentRepetitions: Int32(clamping: repetitions), quality: quality, nowMillis: Int64(now.timeIntervalSince1970 * 1000))
        ease = result.easeFactor
        interval = Int(result.intervalDays)
        repetitions = Int(result.repetitions)
        due = Date(timeIntervalSince1970: Double(result.nextReviewAtMillis) / 1000)
        #else
        // Swift Playground and simulator mirror the Android SM-2 intervals.
        let gap = Float(5 - rating.rawValue)
        ease = max(1.3, min(3, max(1.3, ease)) + (0.1 - gap * (0.08 + gap * 0.02)))
        repetitions = rating == .again ? 0 : min(100000, max(0, repetitions)) + 1
        switch repetitions {
        case 0: interval = 0
        case 1: interval = rating == .easy ? 3 : 1
        case 2: interval = rating == .easy ? 7 : (rating == .hard ? 3 : 6)
        default:
            let factor: Float = rating == .hard ? 1.2 : (rating == .easy ? ease * 1.3 : ease)
            interval = min(180, Int((Float(min(180, max(1, interval))) * factor).rounded()))
        }
        due = now.addingTimeInterval(interval == 0 ? 600 : TimeInterval(interval * 86400))
        #endif
    }
}

struct ReviewDeck {
    let document: URL
    var url: URL { document.deletingPathExtension().appendingPathExtension("cards") }
    func load() throws -> [ReviewCard] {
        guard FileManager.default.fileExists(atPath: url.path) else { return [] }
        let cards = try JSONDecoder().decode([ReviewCard].self, from: Data(contentsOf: url))
        guard Set(cards.map(\.id)).count == cards.count,
              cards.allSatisfy({ $0.question.options.indices.contains($0.question.correct) &&
                  (0...180).contains($0.interval) && (0...100000).contains($0.repetitions) &&
                  (1.3...3.2).contains($0.ease) }) else { throw LibraryError.corrupt }
        return cards
    }
    func save(_ cards: [ReviewCard]) throws {
        try JSONEncoder().encode(cards).write(to: url, options: [.atomic, .completeFileProtection])
    }
}

struct ReviewCards: View {
    let deck: ReviewDeck
    @State private var cards: [ReviewCard] = []
    @State private var reveal = false
    @State private var errorText = ""
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                if let card = cards.first, card.due <= Date() {
                    VStack(spacing: 20) {
                        Text(card.question.question).font(.title3.bold())
                        if reveal {
                            Text(card.question.options[card.question.correct]).foregroundStyle(.teal).bold()
                            Text(card.question.explanation)
                            Text("صفحة \(card.question.page)").foregroundStyle(.secondary)
                            HStack {
                                ForEach(CardRating.allCases, id: \.self) { rating in
                                    Button(rating.title) { rate(rating) }
                                }
                            }.buttonStyle(.bordered)
                        } else {
                            Button("عرض الإجابة") { reveal = true }.buttonStyle(.borderedProminent)
                        }
                    }.padding()
                } else if let next = cards.first {
                    Text("المراجعة القادمة \(next.due.formatted())")
                } else { Text("أضف أسئلة الاختبار إلى البطاقات للبدء.") }
                if !errorText.isEmpty { Text(errorText).foregroundStyle(.red) }
            }.navigationTitle("بطاقات المراجعة").navigationBarTitleDisplayMode(.inline)
                .toolbar { Button("تم") { dismiss() } }
        }.task {
            do { cards = try deck.load().sorted { $0.due < $1.due } }
            catch { errorText = error.localizedDescription }
        }
    }

    private func rate(_ rating: CardRating) {
        guard !cards.isEmpty else { return }
        var updated = cards
        updated[0].rate(rating)
        do {
            try deck.save(updated)
            cards = updated.sorted { $0.due < $1.due }
            reveal = false
        } catch { errorText = error.localizedDescription }
    }
}
