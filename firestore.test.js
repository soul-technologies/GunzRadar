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

test("Unauthenticated user cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("wifi_snapshots").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("shield_reports").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("known_devices").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      preferredLanguage: "en",
      dailyRemindersEnabled: true,
      reminderHour: 20,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("UserProfile: owner create, partial update, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 10000);

  // Valid create
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      preferredLanguage: "ar",
      dailyRemindersEnabled: true,
      reminderHour: 21,
      lastShieldScore: 88,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Valid partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredLanguage: "en",
      dailyRemindersEnabled: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Shadow update with ghost field must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable createdAt mutation must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read/write must fail
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      preferredLanguage: "en",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Listing /users must fail
  await assertFails(aliceDb.collection("users").get());
});

test("WifiSnapshot: owner CRUD, validation bounds, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("wifi_snapshots").doc("snap_1").set({
      userId: ALICE_UID,
      ssid: "HomeFiber_5G",
      bssid: "aa:bb:cc:dd:ee:ff",
      signalDbm: -48,
      channel: 36,
      frequencyMhz: 5180,
      encryption: "WPA2",
      createdAt: past,
      updatedAt: past,
    })
  );

  // List own snapshots (empty or populated)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("wifi_snapshots").get()
  );

  // Reject @DocumentId 'id' field in payload
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("wifi_snapshots").doc("snap_2").set({
      id: "snap_2",
      userId: ALICE_UID,
      ssid: "HomeFiber_5G",
      bssid: "aa:bb:cc:dd:ee:ff",
      signalDbm: -48,
      channel: 36,
      frequencyMhz: 5180,
      encryption: "WPA2",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Reject out-of-bounds dBm
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("wifi_snapshots").doc("snap_bad").set({
      userId: ALICE_UID,
      ssid: "BadNet",
      bssid: "aa:bb:cc:dd:ee:ff",
      signalDbm: 42,
      channel: 6,
      frequencyMhz: 2437,
      encryption: "Open",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("wifi_snapshots").doc("snap_future").set({
      userId: ALICE_UID,
      ssid: "FutureNet",
      bssid: "aa:bb:cc:dd:ee:ff",
      signalDbm: -55,
      channel: 6,
      frequencyMhz: 2437,
      encryption: "WPA3",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: past,
    })
  );

  // Cross-user isolation
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("wifi_snapshots").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("wifi_snapshots").doc("snap_1").delete()
  );
});

test("ShieldReport & KnownNetworkDevice: valid writes, updates, and score bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("shield_reports").doc("rep_1").set({
      userId: ALICE_UID,
      networkName: "Cafe_WiFi",
      safetyScore: 45,
      encryptionType: "Open",
      captivePortalDetected: true,
      dnsSummary: "Router DNS (192.168.1.1)",
      httpsHealthy: true,
      summaryText: "Open network with captive portal. Use VPN for sensitive traffic.",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Invalid score > 100 fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("shield_reports").doc("rep_2").set({
      userId: ALICE_UID,
      networkName: "Cafe_WiFi",
      safetyScore: 150,
      encryptionType: "WPA2",
      captivePortalDetected: false,
      dnsSummary: "1.1.1.1",
      httpsHealthy: true,
      summaryText: "Valid",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Known device create + partial label update + delete
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("known_devices").doc("dev_192_168_1_1").set({
      userId: ALICE_UID,
      ipAddress: "192.168.1.1",
      deviceName: "router.lan",
      customLabel: "Main Fiber Router",
      trusted: true,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("known_devices").doc("dev_192_168_1_1").update({
      customLabel: "Living Room Router",
      trusted: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("known_devices").doc("dev_192_168_1_1").get()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("known_devices").doc("dev_192_168_1_1").delete()
  );
});
