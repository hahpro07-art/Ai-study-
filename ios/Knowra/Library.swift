import Foundation
import UniformTypeIdentifiers

struct StudyFile: Identifiable, Codable, Hashable {
    let id: UUID
    let name: String
    var filename: String { id.uuidString + "." + (name as NSString).pathExtension.lowercased() }
}

struct Subject: Identifiable, Codable, Hashable {
    var id = UUID()
    var name: String
    var files: [StudyFile] = []
}

struct Semester: Identifiable, Codable, Hashable {
    var id = UUID()
    var name: String
    var subjects: [Subject] = []
}

enum LibraryError: LocalizedError {
    case missingSubject, unsupported, corrupt, duplicate
    var errorDescription: String? {
        switch self {
        case .missingSubject: return "المادة غير موجودة"
        case .unsupported: return "نوع الملف غير مدعوم"
        case .corrupt: return "تعذرت قراءة المكتبة. تم إيقاف الكتابة لحماية ملفاتك."
        case .duplicate: return "الاسم فارغ أو مستخدم بالفعل."
        }
    }
}

struct LibraryStore {
    static let allowed = ["pdf", "doc", "docx", "ppt", "pptx", "xls", "xlsx", "jpg", "jpeg", "png", "heic", "txt"]
    static let types = allowed.compactMap { UTType(filenameExtension: $0) }
    let root: URL
    private var index: URL { root.appendingPathComponent("library.json") }

    func url(for file: StudyFile) -> URL { root.appendingPathComponent(file.filename) }

    func load() throws -> [Semester] {
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        guard FileManager.default.fileExists(atPath: index.path) else { return [] }
        return try JSONDecoder().decode([Semester].self, from: Data(contentsOf: index))
    }

    func save(_ semesters: [Semester]) throws {
        try JSONEncoder().encode(semesters).write(to: index, options: .atomic)
    }

    func importFile(_ source: URL) throws -> StudyFile {
        guard Self.allowed.contains(source.pathExtension.lowercased()) else { throw LibraryError.unsupported }
        let access = source.startAccessingSecurityScopedResource()
        defer { if access { source.stopAccessingSecurityScopedResource() } }
        let file = StudyFile(id: UUID(), name: source.lastPathComponent)
        let target = url(for: file)
        var error: NSError?
        var result: Result<Void, Error> = .failure(LibraryError.unsupported)
        NSFileCoordinator().coordinate(readingItemAt: source, options: [], error: &error) { url in
            result = Result {
                guard try url.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile == true
                    else { throw LibraryError.unsupported }
                try FileManager.default.copyItem(at: url, to: target)
            }
        }
        if let error { throw error }
        try result.get()
        return file
    }
}
