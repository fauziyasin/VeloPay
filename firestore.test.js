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

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastTimestamp(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

function validWalletPayload(userId = ALICE_UID, overrides = {}) {
  const ts = pastTimestamp(10000);
  return {
    userId,
    channelCode: "GRAB",
    providerName: "GrabPay",
    aliasLabel: "Primary GrabPay",
    maskedAccount: "+65 •••• 4567",
    customerToken: "",
    paymentTokenRef: "kSAops9Z9383726252",
    invoiceNo: "TWA20261220094500AB12CD",
    currencyCode: "SGD",
    status: "PENDING_BINDING",
    defaultWallet: false,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function validTransactionPayload(userId = ALICE_UID, overrides = {}) {
  const ts = pastTimestamp(10000);
  return {
    userId,
    invoiceNo: "PAY20261220094600EF34GH",
    transactionType: "TOKENIZED_PAYMENT",
    channelCode: "GRAB",
    providerName: "GrabPay",
    walletId: "wallet_1",
    description: "VeloPay Digital Order",
    amountCents: 2450,
    currencyCode: "SGD",
    status: "PENDING",
    respCode: "1001",
    respDesc: "Transaction is in progress",
    paymentTokenRef: "kSAops9Z9383726252",
    tranRef: "",
    webPaymentUrl: "https://sandbox-pgw-ui.2c2p.com/payment/4.3/#/info/abc",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function validNotificationPayload(userId = ALICE_UID, overrides = {}) {
  const ts = pastTimestamp(10000);
  return {
    userId,
    transactionId: "tx_1",
    invoiceNo: "PAY20261220094600EF34GH",
    title: "GrabPay S$24.50 • Pending",
    body: "Invoice PAY20261220094600EF34GH: Transaction is in progress [1001]",
    status: "PENDING",
    readFlag: false,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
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

// --- UNAUTHENTICATED & CROSS-USER ISOLATION TESTS ---

test("Unauthenticated user: denied read/write across wallets, transactions, and notifications", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/wallets`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/transactions`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/notifications`).get());
  await assertFails(
    unauthDb
      .collection(`users/${ALICE_UID}/wallets`)
      .doc("wallet_1")
      .set(validWalletPayload(ALICE_UID))
  );
});

test("Cross-user isolation: Bob cannot read or mutate Alice's wallets, transactions, or notifications", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db
      .collection(`users/${ALICE_UID}/wallets`)
      .doc("wallet_1")
      .set(validWalletPayload(ALICE_UID));
    await db
      .collection(`users/${ALICE_UID}/transactions`)
      .doc("tx_1")
      .set(validTransactionPayload(ALICE_UID));
    await db
      .collection(`users/${ALICE_UID}/notifications`)
      .doc("notif_1")
      .set(validNotificationPayload(ALICE_UID));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection(`users/${ALICE_UID}/wallets`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/wallets`).doc("wallet_1").get());
  await assertFails(
    bobDb
      .collection(`users/${ALICE_UID}/wallets`)
      .doc("wallet_1")
      .update({ aliasLabel: "Hijacked", updatedAt: pastTimestamp(1000) })
  );
  await assertFails(bobDb.collection(`users/${ALICE_UID}/transactions`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/notifications`).get());
});

// --- WALLETS COLLECTION: KOTLIN-MIRRORED LIFECYCLE & SECURITY BOUNDS ---

test("Owner wallet lifecycle: create TWA pending wallet, complete binding, set default, revoke", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const walletRef = aliceDb.collection(`users/${ALICE_UID}/wallets`).doc("wallet_1");

  // List empty subcollection succeeds
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/wallets`).get());

  // Create pending TWA wallet (mirrors VeloPayRepository.createWallet)
  await assertSucceeds(walletRef.set(validWalletPayload(ALICE_UID)));

  // Action 1: Complete binding with customerToken (mirrors VeloPayRepository.completeWalletBinding)
  await assertSucceeds(
    walletRef.update({
      status: "ACTIVE",
      customerToken: "cust_tok_9988776655",
      maskedAccount: "+65 •••• 4567",
      defaultWallet: true,
      updatedAt: pastTimestamp(2000),
    })
  );

  // Action 2: Toggle default wallet (mirrors VeloPayRepository.setDefaultWallet)
  await assertSucceeds(
    walletRef.update({
      defaultWallet: false,
      updatedAt: pastTimestamp(1500),
    })
  );

  // Action 3: Revoke wallet (mirrors VeloPayRepository.revokeWallet)
  await assertSucceeds(
    walletRef.update({
      status: "REVOKED",
      defaultWallet: false,
      updatedAt: pastTimestamp(1000),
    })
  );
});

test("Wallet security bounds: reject ghost field, @DocumentId id field, future timestamp, and immutable mutation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = aliceDb.collection(`users/${ALICE_UID}/wallets`);

  // Reject unexpected @DocumentId "id" key
  await assertFails(
    col.doc("wallet_bad_id").set(validWalletPayload(ALICE_UID, { id: "wallet_bad_id" }))
  );

  // Reject ghost field injection
  await assertFails(
    col.doc("wallet_ghost").set(validWalletPayload(ALICE_UID, { isAdmin: true }))
  );

  // Reject tampered future timestamp
  await assertFails(
    col
      .doc("wallet_future")
      .set(validWalletPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  // Reject mutating immutable createdAt/channelCode
  await assertSucceeds(col.doc("wallet_ok").set(validWalletPayload(ALICE_UID)));
  await assertFails(
    col.doc("wallet_ok").update({
      channelCode: "ALIPAY",
      updatedAt: pastTimestamp(1000),
    })
  );
  await assertFails(
    col.doc("wallet_ok").update({
      createdAt: pastTimestamp(500),
      updatedAt: pastTimestamp(500),
    })
  );
});

// --- TRANSACTIONS COLLECTION: TWA ZERO-CHARGE, STATUS UPDATES & TERMINAL LOCKING ---

test("Owner transactions: TWA zero-amount create, tokenized payment, status progression, and terminal state lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const txCol = aliceDb.collection(`users/${ALICE_UID}/transactions`);

  // List empty subcollection succeeds
  await assertSucceeds(txCol.get());

  // TWA zero-charge transaction without optional fields
  const twaPayload = validTransactionPayload(ALICE_UID, {
    invoiceNo: "TWA20261220094500AB12CD",
    transactionType: "TOKENIZATION_ONLY",
    amountCents: 0,
  });
  delete twaPayload.webPaymentUrl;
  await assertSucceeds(txCol.doc("tx_twa").set(twaPayload));

  // Reject non-zero amount on TOKENIZATION_ONLY
  await assertFails(
    txCol.doc("tx_twa_bad").set(
      validTransactionPayload(ALICE_UID, {
        invoiceNo: "TWA20261220094500BAD001",
        transactionType: "TOKENIZATION_ONLY",
        amountCents: 500,
      })
    )
  );

  // Reject non-HTTPS webPaymentUrl
  await assertFails(
    txCol.doc("tx_http").set(
      validTransactionPayload(ALICE_UID, {
        webPaymentUrl: "http://insecure.example.com/pay",
      })
    )
  );

  // Valid tokenized payment + status update to SETTLED
  const payRef = txCol.doc("tx_pay");
  await assertSucceeds(payRef.set(validTransactionPayload(ALICE_UID)));

  await assertSucceeds(
    payRef.update({
      status: "SETTLED",
      respCode: "0000",
      respDesc: "Success",
      tranRef: "2C2P99887766",
      updatedAt: pastTimestamp(1000),
    })
  );

  // Terminal State Lock: once SETTLED, further updates MUST fail!
  await assertFails(
    payRef.update({
      status: "PENDING",
      respCode: "1001",
      respDesc: "Tampered revert",
      tranRef: "2C2P99887766",
      updatedAt: pastTimestamp(500),
    })
  );

  // Audit ledger immutability: transactions cannot be deleted
  await assertFails(payRef.delete());
});

// --- NOTIFICATIONS COLLECTION ---

test("Owner notifications: create, list, mark read, reject tampering", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const notifCol = aliceDb.collection(`users/${ALICE_UID}/notifications`);

  await assertSucceeds(notifCol.get());

  const notifRef = notifCol.doc("notif_1");
  await assertSucceeds(notifRef.set(validNotificationPayload(ALICE_UID)));

  // Mark read succeeds
  await assertSucceeds(
    notifRef.update({
      readFlag: true,
      updatedAt: pastTimestamp(1000),
    })
  );

  // Mutating immutable invoiceNo or title fails
  await assertFails(
    notifRef.update({
      title: "Tampered Title",
      updatedAt: pastTimestamp(500),
    })
  );
});
