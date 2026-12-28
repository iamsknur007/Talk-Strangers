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
const CHARLIE_UID = "charlie_789";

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

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("matchmaking").where("status", "==", "WAITING").get());
  await assertFails(
    unauthDb.collection("matchmaking").doc("t1").set({
      ownerId: ALICE_UID,
      ticketCode: "TS1234",
      region: "BANGLADESH",
      language: "BOTH",
      topic: "ANY",
      status: "WAITING",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(unauthDb.collection("rooms").doc("room_1").get());
  await assertFails(unauthDb.collection("reports").doc("rep_1").get());
});

test("UserProfile: owner can create/update/read own profile; cross-user denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      region: "BANGLADESH",
      language: "BOTH",
      themeMode: "DARK",
      wallpaperId: "OBSIDIAN",
      totalChats: 0,
      blockedUids: [],
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      themeMode: "LIGHT",
      totalChats: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject cross-user read/update
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ themeMode: "LIGHT" }));
  // Reject list on /users
  await assertFails(aliceDb.collection("users").get());
  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Reject shadow field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Matchmaking: owner creates WAITING ticket, peer claims MATCHED, terminal state locked", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("matchmaking").doc("ticket_alice").set({
      ownerId: ALICE_UID,
      ticketCode: "TS4821",
      region: "BANGLADESH",
      language: "BANGLA",
      topic: "NIGHT_OWL",
      status: "WAITING",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject unfiltered list query
  await assertFails(bobDb.collection("matchmaking").get());

  // Matches Kotlin query: whereEqualTo("status", "WAITING")
  await assertSucceeds(
    bobDb.collection("matchmaking").where("status", "==", "WAITING").get()
  );

  // Owner cannot self-match via peer action
  await assertFails(
    aliceDb.collection("matchmaking").doc("ticket_alice").update({
      status: "MATCHED",
      roomId: "room_1",
      matchedWith: BOB_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob claims Alice's waiting ticket
  await assertSucceeds(
    bobDb.collection("matchmaking").doc("ticket_alice").update({
      status: "MATCHED",
      roomId: "room_ab_1",
      matchedWith: BOB_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal state lock: Charlie cannot hijack matched ticket
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  await assertFails(
    charlieDb.collection("matchmaking").doc("ticket_alice").update({
      status: "MATCHED",
      roomId: "room_evil",
      matchedWith: CHARLIE_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Future timestamp rejected
  await assertFails(
    bobDb.collection("matchmaking").doc("ticket_future").set({
      ownerId: BOB_UID,
      ticketCode: "TS9999",
      region: "GLOBAL",
      language: "ENGLISH",
      topic: "ANY",
      status: "WAITING",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Rooms & Messages: only participants can read, chat, play games, end, and wipe", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    bobDb.collection("rooms").doc("room_ab_1").set({
      participantUids: [ALICE_UID, BOB_UID],
      status: "ACTIVE",
      region: "BANGLADESH",
      language: "BOTH",
      topic: "CHAI_TALK",
      reconnectCode: "K7M9P2",
      activeGame: "NONE",
      gamePromptIndex: 0,
      messageCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Charlie cannot read room or query unfiltered rooms
  await assertFails(charlieDb.collection("rooms").doc("room_ab_1").get());
  await assertFails(charlieDb.collection("rooms").get());

  // Participant can query own rooms via array-contains
  await assertSucceeds(
    aliceDb.collection("rooms").where("participantUids", "array-contains", ALICE_UID).get()
  );

  // Send message as Alice
  await assertSucceeds(
    aliceDb.collection("rooms").doc("room_ab_1").collection("messages").doc("msg_1").set({
      senderId: ALICE_UID,
      participantUids: [ALICE_UID, BOB_UID],
      text: "Assalamu Alaikum! What keeps you awake tonight?",
      kind: "TEXT",
      createdAt: new Date(Date.now() - 2000),
    })
  );

  // Query messages aligned with Kotlin repo
  await assertSucceeds(
    bobDb
      .collection("rooms")
      .doc("room_ab_1")
      .collection("messages")
      .where("participantUids", "array-contains", BOB_UID)
      .get()
  );

  // Charlie cannot spoof message or read messages
  await assertFails(
    charlieDb.collection("rooms").doc("room_ab_1").collection("messages").doc("msg_2").set({
      senderId: CHARLIE_UID,
      participantUids: [ALICE_UID, BOB_UID],
      text: "Intruder!",
      kind: "TEXT",
      createdAt: new Date(Date.now() - 1000),
    })
  );

  // Messages are immutable
  await assertFails(
    aliceDb.collection("rooms").doc("room_ab_1").collection("messages").doc("msg_1").update({
      text: "Edited",
    })
  );

  // Switch mini-game
  await assertSucceeds(
    bobDb.collection("rooms").doc("room_ab_1").update({
      activeGame: "WOULD_YOU_RATHER",
      gamePromptIndex: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // End chat
  await assertSucceeds(
    aliceDb.collection("rooms").doc("room_ab_1").update({
      status: "ENDED",
      endedBy: ALICE_UID,
      typingUid: null,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cannot send message after room ends
  await assertFails(
    bobDb.collection("rooms").doc("room_ab_1").collection("messages").doc("msg_after").set({
      senderId: BOB_UID,
      participantUids: [ALICE_UID, BOB_UID],
      text: "Too late!",
      kind: "TEXT",
      createdAt: new Date(Date.now() - 400),
    })
  );

  // Zero-history wipe allowed after room ends
  await assertSucceeds(
    aliceDb.collection("rooms").doc("room_ab_1").collection("messages").doc("msg_1").delete()
  );
  await assertSucceeds(aliceDb.collection("rooms").doc("room_ab_1").delete());
});

test("ReconnectRequests & SafetyReports enforce strict access and immutability", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 3000);

  await assertSucceeds(
    aliceDb.collection("reconnect_requests").doc("req_1").set({
      senderId: ALICE_UID,
      code: "K7M9P2",
      note: "We talked about midnight rickshaw rides in Dhanmondi!",
      status: "OPEN",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Owner queries own reconnect requests
  await assertSucceeds(
    aliceDb.collection("reconnect_requests").where("senderId", "==", ALICE_UID).get()
  );

  // Cross-user list denied
  await assertFails(
    bobDb.collection("reconnect_requests").where("senderId", "==", ALICE_UID).get()
  );

  // Sender can close own reconnect request
  await assertSucceeds(
    aliceDb.collection("reconnect_requests").doc("req_1").update({
      status: "CLOSED",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Safety report create succeeds; update/delete/cross-read fail
  await assertSucceeds(
    aliceDb.collection("reports").doc("rep_1").set({
      reporterId: ALICE_UID,
      roomId: "room_ab_1",
      reportedUid: BOB_UID,
      reason: "HARASSMENT",
      details: "Rude language",
      createdAt: now,
    })
  );

  await assertFails(bobDb.collection("reports").doc("rep_1").get());
  await assertFails(aliceDb.collection("reports").doc("rep_1").update({ details: "changed" }));
  await assertFails(aliceDb.collection("reports").doc("rep_1").delete());
});
