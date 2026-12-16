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

test("Unauthenticated user: cannot read or write any user subcollections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("memories").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("tasks").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("expenses").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("memories").doc("m1").set({
      userId: ALICE_UID,
      category: "Personal",
      content: "Unauthorized memory",
      createdAt: past,
    })
  );
});

test("Cross-user isolation: Bob cannot read, create, update, or delete Alice's data", async () => {
  const past = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).collection("tasks").doc("t1").set({
      userId: ALICE_UID,
      commandText: "Pay electricity bill",
      summary: "Pay electricity bill",
      status: "PENDING",
      resultDetail: "",
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("users").doc(ALICE_UID).collection("expenses").doc("e1").set({
      userId: ALICE_UID,
      merchant: "Swiggy",
      amount: 340,
      currency: "INR",
      category: "Food",
      note: "Lunch",
      createdAt: past,
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("tasks").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("tasks").doc("t1").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("tasks").doc("t1").update({
      status: "COMPLETED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("expenses").doc("e1").delete());
});

test("Authenticated owner: memories create, partial update, list query, and tamper rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("memories");

  await assertSucceeds(
    col.doc("mem_1").set({
      userId: ALICE_UID,
      category: "Music",
      content: "Favorite singer is Arijit Singh",
      createdAt: created,
    })
  );

  await assertSucceeds(col.orderBy("createdAt", "desc").get());

  await assertSucceeds(
    col.doc("mem_1").update({
      content: "Favorite singer is Arijit Singh and Shreya Ghoshal",
    })
  );

  // Reject future timestamp
  await assertFails(
    col.doc("mem_future").set({
      userId: ALICE_UID,
      category: "Music",
      content: "Tampered timestamp",
      createdAt: new Date(Date.now() + 60000),
    })
  );

  // Reject extra unexpected key (`id`)
  await assertFails(
    col.doc("mem_extra").set({
      id: "mem_extra",
      userId: ALICE_UID,
      category: "Music",
      content: "Unexpected id field",
      createdAt: created,
    })
  );
});

test("Authenticated owner: tasks status lifecycle and validation bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("tasks");

  await assertSucceeds(
    col.doc("task_1").set({
      userId: ALICE_UID,
      commandText: "Call Rahul",
      summary: "Calling Rahul",
      status: "PENDING",
      resultDetail: "Dialing...",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    col.doc("task_1").update({
      status: "COMPLETED",
      resultDetail: "Call connected to Rahul",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject invalid enum status
  await assertFails(
    col.doc("task_bad").set({
      userId: ALICE_UID,
      commandText: "Test",
      summary: "Test",
      status: "HACKED_STATUS",
      resultDetail: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    col.doc("task_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Authenticated owner: expenses, macros, and devicePings create/read/delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 4000);
  const userRef = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(
    userRef.collection("expenses").doc("exp_1").set({
      userId: ALICE_UID,
      merchant: "Zomato",
      amount: 249.5,
      currency: "INR",
      category: "Food",
      note: "UPI Payment",
      createdAt: created,
    })
  );

  // Negative amount must fail
  await assertFails(
    userRef.collection("expenses").doc("exp_bad").set({
      userId: ALICE_UID,
      merchant: "Test",
      amount: -50,
      currency: "INR",
      category: "Food",
      note: "",
      createdAt: created,
    })
  );

  await assertSucceeds(
    userRef.collection("macros").doc("mac_1").set({
      userId: ALICE_UID,
      name: "Driving Mode",
      description: "Maps + Bluetooth + Loud Volume",
      payloadJson: "[]",
      createdAt: created,
    })
  );

  await assertSucceeds(
    userRef.collection("devicePings").doc("ping_1").set({
      userId: ALICE_UID,
      deviceName: "Pixel Phone",
      message: "Sync test ping",
      createdAt: created,
    })
  );

  // devicePings are append-only (updates rejected)
  await assertFails(
    userRef.collection("devicePings").doc("ping_1").update({
      message: "Edited",
    })
  );

  await assertSucceeds(userRef.collection("devicePings").doc("ping_1").delete());
});
