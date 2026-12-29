import {
  collection,
  deleteDoc,
  doc,
  onSnapshot,
  query,
  runTransaction,
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
  where,
  type Unsubscribe,
} from 'firebase/firestore';
import type { User } from 'firebase/auth';
import { firestoreDb } from '../firebase';
import type {
  AuditLogEntry,
  Branch,
  Business,
  BusinessPaymentSettings,
  CartItem,
  CustomerRecord,
  ExpenseCategory,
  OperatingExpense,
  PaymentMethod,
  PaymentTransaction,
  Product,
  Purchase,
  PurchaseItem,
  Sale,
  SaleItem,
  StockMovement,
  Supplier,
} from '../types/pos';

function toMs(val: unknown): number {
  if (!val) return 0;
  if (typeof val === 'number') return val;
  if (val instanceof Timestamp) return val.toMillis();
  if (typeof (val as { toMillis?: () => number }).toMillis === 'function') {
    return (val as { toMillis: () => number }).toMillis();
  }
  return 0;
}

function getDb() {
  if (!firestoreDb) throw new Error('Firebase Firestore is not configured.');
  return firestoreDb;
}

export function subscribeUserBusinesses(
  uid: string,
  onData: (businesses: Business[]) => void,
  onError?: (err: Error) => void
): Unsubscribe {
  const db = getDb();
  const q = query(collection(db, 'businesses'), where('memberUids', 'array-contains', uid));
  return onSnapshot(
    q,
    (snap) => {
      const list: Business[] = snap.docs
        .map((d) => {
          const data = d.data();
          return {
            id: d.id,
            name: String(data.name ?? ''),
            businessType: String(data.businessType ?? 'Retail'),
            address: String(data.address ?? ''),
            phone: String(data.phone ?? ''),
            ownerId: String(data.ownerId ?? ''),
            ownerName: String(data.ownerName ?? ''),
            ownerEmail: String(data.ownerEmail ?? ''),
            memberUids: Array.isArray(data.memberUids) ? data.memberUids.map(String) : [],
            roles: (data.roles as Record<string, string>) ?? {},
            currency: String(data.currency ?? 'MMK'),
            timezone: String(data.timezone ?? 'Asia/Yangon'),
            taxRatePercent: Number(data.taxRatePercent ?? 0),
            receiptFooter: String(data.receiptFooter ?? ''),
            nextReceiptSeq: Number(data.nextReceiptSeq ?? 1),
            createdAtMs: toMs(data.createdAt),
            updatedAtMs: toMs(data.updatedAt),
          };
        })
        .sort((a, b) => b.updatedAtMs - a.updatedAtMs);
      onData(list);
    },
    (err) => onError?.(err)
  );
}

export interface BusinessSubscriptions {
  unsubscribeAll: () => void;
}

