const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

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

function validChannelPayload(uid, now = new Date(Date.now() - 5000)) {
  return {
    userId: uid,
    packageName: "com.example.targetapp",
    appLabel: "Target App",
    manifestUrl: "https://github.com/org/repo/releases/latest/download/delta.json",
    githubRepo: "org/repo",
    autoBackground: true,
    preferRootSilent: false,
    lastInstalledVersionCode: 100,
    latestVersionCode: 102,
    lastDeltaSavedBytes: 18450000,
    status: "AVAILABLE",
    createdAt: now,
    updatedAt: now,
  };
}

function validPatchLogPayload(uid, now = new Date(Date.now() - 5000)) {
  return {
    userId: uid,
    packageName: "com.example.targetapp",
    appLabel: "Target App",
    fromVersionCode: 100,
    toVersionCode: 102,
    deltaBytes: 1250000,
    fullApkBytes: 24500000,
    savedBytes: 23250000,
    installMode: "SESSION_STREAM",
    outcome: "SUCCESS",
    note: "Delta patch applied directly via PackageInstaller stream.",
    createdAt: now,
    updatedAt: now,
  };
}

test("Unauthenticated user: cannot read or write channels or patchLogs", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("channels").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("channels").doc("chan_1")
      .set(validChannelPayload(ALICE_UID))
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("patchLogs").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("patchLogs").doc("log_1")
      .set(validPatchLogPayload(ALICE_UID))
  );
});

test("Authenticated owner: valid Kotlin create, list, partial update, and delete succeed for channels", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const chanRef = aliceDb.collection("users").doc(ALICE_UID).collection("channels").doc("chan_1");

  await assertSucceeds(chanRef.set(validChannelPayload(ALICE_UID)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("channels").get());

  await assertSucceeds(
    chanRef.update({
      status: "UPDATED",
      lastInstalledVersionCode: 102,
      lastDeltaSavedBytes: 22100000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(chanRef.delete());
});

test("Authenticated owner: valid Kotlin create, list, partial update, and delete succeed for patchLogs", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const logRef = aliceDb.collection("users").doc(ALICE_UID).collection("patchLogs").doc("log_1");

  await assertSucceeds(logRef.set(validPatchLogPayload(ALICE_UID)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("patchLogs").get());

  await assertSucceeds(
    logRef.update({
      outcome: "SUCCESS",
      note: "Verified after install callback",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(logRef.delete());
});

test("Cross-user isolation: Bob cannot read, list, write, or delete Alice's channels or patchLogs", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).collection("channels").doc("chan_alice")
      .set(validChannelPayload(ALICE_UID));
    await db.collection("users").doc(ALICE_UID).collection("patchLogs").doc("log_alice")
      .set(validPatchLogPayload(ALICE_UID));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("channels").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("channels").doc("chan_alice").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("channels").doc("chan_alice")
      .update({ status: "ERROR", updatedAt: new Date(Date.now() - 1000) })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("channels").doc("chan_alice").delete());

  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("patchLogs").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("patchLogs").doc("log_alice").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("patchLogs").doc("log_alice").delete());
});

test("Security bounds: reject immutable edits, invalid enums, extra id key, and future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const chanRef = aliceDb.collection("users").doc(ALICE_UID).collection("channels").doc("chan_1");
  await assertSucceeds(chanRef.set(validChannelPayload(ALICE_UID)));

  // Reject mutating packageName or createdAt
  await assertFails(
    chanRef.update({
      packageName: "com.hijacked.app",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    chanRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid status enum
  await assertFails(
    chanRef.update({
      status: "UNKNOWN_STATE",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject extra @DocumentId 'id' field on create
  const withId = validChannelPayload(ALICE_UID);
  withId.id = "chan_2";
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("channels").doc("chan_2").set(withId)
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("channels").doc("chan_future")
      .set(validChannelPayload(ALICE_UID, new Date(Date.now() + 120000)))
  );
});
