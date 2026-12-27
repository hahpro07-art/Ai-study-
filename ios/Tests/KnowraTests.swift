import XCTest
import PDFKit
import UIKit
@testable import Knowra

final class KnowraTests: XCTestCase {
    func testLibraryRoundTripAndDuplicateFilenames() throws {
        let path = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: path) }
        let store = LibraryStore(root: path)
        XCTAssertTrue(try store.load().isEmpty)
        let url = path.appendingPathComponent("الفصل التاسع.txt")
        try Data("Chapter 9".utf8).write(to: url)
        let first = try store.importFile(url)
        let second = try store.importFile(url)
        XCTAssertNotEqual(store.url(for: first), store.url(for: second))
        let terms = [Semester(name: "الثاني", subjects: [Subject(name: "التشريح", files: [first, second])])]
        try store.save(terms)
        XCTAssertEqual(try store.load(), terms)
        XCTAssertThrowsError(try store.importFile(path.appendingPathComponent("unknown.exe")))
    }

    func testDamagedLibraryIsNotReset() throws {
        let path = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: path) }
        let store = LibraryStore(root: path)
        _ = try store.load()
        let file = path.appendingPathComponent("library.json")
        try Data([0xff]).write(to: file)
        XCTAssertThrowsError(try store.load())
        XCTAssertEqual(try Data(contentsOf: file), Data([0xff]))
    }

    @MainActor func testReaderSavesToImportedCopy() async throws {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".pdf")
        defer { try? FileManager.default.removeItem(at: url) }
        let pdf = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 500, height: 600))
        try pdf.writePDF(to: url) { page in
            page.beginPage()
            ("Chapter 9" as NSString).draw(at: CGPoint(x: 20, y: 40), withAttributes: nil)
        }
        let state = ReaderState(url: url)
        await state.load()
        let page = try XCTUnwrap(state.view.document?.page(at: 0))
        let ink = PDFAnnotation(bounds: CGRect(x: 20, y: 40, width: 24, height: 24), forType: .ink, withProperties: nil)
        let line = UIBezierPath()
        line.move(to: CGPoint(x: 2, y: 2))
        line.addLine(to: CGPoint(x: 20, y: 18))
        ink.add(line)
        ink.contents = "KNOWRA test stroke"
        page.addAnnotation(ink)
        state.dirty = true
        XCTAssertTrue(state.save())
        let saved = try XCTUnwrap(PDFDocument(url: url))
        let savedPage = try XCTUnwrap(saved.page(at: 0))
        let marks = savedPage.annotations.filter { $0.contents == "KNOWRA test stroke" }
        XCTAssertEqual(marks.count, 1)
        XCTAssertEqual(marks.first?.paths?.count, 1)
        XCTAssertTrue(savedPage.string?.contains("Chapter 9") == true)
    }
}

extension KnowraTests {
    func testLegacyLibraryMovesWithoutDuplicates() throws {
        let id = UUID()
        let json = """
        [{"id":"\(id)","name":"2025","subjects":[{"id":"\(UUID())","name":"Math","files":[{"id":"\(UUID())","name":"old.pdf"}]}]}]
        """
        var terms = try JSONDecoder().decode([Semester].self, from: Data(json.utf8))
        terms.prepareInbox()
        terms.prepareInbox()
        XCTAssertEqual(terms.count, 2)
        let subject = terms[0].subjects[0].id
        var file = terms[0].subjects[0].files[0]
        try terms.put(file, in: Subject.inbox)
        XCTAssertTrue(terms[0].subjects[0].files.isEmpty)
        file.deleted = true
        try terms.put(file, in: Subject.inbox)
        XCTAssertTrue(terms.flatMap(\.subjects).flatMap(\.active).isEmpty)
        file.deleted = false
        try terms.put(file, in: subject)
        XCTAssertEqual(terms.flatMap(\.subjects).flatMap(\.files), [file])
        XCTAssertThrowsError(try terms.put(file, in: UUID()))
        XCTAssertEqual(terms[0].subjects[0].active, [file])
    }

    func testNotebookPageCount() throws {
        let path = URL.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: path) }
        let store = LibraryStore(root: path)
        _ = try store.load()
        let file = try store.createPDF(title: "دفتر", pages: 3, paper: .squares, board: false)
        XCTAssertEqual(PDFDocument(url: store.url(for: file))?.pageCount, 3)
    }
}
