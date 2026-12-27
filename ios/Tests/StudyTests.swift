import XCTest
import PDFKit
@testable import Knowra

final class StudyTests: XCTestCase {
    func testBackupRestoresOldestWithFilesAndPreferences() throws {
        let root = URL.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let store = LibraryStore(root: root.appendingPathComponent("Knowra"))
        _ = try store.load()
        let backup = LibraryBackup(store: store)
        let prefs = StudyPreferences(language: "English", memory: "examples", night: true)
        let file = StudyFile(id: UUID(), name: "notes.txt")
        let terms = [Semester(name: "A", subjects: [Subject(name: "B", files: [file])])]
        try store.save(terms)
        try Data("original".utf8).write(to: store.url(for: file))
        for _ in 0..<4 { _ = try backup.create(prefs) }
        let snapshots = try backup.list()
        XCTAssertEqual(snapshots.count, 3)
        try store.save([])
        try Data("changed".utf8).write(to: store.url(for: file))
        let (_, settings) = try backup.restore(snapshots[2], current: prefs)
        XCTAssertEqual(try store.load(), terms)
        XCTAssertEqual(try Data(contentsOf: store.url(for: file)), Data("original".utf8))
        XCTAssertEqual(settings, prefs)
        XCTAssertEqual(try backup.list().count, 3)
        XCTAssertThrowsError(try backup.restore(root, current: prefs))
        XCTAssertEqual(try store.load(), terms)
    }

    func testReviewSchedule() {
        let item = StudyQuestion(question: "A", options: ["a","b","c","d"], correct: 1, explanation: "b", page: 1)
        var card = ReviewCard(question: item)
        let start = Date(timeIntervalSince1970: 1000)
        card.rate(.good, now: start)
        XCTAssertEqual(card.interval, 1)
        card.rate(.easy, now: start)
        XCTAssertEqual(card.interval, 7)
        card.rate(.again, now: start)
        XCTAssertEqual(card.due.timeIntervalSince(start), 600)
        XCTAssertEqual(card.repetitions, 0)
    }

    func testTwentyDistinctQuestionsWithCitations() async throws {
        var calls = 0
        let pages = [StudyPage(id: 9, text: "anatomy")]
        let items = try await StudyQuestion.generate(pages, count: 20, language: "Arabic") { prompt in
            XCTAssertTrue(prompt.contains("[p9] anatomy"))
            calls += 1
            let batch = (1...5).map { StudyQuestion(question: "\(calls)-\($0)", options: ["a","b","c","d"], correct: 2, explanation: "c", page: 9) }
            return String(decoding: try JSONEncoder().encode(batch), as: UTF8.self)
        }
        XCTAssertEqual(calls, 4)
        XCTAssertEqual(Set(items.map(\.id)).count, 20)
    }

    func testRejectUnknownSourcesAndInvalidChoices() throws {
        let data = #"[{"question":"A","options":["a","b","c","d"],"correct":0,"explanation":"a","page":9},{"question":"B","options":["a","b","c","d"],"correct":4,"explanation":"a","page":1}]"#
        XCTAssertTrue(try StudyQuestion.decode(data, sources: [1]).isEmpty)
    }

    @MainActor func testRedoAndEraseUndo() {
        let state = ReaderState(url: URL.temporaryDirectory)
        let page = PDFPage()
        let mark = PDFAnnotation(bounds: CGRect(x: 0, y: 0, width: 20, height: 20), forType: .ink, withProperties: nil)
        page.addAnnotation(mark)
        state.record(page, mark, added: true)
        state.undo()
        XCTAssertTrue(page.annotations.isEmpty)
        state.redo()
        XCTAssertEqual(page.annotations.count, 1)
        page.removeAnnotation(mark)
        state.record(page, mark, added: false)
        state.undo()
        XCTAssertEqual(page.annotations.count, 1)
    }
}
