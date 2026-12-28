"""Check the subset shared with Android without accessing live Firebase data."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

here = Path(__file__).resolve().parent
android = here.parent / "app/src/main"
swift = (here / "iOS/App.swift").read_text()
model = (here / "src/commonMain/kotlin/Study.kt").read_text()
xml = ET.parse(android / "res/values/firebase_applet_config.xml")
db = xml.find(".//string[@name='firestore_database_id']").text
assert f'Firestore.firestore(database: "{db}")' in swift
repo = (android / "java/com/example/data/remote/StudyCloudRepository.kt").read_text()
rules = (here.parent / "firestore.rules").read_text()
paths = re.findall(r'^    \w+\("(\w+)",', model, re.M)
assert len(paths) == 6
for name in paths + ["subjects"]:
    assert f'collection("{name}")' in repo
    assert f'match /{name}/' in rules
    assert f'"{name}"' in swift
payload = swift.split(".setData([",1)[1].split("])",1)[0]
fields = set(re.findall(r'"(\w+)":',payload))
allowed = rules.split("match /subjects/",1)[1].split("hasOnly([",1)[1].split("])",1)[0]
assert fields == set(re.findall(r"'(\w+)'",allowed))
quiz = swift.rsplit(".setData([",1)[1].split("])",1)[0]
quiz_fields = rules.split("match /quizResults/",1)[1].split("hasOnly([",1)[1].split("])",1)[0]
assert set(re.findall(r'"(\w+)":',quiz)) == set(re.findall(r"'(\w+)'",quiz_fields))
review = swift.split(".updateData([",1)[1].split("])",1)[0]
review_fields = rules.split("match /flashcards/",1)[1].split("affectedKeys().hasOnly([",1)[1].split("])",1)[0]
assert set(re.findall(r'"(\w+)":',review)) == set(re.findall(r"'(\w+)'",review_fields))
print("Database, seven collections, subject, review and quiz fields match Android.")
chat = swift.split("batch.setData([",1)[1].split("], forDocument",1)[0]
chat_fields = rules.split("match /chatMessages/",1)[1].split("hasOnly([",1)[1].split("])",1)[0]
assert set(re.findall(r'"(\w+)":',chat)) == set(re.findall(r"'(\w+)'",chat_fields))
print("Tutor message fields match Android.")
