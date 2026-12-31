"""Generate Apple resources and Xcode settings without editing the Android build."""
import json
import os
from pathlib import Path
import plistlib
import re
import shutil
import subprocess

os.chdir(Path(__file__).resolve().parent)
config = Path("iOS/GoogleService-Info.plist")
bundle, callback = "com.knowra.study", "knowra-preview"
if config.exists():
    with config.open("rb") as handle:
        settings = plistlib.load(handle)
    bundle = settings["BUNDLE_ID"]
    callback = settings["REVERSED_CLIENT_ID"]
    if not settings["CLIENT_ID"] or not all(re.fullmatch(r"[a-zA-Z0-9.-]+", v) for v in (bundle, callback)):
        raise ValueError("Invalid iOS Google configuration")
Path("Local.xcconfig").write_text(f"KNOWRA_BUNDLE = {bundle}\nGOOGLE_CALLBACK = {callback}\n")
assets = Path("iOS/Assets.xcassets")
def catalog(name, **data):
    folder = assets / name
    folder.mkdir(parents=True, exist_ok=True)
    data["info"] = {"author": "xcode", "version": 1}
    (folder / "Contents.json").write_text(json.dumps(data))
    return folder

catalog("")
icon = catalog("AppIcon.appiconset", images=[dict(filename="Mark.png", idiom="universal", platform="ios", size="1024x1024")])
shutil.copyfile("Mark.png", icon / "Mark.png")
catalog("LaunchWhite.colorset", colors=[{"idiom":"universal","color":{"color-space":"srgb",
    "components":dict.fromkeys(["red","green","blue","alpha"],"1.000")}}])
folder = catalog("LaunchMark.imageset", images=[dict(filename="Mark.png", idiom="universal", scale="3x")])
subprocess.run(["sips", "-Z", "552", "Mark.png", "--out", str(folder / "Mark.png")], check=True)
shutil.copytree("../app/src/main/res/font", "compose-resources/composeResources/knowra.assets/font", dirs_exist_ok=True)
subprocess.run(["xcodegen", "generate"], check=True)
