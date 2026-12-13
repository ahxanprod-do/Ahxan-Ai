const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_user_1";
const BOB_UID = "bob_user_2";
const ADMIN_UID = "ahxan_admin_uid";
const ADMIN_EMAIL = "ahxantalib@gmail.com";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function aliceProfilePayload(uid = ALICE_UID, now = new Date(Date.now() - 1000)) {
  return {
    userId: uid,
    displayName: "Alice",
    email: "alice@example.com",
    photoUrl: "",
    planId: "free",
    creditsBalance: 100,
    monthlyCreditsLimit: 100,
    apiRequestsUsed: 0,
    apiRequestsLimit: 100,
    role: "user",
    suspended: false,
    preferredTheme: "dark",
    preferredModelId: "gemini-4-hydrogen",
    ttsVoiceRate: 1.0,
    ttsVoicePitch: 1.0,
    lastCreditResetAt: now,
    createdAt: now,
    updatedAt: now,
  };
}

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

test("Unauthenticated users are denied across all collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("plans").get());
  await assertFails(unauth.collection("ai_models").get());
  await assertFails(unauth.collection("app_config").doc("settings").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).set(aliceProfilePayload()));
});

test("Owner can create initial free profile; cannot self-assign pro plan, admin role, or extra credits", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const past = new Date(Date.now() - 5000);

  // Valid free-tier create mirroring FirestoreRepository.ensureUserProfileExists
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(aliceProfilePayload(ALICE_UID, past)));

  // Reject creating profile with @DocumentId "id" key
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).set({
      ...aliceProfilePayload(BOB_UID, past),
      id: BOB_UID,
    })
  );

  // Reject escalated initial plan or role
  const spoofUid = "spoof_user_1";
  const spoofDb = testEnv.authenticatedContext(spoofUid).firestore();
  await assertFails(
    spoofDb.collection("users").doc(spoofUid).set({
      ...aliceProfilePayload(spoofUid, past),
      role: "admin",
    })
  );
  await assertFails(
    spoofDb.collection("users").doc(spoofUid).set({
      ...aliceProfilePayload(spoofUid, past),
      planId: "pro",
      creditsBalance: 20000,
    })
  );
  // Reject future timestamp
  await assertFails(
    spoofDb.collection("users").doc(spoofUid).set(
      aliceProfilePayload(spoofUid, new Date(Date.now() + 120000))
    )
  );
});

test("Owner can update allowed preferences and decrement credits within bounds; cannot grant self credits or upgrade plan", async () => {
  const past = new Date(Date.now() - 20000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).set(aliceProfilePayload(ALICE_UID, past));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 1000);

  // Valid preferences update (mirrors updateProfilePreferences)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice Lab",
      preferredTheme: "light",
      preferredModelId: "gemini-3.5-flash-lite",
      ttsVoiceRate: 1.25,
      ttsVoicePitch: 0.9,
      updatedAt: now,
    })
  );

  // Valid credit consumption (mirrors consumeCredits)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      creditsBalance: 98,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject self-increasing credits, changing plan, changing role, or changing createdAt
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      creditsBalance: 500,
      updatedAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      planId: "ultra",
      updatedAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      role: "admin",
      updatedAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Cross-user isolation blocks reading or mutating another user's profile, chats, keys, and orders", async () => {
  const past = new Date(Date.now() - 15000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(BOB_UID).set(aliceProfilePayload(BOB_UID, past));
    await db.collection("users").doc(BOB_UID).collection("conversations").doc("conv_1").set({
      userId: BOB_UID,
      title: "Bob Secret",
      modelId: "gemini-4-hydrogen",
      lastMessagePreview: "hi",
      messageCount: 1,
      createdAt: past,
      updatedAt: past,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("conversations").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("api_keys").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("orders").get());
  await assertFails(aliceDb.collection("users").get());
});

