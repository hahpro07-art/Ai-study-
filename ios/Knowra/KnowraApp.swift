import SwiftUI
#if canImport(FirebaseAILogic)
import FirebaseCore
import FirebaseAppCheck
import FirebaseAILogic

final class DeviceVerification: NSObject, AppCheckProviderFactory {
    func createProvider(with app: FirebaseApp) -> AppCheckProvider? {
        AppAttestProvider(app: app)
    }
}

#endif

@main
struct KnowraApp: App {
    init() {
        #if canImport(FirebaseAILogic)
        if Bundle.main.url(forResource: "GoogleService-Info", withExtension: "plist") != nil {
            AppCheck.setAppCheckProviderFactory(DeviceVerification())
            FirebaseApp.configure()
        }
        #endif
    }
    var body: some Scene {
        WindowGroup {
            LibraryView().environment(\.layoutDirection, .rightToLeft)
                .tint(Color(red: 0.09, green: 0.53, blue: 0.50))
        }
    }
}
