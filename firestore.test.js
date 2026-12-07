const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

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

test("Unauthenticated users cannot read or write user profiles or backups", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner can create/update profile, manual project backup, and code files", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice Dev",
      createdAt: created,
      updatedAt: created,
    })
  );

  const backupRef = aliceDb.collection("users").doc(ALICE_UID).collection("projectBackups").doc("proj_1");
  await assertSucceeds(
    backupRef.set({
      userId: ALICE_UID,
      projectId: "proj_1",
      name: "Zenix Demo",
      packageName: "com.zenix.demo",
      versionName: "1.0.0",
      versionCode: 1,
      homepage: "index.html",
      sourceUrl: "",
      iconColorHex: "#1A6DFF",
      iconConfigJson: "{}",
      configJson: "{}",
      fileCount: 2,
      totalCodeBytes: 120,
      developerTag: "AJIT // ZENIX",
      createdAt: created,
      updatedAt: created,
    })
  );

  const fileRef = backupRef.collection("files").doc("f_index_html");
  await assertSucceeds(
    fileRef.set({
      userId: ALICE_UID,
      backupId: "proj_1",
      relativePath: "index.html",
      content: "<h1>Hello Zenix</h1>",
      sizeBytes: 20,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    backupRef.update({
      fileCount: 3,
      totalCodeBytes: 240,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Tampered future timestamp must fail
  await assertFails(
    backupRef.update({
      fileCount: 4,
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Changing immutable createdAt must fail
  await assertFails(
    backupRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(fileRef.delete());
  await assertSucceeds(backupRef.delete());
});

test("Cross-user access to backups and code files is denied", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(BOB_UID).collection("projectBackups").doc("bob_proj").set({
      userId: BOB_UID,
      projectId: "bob_proj",
      name: "Bob App",
      packageName: "com.bob.app",
      versionName: "1.0.0",
      versionCode: 1,
      homepage: "index.html",
      iconColorHex: "#1A6DFF",
      iconConfigJson: "{}",
      configJson: "{}",
      fileCount: 1,
      totalCodeBytes: 42,
      createdAt: created,
      updatedAt: created,
    });
    await db
      .collection("users").doc(BOB_UID)
      .collection("projectBackups").doc("bob_proj")
      .collection("files").doc("f_1")
      .set({
        userId: BOB_UID,
        backupId: "bob_proj",
        relativePath: "index.html",
        content: "<h1>Bob Secret Code</h1>",
        sizeBytes: 24,
        createdAt: created,
        updatedAt: created,
      });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("projectBackups").doc("bob_proj").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("projectBackups").doc("bob_proj").collection("files").doc("f_1").get()
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("projectBackups").doc("bob_proj").delete()
  );
});