test("Owner can manage conversations, messages, tool runs, notifications, and API keys; cannot forge successful PayZapi orders", async () => {
  const past = new Date(Date.now() - 10000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // Conversation create + message create + partial update + read query
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_a").set({
      userId: ALICE_UID,
      title: "Architecture Discussion",
      modelId: "gemini-4-hydrogen",
      lastMessagePreview: "",
      messageCount: 0,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_a")
      .collection("messages").doc("msg_1").set({
        userId: ALICE_UID,
        conversationId: "conv_a",
        role: "user",
        text: "Hello AhxanAI",
        modelId: "gemini-4-hydrogen",
        creditsUsed: 0,
        hasAttachment: false,
        createdAt: past,
      })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("conversations")
      .orderBy("updatedAt", "desc").get()
  );

  // API key creation + revoke update (keyHash immutable)
  const fakeSha256 = "a".repeat(64);
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("api_keys").doc("key_1").set({
      userId: ALICE_UID,
      name: "Prod Key",
      keyPrefix: "ax_live_abcd12...",
      keyHash: fakeSha256,
      revoked: false,
      requestsCount: 0,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("api_keys").doc("key_1").update({
      revoked: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("api_keys").doc("key_1").update({
      keyHash: "b".repeat(64),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // PayZapi Order: pending allowed, successful FORBIDDEN for regular user
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("orders").doc("ord_pending").set({
      userId: ALICE_UID,
      planId: "pro",
      planName: "PRO",
      amountInr: 799,
      provider: "fampay",
      payzapiOrderId: "pz_123",
      checkoutUrl: "https://payzapi.example/pay/pz_123",
      status: "pending",
      creditsToGrant: 20000,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("orders").doc("ord_forged").set({
      userId: ALICE_UID,
      planId: "pro",
      planName: "PRO",
      amountInr: 799,
      provider: "fampay",
      payzapiOrderId: "pz_fake",
      checkoutUrl: "https://payzapi.example/pay/pz_fake",
      status: "successful",
      creditsToGrant: 20000,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("orders").doc("ord_pending").update({
      status: "successful",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Verified admin email can manage catalogs, users, and audit logs; unverified spoofed admin is denied", async () => {
  const past = new Date(Date.now() - 5000);
  const verifiedAdminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const spoofedUnverifiedAdminDb = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();

  // Seed nano-banana model ID containing a dot (mirrors seedDefaultCatalogIfAdmin)
  await assertSucceeds(
    verifiedAdminDb.collection("ai_models").doc("gemini-nano-banana-2.1").set({
      providerName: "Firebase AI Logic",
      modelId: "gemini-nano-banana-2.1",
      displayName: "Nano Banana 2.1",
      category: "Image",
      creditCost: 8,
      rateLimitRpm: 10,
      enabled: true,
      defaultModel: false,
      fallbackModelId: "",
      supportsVision: true,
      supportsImageGen: true,
      description: "Image model",
      updatedAt: past,
    })
  );
  await assertSucceeds(
    verifiedAdminDb.collection("plans").doc("pro").set({
      name: "PRO",
      priceInr: 799,
      creditsPerMonth: 20000,
      apiRequestsPerMonth: 20000,
      maxApiKeys: 10,
      modelsLabel: "Priority models",
      customPricing: false,
      enabled: true,
      sortOrder: 3,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    verifiedAdminDb.collection("audit_logs").doc("audit_1").set({
      adminUid: ADMIN_UID,
      adminEmail: ADMIN_EMAIL,
      action: "MODEL_SAVED",
      targetType: "ai_model",
      targetId: "gemini-nano-banana-2.1",
      details: "Seeded image model",
      createdAt: past,
    })
  );

  // Unverified spoofed email must be denied admin writes and audit log mutations
  await assertFails(
    spoofedUnverifiedAdminDb.collection("plans").doc("pro").set({
      name: "PRO",
      priceInr: 0,
      creditsPerMonth: 999999,
      apiRequestsPerMonth: 999999,
      maxApiKeys: 50,
      modelsLabel: "Free Pro",
      customPricing: false,
      enabled: true,
      sortOrder: 3,
      updatedAt: past,
    })
  );
  await assertFails(
    verifiedAdminDb.collection("audit_logs").doc("audit_1").delete()
  );

  // Signed-in regular user can read catalogs & collection queries match Kotlin repositories
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(aliceDb.collection("plans").orderBy("sortOrder", "asc").get());
  await assertSucceeds(aliceDb.collection("ai_models").get());
  await assertSucceeds(verifiedAdminDb.collectionGroup("orders").get());
  await assertSucceeds(verifiedAdminDb.collectionGroup("api_keys").get());
});
