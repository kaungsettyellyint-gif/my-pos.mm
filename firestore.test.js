const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const OWNER_UID = "owner_001";
const EMPLOYEE_UID = "emp_002";
const OUTSIDER_UID = "outsider_999";
const BIZ_ID = "biz_yangon_mart";
const BRANCH_ID = "branch_main";
const COKE_ID = "prod_coca_cola";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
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

async function seedBusinessWithOwnerAndEmployee(includeEmployee = true) {
  const memberUids = includeEmployee ? [OWNER_UID, EMPLOYEE_UID] : [OWNER_UID];
  const ts = pastDate(10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("businesses").doc(BIZ_ID).set({
      ownerId: OWNER_UID,
      memberUids,
      name: "Yangon Demo Mart",
      businessType: "Mini Mart",
      address: "Yangon, Myanmar",
      phone: "09-123456789",
      currency: "MMK",
      joinCode: "YGN888",
      ownerName: "U Aung",
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("businesses").doc(BIZ_ID).collection("members").doc(OWNER_UID).set({
      userId: OWNER_UID,
      businessId: BIZ_ID,
      ownerId: OWNER_UID,
      memberUids,
      displayName: "U Aung",
      email: "owner@mypos.mm",
      role: "OWNER",
      branchId: BRANCH_ID,
      active: true,
      createdAt: ts,
      updatedAt: ts,
    });
    if (includeEmployee) {
      await db.collection("businesses").doc(BIZ_ID).collection("members").doc(EMPLOYEE_UID).set({
        userId: EMPLOYEE_UID,
        businessId: BIZ_ID,
        ownerId: OWNER_UID,
        memberUids,
        displayName: "Ma Su",
        email: "cashier@mypos.mm",
        role: "EMPLOYEE",
        branchId: BRANCH_ID,
        active: true,
        createdAt: ts,
        updatedAt: ts,
      });
    }
    await db.collection("businesses").doc(BIZ_ID).collection("branches").doc(BRANCH_ID).set({
      businessId: BIZ_ID,
      ownerId: OWNER_UID,
      memberUids,
      name: "Main Branch",
      address: "Yangon, Myanmar",
      phone: "09-123456789",
      mainBranch: true,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("businesses").doc(BIZ_ID).collection("products").doc(COKE_ID).set({
      businessId: BIZ_ID,
      branchId: BRANCH_ID,
      ownerId: OWNER_UID,
      memberUids,
      name: "Coca-Cola",
      sku: "BEV-001",
      barcode: "5449000000996",
      category: "Beverages",
      imageUri: "preset:coca_cola",
      purchasePriceMmk: 750,
      sellingPriceMmk: 1000,
      stockQuantity: 5,
      minStockAlert: 3,
      active: true,
      createdAt: ts,
      updatedAt: ts,
    });
  });
}

test("Unauthenticated user cannot read or write any collection", async () => {
  await seedBusinessWithOwnerAndEmployee();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  await assertFails(unauthDb.collection("users").doc(OWNER_UID).get());
  await assertFails(unauthDb.collection("businesses").doc(BIZ_ID).get());
  await assertFails(
    unauthDb.collection("businesses").doc(BIZ_ID).collection("products").doc(COKE_ID).get()
  );
  await assertFails(
    unauthDb.collection("businesses").doc(BIZ_ID).collection("products").get()
  );
});

test("User profile isolation: self access succeeds, cross-user fails", async () => {
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const ts = pastDate();

  await assertSucceeds(
    ownerDb.collection("users").doc(OWNER_UID).set({
      userId: OWNER_UID,
      email: "owner@mypos.mm",
      displayName: "U Aung",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Reject ghost field
  await assertFails(
    ownerDb.collection("users").doc(OWNER_UID).update({
      isAdmin: true,
      updatedAt: pastDate(1000),
    })
  );

  // Cross-user PII read rejected
  await assertFails(outsiderDb.collection("users").doc(OWNER_UID).get());
});

test("Owner atomic business bootstrap with demo products succeeds", async () => {
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const ts = pastDate();
  const batch = ownerDb.batch();

  const bizRef = ownerDb.collection("businesses").doc(BIZ_ID);
  batch.set(bizRef, {
    ownerId: OWNER_UID,
    memberUids: [OWNER_UID],
    name: "My Demo Mart",
    businessType: "Mini Mart",
    address: "Yangon",
    phone: "09-111222333",
    currency: "MMK",
    joinCode: "DEMO26",
    ownerName: "U Aung",
    createdAt: ts,
    updatedAt: ts,
  });

  batch.set(bizRef.collection("members").doc(OWNER_UID), {
    userId: OWNER_UID,
    businessId: BIZ_ID,
    ownerId: OWNER_UID,
    memberUids: [OWNER_UID],
    displayName: "U Aung",
    email: "owner@mypos.mm",
    role: "OWNER",
    branchId: BRANCH_ID,
    active: true,
    createdAt: ts,
    updatedAt: ts,
  });

  batch.set(bizRef.collection("branches").doc(BRANCH_ID), {
    businessId: BIZ_ID,
    ownerId: OWNER_UID,
    memberUids: [OWNER_UID],
    name: "Main Branch",
    address: "Yangon",
    phone: "09-111222333",
    mainBranch: true,
    createdAt: ts,
    updatedAt: ts,
  });

  batch.set(bizRef.collection("products").doc(COKE_ID), {
    businessId: BIZ_ID,
    branchId: BRANCH_ID,
    ownerId: OWNER_UID,
    memberUids: [OWNER_UID],
    name: "Coca-Cola",
    sku: "BEV-001",
    barcode: "5449000000996",
    category: "Beverages",
    imageUri: "preset:coca_cola",
    purchasePriceMmk: 750,
    sellingPriceMmk: 1000,
    stockQuantity: 5,
    minStockAlert: 3,
    active: true,
    createdAt: ts,
    updatedAt: ts,
  });

  batch.set(bizRef.collection("stock_movements").doc("init_coke"), {
    businessId: BIZ_ID,
    branchId: BRANCH_ID,
    ownerId: OWNER_UID,
    memberUids: [OWNER_UID],
    productId: COKE_ID,
    productName: "Coca-Cola",
    type: "INITIAL",
    quantityDelta: 5,
    previousStock: 0,
    newStock: 5,
    note: "Initial demo stock",
    performedBy: OWNER_UID,
    performedByName: "U Aung",
    createdAt: ts,
  });

  await assertSucceeds(batch.commit());
});

test("Multi-tenant isolation & Kotlin query alignment", async () => {
  await seedBusinessWithOwnerAndEmployee();
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const empDb = testEnv.authenticatedContext(EMPLOYEE_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();

  // Filtered Kotlin queries succeed for owner and employee
  await assertSucceeds(
    ownerDb
      .collection("businesses")
      .doc(BIZ_ID)
      .collection("products")
      .where("memberUids", "array-contains", OWNER_UID)
      .get()
  );
  await assertSucceeds(
    empDb
      .collection("businesses")
      .doc(BIZ_ID)
      .collection("products")
      .where("memberUids", "array-contains", EMPLOYEE_UID)
      .get()
  );

  // Unfiltered query rejected
  await assertFails(
    ownerDb.collection("businesses").doc(BIZ_ID).collection("products").get()
  );

  // Cross-tenant outsider querying owner's memberUids or unfiltered collection is rejected
  await assertFails(
    outsiderDb
      .collection("businesses")
      .doc(BIZ_ID)
      .collection("products")
      .where("memberUids", "array-contains", OWNER_UID)
      .get()
  );
  await assertFails(
    outsiderDb
      .collection("businesses")
      .doc(BIZ_ID)
      .collection("products")
      .get()
  );
  const outsiderSnap = await assertSucceeds(
    outsiderDb
      .collection("businesses")
      .doc(BIZ_ID)
      .collection("products")
      .where("memberUids", "array-contains", OUTSIDER_UID)
      .get()
  );
  if (!outsiderSnap.empty) {
    throw new Error("Cross-tenant leak: outsider received products!");
  }
  await assertFails(
    outsiderDb.collection("businesses").doc(BIZ_ID).collection("products").doc(COKE_ID).get()
  );
});

test("Employee atomic POS sale deducts stock 5->4 and enforces RBAC boundaries", async () => {
  await seedBusinessWithOwnerAndEmployee();
  const empDb = testEnv.authenticatedContext(EMPLOYEE_UID).firestore();
  const ts = pastDate(2000);
  const saleId = "txn_coke_001";
  const bizRef = empDb.collection("businesses").doc(BIZ_ID);

  // Atomic sale batch: deduct stock 5 -> 4, write sale, write SALE movement
  const batch = empDb.batch();
  batch.update(bizRef.collection("products").doc(COKE_ID), {
    stockQuantity: 4,
    updatedAt: ts,
  });
  batch.set(bizRef.collection("sales").doc(saleId), {
    businessId: BIZ_ID,
    branchId: BRANCH_ID,
    ownerId: OWNER_UID,
    memberUids: [OWNER_UID, EMPLOYEE_UID],
    receiptNumber: "MP-20261219-001",
    items: [
      {
        productId: COKE_ID,
        productName: "Coca-Cola",
        barcode: "5449000000996",
        quantity: 1,
        unitPriceMmk: 1000,
        lineTotalMmk: 1000,
      },
    ],
    itemCount: 1,
    subtotalMmk: 1000,
    discountMmk: 0,
    totalMmk: 1000,
    paymentMethod: "CASH",
    cashReceivedMmk: 1000,
    changeMmk: 0,
    status: "COMPLETED",
    cashierId: EMPLOYEE_UID,
    cashierName: "Ma Su",
    createdAt: ts,
    updatedAt: ts,
  });
  batch.set(bizRef.collection("stock_movements").doc(`${saleId}_${COKE_ID}`), {
    businessId: BIZ_ID,
    branchId: BRANCH_ID,
    ownerId: OWNER_UID,
    memberUids: [OWNER_UID, EMPLOYEE_UID],
    productId: COKE_ID,
    productName: "Coca-Cola",
    type: "SALE",
    quantityDelta: -1,
    previousStock: 5,
    newStock: 4,
    referenceId: saleId,
    note: "Sale MP-20261219-001",
    performedBy: EMPLOYEE_UID,
    performedByName: "Ma Su",
    createdAt: ts,
  });

  await assertSucceeds(batch.commit());

  // Employee CANNOT edit selling price or inflate stock
  await assertFails(
    bizRef.collection("products").doc(COKE_ID).update({
      sellingPriceMmk: 100,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    bizRef.collection("products").doc(COKE_ID).update({
      stockQuantity: 50,
      updatedAt: pastDate(1000),
    })
  );
  // Overselling below 0 fails
  await assertFails(
    bizRef.collection("products").doc(COKE_ID).update({
      stockQuantity: -1,
      updatedAt: pastDate(1000),
    })
  );
  // Employee CANNOT delete products or refund sales
  await assertFails(bizRef.collection("products").doc(COKE_ID).delete());
  await assertFails(
    bizRef.collection("sales").doc(saleId).update({
      status: "REFUNDED",
      refundedBy: EMPLOYEE_UID,
      refundedAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  // Tampered totalMmk != subtotalMmk - discountMmk fails
  await assertFails(
    bizRef.collection("sales").doc("txn_tampered").set({
      businessId: BIZ_ID,
      branchId: BRANCH_ID,
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID, EMPLOYEE_UID],
      receiptNumber: "MP-BAD",
      items: [{ productId: COKE_ID, quantity: 1, unitPriceMmk: 1000, lineTotalMmk: 1000 }],
      itemCount: 1,
      subtotalMmk: 1000,
      discountMmk: 0,
      totalMmk: 100,
      paymentMethod: "CASH",
      cashReceivedMmk: 100,
      changeMmk: 0,
      status: "COMPLETED",
      cashierId: EMPLOYEE_UID,
      cashierName: "Ma Su",
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Owner refund succeeds once and locks terminal REFUNDED state", async () => {
  await seedBusinessWithOwnerAndEmployee();
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const ts = pastDate(3000);
  const saleId = "txn_refund_test";
  const bizRef = ownerDb.collection("businesses").doc(BIZ_ID);

  await assertSucceeds(
    bizRef.collection("sales").doc(saleId).set({
      businessId: BIZ_ID,
      branchId: BRANCH_ID,
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID, EMPLOYEE_UID],
      receiptNumber: "MP-20261219-002",
      items: [{ productId: COKE_ID, productName: "Coca-Cola", quantity: 1, unitPriceMmk: 1000, lineTotalMmk: 1000 }],
      itemCount: 1,
      subtotalMmk: 1000,
      discountMmk: 0,
      totalMmk: 1000,
      paymentMethod: "CASH",
      cashReceivedMmk: 1000,
      changeMmk: 0,
      status: "COMPLETED",
      cashierId: OWNER_UID,
      cashierName: "U Aung",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Refund once succeeds
  await assertSucceeds(
    bizRef.collection("sales").doc(saleId).update({
      status: "REFUNDED",
      refundedBy: OWNER_UID,
      refundReason: "Customer returned",
      refundedAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );

  // Re-opening or modifying refunded sale fails (Terminal State Locking)
  await assertFails(
    bizRef.collection("sales").doc(saleId).update({
      status: "COMPLETED",
      updatedAt: pastDate(500),
    })
  );

  // Deleting sale fails (immutable ledger)
  await assertFails(bizRef.collection("sales").doc(saleId).delete());
});

test("Future timestamp and stock movement math tamper rejected", async () => {
  await seedBusinessWithOwnerAndEmployee();
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const bizRef = ownerDb.collection("businesses").doc(BIZ_ID);

  // Future timestamp rejected
  await assertFails(
    bizRef.collection("products").doc(COKE_ID).update({
      stockQuantity: 10,
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Stock movement where newStock != previousStock + quantityDelta rejected
  await assertFails(
    bizRef.collection("stock_movements").doc("bad_math").set({
      businessId: BIZ_ID,
      branchId: BRANCH_ID,
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID, EMPLOYEE_UID],
      productId: COKE_ID,
      productName: "Coca-Cola",
      type: "RESTOCK",
      quantityDelta: 5,
      previousStock: 5,
      newStock: 99,
      performedBy: OWNER_UID,
      performedByName: "U Aung",
      createdAt: pastDate(),
    })
  );
});

test("Split payment with tax/service charge validates exact integer MMK math", async () => {
  await seedBusinessWithOwnerAndEmployee();
  const empDb = testEnv.authenticatedContext(EMPLOYEE_UID).firestore();
  const bizRef = empDb.collection("businesses").doc(BIZ_ID);
  const ts = pastDate(2000);

  // Valid SPLIT sale: subtotal 2000 - discount 0 + tax 100 + service 200 = 2300 MMK
  // splitCash 1500 + splitBankQr 1000 = 2500 tendered, change 200 MMK
  await assertSucceeds(
    bizRef.collection("sales").doc("txn_split_ok").set({
      businessId: BIZ_ID,
      branchId: BRANCH_ID,
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID, EMPLOYEE_UID],
      receiptNumber: "MP-20261219-010",
      items: [
        {
          productId: COKE_ID,
          productName: "Coca-Cola",
          barcode: "5449000000996",
          quantity: 2,
          unitPriceMmk: 1000,
          lineTotalMmk: 2000,
        },
      ],
      itemCount: 2,
      subtotalMmk: 2000,
      discountMmk: 0,
      taxMmk: 100,
      serviceChargeMmk: 200,
      totalMmk: 2300,
      paymentMethod: "SPLIT",
      paymentReference: "KBZPay #9988",
      cashReceivedMmk: 2500,
      splitCashMmk: 1500,
      splitBankQrMmk: 1000,
      changeMmk: 200,
      status: "COMPLETED",
      cashierId: EMPLOYEE_UID,
      cashierName: "Ma Su",
      refundedQuantities: {},
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Tampered SPLIT math where cashReceivedMmk != splitCashMmk + splitBankQrMmk rejected
  await assertFails(
    bizRef.collection("sales").doc("txn_split_bad").set({
      businessId: BIZ_ID,
      branchId: BRANCH_ID,
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID, EMPLOYEE_UID],
      receiptNumber: "MP-20261219-011",
      items: [
        { productId: COKE_ID, productName: "Coca-Cola", quantity: 2, unitPriceMmk: 1000, lineTotalMmk: 2000 },
      ],
      itemCount: 2,
      subtotalMmk: 2000,
      discountMmk: 0,
      taxMmk: 100,
      serviceChargeMmk: 200,
      totalMmk: 2300,
      paymentMethod: "SPLIT",
      cashReceivedMmk: 2300,
      splitCashMmk: 1000,
      splitBankQrMmk: 1000,
      changeMmk: 0,
      status: "COMPLETED",
      cashierId: EMPLOYEE_UID,
      cashierName: "Ma Su",
      refundedQuantities: {},
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Partial refund (COMPLETED -> PARTIALLY_REFUNDED -> REFUNDED) and product archive", async () => {
  await seedBusinessWithOwnerAndEmployee();
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const bizRef = ownerDb.collection("businesses").doc(BIZ_ID);
  const ts = pastDate(4000);
  const saleId = "txn_partial_refund";

  // Owner updates product unit, variants, and archived flag
  await assertSucceeds(
    bizRef.collection("products").doc(COKE_ID).update({
      unit: "bottle",
      variants: ["330ml Can", "500ml Bottle"],
      archived: true,
      active: false,
      updatedAt: pastDate(3500),
    })
  );
  await assertSucceeds(
    bizRef.collection("products").doc(COKE_ID).update({
      archived: false,
      active: true,
      updatedAt: pastDate(3200),
    })
  );

  // Create 2-unit sale
  await assertSucceeds(
    bizRef.collection("sales").doc(saleId).set({
      businessId: BIZ_ID,
      branchId: BRANCH_ID,
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID, EMPLOYEE_UID],
      receiptNumber: "MP-20261219-020",
      items: [
        { productId: COKE_ID, productName: "Coca-Cola", quantity: 2, unitPriceMmk: 1000, lineTotalMmk: 2000 },
      ],
      itemCount: 2,
      subtotalMmk: 2000,
      discountMmk: 0,
      taxMmk: 0,
      serviceChargeMmk: 0,
      totalMmk: 2000,
      paymentMethod: "CASH",
      cashReceivedMmk: 2000,
      splitCashMmk: 2000,
      splitBankQrMmk: 0,
      changeMmk: 0,
      status: "COMPLETED",
      cashierId: OWNER_UID,
      cashierName: "U Aung",
      refundedQuantities: {},
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Step 1: Partial refund (1 of 2 returned) -> PARTIALLY_REFUNDED succeeds
  await assertSucceeds(
    bizRef.collection("sales").doc(saleId).update({
      status: "PARTIALLY_REFUNDED",
      refundedQuantities: { [COKE_ID]: 1 },
      refundedBy: OWNER_UID,
      refundReason: "1 bottle returned",
      refundedAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );

  // Step 2: Remaining unit refunded -> REFUNDED succeeds
  await assertSucceeds(
    bizRef.collection("sales").doc(saleId).update({
      status: "REFUNDED",
      refundedQuantities: { [COKE_ID]: 2 },
      refundedBy: OWNER_UID,
      refundReason: "Remaining bottle returned",
      refundedAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );

  // Step 3: Terminal REFUNDED state cannot transition back to PARTIALLY_REFUNDED or COMPLETED
  await assertFails(
    bizRef.collection("sales").doc(saleId).update({
      status: "PARTIALLY_REFUNDED",
      refundedQuantities: { [COKE_ID]: 1 },
      refundedBy: OWNER_UID,
      refundReason: "Attempt rollback",
      refundedAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );
});

test("MM QR Settings RBAC: owner configures QR, employee is denied", async () => {
  await seedBusinessWithOwnerAndEmployee();
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const empDb = testEnv.authenticatedContext(EMPLOYEE_UID).firestore();
  const ts = pastDate(2000);

  // Employee CANNOT create or modify merchant MM QR image settings
  await assertFails(
    empDb.collection("businesses").doc(BIZ_ID)
      .collection("businessPaymentSettings").doc(BRANCH_ID)
      .set({
        businessId: BIZ_ID,
        branchId: BRANCH_ID,
        ownerId: OWNER_UID,
        memberUids: [OWNER_UID, EMPLOYEE_UID],
        mmQrImageUrl: "https://storage.googleapis.com/fake/qr.png",
        mmQrConfigured: true,
        updatedBy: EMPLOYEE_UID,
        updatedAt: ts,
      })
  );

  // Owner CAN configure merchant MM QR image settings with Firebase Storage HTTPS URL & storagePath
  await assertSucceeds(
    ownerDb.collection("businesses").doc(BIZ_ID)
      .collection("businessPaymentSettings").doc(BRANCH_ID)
      .set({
        businessId: BIZ_ID,
        branchId: BRANCH_ID,
        ownerId: OWNER_UID,
        memberUids: [OWNER_UID, EMPLOYEE_UID],
        mmQrImageUrl: "https://firebasestorage.googleapis.com/v0/b/gen-lang-client-0610401638.firebasestorage.app/o/qr.png",
        mmQrStoragePath: `businesses/${BIZ_ID}/branches/${BRANCH_ID}/payment/mmqr/mmqr_1700000_abcd1234.png`,
        mmQrStorageBackend: "FIREBASE_STORAGE",
        mmQrConfigured: true,
        updatedBy: OWNER_UID,
        updatedAt: ts,
      })
  );

  // Owner CAN save validated PNG and JPEG Firestore Vault payloads when Storage bucket is unprovisioned
  await assertSucceeds(
    ownerDb.collection("businesses").doc(BIZ_ID)
      .collection("businessPaymentSettings").doc(BRANCH_ID)
      .set({
        businessId: BIZ_ID,
        branchId: BRANCH_ID,
        ownerId: OWNER_UID,
        memberUids: [OWNER_UID, EMPLOYEE_UID],
        mmQrImageUrl: "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
        mmQrStorageBackend: "FIRESTORE_VAULT",
        mmQrConfigured: true,
        updatedBy: OWNER_UID,
        updatedAt: pastDate(1500),
      })
  );
  await assertSucceeds(
    ownerDb.collection("businesses").doc(BIZ_ID)
      .collection("businessPaymentSettings").doc(BRANCH_ID)
      .set({
        businessId: BIZ_ID,
        branchId: BRANCH_ID,
        ownerId: OWNER_UID,
        memberUids: [OWNER_UID, EMPLOYEE_UID],
        mmQrImageUrl: "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRofHh0aHBwgJC4nICIsIxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/wAALCAABAAEBAREA/8QAFAABAAAAAAAAAAAAAAAAAAAACf/EABQQAQAAAAAAAAAAAAAAAAAAAAD/2gAIAQEAAD8AVN//2Q==",
        mmQrStorageBackend: "FIRESTORE_VAULT",
        mmQrConfigured: true,
        updatedBy: OWNER_UID,
        updatedAt: pastDate(1200),
      })
  );

  // Reject non-HTTPS or disallowed MIME (GIF, HTTP, javascript) QR URLs
  await assertFails(
    ownerDb.collection("businesses").doc(BIZ_ID)
      .collection("businessPaymentSettings").doc(BRANCH_ID)
      .set({
        businessId: BIZ_ID,
        branchId: BRANCH_ID,
        ownerId: OWNER_UID,
        memberUids: [OWNER_UID, EMPLOYEE_UID],
        mmQrImageUrl: "data:image/gif;base64,R0lGODlhAQABAAAAACwAAAAAAQABAAA=",
        mmQrStorageBackend: "FIRESTORE_VAULT",
        mmQrConfigured: true,
        updatedBy: OWNER_UID,
        updatedAt: pastDate(1000),
      })
  );
  await assertFails(
    ownerDb.collection("businesses").doc(BIZ_ID)
      .collection("businessPaymentSettings").doc(BRANCH_ID)
      .set({
        businessId: BIZ_ID,
        branchId: BRANCH_ID,
        ownerId: OWNER_UID,
        memberUids: [OWNER_UID, EMPLOYEE_UID],
        mmQrImageUrl: "http://insecure.example.com/qr.png",
        mmQrStorageBackend: "FIREBASE_STORAGE",
        mmQrConfigured: true,
        updatedBy: OWNER_UID,
        updatedAt: pastDate(1000),
      })
  );

  // Outsider from another business CANNOT overwrite or delete merchant MM QR settings
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  await assertFails(
    outsiderDb.collection("businesses").doc(BIZ_ID)
      .collection("businessPaymentSettings").doc(BRANCH_ID)
      .set({
        businessId: BIZ_ID,
        branchId: BRANCH_ID,
        ownerId: OWNER_UID,
        memberUids: [OWNER_UID, EMPLOYEE_UID],
        mmQrImageUrl: "https://evil.example.com/hijack.png",
        mmQrConfigured: true,
        updatedBy: OUTSIDER_UID,
        updatedAt: pastDate(900),
      })
  );
  await assertFails(
    outsiderDb.collection("businesses").doc(BIZ_ID)
      .collection("businessPaymentSettings").doc(BRANCH_ID)
      .delete()
  );

  // Active employee CAN read configured QR settings via memberUids query
  await assertSucceeds(
    empDb.collection("businesses").doc(BIZ_ID)
      .collection("businessPaymentSettings")
      .where("memberUids", "array-contains", EMPLOYEE_UID)
      .get()
  );
});

test("MM QR Lifecycle & RBAC: cashier creates pending only, cannot confirm, owner confirms once atomically", async () => {
  await seedBusinessWithOwnerAndEmployee();
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const empDb = testEnv.authenticatedContext(EMPLOYEE_UID).firestore();
  const ts = pastDate(3000);
  const txId = "mmqr_txn_5000";
  const saleId = "sale_txn_5000";
  const empBizRef = empDb.collection("businesses").doc(BIZ_ID);
  const ownerBizRef = ownerDb.collection("businesses").doc(BIZ_ID);

  // Cashier CANNOT forge an already-COMPLETED MM_QR paymentTransaction
  await assertFails(
    empBizRef.collection("paymentTransactions").doc("mmqr_forged").set({
      businessId: BIZ_ID,
      branchId: BRANCH_ID,
      branchName: "Main Branch",
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID, EMPLOYEE_UID],
      saleDraftId: "sale_forged",
      paymentMethod: "MM_QR",
      items: [{ productId: COKE_ID, productName: "Coca-Cola", quantity: 5, unitPriceMmk: 1000, lineTotalMmk: 5000 }],
      itemCount: 5,
      subtotalMmk: 5000,
      discountMmk: 0,
      taxMmk: 0,
      serviceChargeMmk: 0,
      amountMMK: 5000,
      status: "COMPLETED",
      createdBy: EMPLOYEE_UID,
      createdByName: "Ma Su",
      confirmedBy: EMPLOYEE_UID,
      idempotencyKey: "forged_key",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Cashier CAN create a PENDING_CONFIRMATION MM_QR transaction
  await assertSucceeds(
    empBizRef.collection("paymentTransactions").doc(txId).set({
      businessId: BIZ_ID,
      branchId: BRANCH_ID,
      branchName: "Main Branch",
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID, EMPLOYEE_UID],
      saleDraftId: saleId,
      paymentMethod: "MM_QR",
      items: [{ productId: COKE_ID, productName: "Coca-Cola", quantity: 5, unitPriceMmk: 1000, lineTotalMmk: 5000 }],
      itemCount: 5,
      subtotalMmk: 5000,
      discountMmk: 0,
      taxMmk: 0,
      serviceChargeMmk: 0,
      amountMMK: 5000,
      status: "PENDING_CONFIRMATION",
      createdBy: EMPLOYEE_UID,
      createdByName: "Ma Su",
      idempotencyKey: "txn_5000",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Cashier CANNOT confirm MM QR payment or create MM_QR completed Sale
  const empConfirmBatch = empDb.batch();
  empConfirmBatch.set(empBizRef.collection("sales").doc(saleId), {
    businessId: BIZ_ID,
    branchId: BRANCH_ID,
    ownerId: OWNER_UID,
    memberUids: [OWNER_UID, EMPLOYEE_UID],
    paymentTransactionId: txId,
    idempotencyKey: "txn_5000",
    receiptNumber: "MP-20261219-800",
    items: [{ productId: COKE_ID, productName: "Coca-Cola", quantity: 5, unitPriceMmk: 1000, lineTotalMmk: 5000 }],
    itemCount: 5,
    subtotalMmk: 5000,
    discountMmk: 0,
    taxMmk: 0,
    serviceChargeMmk: 0,
    totalMmk: 5000,
    paymentMethod: "MM_QR",
    cashReceivedMmk: 5000,
    changeMmk: 0,
    status: "COMPLETED",
    cashierId: EMPLOYEE_UID,
    cashierName: "Ma Su",
    createdAt: pastDate(2000),
    updatedAt: pastDate(2000),
  });
  empConfirmBatch.update(empBizRef.collection("paymentTransactions").doc(txId), {
    status: "COMPLETED",
    confirmedBy: EMPLOYEE_UID,
    confirmedByName: "Ma Su",
    completedSaleId: saleId,
    receiptNumber: "MP-20261219-800",
    confirmedAt: pastDate(2000),
    updatedAt: pastDate(2000),
  });
  await assertFails(empConfirmBatch.commit());

  // Owner CAN atomically confirm MM QR payment, create Sale, and deduct stock 5 -> 0
  const confirmTs = pastDate(1500);
  const ownerConfirmBatch = ownerDb.batch();
  ownerConfirmBatch.update(ownerBizRef.collection("products").doc(COKE_ID), {
    stockQuantity: 0,
    updatedAt: confirmTs,
  });
  ownerConfirmBatch.set(ownerBizRef.collection("sales").doc(saleId), {
    businessId: BIZ_ID,
    branchId: BRANCH_ID,
    ownerId: OWNER_UID,
    memberUids: [OWNER_UID, EMPLOYEE_UID],
    paymentTransactionId: txId,
    idempotencyKey: "txn_5000",
    receiptNumber: "MP-20261219-801",
    items: [{ productId: COKE_ID, productName: "Coca-Cola", quantity: 5, unitPriceMmk: 1000, lineTotalMmk: 5000 }],
    itemCount: 5,
    subtotalMmk: 5000,
    discountMmk: 0,
    taxMmk: 0,
    serviceChargeMmk: 0,
    totalMmk: 5000,
    paymentMethod: "MM_QR",
    paymentReference: "MM QR • Verified by U Aung",
    cashReceivedMmk: 5000,
    splitCashMmk: 0,
    splitBankQrMmk: 0,
    changeMmk: 0,
    status: "COMPLETED",
    cashierId: OWNER_UID,
    cashierName: "Ma Su",
    refundedQuantities: {},
    completedAt: confirmTs,
    createdAt: confirmTs,
    updatedAt: confirmTs,
  });
  ownerConfirmBatch.update(ownerBizRef.collection("paymentTransactions").doc(txId), {
    status: "COMPLETED",
    confirmedBy: OWNER_UID,
    confirmedByName: "U Aung",
    completedSaleId: saleId,
    receiptNumber: "MP-20261219-801",
    confirmedAt: confirmTs,
    updatedAt: confirmTs,
  });
  await assertSucceeds(ownerConfirmBatch.commit());

  // Duplicate confirmation on already-COMPLETED transaction is rejected by rules
  await assertFails(
    ownerBizRef.collection("paymentTransactions").doc(txId).update({
      status: "COMPLETED",
      confirmedBy: OWNER_UID,
      confirmedByName: "U Aung",
      completedSaleId: saleId,
      receiptNumber: "MP-20261219-801",
      confirmedAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );
});

test("Cancelled pending MM QR payment is terminal and cannot be confirmed", async () => {
  await seedBusinessWithOwnerAndEmployee();
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const empDb = testEnv.authenticatedContext(EMPLOYEE_UID).firestore();
  const ts = pastDate(3000);
  const txId = "mmqr_cancel_test";
  const empBizRef = empDb.collection("businesses").doc(BIZ_ID);
  const ownerBizRef = ownerDb.collection("businesses").doc(BIZ_ID);

  await assertSucceeds(
    empBizRef.collection("paymentTransactions").doc(txId).set({
      businessId: BIZ_ID,
      branchId: BRANCH_ID,
      branchName: "Main Branch",
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID, EMPLOYEE_UID],
      saleDraftId: "sale_cancel_test",
      paymentMethod: "MM_QR",
      items: [{ productId: COKE_ID, productName: "Coca-Cola", quantity: 1, unitPriceMmk: 1000, lineTotalMmk: 1000 }],
      itemCount: 1,
      subtotalMmk: 1000,
      discountMmk: 0,
      taxMmk: 0,
      serviceChargeMmk: 0,
      amountMMK: 1000,
      status: "PENDING_CONFIRMATION",
      createdBy: EMPLOYEE_UID,
      createdByName: "Ma Su",
      idempotencyKey: "cancel_key_1",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Cancel pending payment succeeds
  await assertSucceeds(
    empBizRef.collection("paymentTransactions").doc(txId).update({
      status: "CANCELLED",
      cancelledBy: EMPLOYEE_UID,
      cancelReason: "Customer changed mind",
      updatedAt: pastDate(2000),
    })
  );

  // Confirming a CANCELLED transaction is denied
  await assertFails(
    ownerBizRef.collection("paymentTransactions").doc(txId).update({
      status: "COMPLETED",
      confirmedBy: OWNER_UID,
      confirmedByName: "U Aung",
      completedSaleId: "sale_cancel_test",
      receiptNumber: "MP-BAD",
      confirmedAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
});

test("Google Account Ownership & Multi-Owner Isolation: Owner A and Owner B are strictly isolated", async () => {
  const OWNER_A = "google_owner_a_001";
  const OWNER_B = "google_owner_b_002";
  const BIZ_A = "biz_owner_a";
  const BIZ_B = "biz_owner_b";
  const BRANCH_A = "branch_a_main";
  const BRANCH_B = "branch_b_main";
  const ts = pastDate(4000);

  const ownerADb = testEnv.authenticatedContext(OWNER_A, {
    email: "ownera@example.com",
    email_verified: true,
  }).firestore();
  const ownerBDb = testEnv.authenticatedContext(OWNER_B, {
    email: "ownerb@example.com",
    email_verified: true,
  }).firestore();

  // Owner A cannot forge mismatched ownerUid != ownerId
  await assertFails(
    ownerADb.collection("businesses").doc("biz_forged_uid").set({
      ownerId: OWNER_A,
      ownerUid: OWNER_B,
      ownerEmail: "ownera@example.com",
      status: "ACTIVE",
      memberUids: [OWNER_A],
      name: "Forged Shop",
      businessType: "Retail",
      address: "Yangon",
      phone: "09-111",
      currency: "MMK",
      joinCode: "BAD123",
      ownerName: "Owner A",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Owner A creates their business atomically with ownerUid, ownerEmail, status = ACTIVE + branch + product
  const batchA = ownerADb.batch();
  batchA.set(ownerADb.collection("businesses").doc(BIZ_A), {
    ownerId: OWNER_A,
    ownerUid: OWNER_A,
    ownerEmail: "ownera@example.com",
    status: "ACTIVE",
    memberUids: [OWNER_A],
    name: "Owner A Mini Mart",
    businessType: "Mini Mart",
    address: "Yangon",
    phone: "09-111111",
    currency: "MMK",
    joinCode: "OWNA01",
    ownerName: "Owner A",
    taxRatePercent: 0,
    serviceChargePercent: 0,
    createdAt: ts,
    updatedAt: ts,
  });
  batchA.set(ownerADb.collection("businesses").doc(BIZ_A).collection("members").doc(OWNER_A), {
    userId: OWNER_A,
    businessId: BIZ_A,
    ownerId: OWNER_A,
    memberUids: [OWNER_A],
    displayName: "Owner A",
    email: "ownera@example.com",
    role: "OWNER",
    branchId: BRANCH_A,
    active: true,
    canConfirmMmQr: true,
    canManagePaymentSettings: true,
    createdAt: ts,
    updatedAt: ts,
  });
  batchA.set(ownerADb.collection("businesses").doc(BIZ_A).collection("branches").doc(BRANCH_A), {
    businessId: BIZ_A,
    ownerId: OWNER_A,
    memberUids: [OWNER_A],
    name: "Main Branch A",
    address: "Yangon",
    phone: "09-111111",
    mainBranch: true,
    createdAt: ts,
    updatedAt: ts,
  });
  batchA.set(ownerADb.collection("businesses").doc(BIZ_A).collection("products").doc("prod_a_1"), {
    businessId: BIZ_A,
    branchId: BRANCH_A,
    ownerId: OWNER_A,
    memberUids: [OWNER_A],
    name: "Tea Mix",
    sku: "TEA-01",
    barcode: "8850001112223",
    category: "Beverages",
    purchasePriceMmk: 1500,
    sellingPriceMmk: 2500,
    stockQuantity: 20,
    minStockAlert: 5,
    active: true,
    createdAt: ts,
    updatedAt: ts,
  });
  await assertSucceeds(batchA.commit());

  // Owner B creates their own isolated business
  const batchB = ownerBDb.batch();
  batchB.set(ownerBDb.collection("businesses").doc(BIZ_B), {
    ownerId: OWNER_B,
    ownerUid: OWNER_B,
    ownerEmail: "ownerb@example.com",
    status: "ACTIVE",
    memberUids: [OWNER_B],
    name: "Owner B Bakery",
    businessType: "Bakery",
    address: "Mandalay",
    phone: "09-222222",
    currency: "MMK",
    joinCode: "OWNB02",
    ownerName: "Owner B",
    taxRatePercent: 0,
    serviceChargePercent: 0,
    createdAt: ts,
    updatedAt: ts,
  });
  batchB.set(ownerBDb.collection("businesses").doc(BIZ_B).collection("members").doc(OWNER_B), {
    userId: OWNER_B,
    businessId: BIZ_B,
    ownerId: OWNER_B,
    memberUids: [OWNER_B],
    displayName: "Owner B",
    email: "ownerb@example.com",
    role: "OWNER",
    branchId: BRANCH_B,
    active: true,
    canConfirmMmQr: true,
    canManagePaymentSettings: true,
    createdAt: ts,
    updatedAt: ts,
  });
  await assertSucceeds(batchB.commit());

  // Owner B is STRICTLY DENIED reading or writing Owner A's business, products, or settings
  await assertFails(ownerBDb.collection("businesses").doc(BIZ_A).get());
  await assertFails(
    ownerBDb.collection("businesses").doc(BIZ_A).update({
      name: "Hijacked Mart",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    ownerBDb.collection("businesses").doc(BIZ_A).collection("products").doc("prod_a_1").get()
  );
  await assertFails(
    ownerBDb.collection("businesses").doc(BIZ_A).collection("products").doc("prod_a_1").update({
      sellingPriceMmk: 1,
      updatedAt: pastDate(1000),
    })
  );

  // Owner A cannot change immutable ownerUid on update, but CAN update status/name
  await assertFails(
    ownerADb.collection("businesses").doc(BIZ_A).update({
      ownerUid: OWNER_B,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    ownerADb.collection("businesses").doc(BIZ_A).update({
      status: "ACTIVE",
      name: "Owner A Mini Mart Pro",
      updatedAt: pastDate(1000),
    })
  );

  // Owner A reads back all their intact records
  const bizASnap = await assertSucceeds(ownerADb.collection("businesses").doc(BIZ_A).get());
  if (bizASnap.data().ownerUid !== OWNER_A || bizASnap.data().status !== "ACTIVE") {
    throw new Error("Expected Owner A business ownership metadata to remain intact");
  }
  const prodASnap = await assertSucceeds(
    ownerADb.collection("businesses").doc(BIZ_A).collection("products").doc("prod_a_1").get()
  );
  if (prodASnap.data().stockQuantity !== 20) {
    throw new Error("Expected Owner A product stock to remain intact");
  }
});

test("Dual-Tablet Pairing Token Security: server-side expiry, one-time claim, role validation, and customer read-only isolation", async () => {
  await seedBusinessWithOwnerAndEmployee();
  const CUSTOMER_UID = "customer_tablet_uid_77";
  const SESSION_ID = "session_main_branch";
  const VALID_CODE = "PAIR88";
  const EXPIRED_CODE = "OLD999";
  const ts = pastDate(3000);
  const futureExpiryMs = Date.now() + 10 * 60 * 1000;
  const pastExpiryMs = Date.now() - 60 * 1000;

  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const customerDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();

  // Owner creates live POS session + customer display branding settings
  await assertSucceeds(
    ownerDb.collection("businesses").doc(BIZ_ID).collection("pos_sessions").doc(SESSION_ID).set({
      sessionId: SESSION_ID,
      businessId: BIZ_ID,
      branchId: BRANCH_ID,
      branchName: "Main Branch",
      businessName: "Yangon Demo Mart",
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID, EMPLOYEE_UID],
      authorizedCustomerUids: [],
      ownerDeviceId: "owner_tab_1",
      ownerDeviceName: "Galaxy Tab S9 Owner",
      customerDeviceId: "",
      customerDeviceName: "",
      pairingStatus: "PAIRING_PENDING",
      activePairingCode: VALID_CODE,
      displayState: "IDLE",
      activeTransactionId: "",
      items: [],
      itemCount: 0,
      subtotalMmk: 0,
      discountMmk: 0,
      taxMmk: 0,
      serviceChargeMmk: 0,
      grandTotalMmk: 0,
      selectedPaymentMethod: "",
      mmQrImageUrl: "",
      mmQrStatus: "",
      completedReceiptNumber: "",
      completedAmountMmk: 0,
      returnToIdleDelaySec: 5,
      ownerLastHeartbeatMs: Date.now(),
      customerLastHeartbeatMs: 0,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    ownerDb.collection("businesses").doc(BIZ_ID)
      .collection("customer_display_settings").doc(BRANCH_ID).set({
        businessId: BIZ_ID,
        branchId: BRANCH_ID,
        ownerId: OWNER_UID,
        memberUids: [OWNER_UID, EMPLOYEE_UID],
        authorizedCustomerUids: [],
        storeName: "Yangon Demo Mart",
        logoImageUrl: "",
        logoStoragePath: "",
        wallpaperImageUrl: "",
        wallpaperStoragePath: "",
        welcomeTextMy: "မင်္ဂလာပါ",
        welcomeTextEn: "Welcome",
        promoBannerText: "",
        themeStyle: "MIDNIGHT_GOLD",
        primaryColorHex: "#0B162C",
        accentColorHex: "#F59E0B",
        displayLanguage: "BILINGUAL",
        returnToIdleDelaySec: 5,
        operatingHoursEnabled: false,
        operatingStartHour: 8,
        operatingEndHour: 22,
        closedStoreMessage: "Store Closed",
        updatedAt: ts,
      })
  );

  // Owner creates one valid ACTIVE token and one EXPIRED token
  await assertSucceeds(
    ownerDb.collection("pos_pairing_tokens").doc(VALID_CODE).set({
      code: VALID_CODE,
      businessId: BIZ_ID,
      businessName: "Yangon Demo Mart",
      branchId: BRANCH_ID,
      branchName: "Main Branch",
      sessionId: SESSION_ID,
      ownerId: OWNER_UID,
      ownerDeviceId: "owner_tab_1",
      ownerDeviceName: "Galaxy Tab S9 Owner",
      ownerDeviceRole: "OWNER_POS",
      status: "ACTIVE",
      claimedByUid: "",
      claimedByDeviceId: "",
      claimedByDeviceName: "",
      claimedDeviceRole: "",
      expiresAtMs: futureExpiryMs,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    ownerDb.collection("pos_pairing_tokens").doc(EXPIRED_CODE).set({
      code: EXPIRED_CODE,
      businessId: BIZ_ID,
      businessName: "Yangon Demo Mart",
      branchId: BRANCH_ID,
      branchName: "Main Branch",
      sessionId: SESSION_ID,
      ownerId: OWNER_UID,
      ownerDeviceId: "owner_tab_1",
      ownerDeviceName: "Galaxy Tab S9 Owner",
      ownerDeviceRole: "OWNER_POS",
      status: "ACTIVE",
      claimedByUid: "",
      claimedByDeviceId: "",
      claimedByDeviceName: "",
      claimedDeviceRole: "",
      expiresAtMs: pastExpiryMs,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Listing pairing tokens is strictly forbidden
  await assertFails(customerDb.collection("pos_pairing_tokens").get());

  // Claiming an EXPIRED token is DENIED by server-side rule
  await assertFails(
    customerDb.collection("pos_pairing_tokens").doc(EXPIRED_CODE).update({
      status: "CLAIMED",
      claimedByUid: CUSTOMER_UID,
      claimedByDeviceId: "cust_tab_1",
      claimedByDeviceName: "Galaxy Tab A9 Customer",
      claimedDeviceRole: "CUSTOMER_DISPLAY",
      updatedAt: pastDate(500),
    })
  );

  // Claiming a valid token with invalid role OWNER_POS is DENIED
  await assertFails(
    customerDb.collection("pos_pairing_tokens").doc(VALID_CODE).update({
      status: "CLAIMED",
      claimedByUid: CUSTOMER_UID,
      claimedByDeviceId: "cust_tab_1",
      claimedByDeviceName: "Galaxy Tab A9 Customer",
      claimedDeviceRole: "OWNER_POS",
      updatedAt: pastDate(500),
    })
  );

  // Customer Display atomically claims the valid ACTIVE token and joins session + settings
  const claimTs = pastDate(500);
  const claimBatch = customerDb.batch();
  claimBatch.update(customerDb.collection("pos_pairing_tokens").doc(VALID_CODE), {
    status: "CLAIMED",
    claimedByUid: CUSTOMER_UID,
    claimedByDeviceId: "cust_tab_1",
    claimedByDeviceName: "Galaxy Tab A9 Customer",
    claimedDeviceRole: "CUSTOMER_DISPLAY",
    updatedAt: claimTs,
  });
  claimBatch.update(
    customerDb.collection("businesses").doc(BIZ_ID).collection("pos_sessions").doc(SESSION_ID),
    {
      authorizedCustomerUids: [CUSTOMER_UID],
      customerDeviceId: "cust_tab_1",
      customerDeviceName: "Galaxy Tab A9 Customer",
      pairingStatus: "PAIRED",
      customerLastHeartbeatMs: Date.now(),
      updatedAt: claimTs,
    }
  );
  claimBatch.update(
    customerDb.collection("businesses").doc(BIZ_ID).collection("customer_display_settings").doc(BRANCH_ID),
    {
      authorizedCustomerUids: [CUSTOMER_UID],
      updatedAt: claimTs,
    }
  );
  await assertSucceeds(claimBatch.commit());

  // Reusing an already-CLAIMED token is DENIED
  await assertFails(
    customerDb.collection("pos_pairing_tokens").doc(VALID_CODE).update({
      status: "CLAIMED",
      claimedByUid: CUSTOMER_UID,
      claimedByDeviceId: "cust_tab_2",
      claimedByDeviceName: "Replay Device",
      claimedDeviceRole: "CUSTOMER_DISPLAY",
      updatedAt: pastDate(200),
    })
  );

  // Paired Customer Display CAN read pos_sessions & send heartbeat
  await assertSucceeds(
    customerDb.collection("businesses").doc(BIZ_ID).collection("pos_sessions").doc(SESSION_ID).get()
  );
  await assertSucceeds(
    customerDb.collection("businesses").doc(BIZ_ID).collection("pos_sessions").doc(SESSION_ID).update({
      customerLastHeartbeatMs: Date.now(),
      updatedAt: pastDate(100),
    })
  );

  // Paired Customer Display is DENIED mutating checkout totals/items or reading private products/sales
  await assertFails(
    customerDb.collection("businesses").doc(BIZ_ID).collection("pos_sessions").doc(SESSION_ID).update({
      grandTotalMmk: 0,
      discountMmk: 99999,
      updatedAt: pastDate(50),
    })
  );
  await assertFails(
    customerDb.collection("businesses").doc(BIZ_ID).collection("products").doc(COKE_ID).get()
  );
});

test("Premium Dual-Tablet Checkout Events & Custom Thank-You Screen Settings Security Rules", async () => {
  await seedBusinessWithOwnerAndEmployee();
  const CUSTOMER_UID = "customer_display_neon_88";
  const SESSION_ID = "session_neon_checkout";
  const ts = pastDate(2000);

  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const employeeDb = testEnv.authenticatedContext(EMPLOYEE_UID).firestore();
  const customerDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();

  // Owner saves custom Thank-You screen settings (Myanmar/English message, 5s duration, Neon Navy theme)
  await assertSucceeds(
    ownerDb.collection("businesses").doc(BIZ_ID)
      .collection("customer_display_settings").doc(BRANCH_ID).set({
        businessId: BIZ_ID,
        branchId: BRANCH_ID,
        ownerId: OWNER_UID,
        memberUids: [OWNER_UID, EMPLOYEE_UID],
        authorizedCustomerUids: [CUSTOMER_UID],
        storeName: "My POS Flagship",
        logoImageUrl: "",
        logoStoragePath: "",
        wallpaperImageUrl: "",
        wallpaperStoragePath: "",
        welcomeTextMy: "မင်္ဂလာပါ",
        welcomeTextEn: "Welcome",
        promoBannerText: "",
        themeStyle: "ROYAL_NAVY",
        primaryColorHex: "#07142B",
        accentColorHex: "#38BDF8",
        displayLanguage: "BILINGUAL",
        returnToIdleDelaySec: 5,
        thankYouMessageMy: "နောက်တစ်ကြိမ် ထပ်မံကြွရောက်ပါ။",
        thankYouMessageEn: "See you again soon!",
        thankYouDurationSec: 5,
        thankYouShowStoreLogo: true,
        thankYouShowBusinessName: true,
        thankYouAnimationStyle: "NEON_RING_CHECK",
        thankYouBackgroundTheme: "DEEP_NAVY_NEON",
        thankYouBorderColorHex: "#38BDF8",
        thankYouTextColorHex: "#FFFFFF",
        thankYouAnimationIntensity: "BALANCED",
        operatingHoursEnabled: false,
        operatingStartHour: 8,
        operatingEndHour: 22,
        closedStoreMessage: "Store Closed",
        updatedAt: ts,
      })
  );

  // Paired Customer Display CAN read custom Thank-You settings
  const settingsSnap = await assertSucceeds(
    customerDb.collection("businesses").doc(BIZ_ID)
      .collection("customer_display_settings").doc(BRANCH_ID).get()
  );
  if (settingsSnap.data().thankYouDurationSec !== 5) {
    throw new Error("Expected paired customer display to read thankYouDurationSec=5");
  }

  // Invalid Thank-You duration (0s or 99s) is REJECTED by schema rules
  await assertFails(
    ownerDb.collection("businesses").doc(BIZ_ID)
      .collection("customer_display_settings").doc(BRANCH_ID).update({
        thankYouDurationSec: 0,
        updatedAt: pastDate(1000),
      })
  );
  await assertFails(
    ownerDb.collection("businesses").doc(BIZ_ID)
      .collection("customer_display_settings").doc(BRANCH_ID).update({
        thankYouDurationSec: 99,
        updatedAt: pastDate(1000),
      })
  );

  // Employee and Customer Display CANNOT modify Thank-You customization settings
  await assertFails(
    employeeDb.collection("businesses").doc(BIZ_ID)
      .collection("customer_display_settings").doc(BRANCH_ID).update({
        thankYouMessageMy: "Hacked message",
        updatedAt: pastDate(900),
      })
  );
  await assertFails(
    customerDb.collection("businesses").doc(BIZ_ID)
      .collection("customer_display_settings").doc(BRANCH_ID).update({
        thankYouMessageMy: "Tampered by customer tablet",
        updatedAt: pastDate(800),
      })
  );

  // Owner publishes full real-time PAYMENT_COMPLETED event envelope on pos_sessions
  await assertSucceeds(
    ownerDb.collection("businesses").doc(BIZ_ID).collection("pos_sessions").doc(SESSION_ID).set({
      sessionId: SESSION_ID,
      businessId: BIZ_ID,
      branchId: BRANCH_ID,
      branchName: "Main Branch",
      businessName: "My POS Flagship",
      ownerId: OWNER_UID,
      memberUids: [OWNER_UID, EMPLOYEE_UID],
      authorizedCustomerUids: [CUSTOMER_UID],
      ownerDeviceId: "owner_tab_1",
      ownerDeviceName: "Owner POS",
      customerDeviceId: "cust_tab_1",
      customerDeviceName: "Customer Display",
      devicePairId: `${BIZ_ID}_${BRANCH_ID}_${SESSION_ID}`,
      pairingStatus: "PAIRED",
      activePairingCode: "",
      displayState: "PAYMENT_COMPLETED",
      displayStage: "PAYMENT_COMPLETED",
      activeTransactionId: "MP-20261223-999",
      lastEventId: "evt_10_PAYMENT_COMPLETED_abcd1234",
      lastEventType: "PAYMENT_COMPLETED",
      lastEventTimestampMs: Date.now(),
      lastEventSequence: 10,
      payloadVersion: 2,
      paymentStatus: "CONFIRMED",
      paymentNotice: "",
      serverConfirmed: true,
      sessionExpiresAtMs: 0,
      items: [],
      itemCount: 0,
      subtotalMmk: 15000,
      discountMmk: 0,
      taxMmk: 0,
      serviceChargeMmk: 0,
      grandTotalMmk: 15000,
      selectedPaymentMethod: "MM_QR",
      mmQrImageUrl: "",
      mmQrStatus: "",
      completedReceiptNumber: "MP-20261223-999",
      completedAmountMmk: 15000,
      returnToIdleDelaySec: 3,
      ownerLastHeartbeatMs: Date.now(),
      customerLastHeartbeatMs: Date.now(),
      updatedAt: ts,
    })
  );

  // Customer Display CANNOT forge PAYMENT_COMPLETED or serverConfirmed=true
  await assertFails(
    customerDb.collection("businesses").doc(BIZ_ID).collection("pos_sessions").doc(SESSION_ID).update({
      displayStage: "THANK_YOU",
      serverConfirmed: true,
      lastEventType: "PAYMENT_COMPLETED",
      updatedAt: pastDate(200),
    })
  );
});

test("16. BI Upgrade Collections: Suppliers, Purchases, Expenses, Customers, Audit Logs & COGS Sales enforce shop isolation & RBAC", async () => {
  await seedBusinessWithOwnerAndEmployee(true);
  const ownerDb = testEnv.authenticatedContext(OWNER_UID, { email: "owner@mypos.mm", email_verified: true }).firestore();
  const employeeDb = testEnv.authenticatedContext(EMPLOYEE_UID, { email: "cashier@mypos.mm", email_verified: true }).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID, { email: "outsider@other.mm", email_verified: true }).firestore();
  const ts = pastDate(5000);
  const memberUids = [OWNER_UID, EMPLOYEE_UID];

  // 1. Owner creates Supplier; Employee and Outsider cannot create/read (outsider)
  await assertSucceeds(
    ownerDb.collection("businesses").doc(BIZ_ID).collection("suppliers").doc("sup_001").set({
      businessId: BIZ_ID,
      ownerId: OWNER_UID,
      memberUids,
      name: "Yangon Wholesale Co.",
      phone: "09-555111222",
      email: "orders@ygnwholesale.mm",
      address: "Hlaing Township, Yangon",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(employeeDb.collection("businesses").doc(BIZ_ID).collection("suppliers").doc("sup_001").get());
  await assertFails(outsiderDb.collection("businesses").doc(BIZ_ID).collection("suppliers").doc("sup_001").get());
  await assertFails(
    employeeDb.collection("businesses").doc(BIZ_ID).collection("suppliers").doc("sup_002").set({
      businessId: BIZ_ID,
      ownerId: OWNER_UID,
      memberUids,
      name: "Unauthorized Supplier",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 2. Owner records Stock Purchase (separated from Operating Expenses); immutable delete blocked
  await assertSucceeds(
    ownerDb.collection("businesses").doc(BIZ_ID).collection("purchases").doc("pur_001").set({
      businessId: BIZ_ID,
      branchId: BRANCH_ID,
      ownerId: OWNER_UID,
      memberUids,
      supplierId: "sup_001",
      supplierName: "Yangon Wholesale Co.",
      invoiceNumber: "INV-2026-001",
      items: [{ productId: COKE_ID, productName: "Coca-Cola", quantity: 10, unitCostMmk: 5000, lineTotalMmk: 50000 }],
      totalCostMmk: 50000,
      paidAmountMmk: 30000,
      outstandingAmountMmk: 20000,
      paymentStatus: "PARTIAL",
      recordedBy: OWNER_UID,
      recordedByName: "U Aung",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Owner settles remaining supplier balance
  await assertSucceeds(
    ownerDb.collection("businesses").doc(BIZ_ID).collection("purchases").doc("pur_001").update({
      paidAmountMmk: 50000,
      outstandingAmountMmk: 0,
      paymentStatus: "PAID",
      updatedAt: pastDate(2000),
    })
  );
  // Nobody can delete purchase ledger entry; Outsider cannot read
  await assertFails(ownerDb.collection("businesses").doc(BIZ_ID).collection("purchases").doc("pur_001").delete());
  await assertFails(outsiderDb.collection("businesses").doc(BIZ_ID).collection("purchases").doc("pur_001").get());

  // 3. Owner records Operating Expense; Employee & Outsider blocked from writing
  await assertSucceeds(
    ownerDb.collection("businesses").doc(BIZ_ID).collection("expenses").doc("exp_001").set({
      businessId: BIZ_ID,
      branchId: BRANCH_ID,
      ownerId: OWNER_UID,
      memberUids,
      category: "RENT",
      title: "December Shop Rent",
      amountMmk: 2000,
      paymentMethod: "CASH",
      incurredAtMs: Date.now() - 4000,
      recordedBy: OWNER_UID,
      recordedByName: "U Aung",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    employeeDb.collection("businesses").doc(BIZ_ID).collection("expenses").doc("exp_002").set({
      businessId: BIZ_ID,
      branchId: BRANCH_ID,
      ownerId: OWNER_UID,
      memberUids,
      category: "UTILITIES",
      title: "Unauthorized Expense",
      amountMmk: 1000,
      recordedBy: EMPLOYEE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(outsiderDb.collection("businesses").doc(BIZ_ID).collection("expenses").doc("exp_001").get());

  // 4. Member creates Customer & immutable Audit Log; Outsider denied
  await assertSucceeds(
    employeeDb.collection("businesses").doc(BIZ_ID).collection("customers").doc("cust_001").set({
      businessId: BIZ_ID,
      ownerId: OWNER_UID,
      memberUids,
      name: "Daw Mya",
      phone: "09-777888999",
      totalSpentMmk: 16000,
      visitCount: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(outsiderDb.collection("businesses").doc(BIZ_ID).collection("customers").doc("cust_001").get());

  await assertSucceeds(
    ownerDb.collection("businesses").doc(BIZ_ID).collection("audit_logs").doc("log_001").set({
      businessId: BIZ_ID,
      branchId: BRANCH_ID,
      ownerId: OWNER_UID,
      memberUids,
      actorUid: OWNER_UID,
      actorName: "U Aung",
      action: "PURCHASE_RECORDED",
      entityType: "PURCHASE",
      entityId: "pur_001",
      summary: "Recorded 10 units @ 5,000 MMK",
      createdAt: ts,
    })
  );
  // Audit logs are strictly append-only (no update/delete)
  await assertFails(
    ownerDb.collection("businesses").doc(BIZ_ID).collection("audit_logs").doc("log_001").update({ summary: "Tampered" })
  );
  await assertFails(ownerDb.collection("businesses").doc(BIZ_ID).collection("audit_logs").doc("log_001").delete());

  // 5. COGS-enriched Sale succeeds with unitCostMmk and totalCogsMmk
  await assertSucceeds(
    ownerDb.collection("businesses").doc(BIZ_ID).collection("sales").doc("sale_cogs_001").set({
      businessId: BIZ_ID,
      branchId: BRANCH_ID,
      ownerId: OWNER_UID,
      memberUids,
      receiptNumber: "MP-20261228-1001",
      items: [{ productId: COKE_ID, productName: "Coca-Cola", barcode: "5449000000996", quantity: 2, unitPriceMmk: 8000, unitCostMmk: 5000, lineTotalMmk: 16000, cogsMmk: 10000 }],
      itemCount: 2,
      subtotalMmk: 16000,
      discountMmk: 0,
      taxMmk: 0,
      serviceChargeMmk: 0,
      totalMmk: 16000,
      totalCogsMmk: 10000,
      paymentMethod: "CASH",
      cashReceivedMmk: 20000,
      changeMmk: 4000,
      status: "COMPLETED",
      cashierId: OWNER_UID,
      cashierName: "U Aung",
      createdAt: ts,
      updatedAt: ts,
    })
  );
});




