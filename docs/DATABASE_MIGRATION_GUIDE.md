# My POS — Zero-Downtime Database Migration & Deployment Guide

## 1. Backward Compatibility Guarantee
This upgrade is **100% additive and non-destructive**. Existing businesses, branches, products, inventory counts, historical sales, MM QR settings, payment transactions, and Google user memberships remain completely untouched in the live named Cloud Firestore database (`ai-studio-android-mypos-c516a5cc-dfd5-410e-a932-004b1265fbd1`).

### Additive Field Changes on Existing Collections
| Collection | New Optional Fields | Fallback for Existing Documents |
|---|---|---|
| `businesses` | `currency` (`"MMK"`), `timezone` (`"Asia/Yangon"`) | Defaults to `"MMK"` and `"Asia/Yangon"` in app models |
| `sales` | `totalCogsMmk`, `refundedAmountMmk`, `customerId`, `customerName`, `items[].unitCostMmk`, `items[].cogsMmk` | Analytics engine falls back to `product.purchasePriceMmk` for legacy sales where `unitCostMmk == 0` |
| `stock_movements` | New `type` enum values `PURCHASE` & `DAMAGED`, optional `unitCostMmk` | Existing `INITIAL`, `SALE`, `RESTOCK`, `ADJUSTMENT`, `REFUND` unchanged |

### New Multi-Tenant Collections (Shop-Isolated)
All 5 new collections enforce `businessId`, `ownerId`, and `memberUids` matching existing shop memberships:
1. `suppliers` — Supplier directory & contact details
2. `purchases` — Stock purchase invoices, paid amounts, and `outstandingAmountMmk` supplier payables
3. `expenses` — Operating expenses (`RENT`, `UTILITIES`, `SALARIES`, `MARKETING`, `SUPPLIES`, `TRANSPORT`, `MAINTENANCE`, `TAX_FEE`, `OTHER`)
4. `customers` — Customer CRM records (`totalSpentMmk`, `visitCount`)
5. `audit_logs` — Immutable financial & inventory audit trail

---

## 2. Firestore Security Rules & Composite Indexes
- **Rules File**: `/firestore.rules` (Already validated with 16/16 emulator tests passing and **deployed live** to `gen-lang-client-0610401638`).
- **Indexes File**: `/firestore.indexes.json` — Composite indexes for `businessId` + timestamp queries on `purchases`, `expenses`, `suppliers`, `customers`, and `audit_logs`.

To re-verify rules locally against the Firebase Emulator:
```bash
firebase emulators:exec --only firestore "node --test firestore.test.js"
```

To deploy updated composite indexes to the named database if needed:
```bash
firebase deploy --only firestore:indexes --project gen-lang-client-0610401638
```

---

## 3. Deploying the Web / iOS PWA to Cloudflare Pages (`https://my-pos.pages.dev`)
1. In **Firebase Console → Project Settings → Your apps**, register (or reuse) a **Web App** in project `gen-lang-client-0610401638` and copy its `apiKey` and `appId`.
2. In **Firebase Console → Authentication → Settings → Authorized domains**, add `my-pos.pages.dev` (and any custom domain).
3. In **Cloudflare Pages → my-pos → Settings → Environment variables**, configure:
   - `VITE_FIREBASE_API_KEY`
   - `VITE_FIREBASE_AUTH_DOMAIN=gen-lang-client-0610401638.firebaseapp.com`
   - `VITE_FIREBASE_PROJECT_ID=gen-lang-client-0610401638`
   - `VITE_FIREBASE_STORAGE_BUCKET=gen-lang-client-0610401638.firebasestorage.app`
   - `VITE_FIREBASE_MESSAGING_SENDER_ID=625778071137`
   - `VITE_FIREBASE_APP_ID`
   - `VITE_FIREBASE_FIRESTORE_DATABASE_ID=ai-studio-android-mypos-c516a5cc-dfd5-410e-a932-004b1265fbd1`
4. Build and deploy:
   ```bash
   cd web
   npm ci
   npm run build
   npx wrangler pages deploy dist --project-name=my-pos
   ```

---

## 4. Android Play Store Release Checklist
- **Package Name (DO NOT CHANGE)**: `com.aistudio.mypos.mkrqvx`
- **Current Version**: `versionCode = 10`, `versionName = "10.0"` (increment `versionCode` strictly above your latest Play Console release before uploading).
- Build signed AAB with your Play Console upload keystore configured in CI/local signing properties:
  ```bash
  ./gradlew :app:bundleRelease --no-daemon
  ```

---

## 5. Rollback Procedure
Because all schema changes are additive:
- Rolling back Android or Web to an earlier build will not break existing collections (`businesses`, `products`, `sales`, `stock_movements`, `payment_transactions`).
- Older Android clients safely ignore unknown optional fields (`totalCogsMmk`, `refundedAmountMmk`, `currency`) via `@IgnoreExtraProperties` / default values.
- If rules ever need rollback, restore the prior revision in **Firebase Console → Firestore → Rules → Version history**.
