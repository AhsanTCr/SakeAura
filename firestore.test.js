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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write any user sync path", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("bookmarks").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("offlineSites").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("preferences").doc("default").get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("bookmarks").doc("bm_1").set({
      userId: ALICE_UID,
      title: "Wikipedia",
      url: "https://www.wikipedia.org/",
      speedDial: true,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner can create, list, update, and delete bookmarks matching Kotlin payload", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const bmRef = aliceDb.collection("users").doc(ALICE_UID).collection("bookmarks").doc("bm_wiki_01");

  await assertSucceeds(
    bmRef.set({
      userId: ALICE_UID,
      title: "Wikipedia",
      url: "https://www.wikipedia.org/",
      speedDial: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("bookmarks").get());
  await assertSucceeds(
    bmRef.update({
      title: "Wikipedia Home",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable createdAt modification and unexpected @DocumentId 'id' field
  await assertFails(
    bmRef.update({
      createdAt: new Date(Date.now() - 200),
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("bookmarks").doc("bm_bad_id").set({
      id: "bm_bad_id",
      userId: ALICE_UID,
      title: "Bad",
      url: "https://example.com/",
      speedDial: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("bookmarks").doc("bm_future").set({
      userId: ALICE_UID,
      title: "Future",
      url: "https://example.com/",
      speedDial: true,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
  await assertSucceeds(bmRef.delete());
});

test("Cross-user access is strictly denied across bookmarks, offlineSites, and preferences", async () => {
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 4000);

  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("preferences").doc("default").set({
      userId: BOB_UID,
      searchEngine: "GOOGLE",
      desktopDefault: false,
      autoUpdates: true,
      autoCache: true,
      fullBundle: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("preferences").doc("default").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("bookmarks").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("offlineSites").doc("site_1").set({
      userId: ALICE_UID,
      normalizedUrl: "https://example.com/",
      host: "example.com",
      title: "Example",
      visitCount: 2,
      pinnedOffline: true,
      lastSyncedAtMs: Date.now() - 1000,
      sizeBytes: 24576,
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Owner can sync offlineSites and preferences with strict schema validation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 3000);

  const siteRef = aliceDb.collection("users").doc(ALICE_UID).collection("offlineSites").doc("site_mdn");
  await assertSucceeds(
    siteRef.set({
      userId: ALICE_UID,
      normalizedUrl: "https://developer.mozilla.org/",
      host: "developer.mozilla.org",
      title: "MDN Web Docs",
      visitCount: 3,
      pinnedOffline: true,
      lastSyncedAtMs: Date.now() - 1000,
      sizeBytes: 420100,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    siteRef.update({
      visitCount: 4,
      sizeBytes: 450000,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  const prefRef = aliceDb.collection("users").doc(ALICE_UID).collection("preferences").doc("default");
  await assertFails(
    prefRef.set({
      userId: ALICE_UID,
      searchEngine: "INVALID_ENGINE",
      desktopDefault: false,
      autoUpdates: true,
      autoCache: true,
      fullBundle: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    prefRef.set({
      userId: ALICE_UID,
      searchEngine: "DUCKDUCKGO",
      desktopDefault: true,
      autoUpdates: true,
      autoCache: true,
      fullBundle: true,
      createdAt: created,
      updatedAt: created,
    })
  );
});
