import type { CartItem, PaymentMethod } from '../types/pos';

export interface OfflineQueuedSale {
  id: string;
  idempotencyKey: string;
  businessId: string;
  branchId: string;
  branchName: string;
  items: Array<{
    productId: string;
    productName: string;
    sku: string;
    unitPriceMmk: number;
    unitCostMmk: number;
    quantity: number;
  }>;
  discountMmk: number;
  paymentMethod: PaymentMethod;
  cashReceivedMmk: number;
  cashierName: string;
  note?: string;
  createdAtMs: number;
  status: 'QUEUED' | 'SYNCING' | 'FAILED';
  lastError?: string;
}

const DB_NAME = 'mypos_offline_queue_v1';
const STORE_NAME = 'queued_sales';
const LS_FALLBACK_KEY = 'mypos_offline_queue_fallback_v1';

function hasIndexedDb(): boolean {
  return typeof indexedDB !== 'undefined';
}

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, 1);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        db.createObjectStore(STORE_NAME, { keyPath: 'id' });
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

export async function listQueuedSales(): Promise<OfflineQueuedSale[]> {
  if (!hasIndexedDb()) {
    try {
      const raw = typeof localStorage !== 'undefined' ? localStorage.getItem(LS_FALLBACK_KEY) : null;
      return raw ? (JSON.parse(raw) as OfflineQueuedSale[]) : [];
    } catch {
      return [];
    }
  }
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readonly');
    const req = tx.objectStore(STORE_NAME).getAll();
    req.onsuccess = () => resolve((req.result as OfflineQueuedSale[]).sort((a, b) => a.createdAtMs - b.createdAtMs));
    req.onerror = () => reject(req.error);
  });
}

export async function enqueueOfflineSale(entry: OfflineQueuedSale): Promise<void> {
  if (!hasIndexedDb()) {
    const all = await listQueuedSales();
    if (!all.some((x) => x.idempotencyKey === entry.idempotencyKey)) {
      all.push(entry);
      if (typeof localStorage !== 'undefined') {
        localStorage.setItem(LS_FALLBACK_KEY, JSON.stringify(all));
      }
    }
    return;
  }
  const db = await openDb();
  await new Promise<void>((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readwrite');
    tx.objectStore(STORE_NAME).put(entry);
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

export async function removeQueuedSale(id: string): Promise<void> {
  if (!hasIndexedDb()) {
    const next = (await listQueuedSales()).filter((x) => x.id !== id);
    if (typeof localStorage !== 'undefined') {
      localStorage.setItem(LS_FALLBACK_KEY, JSON.stringify(next));
    }
    return;
  }
  const db = await openDb();
  await new Promise<void>((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readwrite');
    tx.objectStore(STORE_NAME).delete(id);
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

export function buildQueuedSaleFromCart(params: {
  businessId: string;
  branchId: string;
  branchName: string;
  cart: CartItem[];
  discountMmk: number;
  paymentMethod: PaymentMethod;
  cashReceivedMmk: number;
  cashierName: string;
  note?: string;
}): OfflineQueuedSale {
  const id = `offline_sale_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`;
  return {
    id,
    idempotencyKey: id,
    businessId: params.businessId,
    branchId: params.branchId,
    branchName: params.branchName,
    items: params.cart.map((c) => ({
      productId: c.product.id,
      productName: c.product.name,
      sku: c.product.sku,
      unitPriceMmk: c.product.sellingPriceMmk,
      unitCostMmk: c.product.purchasePriceMmk,
      quantity: c.quantity,
    })),
    discountMmk: params.discountMmk,
    paymentMethod: params.paymentMethod,
    cashReceivedMmk: params.cashReceivedMmk,
    cashierName: params.cashierName,
    note: params.note,
    createdAtMs: Date.now(),
    status: 'QUEUED',
  };
}
