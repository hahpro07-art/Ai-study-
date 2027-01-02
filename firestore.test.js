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

test("Document Intelligence collections (knowledgeMaps, knowledgeTopics, documentCoverage, topicExplanations) enforce schema, ownership & immutability", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 8000);
  const tsUpdate = new Date(Date.now() - 1000);

  // 1. knowledgeMaps create + partial checkpoint update + ghost field denial + cross-user denial
  const mapRef = aliceDb.collection("users").doc(ALICE_UID).collection("knowledgeMaps").doc("km_doc_1");
  await assertSucceeds(
    mapRef.set({
      userId: ALICE_UID,
      subjectId: "subj_1",
      documentId: "doc_1",
      documentName: "Medical_Biochemistry.pdf",
      materialHash: "abc123hash",
      status: "IN_PROGRESS",
      totalBatches: 18,
      completedBatches: 4,
      lastCompletedBatchIndex: 3,
      lastError: "",
      overview: "",
      totalTopics: 14,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    mapRef.update({
      status: "COMPLETED",
      completedBatches: 18,
      lastCompletedBatchIndex: 17,
      overview: "Complete biochemistry curriculum map.",
      totalTopics: 62,
      updatedAt: tsUpdate,
    })
  );
  await assertFails(
    mapRef.update({
      createdAt: tsUpdate,
      updatedAt: tsUpdate,
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("knowledgeMaps").doc("km_doc_1").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("knowledgeMaps").get()
  );

  // 2. knowledgeTopics create + update + invalid nodeType rejection
  const topicRef = aliceDb.collection("users").doc(ALICE_UID).collection("knowledgeTopics").doc("kt_glycolysis");
  await assertSucceeds(
    topicRef.set({
      userId: ALICE_UID,
      mapId: "km_doc_1",
      subjectId: "subj_1",
      documentId: "doc_1",
      parentTopicId: "kt_metabolism",
      level: 1,
      orderIndex: 3,
      title: "Glycolysis",
      normalizedTitle: "glycolysis",
      summary: "Cytosolic 10-step pathway converting glucose into 2 pyruvate molecules.",
      nodeType: "PROCESS",
      pageNumbers: [12, 18, 24, 35, 67],
      blockIds: ["doc_1_block_012_001", "doc_1_block_018_003"],
      definitions: ["Glycolysis is the metabolic pathway that converts glucose into pyruvate."],
      terminology: ["Hexokinase", "PFK-1", "Pyruvate kinase"],
      mechanisms: ["Investment phase (2 ATP)", "Payoff phase (4 ATP, 2 NADH)"],
      equations: ["Glucose + 2 NAD+ + 2 ADP + 2 Pi -> 2 Pyruvate + 2 NADH + 2 ATP"],
      tables: ["Table 4.1: Regulatory enzymes of glycolysis"],
      figures: ["Fig 4.2: Energy investment and payoff stages"],
      examples: ["Anaerobic glycolysis in RBCs"],
      comparisons: ["Aerobic vs anaerobic fate of pyruvate"],
      clinicalApps: ["Pyruvate kinase deficiency hemolytic anemia"],
      relatedTopicIds: ["kt_tca_cycle"],
      crossReferences: ["TCA Cycle: Pyruvate enters mitochondria under aerobic conditions"],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("knowledgeTopics").where("subjectId", "==", "subj_1").get()
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("knowledgeTopics").doc("kt_bad").set({
      userId: ALICE_UID,
      mapId: "km_doc_1",
      subjectId: "subj_1",
      documentId: "doc_1",
      parentTopicId: "",
      level: 0,
      orderIndex: 0,
      title: "Invalid",
      normalizedTitle: "invalid",
      summary: "",
      nodeType: "NOT_A_VALID_TYPE",
      pageNumbers: [],
      blockIds: [],
      definitions: [],
      terminology: [],
      mechanisms: [],
      equations: [],
      tables: [],
      figures: [],
      examples: [],
      comparisons: [],
      clinicalApps: [],
      relatedTopicIds: [],
      crossReferences: [],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 3. documentCoverage create + update + cross-user denial
  const covRef = aliceDb.collection("users").doc(ALICE_UID).collection("documentCoverage").doc("cov_doc_1");
  await assertSucceeds(
    covRef.set({
      userId: ALICE_UID,
      subjectId: "subj_1",
      documentId: "doc_1",
      documentName: "Medical_Biochemistry.pdf",
      totalPages: 180,
      extractedPages: 176,
      ocrPendingPages: 4,
      ocrCompletedPages: 2,
      failedPages: 0,
      totalBlocks: 840,
      analyzedBlocks: 820,
      indexedBlocks: 820,
      unprocessedBlocks: 20,
      failedBlocks: 0,
      tablesProcessed: 24,
      figuresProcessed: 38,
      equationsProcessed: 42,
      fullyComplete: false,
      incompleteReasons: ["Pages requiring Vision OCR (4): 45, 46, 91, 132"],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    covRef.update({
      extractedPages: 180,
      ocrPendingPages: 0,
      ocrCompletedPages: 6,
      indexedBlocks: 840,
      unprocessedBlocks: 0,
      fullyComplete: true,
      incompleteReasons: [],
      updatedAt: tsUpdate,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("documentCoverage").get());

  // 4. topicExplanations create + update + invalid workflowType rejection
  const expRef = aliceDb.collection("users").doc(ALICE_UID).collection("topicExplanations").doc("exp_topic_glycolysis");
  await assertSucceeds(
    expRef.set({
      userId: ALICE_UID,
      subjectId: "subj_1",
      documentId: "doc_1",
      workflowType: "TOPIC",
      topicId: "kt_glycolysis",
      topicQuery: "Explain Glycolysis in extreme detail",
      pageNumber: 0,
      materialHash: "abc123hash",
      languageCode: "en",
      title: "Glycolysis",
      fullMarkdown: "## Part 1: Foundations\nGlycolysis converts glucose to pyruvate [Medical_Biochemistry.pdf - p. 12].",
      sourcePageNumbers: [12, 18, 24, 35, 67],
      retrievedBlockIds: ["doc_1_block_012_001", "doc_1_block_018_003"],
      coveredBlockIds: ["doc_1_block_012_001", "doc_1_block_018_003"],
      uncoveredReasons: [],
      coveragePercent: 100,
      modelUsed: "gemini-3.8-flash",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    expRef.update({
      fullMarkdown: "## Updated Comprehensive Glycolysis Lecture...",
      coveragePercent: 100,
      versionNumber: 2,
      totalVersions: 2,
      providerUsed: "GEMINI",
      regenerationReason: "Added exam formulas",
      updatedAt: tsUpdate,
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("topicExplanations").doc("exp_topic_glycolysis").get()
  );

  // 5. DOCUMENT_SUMMARY workflowType create + update + invalid workflowType/versionNumber rejection
  const summaryRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("topicExplanations")
    .doc("doc_summary_doc_1");
  await assertSucceeds(
    summaryRef.set({
      userId: ALICE_UID,
      subjectId: "subj_1",
      documentId: "doc_1",
      workflowType: "DOCUMENT_SUMMARY",
      topicId: "__doc_summary_doc_1",
      topicQuery: "ملخص الملف",
      pageNumber: 0,
      materialHash: "sumhash123",
      languageCode: "ar",
      title: "ملخص الملف",
      fullMarkdown: "## ملخص الملف\nأهم الأفكار العلمية [صفحة 1]",
      sourcePageNumbers: [1, 2, 3],
      retrievedBlockIds: ["doc_1_block_001_001"],
      coveredBlockIds: ["doc_1_block_001_001"],
      uncoveredReasons: [],
      coveragePercent: 100,
      modelUsed: "gemini-3.8-flash",
      versionNumber: 1,
      totalVersions: 1,
      providerUsed: "GEMINI",
      regenerationReason: "",
      sectionsJson: "[]",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    summaryRef.update({
      fullMarkdown: "## ملخص الملف (محدث)\nأهم المفاهيم [صفحة 1، 4]",
      versionNumber: 2,
      totalVersions: 2,
      updatedAt: tsUpdate,
    })
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("topicExplanations")
      .doc("exp_invalid_workflow")
      .set({
        userId: ALICE_UID,
        subjectId: "subj_1",
        documentId: "doc_1",
        workflowType: "UNKNOWN_TYPE",
        topicId: "t1",
        topicQuery: "q",
        pageNumber: 0,
        materialHash: "h1",
        languageCode: "en",
        title: "Bad",
        fullMarkdown: "Body",
        sourcePageNumbers: [],
        retrievedBlockIds: [],
        coveredBlockIds: [],
        uncoveredReasons: [],
        coveragePercent: 50,
        modelUsed: "gemini",
        createdAt: ts,
        updatedAt: ts,
      })
  );
  await assertFails(
    summaryRef.update({
      versionNumber: 0,
      updatedAt: tsUpdate,
    })
  );
});


test("preview usage is owner-only, increment-only and cannot confer paid access", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const path = "previewUsage/" + ALICE_UID + "/days/20261227";
  await assertSucceeds(alice.doc(path).set({used: 1}));
  await assertFails(alice.doc(path).set({used: 2, day: "20261228"}));
  await assertSucceeds(alice.doc(path).set({used: 2, day: "20261227"}));
  await assertFails(alice.doc(path).set({used: 0}));
  await assertFails(alice.doc(path).set({used: 3, plan: "pro"}));
  await assertFails(alice.doc(path).delete());
  await assertFails(bob.doc(path).get());
  await assertFails(bob.doc(path).set({used: 3}));
  await assertFails(alice.doc("planAccounts/" + ALICE_UID).set({plan: "pro"}));
  await assertFails(alice.doc("planConfig/preview").set({dailyRequests: 1000}));
});


test('Only the backend can access study balances and receipts', async () => {
  for (const uid of [ALICE_UID, BOB_UID]) {
    const db = testEnv.authenticatedContext(uid).firestore();
    for (const path of [`studyMeters/${ALICE_UID}`, `studyMeters/${ALICE_UID}/operations/test`]) {
      await assertFails(db.doc(path).get());
      await assertFails(db.doc(path).set({spent:0}));
    }
  }
});

test("clients cannot access backup keys, settlement records or mutate plans", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID).firestore();
  for (const path of ['backupKeys','studyMeters']) {
    const ref = db.collection(path).doc(ALICE_UID);
    await assertFails(ref.get());
    await assertFails(ref.set({key:'test'}));
  }
  await assertFails(db.collection('planAccounts').doc(ALICE_UID).set({plan:'pro'}));
});
