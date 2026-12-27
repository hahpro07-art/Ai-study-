# KNOWRA for iPhone and iPad

The personal edition targets iOS/iPadOS 17 or later. It needs no Firebase file or API key to start.

1. Download and unzip the Knowra-iPad-Xcode artifact from the successful KNOWRA iOS run.
   Open Knowra.xcodeproj on a Mac running Xcode 26 or later.
   If working from Git instead, first run "brew install xcodegen" and "xcodegen generate" in ios/.
2. In Xcode > Settings > Accounts, add your Apple Account. Select the blue Knowra project,
   then the Knowra target, Signing & Capabilities, automatic signing, and your Personal Team.
   Choose your own unique Bundle Identifier. Keep the same ID and team on subsequent installs.
3. Connect and trust your iPad, pair in Xcode, and select it as the run destination.
   Enable Developer Mode on the iPad under Settings > Privacy & Security when prompted,
   restart it and confirm. Press Run. Free provisioning requires rebuilding every seven days.
4. Tap the gear on the library screen, paste a personal Gemini API key in the secure field
   and choose تحقّق وحفظ. Open a text PDF, select a page, and tap the graduation cap.
   Questions and up to 24,000 characters of that page go directly to Google on your quota.
   The key stays in device-only Keychain. Remove it from settings before giving away your device.
   Never commit credentials or paste them into chat.

The simulator zip is for Xcode's Simulator only. It cannot be installed on an iPad.
TestFlight requires Apple Developer Program enrollment, a registered identifier, correct signing,
and an archive uploaded to App Store Connect by the account owner.

## Optional Firebase edition

Register the Apple app with the same Firebase project, download its GoogleService-Info.plist
into ios/Knowra/ (ignored by Git), and run "xcodegen generate --spec firebase.yml".
Enable Firebase AI Logic with the Google AI backend, add App Attest for this bundle in the
Apple developer account and Firebase, and confirm model access. Use a physical device for attestation.
A personal key takes precedence. Deleting it returns to Firebase only in a configured build.

## Scope

Imported files are independent local copies. Choose the hand for navigation and the pen or
highlighter to draw. Save before sharing a PDF. Office files open in Quick Look for viewing only.
Account sync, Drive restore, OCR for scanned pages, knowledge maps, quizzes and the complete
Android pen tool set are not yet ported.

### iPad only
Run `python3 package-playground.py` to package the same Swift files for Swift Playground.
Unzip KNOWRA-iPad.zip in Files, open KNOWRA.swiftpm with Swift Playground, then tap Run.
Use the gear to verify your own Gemini key. When Keychain access is unavailable in the preview host, a notice explains that the key lasts only for this run.
Do not put a key in source. The native Xcode target uses the device Keychain.

### Internal TestFlight from iPad
Open KNOWRA.swiftpm with Swift Playground 4.7 or newer (iOS 26 SDK). In App Settings choose
Custom and import the included Knowra.png as the app icon. Sign in with the enrolled developer
account, choose the team, a unique bundle identifier, Education, version 0.3.0 and build 3.
Keep the same identifier for updates and increment the build number. Upload to App Store Connect.
After processing, resolve any compliance prompts accurately, create an internal TestFlight group,
add this build and invite your own team account. Accept in TestFlight on the iPad.
The project does not contain Apple credentials. ZIP files and unsigned IPAs are not TestFlight builds.

Backups are folders containing the library, document copies and study preferences including tutor
memory. Store them privately. Save a copy outside the app before switching from a preview to TestFlight.
