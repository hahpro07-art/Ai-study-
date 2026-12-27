"""Create a dependency-free Swift Playground app from the iOS target."""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
import sys

root = Path(__file__).resolve().parent
out = Path(sys.argv[1] if len(sys.argv) > 1 else "KNOWRA-iPad.zip")
manifest = """// swift-tools-version: 5.9
import PackageDescription
import AppleProductTypes

let package = Package(
    name: "KNOWRA",
    platforms: [.iOS("17.0")],
    products: [
        .iOSApplication(
            name: "KNOWRA",
            targets: ["AppModule"],
            bundleIdentifier: "com.aistudio.studycompanion.kxmvrt.ios",
            displayVersion: "0.4.0",
            bundleVersion: "4",
            appIcon: .placeholder(icon: .pencil),
            accentColor: .presetColor(.blue),
            supportedDeviceFamilies: [.pad, .phone],
            supportedInterfaceOrientations: [
                .portrait, .landscapeRight, .landscapeLeft,
                .portraitUpsideDown(.when(deviceFamilies: [.pad]))
            ]
        )
    ],
    targets: [
        .executableTarget(name: "AppModule", path: ".", swiftSettings: [.define("KNOWRA_PLAYGROUND")])
    ]
)
"""
files = {"Package.swift": manifest.encode()}
for path in sorted((root / "Knowra").glob("*.swift")):
    files[path.name] = path.read_bytes()
assert sum(data.count(b"@main") for data in files.values()) == 1
prefix = "KNOWRA.swiftpm/"
with ZipFile(out, "w", ZIP_DEFLATED) as archive:
    archive.write(root / "Knowra/Assets.xcassets/AppIcon.appiconset/Knowra.png", "Knowra.png")
    archive.writestr(prefix, b"")
    for name, data in files.items():
        archive.writestr(prefix + name, data)
with ZipFile(out) as archive:
    assert archive.testzip() is None
    for name, data in files.items():
        assert archive.read(prefix + name) == data
