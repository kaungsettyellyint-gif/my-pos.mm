# My POS — Cross-Platform Technical Architecture

## 1. System Overview
My POS is a multi-tenant retail POS, inventory, dual-tablet checkout, and executive Business Intelligence ecosystem spanning **Android (Native Kotlin + Jetpack Compose)**, **iOS (Installable PWA)**, and **PC / Desktop Web (React + TypeScript + Vite)** backed by a single unified Firebase project and named Cloud Firestore database.

- **Android Application ID (Preserved)**: `com.aistudio.mypos.mkrqvx` (Namespace: `com.example`)
- **Shared Firebase Project**: `gen-lang-client-0610401638`
- **Shared Named Cloud Firestore Database**: `ai-studio-android-mypos-c516a5cc-dfd5-410e-a932-004b1265fbd1`
- **Shared Firebase Storage Bucket**: `gen-lang-client-0610401638.firebasestorage.app`
- **Web / iOS PWA Deployment Target**: Cloudflare Pages (`web/wrangler.toml` → project `my-pos`, output `web/dist`)

---

## 2. Shared Data & Real-Time Synchronization Architecture
Both Android (`FirebaseFirestore.getInstance(app, databaseId)`) and Web (`initializeFirestore(app, { localCache: persistentLocalCache(...) }, databaseId)`) connect to the **exact same named Firestore database** and authenticate with **Google Sign-In** (Jetpack Credential Manager on Android; Firebase Popup + iOS Standalone Redirect fallback on Web).

### Multi-Tenant Isolation Model
Every business document carries `ownerId`, `memberUids: string[]`, and `roles: Record<uid, "OWNER" | "MANAGER" | "CASHIER">`. Every child document (`branches`, `products`, `sales`, `stock_movements`, `business_payment_settings`, `payment_transactions`, `suppliers`, `purchases`, `expenses`, `customers`, `audit_logs`, `pos_display_sessions`) repeats `businessId`, `ownerId`, and `memberUids` and is enforced by zero-trust Firestore Security Rules (`firestore.rules`).

### Offline Resilience & Idempotency
- **Android**: Room durable offline queues (`PendingMmQrConfirmationEntity`, local sync worker) + Firestore offline persistence + deterministic sale/payment document IDs (`mmqr_<txId>`).
- **Web / iOS PWA**:
  - Service Worker (`/web/public/sw.js`) caches the application shell and `/offline.html` while passing Firebase/Google endpoints straight through.
  - Firestore multi-tab persistent cache keeps catalog/sales readable offline.
  - IndexedDB Offline Sale Queue (`/web/src/lib/offlineQueue.ts`) stores offline sales with idempotency keys and replays them atomically via `runTransaction` when `window.online` fires.

---

## 3. Financial Accounting & Business Intelligence Engine
Implemented identically on Android (`BusinessAnalyticsEngine.kt`) and Web (`web/src/lib/analyticsEngine.ts`):

1. **Frozen Point-of-Sale COGS**:
   - Every completed sale captures `unitCostMmk` and `cogsMmk` per line item plus `totalCogsMmk` on the sale document at checkout/confirmation time.
   - Future changes to a product's purchase cost never mutate historical profit calculations.
   - Legacy sales created before this upgrade safely fall back to the product's current `purchasePriceMmk`.
2. **Auditable P&L Formulas**:
   - `Net Sales = Gross Revenue − Discounts − Refunds`
   - `Gross Profit = Net Sales − COGS`
   - `Gross Margin % = (Gross Profit / Net Sales) × 100`
   - `Net Profit / Loss = Gross Profit − Operating Expenses`
   - `Net Margin % = (Net Profit / Net Sales) × 100`
3. **Strict Separation of Stock Purchases vs. Operating Expenses**:
   - Stock purchases (`purchases` collection) increase inventory valuation (asset acquisition) and update weighted-average cost (`(prevStock * prevCost + qty * unitCost) / newStock`) plus `PURCHASE` stock movements. They are **never** double-counted into Operating Expenses (`expenses` collection).
4. **Pending MM QR Exclusion**:
   - Unconfirmed `payment_transactions` with `status == "PENDING"` are audited separately (`excludedPendingMmQrCount`, `excludedPendingMmQrMmk`) and **never** counted in revenue, COGS, or profit until confirmed by an authorized Owner/Manager.
5. **Partial & Full Refunds**:
   - Atomically restore stock, write `REFUND` stock movements, update `refundedQuantity` per line item and `refundedAmountMmk` on the sale, and reverse proportional COGS.

---

## 4. Report Export Pipeline (12 Executive Reports × 4 Formats)
Both Android (`ReportExporter.kt` + `FileProvider`) and Web (`web/src/lib/reportExporter.ts`) support all 12 report types:
- `DAILY_SALES`, `WEEKLY_SALES`, `MONTHLY_SALES`, `QUARTERLY_REPORT`, `ANNUAL_REPORT`, `PROFIT_AND_LOSS`, `PRODUCT_PERFORMANCE`, `INVENTORY_VALUATION`, `PURCHASE_AND_SUPPLIER`, `OPERATING_EXPENSES`, `PAYMENT_METHOD_SUMMARY`, `COMPLETE_BUSINESS_SUMMARY`.

Supported output formats:
- **PDF**: Printable A4 report with Navy/Gold executive header, P&L table, and detail rows (Android native `PdfDocument` with pure-Kotlin PDF 1.4 fallback; Web `jsPDF` + `jspdf-autotable`).
- **Excel (.xlsx)**: Multi-sheet OpenXML workbook (`Profit_and_Loss`, `Product_Performance`, `Sales_Transactions`, `Purchases_Suppliers`, `Operating_Expenses`, `Payment_Methods`).
- **CSV**: UTF-8 with BOM (`\uFEFF`) so Burmese Unicode renders cleanly in Microsoft Excel.
- **Chart PNG**: High-resolution visual chart image (`1200×720` Android / `1280×720` Web).

---

## 5. Security & Cloudflare Pages Configuration
- **No hardcoded secrets**: Web Firebase credentials are loaded strictly via `import.meta.env.VITE_FIREBASE_*` (`web/.env.example`).
- **Cloudflare Pages Headers (`web/public/_headers`)**: Enforces HSTS, `X-Content-Type-Options: nosniff`, `Referrer-Policy`, `Service-Worker-Allowed: /`, immutable `/assets/*` caching, `no-store` on `/sw.js`, and a strict Content Security Policy permitting Firebase Auth/Firestore/Storage and Google Sign-In.
- **SPA Routing (`web/public/_redirects`)**: `/* /index.html 200`.
