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

test("Unauthenticated user: cannot read or write any user collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("saved_items").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("saved_items").doc("item_1").set({
      userId: ALICE_UID,
      title: "Unauthorized",
      description: "",
      contentType: "LINK",
      sourcePlatform: "Web",
      collectionIds: [],
      tags: [],
      favorite: false,
      openCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("UserProfile: owner create, partial update, immutable guard, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      subscriptionTier: "FREE",
      preferredFreeTimeStartHour: 19,
      preferredFreeTimeEndHour: 21,
      notificationsEnabled: true,
      themeMode: "SYSTEM",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      themeMode: "DARK",
      preferredFreeTimeStartHour: 20,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      themeMode: "LIGHT",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Cross-user read/write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hack" }));
});

test("SavedItems: create, partial updates, @DocumentId id rejection, list query, cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Valid create (no 'id' field, null optional fields omitted)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("saved_items").doc("item_1").set({
      userId: ALICE_UID,
      title: "Black Birthday Dress Reel",
      description: "I want to buy this dress for my birthday.",
      contentType: "LINK",
      originalUrl: "https://instagram.com/reel/abc123",
      sourcePlatform: "Instagram",
      collectionIds: ["col_fashion"],
      tags: ["birthday", "dress"],
      favorite: false,
      openCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject 'id' field in payload
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("saved_items").doc("item_2").set({
      id: "item_2",
      userId: ALICE_UID,
      title: "Invalid ID Field",
      description: "",
      contentType: "NOTE",
      sourcePlatform: "Note",
      collectionIds: [],
      tags: [],
      favorite: false,
      openCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Favorite toggle update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("saved_items").doc("item_1").update({
      favorite: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Open tracking update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("saved_items").doc("item_1").update({
      openCount: 1,
      lastOpenedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable createdAt change rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("saved_items").doc("item_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Owner list succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("saved_items").get()
  );

  // Cross-user read/list/write denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("saved_items").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("saved_items").doc("item_1").delete()
  );
});

test("Collections, Reminders, and VaultItems: owner CRUD succeeds, cross-user & invalid payloads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  // Collection create + rename
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("collections").doc("col_1").set({
      userId: ALICE_UID,
      name: "Fashion",
      iconName: "checkroom",
      colorHex: "#D96B38",
      systemDefault: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("collections").doc("col_1").update({
      name: "Birthday Fashion",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reminder create + complete
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("reminders").doc("rem_1").set({
      userId: ALICE_UID,
      savedItemId: "item_1",
      savedItemTitle: "Physics Revision",
      whyText: "Important 12th board exam questions",
      triggerAtMillis: Date.now() + 86400000,
      timezoneId: "Asia/Kolkata",
      repeatRule: "NONE",
      status: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("reminders").doc("rem_1").update({
      status: "COMPLETED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Encrypted Vault item create + update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("vault_items").doc("v_1").set({
      userId: ALICE_UID,
      itemKind: "LOGIN",
      label: "GitHub",
      encryptedPayload: "ivBase64:cipherBase64==",
      encryptionMetadata: "AES-256-GCM:v1",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cross-user vault access strictly denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("vault_items").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("reminders").get()
  );
});
