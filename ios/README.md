# KNOWRA for iPhone and iPad

This Arabic SwiftUI client targets iOS 17+. Open the project with Xcode 26 or later.
From this directory, install XcodeGen with Homebrew and run:

    brew install xcodegen
    xcodegen generate
    open Knowra.xcodeproj

Choose the Knowra scheme and a simulator. The local library does not require an account.
Imported documents are copied into the app sandbox. The pencil and highlighter annotate
the imported PDF, never the source in Files. Choose the hand for navigation, or use two
fingers with the pen. Save before sharing. Office files open in Quick Look for viewing only.

For a physical device, register the bundle identifier in your Apple developer team.
The suggested identifier is com.aistudio.studycompanion.kxmvrt.ios. Enable App Attest
and select the signing team in Xcode. For a distribution build, use Product > Archive
and distribute through App Store Connect / TestFlight with the correct provisioning profile.

For cloud teaching, register the Apple app with the same Firebase project, download its
GoogleService-Info.plist into ios/Knowra/ (ignored by Git), then regenerate the Xcode project.
Enable Firebase AI Logic with the Google AI backend, register App Attest for the Apple app,
and verify the selected model is available. Use a physical device to check attestation.
The simulator build does not contain credentials. No debug verification bypass is shipped.

This is an initial client. Android account sync, Drive restore, full-document OCR and
knowledge maps, exams, and the complete Android pen tool set are not yet ported.
