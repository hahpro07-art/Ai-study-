const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_student_1";
const BOB_UID = "bob_student_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function validSubjectPayload(uid, ts = new Date(Date.now() - 2000)) {
  return {
    userId: uid,
    title: "الفيزياء الطبية - Medical Physics",
    description: "محاضرات الفصل الأول",
    colorIndex: 1,
    iconKey: "science",
    fileCount: 2,
    totalPages: 48,
    progressPercent: 25,
    lastFileName: "lecture_1.pdf",
    lastPageRead: 5,
    knowledgeSummary: "مقدمة في الفيزياء الإشعاعية",
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated users are denied access to all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("subjects").get());
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("subjects")
      .doc("subj_1")
      .set(validSubjectPayload(ALICE_UID))
  );
  await assertFails(unauthDb.collection("subjects").get());
});

test("Owner can create, list, update progress/metadata, and delete a subject; cross-user denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("subjects")
      .doc("subj_1")
      .set(validSubjectPayload(ALICE_UID, created))
  );

  // List own subjects
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("subjects").get());

  // Cross-user read/list/update/delete must fail
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("subjects").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("subjects").doc("subj_1").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("subjects")
      .doc("subj_1")
      .update({ title: "Hijacked", updatedAt: new Date(Date.now() - 1000) })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("subjects").doc("subj_1").delete()
  );

  // Valid partial progress update
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("subjects")
      .doc("subj_1")
      .update({
        fileCount: 3,
        totalPages: 70,
        progressPercent: 55,
        lastFileName: "lecture_2.pdf",
        lastPageRead: 14,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Reject ghost field / @DocumentId id injection
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("subjects")
      .doc("subj_ghost")
      .set({
        ...validSubjectPayload(ALICE_UID, created),
        id: "subj_ghost",
      })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("subjects")
      .doc("subj_future")
      .set(validSubjectPayload(ALICE_UID, new Date(Date.now() + 60000)))
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("subjects")
      .doc("subj_1")
      .update({
        createdAt: new Date(Date.now() - 500),
        updatedAt: new Date(Date.now() - 500),
      })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("subjects").doc("subj_1").delete()
  );
});

test("Artifacts, flashcards, quizResults, chatMessages, and activities enforce schema & isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  // Artifact create + update
  const artRef = aliceDb.collection("users").doc(ALICE_UID).collection("artifacts").doc("art_1");
  await assertSucceeds(
    artRef.set({
      userId: ALICE_UID,
      subjectId: "subj_1",
      mode: "SUMMARY",
      title: "الملخص الذكي",
      content: "ملخص منظم للفصل الأول [lecture_1.pdf - صفحة 3]",
      scopeLabel: "All Files",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    artRef.update({
      content: "ملخص محدث",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("artifacts")
      .doc("art_3d")
      .set({
        userId: ALICE_UID,
        subjectId: "subj_1",
        mode: "EXPLAIN_3D",
        title: "شرح ثلاثي الأبعاد - جهد الفعل",
        content: "{\"sceneTitle\":\"Action Potential\"}",
        scopeLabel: "All Files",
        createdAt: ts,
        updatedAt: ts,
      })
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("artifacts")
      .doc("art_bad")
      .set({
        userId: ALICE_UID,
        subjectId: "subj_1",
        mode: "INVALID_MODE",
        title: "Bad",
        content: "x",
        scopeLabel: "All",
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Flashcard create + mastery update
  const cardRef = aliceDb.collection("users").doc(ALICE_UID).collection("flashcards").doc("card_1");
  await assertSucceeds(
    cardRef.set({
      userId: ALICE_UID,
      subjectId: "subj_1",
      front: "ما هي نظرية أوم؟",
      back: "V = I * R",
      citation: "lecture_1.pdf | p.4",
      mastered: false,
      reviewCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    cardRef.update({
      mastered: true,
      reviewCount: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Quiz result create (immutable)
  const quizRef = aliceDb.collection("users").doc(ALICE_UID).collection("quizResults").doc("q_1");
  await assertSucceeds(
    quizRef.set({
      userId: ALICE_UID,
      subjectId: "subj_1",
      quizTitle: "اختبار الفصل الأول",
      score: 8,
      totalQuestions: 10,
      percentage: 80,
      summaryNote: "أداء ممتاز",
      createdAt: ts,
    })
  );
  await assertFails(quizRef.update({ score: 10 }));

  // Chat message create (immutable) + query by subjectId
  const msgRef = aliceDb.collection("users").doc(ALICE_UID).collection("chatMessages").doc("m_1");
  await assertSucceeds(
    msgRef.set({
      userId: ALICE_UID,
      subjectId: "subj_1",
      senderRole: "TUTOR",
      content: "بناءً على ملف المحاضرة...",
      citations: ["lecture_1.pdf|4"],
      scopeFileName: "",
      createdAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("chatMessages")
      .where("subjectId", "==", "subj_1")
      .get()
  );

  // Activity create
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("activities")
      .doc("act_1")
      .set({
        userId: ALICE_UID,
        subjectId: "subj_1",
        subjectTitle: "الفيزياء الطبية",
        activityType: "QUIZ",
        detail: "أكمل اختباراً بنسبة 80%",
        createdAt: ts,
      })
  );

  // Cross-user isolation on subcollections
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("flashcards").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("chatMessages").get());
});
