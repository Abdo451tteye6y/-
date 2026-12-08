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

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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

test("Unauthenticated user is denied on all user subcollections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("folders").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("lectures").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("pdfs").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("studySessions").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("newsSources").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("newsArticles").get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("folders").doc("f1").set({
      userId: ALICE_UID,
      name: "هندسة البرمجيات",
      colorHex: "#0D9488",
      iconName: "folder",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Owner can CRUD folders, lectures, pdfs, studySessions, newsSources, newsArticles, and preferences", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  // Folder create & partial update
  await assertSucceeds(
    db.collection("users").doc(ALICE_UID).collection("folders").doc("folder_1").set({
      userId: ALICE_UID,
      name: "الفيزياء الحيوية",
      colorHex: "#0D9488",
      iconName: "science",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    db.collection("users").doc(ALICE_UID).collection("folders").doc("folder_1").update({
      name: "الفيزياء الطبية",
      updatedAt: updated,
    })
  );
  await assertSucceeds(db.collection("users").doc(ALICE_UID).collection("folders").get());

  // Lecture create & partial update
  await assertSucceeds(
    db.collection("users").doc(ALICE_UID).collection("lectures").doc("lec_1").set({
      userId: ALICE_UID,
      folderId: "folder_1",
      title: "المحاضرة الأولى: الديناميكا الحرارية",
      courseName: "فيزياء 101",
      transcript: "نص تفريغ المحاضرة التجريبي...",
      summary: "ملخص شامل للمحاضرة...",
      keyPoints: ["القانون الأول", "الانتروبيا"],
      sourceType: "RECORDING",
      durationSeconds: 320,
      encrypted: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    db.collection("users").doc(ALICE_UID).collection("lectures").doc("lec_1").update({
      summary: "ملخص محدث للمحاضرة",
      linkedPdfId: "pdf_1",
      linkedPdfTitle: "منهج الفيزياء الكامل",
      extraCurricularNotes: ["تلميح اختبار: مثال البندول المزدوج"],
      masteryPercent: 75,
      updatedAt: updated,
    })
  );

  // Curriculum PDF create & update
  await assertSucceeds(
    db.collection("users").doc(ALICE_UID).collection("pdfs").doc("pdf_1").set({
      userId: ALICE_UID,
      folderId: "folder_1",
      title: "منهج الفيزياء الكامل",
      fileName: "physics_curriculum.pdf",
      summary: "يغطي المنهج 8 فصول أساسية.",
      pageCount: 120,
      sizeBytes: 2400000,
      localCacheKey: "pdf_1.pdf",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    db.collection("users").doc(ALICE_UID).collection("pdfs").doc("pdf_1").update({
      masteryPercent: 85,
      updatedAt: updated,
    })
  );

  // StudySession create & toggle completed
  await assertSucceeds(
    db.collection("users").doc(ALICE_UID).collection("studySessions").doc("sess_1").set({
      userId: ALICE_UID,
      title: "مراجعة الفصل الأول",
      courseName: "فيزياء 101",
      dayOfWeek: 1,
      startTime: "18:00",
      endTime: "19:30",
      sessionType: "STUDY",
      reminderEnabled: true,
      completed: false,
      notes: "حل التمارين",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    db.collection("users").doc(ALICE_UID).collection("studySessions").doc("sess_1").update({
      completed: true,
      updatedAt: updated,
    })
  );

  // NewsSource & NewsArticle
  await assertSucceeds(
    db.collection("users").doc(ALICE_UID).collection("newsSources").doc("src_1").set({
      userId: ALICE_UID,
      institutionName: "جامعة الملك سعود",
      feedUrl: "https://news.ksu.edu.sa/feed",
      alertKeywords: ["اختبارات", "تسجيل"],
      alertsEnabled: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    db.collection("users").doc(ALICE_UID).collection("newsArticles").doc("art_1").set({
      userId: ALICE_UID,
      sourceId: "src_1",
      institutionName: "جامعة الملك سعود",
      title: "إعلان جدول الاختبارات النهائية",
      summary: "تم نشر جدول الاختبارات للفصل الحالي.",
      articleUrl: "https://news.ksu.edu.sa/exams",
      publishedLabel: "اليوم",
      important: true,
      bookmarked: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Preferences
  await assertSucceeds(
    db.collection("users").doc(ALICE_UID).collection("preferences").doc("settings").set({
      userId: ALICE_UID,
      nightReadingMode: true,
      readingFontScale: 1.15,
      e2eeEnabled: false,
      e2eeSalt: "",
      e2eeVerifier: "",
      updatedAt: updated,
    })
  );
});

test("Cross-user access and invalid/shadow writes are denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const now = new Date(Date.now() - 5000);
    await ctx.firestore().collection("users").doc(BOB_UID).collection("lectures").doc("bob_lec").set({
      userId: BOB_UID,
      folderId: "",
      title: "محاضرة خاصة",
      courseName: "كيمياء",
      transcript: "سري",
      summary: "ملخص",
      keyPoints: [],
      sourceType: "TEXT_NOTE",
      durationSeconds: 0,
      encrypted: false,
      createdAt: now,
      updatedAt: now,
    });
  });

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(alice.collection("users").doc(BOB_UID).collection("lectures").get());
  await assertFails(alice.collection("users").doc(BOB_UID).collection("lectures").doc("bob_lec").get());
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("folders").doc("bad_folder").set({
      id: "bad_folder", // @DocumentId must not be written
      userId: ALICE_UID,
      name: "مجلد",
      colorHex: "#0D9488",
      iconName: "folder",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("lectures").doc("bad_lec").set({
      userId: ALICE_UID,
      folderId: "",
      title: "اختبار",
      courseName: "",
      transcript: "",
      summary: "",
      keyPoints: [],
      sourceType: "INVALID_TYPE",
      durationSeconds: 0,
      encrypted: false,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
