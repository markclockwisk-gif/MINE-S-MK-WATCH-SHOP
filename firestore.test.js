const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_01";
const BOB_UID = "bob_uid_02";
const ADMIN_UID = "admin_uid_99";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validDeliveryAddress(name = "Alice Reyes") {
  return {
    fullName: name,
    contactNumber: "09171234567",
    houseNumber: "12B",
    streetName: "Rizal Ave",
    purokSitio: "Purok 3",
    barangay: "San Isidro",
    cityMunicipality: "Makati City",
    province: "Metro Manila",
    zipCode: "1234",
    fullAddress: "12B, Rizal Ave, Purok 3, Brgy. San Isidro, Makati City, Metro Manila, 1234",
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

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("products").where("published", "==", true).get());
  await assertFails(unauthDb.collection("orders").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
});

test("Customer cannot escalate role or register as admin", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const now = new Date(Date.now() - 1000);

  // Role 'admin' rejected on /users/{uid}
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Alice Reyes",
      email: "alice@example.com",
      role: "admin",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid customer profile creation succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Alice Reyes",
      email: "alice@example.com",
      role: "customer",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Creating own /admins doc fails
  await assertFails(
    aliceDb.collection("admins").doc(ALICE_UID).set({
      adminId: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Products: admin CRUD succeeds; customers only list published and cannot edit prices", async () => {
  const now = new Date(Date.now() - 2000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("admins").doc(ADMIN_UID).set({
      adminId: ADMIN_UID,
      email: "admin@mkshop.ph",
      displayName: "Admin",
      active: true,
      createdAt: now,
      updatedAt: now,
    });
  });

  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  await assertSucceeds(
    adminDb.collection("products").doc("prod_1").set({
      name: "Emerald Shirt",
      description: "Linen shirt",
      price: 899,
      stock: 10,
      category: "Clothing",
      images: ["https://example.com/a.jpg"],
      published: true,
      featured: true,
      newArrival: true,
      bestSeller: false,
      soldCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Customer filtered published query succeeds; unfiltered fails
  await assertSucceeds(aliceDb.collection("products").where("published", "==", true).get());
  await assertFails(aliceDb.collection("products").get());

  // Customer cannot tamper with price
  await assertFails(
    aliceDb.collection("products").doc("prod_1").update({
      price: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Customer atomic checkout stock decrement succeeds (no negative stock)
  await assertSucceeds(
    aliceDb.collection("products").doc("prod_1").update({
      stock: 8,
      soldCount: 2,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Customer cannot make stock negative
  await assertFails(
    aliceDb.collection("products").doc("prod_1").update({
      stock: -1,
      soldCount: 11,
      updatedAt: new Date(Date.now() - 400),
    })
  );
});

test("Orders: customer can create PENDING unverified order and read own; only admin can verify GCash or change order status", async () => {
  const now = new Date(Date.now() - 2000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("admins").doc(ADMIN_UID).set({
      adminId: ADMIN_UID,
      email: "admin@mkshop.ph",
      displayName: "Admin",
      active: true,
      createdAt: now,
      updatedAt: now,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();

  // Customer cannot create pre-verified GCash order
  await assertFails(
    aliceDb.collection("orders").doc("ord_bad").set({
      orderNumber: "MK-20261211-BAD",
      userId: ALICE_UID,
      customerName: "Alice Reyes",
      customerEmail: "alice@example.com",
      contactNumber: "09171234567",
      deliveryAddress: validDeliveryAddress(),
      items: [{ productId: "prod_1", productName: "Shirt", productImage: "", unitPrice: 899, quantity: 1, subtotal: 899 }],
      subtotalAmount: 899,
      shippingFee: 85,
      totalAmount: 984,
      paymentMethod: "GCASH",
      paymentStatus: "VERIFIED",
      paymentVerified: true,
      orderStatus: "CONFIRMED",
      statusUpdatedAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid customer GCash order creation
  await assertSucceeds(
    aliceDb.collection("orders").doc("ord_1").set({
      orderNumber: "MK-20261211-0001",
      userId: ALICE_UID,
      customerName: "Alice Reyes",
      customerEmail: "alice@example.com",
      contactNumber: "09171234567",
      deliveryAddress: validDeliveryAddress(),
      items: [{ productId: "prod_1", productName: "Shirt", productImage: "", unitPrice: 899, quantity: 1, subtotal: 899 }],
      subtotalAmount: 899,
      shippingFee: 85,
      totalAmount: 984,
      paymentMethod: "GCASH",
      paymentStatus: "PENDING_VERIFICATION",
      paymentVerified: false,
      paymentReferenceNumber: "9012345678901",
      paymentProofImage: "data:image/jpeg;base64,abc",
      orderStatus: "PENDING",
      statusUpdatedAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice can list her own orders; Bob cannot read Alice's order or list all orders
  await assertSucceeds(aliceDb.collection("orders").where("userId", "==", ALICE_UID).get());
  await assertFails(bobDb.collection("orders").doc("ord_1").get());
  await assertFails(bobDb.collection("orders").get());

  // Customer cannot self-verify GCash or mark Delivered
  await assertFails(
    aliceDb.collection("orders").doc("ord_1").update({
      paymentStatus: "VERIFIED",
      paymentVerified: true,
      orderStatus: "CONFIRMED",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Admin can verify payment and confirm order
  await assertSucceeds(
    adminDb.collection("orders").doc("ord_1").update({
      paymentStatus: "VERIFIED",
      paymentVerified: true,
      orderStatus: "CONFIRMED",
      verifiedByAdminUid: ADMIN_UID,
      verifiedByAdminEmail: "admin@mkshop.ph",
      statusUpdatedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Official admin email (verified) and custom-claim admin succeed; spoofed or unauthorized Gmail fails", async () => {
  const now = new Date(Date.now() - 2000);

  // Authorized official admin with email_verified: true
  const officialAdminDb = testEnv.authenticatedContext("official_admin_uid", {
    email: "casinoplusincphilippines@gmail.com",
    email_verified: true,
  }).firestore();

  // Spoofed official admin with email_verified: false
  const spoofedAdminDb = testEnv.authenticatedContext("spoof_uid", {
    email: "casinoplusincphilippines@gmail.com",
    email_verified: false,
  }).firestore();

  // Unauthorized Gmail account (and old email)
  const otherGmailDb = testEnv.authenticatedContext("other_gmail_uid", {
    email: "otheruser@gmail.com",
    email_verified: true,
  }).firestore();

  // Firebase Auth custom claim admin
  const customClaimAdminDb = testEnv.authenticatedContext("claim_admin_uid", {
    email: "delegate@gmail.com",
    email_verified: true,
    admin: true,
  }).firestore();

  // Official verified admin can list /admins, create products, list all orders, update settings
  await assertSucceeds(officialAdminDb.collection("admins").limit(1).get());
  await assertSucceeds(
    officialAdminDb.collection("products").doc("watch_1").set({
      name: "MK Chronograph Rose Gold",
      description: "Classic timepiece",
      price: 4999,
      stock: 5,
      category: "Accessories",
      images: ["https://example.com/watch.jpg"],
      published: true,
      featured: true,
      newArrival: true,
      bestSeller: true,
      soldCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(officialAdminDb.collection("orders").get());

  // Custom-claim admin can also list /admins and all orders
  await assertSucceeds(customClaimAdminDb.collection("admins").limit(1).get());
  await assertSucceeds(customClaimAdminDb.collection("orders").get());

  // Spoofed unverified email and unauthorized Gmail are denied
  await assertFails(spoofedAdminDb.collection("admins").limit(1).get());
  await assertFails(spoofedAdminDb.collection("orders").get());
  await assertFails(otherGmailDb.collection("admins").limit(1).get());
  await assertFails(otherGmailDb.collection("orders").get());
  await assertFails(otherGmailDb.collection("users").get());
  await assertFails(
    otherGmailDb.collection("app_settings").doc("store_config").set({
      gcashNumber: "09170000000",
      gcashAccountName: "Attacker",
      gcashInstructions: "Send money here",
      shippingFee: 0,
      freeShippingMinimum: 0,
      updatedAt: now,
    })
  );

  // Deactivated /admins doc cannot access admin privileges
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("admins").doc("inactive_uid").set({
      adminId: "inactive_uid",
      email: "inactive@gmail.com",
      displayName: "Inactive Admin",
      active: false,
      createdAt: now,
      updatedAt: now,
    });
  });
  const inactiveDb = testEnv.authenticatedContext("inactive_uid", {
    email: "inactive@gmail.com",
    email_verified: true,
  }).firestore();
  await assertFails(inactiveDb.collection("admins").limit(1).get());
  await assertFails(inactiveDb.collection("orders").get());
});

