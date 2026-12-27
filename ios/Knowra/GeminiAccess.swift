import Foundation
import Security
#if canImport(FirebaseAILogic)
import FirebaseCore
import FirebaseAILogic
#endif

enum TutorFailure: LocalizedError {
    case credentials, denied, quota, offline, response, disabled, storage
    var errorDescription: String? {
        switch self {
        case .credentials: return "أدخل مفتاح Gemini واحدًا صالحًا."
        case .denied: return "رفضت Google الطلب. تحقّق من المفتاح وصلاحياته."
        case .quota: return "بلغت حد الاستخدام. حاول لاحقًا."
        case .offline: return "تعذّر الاتصال بخدمة Gemini. تحقّق من الإنترنت."
        case .response: return "لم تصل إجابة نصية من النموذج."
        case .disabled: return "أضف مفتاح Gemini من الإعدادات لتشغيل المعلّم."
        case .storage: return "تعذّر الوصول إلى سلسلة المفاتيح. افتح قفل الجهاز وحاول مجددًا."
        }
    }
}

@MainActor
enum KeyVault {
    private static var sessionKey: String?
    static var temporary: Bool { sessionKey != nil }
    private static var query: [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: (Bundle.main.bundleIdentifier ?? "Knowra") + ".gemini",
         kSecAttrAccount as String: "personal", kSecAttrSynchronizable as String: false]
    }
    static func read() throws -> String? {
        if let sessionKey { return sessionKey }
        var request = query
        request[kSecReturnData as String] = true
        request[kSecMatchLimit as String] = kSecMatchLimitOne
        var item: CFTypeRef?
        let code = SecItemCopyMatching(request as CFDictionary, &item)
        if code == errSecItemNotFound || code == errSecMissingEntitlement { return nil }
        guard code == errSecSuccess, let data = item as? Data, let value = String(data: data, encoding: .utf8),
              !value.isEmpty else { throw TutorFailure.storage }
        return value
    }

    static func save(_ value: String) throws {
        guard !value.isEmpty else { throw TutorFailure.credentials }
        let fields: [String: Any] = [
            kSecValueData as String: Data(value.utf8),
            kSecAttrAccessible as String: kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        ]
        var code = SecItemUpdate(query as CFDictionary, fields as CFDictionary)
        if code == errSecItemNotFound {
            code = SecItemAdd(query.merging(fields) { _, new in new } as CFDictionary, nil)
        }
        if code == errSecMissingEntitlement {
            sessionKey = value
            return
        }
        sessionKey = nil
        guard code == errSecSuccess else { throw TutorFailure.storage }
    }

    static func remove() throws {
        if temporary { sessionKey = nil; return }
        let result = SecItemDelete(query as CFDictionary)
        guard result == errSecSuccess || result == errSecItemNotFound else { throw TutorFailure.storage }
    }
}

private final class NoRedirect: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask,
                    willPerformHTTPRedirection response: HTTPURLResponse, newRequest request: URLRequest,
                    completionHandler: @escaping (URLRequest?) -> Void) { completionHandler(nil) }
}

struct GeminiAccess {
    typealias Transport = (URLRequest) async throws -> (Data, Int)
    private static let session: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.urlCache = nil
        config.httpCookieStorage = nil
        config.timeoutIntervalForRequest = 50
        return URLSession(configuration: config, delegate: NoRedirect(), delegateQueue: nil)
    }()
    var transport: Transport = { request in
        let (data, response) = try await GeminiAccess.session.data(for: request)
        return (data, (response as? HTTPURLResponse)?.statusCode ?? 0)
    }

    static var cloudConfigured: Bool {
        #if canImport(FirebaseAILogic)
        return FirebaseApp.app() != nil
        #else
        return false
        #endif
    }

    static func validate(_ raw: String) throws -> String {
        let key = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard (10...512).contains(key.utf8.count),
              key.utf8.allSatisfy({ (33...126).contains($0) && $0 != 44 && $0 != 59 })
        else { throw TutorFailure.credentials }
        return key
    }

    private func request(_ path: String, key: String, body: Data? = nil) async throws -> Data {
        guard let url = URL(string: "https://generativelanguage.googleapis.com/v1beta/" + path) else {
            throw TutorFailure.response
        }
        var req = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData)
        req.setValue(try Self.validate(key), forHTTPHeaderField: "x-goog-api-key")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        if let body {
            req.httpMethod = "POST"
            req.httpBody = body
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        let (data, status) = try await transport(req)
        switch status {
        case 200...299: return data
        case 400, 401, 403: throw TutorFailure.denied
        case 429: throw TutorFailure.quota
        default: throw TutorFailure.offline
        }
    }

    private struct Catalog: Decodable {
        struct Model: Decodable { let name: String; let supportedGenerationMethods: [String]? }
        let models: [Model]
    }
    private struct Output: Decodable {
        struct Part: Decodable { let text: String?; let thought: Bool? }
        struct Content: Decodable { let parts: [Part]? }
        struct Candidate: Decodable { let content: Content? }
        let candidates: [Candidate]?
    }

    func verify(_ key: String) async throws -> String {
        let data = try await request("models?pageSize=100", key: key)
        let catalog = try JSONDecoder().decode(Catalog.self, from: data)
        let names = catalog.models.filter { model in
            let name = model.name
            return name.hasPrefix("models/gemini-") &&
                name.dropFirst(7).allSatisfy { $0.isLetter || $0.isNumber || ".-_".contains($0) } &&
                model.supportedGenerationMethods?.contains("generateContent") == true &&
                !["image", "audio", "tts", "robotics", "embedding", "live", "computer-use"].contains(where: { name.contains($0) })
        }.map(\.name)
        let preferred = ["models/gemini-3.8-flash", "models/gemini-3.5-flash", "models/gemini-2.5-flash",
                         "models/gemini-flash-latest", "models/gemini-2.5-flash-lite"]
        guard let model = preferred.first(where: names.contains) ?? names.first(where: { $0.contains("flash") })
        else { throw TutorFailure.response }
        return model
    }

    func answer(prompt: String, key: String?, image: Data? = nil) async throws -> String {
        if let key {
            let model = try await verify(key)
            var parts: [[String: Any]] = [["text": prompt]]
            if let image {
                parts.append(["inline_data": ["mime_type": "image/jpeg", "data": image.base64EncodedString()]])
            }
            let payload: [String: Any] = ["contents": [["role": "user", "parts": parts]]]
            let data = try await request(model + ":generateContent", key: key, body: JSONSerialization.data(withJSONObject: payload))
            let output = try JSONDecoder().decode(Output.self, from: data)
            let text = output.candidates?.first?.content?.parts?.filter { $0.thought != true }
                .compactMap(\.text).joined(separator: "\n").trimmingCharacters(in: .whitespacesAndNewlines)
            guard let text, !text.isEmpty else { throw TutorFailure.response }
            return text
        }
        guard image == nil else { throw TutorFailure.disabled }
        #if canImport(FirebaseAILogic)
        guard Self.cloudConfigured else { throw TutorFailure.disabled }
        let ai = FirebaseAI.firebaseAI(backend: .googleAI(), useLimitedUseAppCheckTokens: true)
        let model = ai.generativeModel(modelName: "gemini-3.8-flash")
        let response = try await model.generateContent(prompt)
        guard let text = response.text, !text.isEmpty else { throw TutorFailure.response }
        return text
        #else
        throw TutorFailure.disabled
        #endif
    }
}
