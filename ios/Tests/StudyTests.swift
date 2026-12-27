import XCTest
import PDFKit
@testable import Knowra

final class StudyTests: XCTestCase {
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
