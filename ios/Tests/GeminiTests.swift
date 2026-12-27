import XCTest
@testable import Knowra

final class GeminiTests: XCTestCase {
    func testPersonalKeyRouteDoesNotNeedFirebase() async throws {
        let testValue = "not-a-real-credential"
        let client = GeminiAccess { request in
            let url = try XCTUnwrap(request.url)
            XCTAssertEqual(url.host, "generativelanguage.googleapis.com")
            XCTAssertFalse(url.absoluteString.contains(testValue))
            XCTAssertEqual(request.value(forHTTPHeaderField: "x-goog-api-key"), testValue)
            if request.httpMethod == "GET" {
                return (Data(#"{"models":[{"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent"]}]}"#.utf8), 200)
            }
            XCTAssertEqual(url.path, "/v1beta/models/gemini-2.5-flash:generateContent")
            let body = try XCTUnwrap(request.httpBody)
            XCTAssertFalse(String(decoding: body, as: UTF8.self).contains(testValue))
            return (Data(#"{"candidates":[{"content":{"parts":[{"thought":true,"text":"hidden"},{"text":"chapter explanation"}]}}]}"#.utf8), 200)
        }
        let reply = try await client.answer(prompt: "Explain", key: testValue)
        XCTAssertEqual(reply, "chapter explanation")
    }

    func testInvalidKeyNeverSent() {
        XCTAssertThrowsError(try GeminiAccess.validate("  "))
        XCTAssertThrowsError(try GeminiAccess.validate("0123456789\nanother"))
        XCTAssertThrowsError(try GeminiAccess.validate("first-key,second-key"))
    }

    func testDeniedKeyDoesNotFallBackToCloud() async {
        let client = GeminiAccess { _ in (Data(), 403) }
        do {
            _ = try await client.answer(prompt: "test", key: "not-a-real-credential")
            XCTFail("Expected a rejection")
        } catch TutorFailure.denied { } catch { XCTFail("Unexpected error") }
    }
}