export function subscribeBusinessWorkspace(
  businessId: string,
  uid: string,
  handlers: {
    onBranches: (items: Branch[]) => void;
    onProducts: (items: Product[]) => void;
    onSales: (items: Sale[]) => void;
    onStockMovements: (items: StockMovement[]) => void;
    onPaymentSettings: (items: BusinessPaymentSettings[]) => void;
    onPaymentTransactions: (items: PaymentTransaction[]) => void;
    onSuppliers: (items: Supplier[]) => void;
    onPurchases: (items: Purchase[]) => void;
    onExpenses: (items: OperatingExpense[]) => void;
    onCustomers: (items: CustomerRecord[]) => void;
    onAuditLogs: (items: AuditLogEntry[]) => void;
    onError?: (err: Error) => void;
  }
): BusinessSubscriptions {
  const db = getDb();
  const baseFilter = (colName: string) =>
    query(
      collection(db, colName),
      where('businessId', '==', businessId),
      where('memberUids', 'array-contains', uid)
    );

  const unsubs: Unsubscribe[] = [];
  const errHandler = (err: Error) => handlers.onError?.(err);

  unsubs.push(
    onSnapshot(baseFilter('branches'), (snap) => {
      handlers.onBranches(
        snap.docs.map((d) => {
          const x = d.data();
          return {
            id: d.id,
            businessId: String(x.businessId ?? businessId),
            ownerId: String(x.ownerId ?? ''),
            memberUids: Array.isArray(x.memberUids) ? x.memberUids.map(String) : [],
            name: String(x.name ?? 'Main Branch'),
            address: String(x.address ?? ''),
            phone: String(x.phone ?? ''),
            isDefault: Boolean(x.isDefault),
            createdAtMs: toMs(x.createdAt),
          };
        })
      );
    }, errHandler)
  );

  unsubs.push(
    onSnapshot(baseFilter('products'), (snap) => {
      handlers.onProducts(
        snap.docs
          .map((d) => {
            const x = d.data();
            return {
              id: d.id,
              businessId: String(x.businessId ?? businessId),
              branchId: String(x.branchId ?? 'default'),
              ownerId: String(x.ownerId ?? ''),
              memberUids: Array.isArray(x.memberUids) ? x.memberUids.map(String) : [],
              name: String(x.name ?? ''),
              sku: String(x.sku ?? ''),
              barcode: String(x.barcode ?? ''),
              category: String(x.category ?? 'General'),
              unit: String(x.unit ?? 'pcs'),
              variants: Array.isArray(x.variants) ? x.variants.map(String) : [],
              imageUrl: x.imageUrl ? String(x.imageUrl) : undefined,
              purchasePriceMmk: Number(x.purchasePriceMmk ?? 0),
              sellingPriceMmk: Number(x.sellingPriceMmk ?? 0),
              stockQuantity: Number(x.stockQuantity ?? 0),
              minStockAlert: Number(x.minStockAlert ?? 5),
              active: x.active !== false,
              createdAtMs: toMs(x.createdAt),
              updatedAtMs: toMs(x.updatedAt),
            };
          })
          .sort((a, b) => a.name.localeCompare(b.name))
      );
    }, errHandler)
  );

  unsubs.push(
    onSnapshot(baseFilter('sales'), (snap) => {
      handlers.onSales(
        snap.docs
          .map((d) => {
            const x = d.data();
            const rawItems = Array.isArray(x.items) ? (x.items as Record<string, unknown>[]) : [];
            const items: SaleItem[] = rawItems.map((it) => ({
              productId: String(it.productId ?? ''),
              productName: String(it.productName ?? ''),
              sku: String(it.sku ?? ''),
              unitPriceMmk: Number(it.unitPriceMmk ?? 0),
              unitCostMmk: Number(it.unitCostMmk ?? 0),
              quantity: Number(it.quantity ?? 0),
              lineTotalMmk: Number(it.lineTotalMmk ?? 0),
              cogsMmk: Number(it.cogsMmk ?? 0),
              refundedQuantity: Number(it.refundedQuantity ?? 0),
            }));
            return {
              id: d.id,
              businessId: String(x.businessId ?? businessId),
              branchId: String(x.branchId ?? 'default'),
              branchName: String(x.branchName ?? 'Main Branch'),
              ownerId: String(x.ownerId ?? ''),
              memberUids: Array.isArray(x.memberUids) ? x.memberUids.map(String) : [],
              receiptNumber: String(x.receiptNumber ?? d.id),
              cashierId: String(x.cashierId ?? ''),
              cashierName: String(x.cashierName ?? 'Staff'),
              items,
              subtotalMmk: Number(x.subtotalMmk ?? 0),
              discountMmk: Number(x.discountMmk ?? 0),
              taxMmk: Number(x.taxMmk ?? 0),
              totalMmk: Number(x.totalMmk ?? 0),
              totalCogsMmk: Number(x.totalCogsMmk ?? 0),
              refundedAmountMmk: Number(x.refundedAmountMmk ?? 0),
              paymentMethod: (String(x.paymentMethod ?? 'CASH') as PaymentMethod),
              cashReceivedMmk: Number(x.cashReceivedMmk ?? 0),
              changeMmk: Number(x.changeMmk ?? 0),
              status: (String(x.status ?? 'COMPLETED') as Sale['status']),
              itemCount: Number(x.itemCount ?? 0),
              note: x.note ? String(x.note) : undefined,
              paymentTransactionId: x.paymentTransactionId ? String(x.paymentTransactionId) : undefined,
              customerId: x.customerId ? String(x.customerId) : undefined,
              customerName: x.customerName ? String(x.customerName) : undefined,
              createdAtMs: toMs(x.createdAt),
            };
          })
          .sort((a, b) => b.createdAtMs - a.createdAtMs)
      );
    }, errHandler)
  );

  unsubs.push(
    onSnapshot(baseFilter('stock_movements'), (snap) => {
      handlers.onStockMovements(
        snap.docs
          .map((d) => {
            const x = d.data();
            return {
              id: d.id,
              businessId: String(x.businessId ?? businessId),
              branchId: String(x.branchId ?? 'default'),
              ownerId: String(x.ownerId ?? ''),
              memberUids: Array.isArray(x.memberUids) ? x.memberUids.map(String) : [],
              productId: String(x.productId ?? ''),
              productName: String(x.productName ?? ''),
              type: String(x.type ?? 'ADJUSTMENT') as StockMovement['type'],
              quantityDelta: Number(x.quantityDelta ?? 0),
              previousStock: Number(x.previousStock ?? 0),
              newStock: Number(x.newStock ?? 0),
              unitCostMmk: Number(x.unitCostMmk ?? 0),
              reason: String(x.reason ?? ''),
              performedBy: String(x.performedBy ?? ''),
              performedByName: String(x.performedByName ?? ''),
              createdAtMs: toMs(x.createdAt),
            };
          })
          .sort((a, b) => b.createdAtMs - a.createdAtMs)
      );
    }, errHandler)
  );

  unsubs.push(
    onSnapshot(baseFilter('business_payment_settings'), (snap) => {
      handlers.onPaymentSettings(
        snap.docs.map((d) => {
          const x = d.data();
          return {
            id: d.id,
            businessId: String(x.businessId ?? businessId),
            branchId: String(x.branchId ?? 'default'),
            ownerId: String(x.ownerId ?? ''),
            memberUids: Array.isArray(x.memberUids) ? x.memberUids.map(String) : [],
            mmQrImageUrl: x.mmQrImageUrl ? String(x.mmQrImageUrl) : undefined,
            mmQrConfigured: Boolean(x.mmQrConfigured),
            updatedAtMs: toMs(x.updatedAt),
          };
        })
      );
    }, errHandler)
  );

  unsubs.push(
    onSnapshot(baseFilter('payment_transactions'), (snap) => {
      handlers.onPaymentTransactions(
        snap.docs
          .map((d) => {
            const x = d.data();
            const rawItems = Array.isArray(x.items) ? (x.items as Record<string, unknown>[]) : [];
            return {
              id: d.id,
              businessId: String(x.businessId ?? businessId),
              branchId: String(x.branchId ?? 'default'),
              branchName: String(x.branchName ?? 'Main Branch'),
              ownerId: String(x.ownerId ?? ''),
              memberUids: Array.isArray(x.memberUids) ? x.memberUids.map(String) : [],
              saleDraftId: String(x.saleDraftId ?? ''),
              idempotencyKey: String(x.idempotencyKey ?? ''),
              paymentMethod: String(x.paymentMethod ?? 'MM_QR') as PaymentMethod,
              amountMmk: Number(x.amountMmk ?? 0),
              subtotalMmk: Number(x.subtotalMmk ?? 0),
              discountMmk: Number(x.discountMmk ?? 0),
              taxMmk: Number(x.taxMmk ?? 0),
              itemCount: Number(x.itemCount ?? 0),
              items: rawItems.map((it) => ({
                productId: String(it.productId ?? ''),
                productName: String(it.productName ?? ''),
                sku: String(it.sku ?? ''),
                unitPriceMmk: Number(it.unitPriceMmk ?? 0),
                unitCostMmk: Number(it.unitCostMmk ?? 0),
                quantity: Number(it.quantity ?? 0),
                lineTotalMmk: Number(it.lineTotalMmk ?? 0),
                cogsMmk: Number(it.cogsMmk ?? 0),
                refundedQuantity: Number(it.refundedQuantity ?? 0),
              })),
              mmQrImageUrlSnapshot: x.mmQrImageUrlSnapshot ? String(x.mmQrImageUrlSnapshot) : undefined,
              status: String(x.status ?? 'PENDING') as PaymentTransaction['status'],
              cashierId: String(x.cashierId ?? ''),
              cashierName: String(x.cashierName ?? 'Cashier'),
              confirmedByUid: x.confirmedByUid ? String(x.confirmedByUid) : undefined,
              confirmedByName: x.confirmedByName ? String(x.confirmedByName) : undefined,
              linkedSaleId: x.linkedSaleId ? String(x.linkedSaleId) : undefined,
              createdAtMs: toMs(x.createdAt),
              confirmedAtMs: toMs(x.confirmedAt),
            };
          })
          .sort((a, b) => b.createdAtMs - a.createdAtMs)
      );
    }, errHandler)
  );

  unsubs.push(
    onSnapshot(baseFilter('suppliers'), (snap) => {
      handlers.onSuppliers(
        snap.docs
          .map((d) => {
            const x = d.data();
            return {
              id: d.id,
              businessId: String(x.businessId ?? businessId),
              ownerId: String(x.ownerId ?? ''),
              memberUids: Array.isArray(x.memberUids) ? x.memberUids.map(String) : [],
              name: String(x.name ?? ''),
              phone: String(x.phone ?? ''),
              email: String(x.email ?? ''),
              address: String(x.address ?? ''),
              note: String(x.note ?? ''),
              active: x.active !== false,
              createdAtMs: toMs(x.createdAt),
              updatedAtMs: toMs(x.updatedAt),
            };
          })
          .sort((a, b) => a.name.localeCompare(b.name))
      );
    }, errHandler)
  );

  unsubs.push(
    onSnapshot(baseFilter('purchases'), (snap) => {
      handlers.onPurchases(
        snap.docs
          .map((d) => {
            const x = d.data();
            const rawItems = Array.isArray(x.items) ? (x.items as Record<string, unknown>[]) : [];
            return {
              id: d.id,
              businessId: String(x.businessId ?? businessId),
              branchId: String(x.branchId ?? 'default'),
              ownerId: String(x.ownerId ?? ''),
              memberUids: Array.isArray(x.memberUids) ? x.memberUids.map(String) : [],
              supplierId: String(x.supplierId ?? ''),
              supplierName: String(x.supplierName ?? 'Walk-in Supplier'),
              invoiceNumber: String(x.invoiceNumber ?? ''),
              items: rawItems.map((it) => ({
                productId: String(it.productId ?? ''),
                productName: String(it.productName ?? ''),
                quantity: Number(it.quantity ?? 0),
                unitCostMmk: Number(it.unitCostMmk ?? 0),
                lineTotalMmk: Number(it.lineTotalMmk ?? 0),
              })),
              totalCostMmk: Number(x.totalCostMmk ?? 0),
              paidAmountMmk: Number(x.paidAmountMmk ?? 0),
              outstandingAmountMmk: Number(x.outstandingAmountMmk ?? 0),
              paymentStatus: String(x.paymentStatus ?? 'PAID') as Purchase['paymentStatus'],
              note: String(x.note ?? ''),
              recordedBy: String(x.recordedBy ?? ''),
              recordedByName: String(x.recordedByName ?? 'Owner'),
              createdAtMs: toMs(x.createdAt),
              updatedAtMs: toMs(x.updatedAt),
            };
          })
          .sort((a, b) => b.createdAtMs - a.createdAtMs)
      );
    }, errHandler)
  );

  unsubs.push(
    onSnapshot(baseFilter('expenses'), (snap) => {
      handlers.onExpenses(
        snap.docs
          .map((d) => {
            const x = d.data();
            return {
              id: d.id,
              businessId: String(x.businessId ?? businessId),
              branchId: String(x.branchId ?? 'default'),
              ownerId: String(x.ownerId ?? ''),
              memberUids: Array.isArray(x.memberUids) ? x.memberUids.map(String) : [],
              category: String(x.category ?? 'OTHER') as ExpenseCategory,
              title: String(x.title ?? ''),
              amountMmk: Number(x.amountMmk ?? 0),
              paymentMethod: String(x.paymentMethod ?? 'CASH') as PaymentMethod,
              note: String(x.note ?? ''),
              incurredAtMs: Number(x.incurredAtMs ?? toMs(x.createdAt)),
              recordedBy: String(x.recordedBy ?? ''),
              recordedByName: String(x.recordedByName ?? 'Owner'),
              createdAtMs: toMs(x.createdAt),
              updatedAtMs: toMs(x.updatedAt),
            };
          })
          .sort((a, b) => b.incurredAtMs - a.incurredAtMs)
      );
    }, errHandler)
  );

  unsubs.push(
    onSnapshot(baseFilter('customers'), (snap) => {
      handlers.onCustomers(
        snap.docs
          .map((d) => {
            const x = d.data();
            return {
              id: d.id,
              businessId: String(x.businessId ?? businessId),
              ownerId: String(x.ownerId ?? ''),
              memberUids: Array.isArray(x.memberUids) ? x.memberUids.map(String) : [],
              name: String(x.name ?? ''),
              phone: String(x.phone ?? ''),
              email: String(x.email ?? ''),
              address: String(x.address ?? ''),
              notes: String(x.notes ?? ''),
              totalSpentMmk: Number(x.totalSpentMmk ?? 0),
              visitCount: Number(x.visitCount ?? 0),
              createdAtMs: toMs(x.createdAt),
              updatedAtMs: toMs(x.updatedAt),
            };
          })
          .sort((a, b) => b.totalSpentMmk - a.totalSpentMmk)
      );
    }, errHandler)
  );

  unsubs.push(
    onSnapshot(baseFilter('audit_logs'), (snap) => {
      handlers.onAuditLogs(
        snap.docs
          .map((d) => {
            const x = d.data();
            return {
              id: d.id,
              businessId: String(x.businessId ?? businessId),
              branchId: String(x.branchId ?? 'default'),
              ownerId: String(x.ownerId ?? ''),
              memberUids: Array.isArray(x.memberUids) ? x.memberUids.map(String) : [],
              actorUid: String(x.actorUid ?? ''),
              actorName: String(x.actorName ?? ''),
              action: String(x.action ?? ''),
              entityType: String(x.entityType ?? ''),
              entityId: String(x.entityId ?? ''),
              summary: String(x.summary ?? ''),
              createdAtMs: toMs(x.createdAt),
            };
          })
          .sort((a, b) => b.createdAtMs - a.createdAtMs)
      );
    }, errHandler)
  );

  return {
    unsubscribeAll: () => unsubs.forEach((u) => u()),
  };
}

export async function createBusinessShop(
  user: User,
  params: { name: string; businessType: string; phone: string; address: string; currency: string }
): Promise<string> {
  const db = getDb();
  const bizRef = doc(collection(db, 'businesses'));
  const branchRef = doc(collection(db, 'branches'));
  await setDoc(bizRef, {
    name: params.name.trim(),
    businessType: params.businessType.trim() || 'Retail',
    address: params.address.trim(),
    phone: params.phone.trim(),
    ownerId: user.uid,
    ownerName: user.displayName || user.email || 'Owner',
    ownerEmail: user.email || '',
    memberUids: [user.uid],
    roles: { [user.uid]: 'OWNER' },
    currency: params.currency || 'MMK',
    timezone: 'Asia/Yangon',
    taxRatePercent: 0,
    receiptFooter: 'Thank you for shopping with us!',
    nextReceiptSeq: 1,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  await setDoc(branchRef, {
    businessId: bizRef.id,
    ownerId: user.uid,
    memberUids: [user.uid],
    name: 'Main Branch',
    address: params.address.trim(),
    phone: params.phone.trim(),
    isDefault: true,
    createdAt: serverTimestamp(),
  });
  return bizRef.id;
}

export async function saveProductDoc(
  business: Business,
  branchId: string,
  user: User,
  input: {
    id?: string;
    name: string;
    sku: string;
    barcode: string;
    category: string;
    unit: string;
    purchasePriceMmk: number;
    sellingPriceMmk: number;
    stockQuantity: number;
    minStockAlert: number;
  }
): Promise<void> {
  const db = getDb();
  const ref = input.id ? doc(db, 'products', input.id) : doc(collection(db, 'products'));
  const payload = {
    businessId: business.id,
    branchId: branchId || 'default',
    ownerId: business.ownerId,
    memberUids: business.memberUids,
    name: input.name.trim(),
    sku: input.sku.trim(),
    barcode: input.barcode.trim(),
    category: input.category.trim() || 'General',
    unit: input.unit.trim() || 'pcs',
    variants: [],
    purchasePriceMmk: Math.max(0, Math.round(input.purchasePriceMmk)),
    sellingPriceMmk: Math.max(0, Math.round(input.sellingPriceMmk)),
    stockQuantity: Math.max(0, Math.round(input.stockQuantity)),
    minStockAlert: Math.max(0, Math.round(input.minStockAlert)),
    active: true,
    updatedAt: serverTimestamp(),
    ...(input.id ? {} : { createdAt: serverTimestamp() }),
  };
  await setDoc(ref, payload, { merge: Boolean(input.id) });

  if (!input.id && input.stockQuantity > 0) {
    const movRef = doc(collection(db, 'stock_movements'));
    await setDoc(movRef, {
      businessId: business.id,
      branchId: branchId || 'default',
      ownerId: business.ownerId,
      memberUids: business.memberUids,
      productId: ref.id,
      productName: input.name.trim(),
      type: 'INITIAL',
      quantityDelta: Math.round(input.stockQuantity),
      previousStock: 0,
      newStock: Math.round(input.stockQuantity),
      unitCostMmk: Math.max(0, Math.round(input.purchasePriceMmk)),
      reason: 'Initial stock created on Web POS',
      performedBy: user.uid,
      performedByName: user.displayName || user.email || 'Owner',
      createdAt: serverTimestamp(),
    });
  }
}

export async function completeSaleAtomic(params: {
  business: Business;
  branchId: string;
  branchName: string;
  user: User;
  cart: CartItem[];
  discountMmk: number;
  paymentMethod: PaymentMethod;
  cashReceivedMmk: number;
  saleId?: string;
  note?: string;
  customerId?: string;
  customerName?: string;
}): Promise<Sale> {
  const db = getDb();
  const { business, branchId, branchName, user, cart, discountMmk, paymentMethod, cashReceivedMmk } = params;
  const saleRef = params.saleId ? doc(db, 'sales', params.saleId) : doc(collection(db, 'sales'));
  const bizRef = doc(db, 'businesses', business.id);

  return runTransaction(db, async (tx) => {
    const existingSale = await tx.get(saleRef);
    if (existingSale.exists()) {
      const x = existingSale.data();
      return {
        id: existingSale.id,
        businessId: business.id,
        branchId,
        branchName,
        ownerId: business.ownerId,
        memberUids: business.memberUids,
        receiptNumber: String(x.receiptNumber ?? existingSale.id),
        cashierId: String(x.cashierId ?? user.uid),
        cashierName: String(x.cashierName ?? 'Staff'),
        items: (x.items as SaleItem[]) ?? [],
        subtotalMmk: Number(x.subtotalMmk ?? 0),
        discountMmk: Number(x.discountMmk ?? 0),
        taxMmk: Number(x.taxMmk ?? 0),
        totalMmk: Number(x.totalMmk ?? 0),
        totalCogsMmk: Number(x.totalCogsMmk ?? 0),
        refundedAmountMmk: Number(x.refundedAmountMmk ?? 0),
        paymentMethod,
        cashReceivedMmk: Number(x.cashReceivedMmk ?? 0),
        changeMmk: Number(x.changeMmk ?? 0),
        status: 'COMPLETED',
        itemCount: Number(x.itemCount ?? 0),
        createdAtMs: toMs(x.createdAt) || Date.now(),
      };
    }

    const bizSnap = await tx.get(bizRef);
    const nextSeq = Number(bizSnap.data()?.nextReceiptSeq ?? 1);
    const taxRate = Number(bizSnap.data()?.taxRatePercent ?? business.taxRatePercent ?? 0);

    // Read all product docs before writing
    const prodSnaps = await Promise.all(
      cart.map((c) => tx.get(doc(db, 'products', c.product.id)))
    );

    const saleItems: SaleItem[] = [];
    let subtotalMmk = 0;
    let totalCogsMmk = 0;
    let itemCount = 0;

    prodSnaps.forEach((snap, idx) => {
      const c = cart[idx];
      if (!snap.exists()) throw new Error(`Product not found: ${c.product.name}`);
      const pData = snap.data();
      const currentStock = Number(pData.stockQuantity ?? 0);
      if (currentStock < c.quantity) {
        throw new Error(`Insufficient stock for ${c.product.name} (${currentStock} left)`);
      }
      const unitPrice = Number(pData.sellingPriceMmk ?? c.product.sellingPriceMmk);
      const unitCost = Number(pData.purchasePriceMmk ?? c.product.purchasePriceMmk);
      const lineTotal = unitPrice * c.quantity;
      const lineCogs = unitCost * c.quantity;

      subtotalMmk += lineTotal;
      totalCogsMmk += lineCogs;
      itemCount += c.quantity;

      saleItems.push({
        productId: c.product.id,
        productName: String(pData.name ?? c.product.name),
        sku: String(pData.sku ?? c.product.sku),
        unitPriceMmk: unitPrice,
        unitCostMmk: unitCost,
        quantity: c.quantity,
        lineTotalMmk: lineTotal,
        cogsMmk: lineCogs,
        refundedQuantity: 0,
      });

      const newStock = currentStock - c.quantity;
      tx.update(snap.ref, { stockQuantity: newStock, updatedAt: serverTimestamp() });

      const movRef = doc(collection(db, 'stock_movements'));
      tx.set(movRef, {
        businessId: business.id,
        branchId,
        ownerId: business.ownerId,
        memberUids: business.memberUids,
        productId: c.product.id,
        productName: String(pData.name ?? c.product.name),
        type: 'SALE',
        quantityDelta: -c.quantity,
        previousStock: currentStock,
        newStock,
        unitCostMmk: unitCost,
        reason: `POS Sale #${nextSeq}`,
        performedBy: user.uid,
        performedByName: user.displayName || user.email || 'Staff',
        createdAt: serverTimestamp(),
      });
    });

    const safeDiscount = Math.min(subtotalMmk, Math.max(0, Math.round(discountMmk)));
    const taxable = Math.max(0, subtotalMmk - safeDiscount);
    const taxMmk = Math.round((taxable * taxRate) / 100);
    const totalMmk = taxable + taxMmk;
    const paid = paymentMethod === 'CASH' ? Math.max(totalMmk, cashReceivedMmk) : totalMmk;
    const changeMmk = paymentMethod === 'CASH' ? Math.max(0, paid - totalMmk) : 0;
    const receiptNumber = `POS-${String(nextSeq).padStart(5, '0')}`;

    tx.update(bizRef, { nextReceiptSeq: nextSeq + 1, updatedAt: serverTimestamp() });

    tx.set(saleRef, {
      businessId: business.id,
      branchId,
      branchName,
      ownerId: business.ownerId,
      memberUids: business.memberUids,
      receiptNumber,
      cashierId: user.uid,
      cashierName: user.displayName || user.email || 'Staff',
      items: saleItems,
      subtotalMmk,
      discountMmk: safeDiscount,
      taxMmk,
      totalMmk,
      totalCogsMmk,
      refundedAmountMmk: 0,
      paymentMethod,
      cashReceivedMmk: paid,
      changeMmk,
      status: 'COMPLETED',
      itemCount,
      ...(params.note ? { note: params.note } : {}),
      ...(params.customerId ? { customerId: params.customerId, customerName: params.customerName || '' } : {}),
      createdAt: serverTimestamp(),
    });

    return {
      id: saleRef.id,
      businessId: business.id,
      branchId,
      branchName,
      ownerId: business.ownerId,
      memberUids: business.memberUids,
      receiptNumber,
      cashierId: user.uid,
      cashierName: user.displayName || user.email || 'Staff',
      items: saleItems,
      subtotalMmk,
      discountMmk: safeDiscount,
      taxMmk,
      totalMmk,
      totalCogsMmk,
      refundedAmountMmk: 0,
      paymentMethod,
      cashReceivedMmk: paid,
      changeMmk,
      status: 'COMPLETED',
      itemCount,
      note: params.note,
      customerId: params.customerId,
      customerName: params.customerName,
      createdAtMs: Date.now(),
    };
  });
}

export async function confirmPendingMmQrAtomic(params: {
  business: Business;
  paymentTx: PaymentTransaction;
  user: User;
}): Promise<void> {
  const db = getDb();
  const { business, paymentTx, user } = params;
  const txRef = doc(db, 'payment_transactions', paymentTx.id);
  const saleRef = doc(db, 'sales', `mmqr_${paymentTx.id}`);
  const bizRef = doc(db, 'businesses', business.id);

  await runTransaction(db, async (tx) => {
    const txSnap = await tx.get(txRef);
    if (!txSnap.exists()) throw new Error('Payment transaction not found');
    if (txSnap.data().status === 'CONFIRMED') return; // Idempotent!

    const bizSnap = await tx.get(bizRef);
    const nextSeq = Number(bizSnap.data()?.nextReceiptSeq ?? 1);
    const receiptNumber = `POS-${String(nextSeq).padStart(5, '0')}`;

    const prodSnaps = await Promise.all(
      paymentTx.items.map((it) => tx.get(doc(db, 'products', it.productId)))
    );

    let totalCogsMmk = 0;
    const finalizedItems: SaleItem[] = [];

    prodSnaps.forEach((snap, idx) => {
      const it = paymentTx.items[idx];
      if (!snap.exists()) throw new Error(`Product not found: ${it.productName}`);
      const pData = snap.data();
      const curStock = Number(pData.stockQuantity ?? 0);
      if (curStock < it.quantity) {
        throw new Error(`Insufficient stock for ${it.productName}`);
      }
      const unitCost = it.unitCostMmk > 0 ? it.unitCostMmk : Number(pData.purchasePriceMmk ?? 0);
      const lineCogs = unitCost * it.quantity;
      totalCogsMmk += lineCogs;

      finalizedItems.push({ ...it, unitCostMmk: unitCost, cogsMmk: lineCogs });
      tx.update(snap.ref, { stockQuantity: curStock - it.quantity, updatedAt: serverTimestamp() });

      const movRef = doc(collection(db, 'stock_movements'));
      tx.set(movRef, {
        businessId: business.id,
        branchId: paymentTx.branchId,
        ownerId: business.ownerId,
        memberUids: business.memberUids,
        productId: it.productId,
        productName: it.productName,
        type: 'SALE',
        quantityDelta: -it.quantity,
        previousStock: curStock,
        newStock: curStock - it.quantity,
        unitCostMmk: unitCost,
        reason: `MM QR Confirmed ${receiptNumber}`,
        performedBy: user.uid,
        performedByName: user.displayName || user.email || 'Owner',
        createdAt: serverTimestamp(),
      });
    });

    tx.update(bizRef, { nextReceiptSeq: nextSeq + 1, updatedAt: serverTimestamp() });
    tx.set(saleRef, {
      businessId: business.id,
      branchId: paymentTx.branchId,
      branchName: paymentTx.branchName,
      ownerId: business.ownerId,
      memberUids: business.memberUids,
      receiptNumber,
      cashierId: paymentTx.cashierId,
      cashierName: paymentTx.cashierName,
      items: finalizedItems,
      subtotalMmk: paymentTx.subtotalMmk,
      discountMmk: paymentTx.discountMmk,
      taxMmk: paymentTx.taxMmk,
      totalMmk: paymentTx.amountMmk,
      totalCogsMmk,
      refundedAmountMmk: 0,
      paymentMethod: 'MM_QR',
      cashReceivedMmk: paymentTx.amountMmk,
      changeMmk: 0,
      status: 'COMPLETED',
      itemCount: paymentTx.itemCount,
      paymentTransactionId: paymentTx.id,
      createdAt: serverTimestamp(),
    });
    tx.update(txRef, {
      status: 'CONFIRMED',
      confirmedByUid: user.uid,
      confirmedByName: user.displayName || user.email || 'Owner',
      linkedSaleId: saleRef.id,
      confirmedAt: serverTimestamp(),
    });
  });
}

export async function refundSaleAtomic(params: {
  business: Business;
  sale: Sale;
  returnedQuantities: Record<string, number>;
  reason: string;
  user: User;
}): Promise<void> {
  const db = getDb();
  const { business, sale, returnedQuantities, reason, user } = params;
  const saleRef = doc(db, 'sales', sale.id);

  await runTransaction(db, async (tx) => {
    const saleSnap = await tx.get(saleRef);
    if (!saleSnap.exists()) throw new Error('Sale record not found');

    const prodIds = Object.keys(returnedQuantities).filter((k) => (returnedQuantities[k] ?? 0) > 0);
    if (prodIds.length === 0) throw new Error('Select at least one item to refund');

    const prodSnaps = await Promise.all(prodIds.map((pid) => tx.get(doc(db, 'products', pid))));
    const prodSnapMap = new Map(prodSnaps.map((s) => [s.id, s]));

    let addedRefundAmount = 0;
    const updatedItems = sale.items.map((item) => {
      const reqQty = Math.max(0, Math.round(returnedQuantities[item.productId] ?? 0));
      const availableToRefund = Math.max(0, item.quantity - item.refundedQuantity);
      const actualQty = Math.min(reqQty, availableToRefund);
      if (actualQty > 0) {
        addedRefundAmount += actualQty * item.unitPriceMmk;
        const pSnap = prodSnapMap.get(item.productId);
        if (pSnap?.exists()) {
          const prevStock = Number(pSnap.data().stockQuantity ?? 0);
          tx.update(pSnap.ref, { stockQuantity: prevStock + actualQty, updatedAt: serverTimestamp() });
          const movRef = doc(collection(db, 'stock_movements'));
          tx.set(movRef, {
            businessId: business.id,
            branchId: sale.branchId,
            ownerId: business.ownerId,
            memberUids: business.memberUids,
            productId: item.productId,
            productName: item.productName,
            type: 'REFUND',
            quantityDelta: actualQty,
            previousStock: prevStock,
            newStock: prevStock + actualQty,
            unitCostMmk: item.unitCostMmk,
            reason: `Refund ${sale.receiptNumber}: ${reason}`,
            performedBy: user.uid,
            performedByName: user.displayName || user.email || 'Owner',
            createdAt: serverTimestamp(),
          });
        }
        return { ...item, refundedQuantity: item.refundedQuantity + actualQty };
      }
      return item;
    });

    const totalRefundedAmount = (sale.refundedAmountMmk || 0) + addedRefundAmount;
    const allRefunded = updatedItems.every((i) => i.refundedQuantity >= i.quantity);
    tx.update(saleRef, {
      items: updatedItems,
      refundedAmountMmk: totalRefundedAmount,
      status: allRefunded ? 'REFUNDED' : 'PARTIAL_REFUND',
    });
  });
}

export async function recordPurchaseAtomic(params: {
  business: Business;
  branchId: string;
  user: User;
  supplierId: string;
  supplierName: string;
  invoiceNumber: string;
  items: PurchaseItem[];
  paidAmountMmk: number;
  note: string;
}): Promise<void> {
  const db = getDb();
  const { business, branchId, user, supplierId, supplierName, invoiceNumber, items, paidAmountMmk, note } = params;
  const purRef = doc(collection(db, 'purchases'));

  await runTransaction(db, async (tx) => {
    const prodSnaps = await Promise.all(items.map((it) => tx.get(doc(db, 'products', it.productId))));

    let totalCostMmk = 0;
    const cleanItems: PurchaseItem[] = [];

    prodSnaps.forEach((snap, idx) => {
      const it = items[idx];
      const qty = Math.max(1, Math.round(it.quantity));
      const unitCost = Math.max(0, Math.round(it.unitCostMmk));
      const lineTotal = qty * unitCost;
      totalCostMmk += lineTotal;
      cleanItems.push({ ...it, quantity: qty, unitCostMmk: unitCost, lineTotalMmk: lineTotal });

      if (snap.exists()) {
        const pData = snap.data();
        const prevStock = Number(pData.stockQuantity ?? 0);
        const prevCost = Number(pData.purchasePriceMmk ?? unitCost);
        const newStock = prevStock + qty;
        const weightedCost =
          newStock > 0 ? Math.round((prevStock * prevCost + qty * unitCost) / newStock) : unitCost;

        tx.update(snap.ref, {
          stockQuantity: newStock,
          purchasePriceMmk: weightedCost,
          updatedAt: serverTimestamp(),
        });

        const movRef = doc(collection(db, 'stock_movements'));
        tx.set(movRef, {
          businessId: business.id,
          branchId,
          ownerId: business.ownerId,
          memberUids: business.memberUids,
          productId: it.productId,
          productName: it.productName,
          type: 'PURCHASE',
          quantityDelta: qty,
          previousStock: prevStock,
          newStock,
          unitCostMmk: unitCost,
          reason: `Purchase ${invoiceNumber || purRef.id.slice(0, 6)} from ${supplierName}`,
          performedBy: user.uid,
          performedByName: user.displayName || user.email || 'Owner',
          createdAt: serverTimestamp(),
        });
      }
    });

    const paid = Math.min(totalCostMmk, Math.max(0, Math.round(paidAmountMmk)));
    const outstanding = Math.max(0, totalCostMmk - paid);
    const paymentStatus = outstanding === 0 ? 'PAID' : paid > 0 ? 'PARTIAL' : 'UNPAID';

    tx.set(purRef, {
      businessId: business.id,
      branchId,
      ownerId: business.ownerId,
      memberUids: business.memberUids,
      supplierId,
      supplierName: supplierName.trim() || 'Supplier',
      invoiceNumber: invoiceNumber.trim(),
      items: cleanItems,
      totalCostMmk,
      paidAmountMmk: paid,
      outstandingAmountMmk: outstanding,
      paymentStatus,
      note: note.trim(),
      recordedBy: user.uid,
      recordedByName: user.displayName || user.email || 'Owner',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });

    const auditRef = doc(collection(db, 'audit_logs'));
    tx.set(auditRef, {
      businessId: business.id,
      branchId,
      ownerId: business.ownerId,
      memberUids: business.memberUids,
      actorUid: user.uid,
      actorName: user.displayName || user.email || 'Owner',
      action: 'PURCHASE_RECORDED',
      entityType: 'purchase',
      entityId: purRef.id,
      summary: `Recorded purchase (${totalCostMmk} MMK) from ${supplierName}`,
      createdAt: serverTimestamp(),
    });
  });
}

export async function settlePurchasePayment(
  purchase: Purchase,
  additionalPaymentMmk: number
): Promise<void> {
  const db = getDb();
  const nextPaid = Math.min(
    purchase.totalCostMmk,
    purchase.paidAmountMmk + Math.max(0, Math.round(additionalPaymentMmk))
  );
  const nextOutstanding = Math.max(0, purchase.totalCostMmk - nextPaid);
  const nextStatus = nextOutstanding === 0 ? 'PAID' : nextPaid > 0 ? 'PARTIAL' : 'UNPAID';
  await updateDoc(doc(db, 'purchases', purchase.id), {
    paidAmountMmk: nextPaid,
    outstandingAmountMmk: nextOutstanding,
    paymentStatus: nextStatus,
    updatedAt: serverTimestamp(),
  });
}

export async function saveSupplierDoc(
  business: Business,
  input: { name: string; phone: string; email: string; address: string; note: string }
): Promise<void> {
  const db = getDb();
  const ref = doc(collection(db, 'suppliers'));
  await setDoc(ref, {
    businessId: business.id,
    ownerId: business.ownerId,
    memberUids: business.memberUids,
    name: input.name.trim(),
    phone: input.phone.trim(),
    email: input.email.trim(),
    address: input.address.trim(),
    note: input.note.trim(),
    active: true,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
}

export async function saveOperatingExpenseDoc(
  business: Business,
  branchId: string,
  user: User,
  input: {
    category: ExpenseCategory;
    title: string;
    amountMmk: number;
    paymentMethod: PaymentMethod;
    note: string;
    incurredAtMs?: number;
  }
): Promise<void> {
  const db = getDb();
  const ref = doc(collection(db, 'expenses'));
  await setDoc(ref, {
    businessId: business.id,
    branchId,
    ownerId: business.ownerId,
    memberUids: business.memberUids,
    category: input.category,
    title: input.title.trim(),
    amountMmk: Math.max(1, Math.round(input.amountMmk)),
    paymentMethod: input.paymentMethod,
    note: input.note.trim(),
    incurredAtMs: input.incurredAtMs ?? Date.now(),
    recordedBy: user.uid,
    recordedByName: user.displayName || user.email || 'Owner',
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
}

export async function deleteOperatingExpenseDoc(expenseId: string): Promise<void> {
  const db = getDb();
  await deleteDoc(doc(db, 'expenses', expenseId));
}

export async function saveCustomerDoc(
  business: Business,
  input: { name: string; phone: string; email: string; address: string; notes: string }
): Promise<void> {
  const db = getDb();
  const ref = doc(collection(db, 'customers'));
  await setDoc(ref, {
    businessId: business.id,
    ownerId: business.ownerId,
    memberUids: business.memberUids,
    name: input.name.trim(),
    phone: input.phone.trim(),
    email: input.email.trim(),
    address: input.address.trim(),
    notes: input.notes.trim(),
    totalSpentMmk: 0,
    visitCount: 0,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
}

export async function updateBusinessSettingsDoc(
  businessId: string,
  updates: Partial<Pick<Business, 'name' | 'currency' | 'taxRatePercent' | 'phone' | 'address' | 'receiptFooter'>>
): Promise<void> {
  const db = getDb();
  await updateDoc(doc(db, 'businesses', businessId), {
    ...updates,
    updatedAt: serverTimestamp(),
  });
}
