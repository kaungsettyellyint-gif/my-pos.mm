import React, { useMemo, useState } from 'react';
import {
  Barcode,
  CheckCircle2,
  CreditCard,
  Minus,
  Plus,
  Printer,
  QrCode,
  Search,
  ShoppingBag,
  Trash2,
  WifiOff,
} from 'lucide-react';
import type {
  AppLanguage,
  Business,
  CartItem,
  PaymentMethod,
  PaymentTransaction,
  Product,
  Sale,
} from '../types/pos';
import { formatDateTime, formatMoney, tr } from '../lib/i18n';

interface PosCheckoutPageProps {
  business: Business | null;
  products: Product[];
  pendingMmQr: PaymentTransaction[];
  isOnline: boolean;
  lang: AppLanguage;
  onCompleteSale: (params: {
    cart: CartItem[];
    discountMmk: number;
    paymentMethod: PaymentMethod;
    cashReceivedMmk: number;
    note?: string;
  }) => Promise<Sale | null>;
  onConfirmMmQr: (tx: PaymentTransaction) => void;
}

export const PosCheckoutPage: React.FC<PosCheckoutPageProps> = ({
  business,
  products,
  pendingMmQr,
  isOnline,
  lang,
  onCompleteSale,
  onConfirmMmQr,
}) => {
  const [search, setSearch] = useState('');
  const [selectedCategory, setSelectedCategory] = useState<string>('ALL');
  const [cart, setCart] = useState<CartItem[]>([]);
  const [discountMmk, setDiscountMmk] = useState(0);
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod>('CASH');
  const [cashReceived, setCashReceived] = useState('');
  const [note, setNote] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [lastReceipt, setLastReceipt] = useState<Sale | null>(null);

  const currency = business?.currency || 'MMK';
  const categories = useMemo(
    () => ['ALL', ...Array.from(new Set(products.map((p) => p.category || 'General')))],
    [products]
  );

  const filteredProducts = useMemo(() => {
    const q = search.trim().toLowerCase();
    return products.filter((p) => {
      if (selectedCategory !== 'ALL' && (p.category || 'General') !== selectedCategory) return false;
      if (!q) return true;
      return (
        p.name.toLowerCase().includes(q) ||
        p.sku.toLowerCase().includes(q) ||
        p.barcode.toLowerCase().includes(q)
      );
    });
  }, [products, search, selectedCategory]);

  const addToCart = (prod: Product) => {
    if (prod.stockQuantity <= 0) return;
    setCart((prev) => {
      const idx = prev.findIndex((c) => c.product.id === prod.id);
      if (idx >= 0) {
        const nextQty = Math.min(prod.stockQuantity, prev[idx].quantity + 1);
        return prev.map((c, i) => (i === idx ? { ...c, quantity: nextQty } : c));
      }
      return [...prev, { product: prod, quantity: 1 }];
    });
  };

  const updateQty = (productId: string, delta: number) => {
    setCart((prev) =>
      prev
        .map((c) =>
          c.product.id === productId
            ? { ...c, quantity: Math.min(c.product.stockQuantity, c.quantity + delta) }
            : c
        )
        .filter((c) => c.quantity > 0)
    );
  };

  const subtotal = cart.reduce((sum, c) => sum + c.product.sellingPriceMmk * c.quantity, 0);
  const safeDiscount = Math.min(subtotal, Math.max(0, discountMmk));
  const taxable = Math.max(0, subtotal - safeDiscount);
  const tax = Math.round((taxable * (business?.taxRatePercent || 0)) / 100);
  const total = taxable + tax;
  const parsedCash = Number(cashReceived) || total;
  const change = paymentMethod === 'CASH' ? Math.max(0, parsedCash - total) : 0;

  const handleBarcodeEnter = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key !== 'Enter') return;
    const q = search.trim().toLowerCase();
    if (!q) return;
    const exact = products.find(
      (p) => p.barcode.toLowerCase() === q || p.sku.toLowerCase() === q
    );
    if (exact) {
      addToCart(exact);
      setSearch('');
    }
  };

  const handleCheckout = async () => {
    if (cart.length === 0 || submitting) return;
    setSubmitting(true);
    try {
      const receipt = await onCompleteSale({
        cart,
        discountMmk: safeDiscount,
        paymentMethod,
        cashReceivedMmk: paymentMethod === 'CASH' ? Math.max(total, parsedCash) : total,
        note: note.trim() || undefined,
      });
      setCart([]);
      setDiscountMmk(0);
      setCashReceived('');
      setNote('');
      if (receipt) setLastReceipt(receipt);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="space-y-4">
      {!isOnline && (
        <div className="rounded-xl bg-amber-100 dark:bg-amber-500/20 border border-amber-300 dark:border-amber-500/40 px-4 py-2.5 text-xs sm:text-sm text-amber-900 dark:text-amber-200 flex items-center gap-2">
          <WifiOff className="h-4 w-4 shrink-0" />
          Offline Mode Active: Cash sales are stored in your local IndexedDB offline queue with idempotency keys and auto-sync when online.
        </div>
      )}

      <div className="grid lg:grid-cols-12 gap-5 items-start">
        {/* Product Catalog */}
        <div className="lg:col-span-7 xl:col-span-8 space-y-4">
          <div className="flex flex-wrap gap-2">
            <div className="relative flex-1 min-w-[220px]">
              <Search className="h-4 w-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                onKeyDown={handleBarcodeEnter}
                placeholder={tr(
                  lang,
                  'Search product, SKU, or scan barcode + Enter...',
                  'ကုန်ပစ္စည်းအမည်၊ SKU သို့မဟုတ် ဘားကုဒ်ရိုက်ထည့်ပါ...'
                )}
                className="w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-[#111E33] pl-10 pr-10 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-blue-500"
              />
              <Barcode className="h-4 w-4 text-slate-400 absolute right-3.5 top-1/2 -translate-y-1/2" />
            </div>
          </div>

          <div className="flex gap-1.5 overflow-x-auto pb-1">
            {categories.map((cat) => (
              <button
                key={cat}
                onClick={() => setSelectedCategory(cat)}
                className={`px-3 py-1.5 rounded-xl text-xs font-semibold shrink-0 cursor-pointer ${
                  selectedCategory === cat
                    ? 'bg-blue-600 text-white'
                    : 'bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-300'
                }`}
              >
                {cat}
              </button>
            ))}
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-3 xl:grid-cols-4 gap-3">
            {filteredProducts.map((p) => {
              const out = p.stockQuantity <= 0;
              return (
                <button
                  key={p.id}
                  disabled={out}
                  onClick={() => addToCart(p)}
                  className={`text-left rounded-2xl border p-3.5 transition-all flex flex-col justify-between gap-2 ${
                    out
                      ? 'opacity-50 cursor-not-allowed bg-slate-100 dark:bg-slate-900 border-slate-200 dark:border-slate-800'
                      : 'bg-white dark:bg-[#111E33] border-slate-200 dark:border-slate-800 hover:border-blue-500 hover:shadow-md cursor-pointer'
                  }`}
                >
                  <div>
                    <div className="text-[11px] font-semibold text-slate-400 uppercase">{p.category}</div>
                    <div className="font-bold text-sm line-clamp-2 mt-0.5">{p.name}</div>
                    <div className="text-[11px] text-slate-500 mt-0.5">SKU: {p.sku}</div>
                  </div>
                  <div className="flex items-end justify-between gap-1 pt-2 border-t border-slate-100 dark:border-slate-800">
                    <div className="font-extrabold text-sm text-blue-600 dark:text-blue-400 tabular-nums">
                      {formatMoney(p.sellingPriceMmk, currency)}
                    </div>
                    <span
                      className={`text-[10px] font-bold px-2 py-0.5 rounded-full ${
                        out
                          ? 'bg-rose-100 text-rose-700'
                          : p.stockQuantity <= p.minStockAlert
                            ? 'bg-amber-100 text-amber-800'
                            : 'bg-emerald-100 text-emerald-700 dark:bg-emerald-500/20 dark:text-emerald-300'
                      }`}
                    >
                      {out ? 'OUT' : `${p.stockQuantity} ${p.unit}`}
                    </span>
                  </div>
                </button>
              );
            })}
          </div>
        </div>

        {/* Cart & Checkout Panel */}
        <div className="lg:col-span-5 xl:col-span-4 space-y-4">
          <div className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4 space-y-4 shadow-sm">
            <div className="flex items-center justify-between">
              <h2 className="font-bold text-base flex items-center gap-2">
                <ShoppingBag className="h-5 w-5 text-blue-600" />
                {tr(lang, 'Current Cart', 'စျေးခြင်းတောင်း')} ({cart.reduce((a, c) => a + c.quantity, 0)})
              </h2>
              {cart.length > 0 && (
                <button
                  onClick={() => setCart([])}
                  className="text-xs text-rose-500 font-semibold hover:underline"
                >
                  Clear
                </button>
              )}
            </div>

            {cart.length === 0 ? (
              <div className="py-10 text-center text-xs text-slate-500">
                Tap products or scan a barcode to start a sale.
              </div>
            ) : (
              <div className="space-y-2.5 max-h-72 overflow-y-auto pr-1">
                {cart.map((c) => (
                  <div
                    key={c.product.id}
                    className="flex items-center justify-between gap-2 rounded-xl bg-slate-50 dark:bg-slate-800/50 p-2.5"
                  >
                    <div className="min-w-0 flex-1">
                      <div className="font-semibold text-xs sm:text-sm truncate">{c.product.name}</div>
                      <div className="text-xs text-slate-500 tabular-nums">
                        {formatMoney(c.product.sellingPriceMmk, currency)} × {c.quantity}
                      </div>
                    </div>
                    <div className="flex items-center gap-1">
                      <button
                        onClick={() => updateQty(c.product.id, -1)}
                        className="p-1.5 rounded-lg bg-white dark:bg-slate-700 border border-slate-200 dark:border-slate-600"
                      >
                        <Minus className="h-3.5 w-3.5" />
                      </button>
                      <span className="w-7 text-center text-xs font-bold tabular-nums">{c.quantity}</span>
                      <button
                        onClick={() => updateQty(c.product.id, 1)}
                        className="p-1.5 rounded-lg bg-white dark:bg-slate-700 border border-slate-200 dark:border-slate-600"
                      >
                        <Plus className="h-3.5 w-3.5" />
                      </button>
                      <button
                        onClick={() => updateQty(c.product.id, -c.quantity)}
                        className="p-1.5 text-rose-500"
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}

            {/* Payment Method Selector */}
            <div className="grid grid-cols-3 gap-2">
              {(['CASH', 'MM_QR', 'BANK_QR'] as PaymentMethod[]).map((m) => (
                <button
                  key={m}
                  onClick={() => setPaymentMethod(m)}
                  className={`py-2 px-2 rounded-xl text-xs font-bold border transition-colors cursor-pointer ${
                    paymentMethod === m
                      ? 'bg-blue-600 text-white border-blue-600'
                      : 'border-slate-200 dark:border-slate-700 text-slate-600 dark:text-slate-300'
                  }`}
                >
                  {m.replace('_', ' ')}
                </button>
              ))}
            </div>

            <div className="grid grid-cols-2 gap-2">
              <div>
                <label className="text-[11px] font-semibold text-slate-500">Discount ({currency})</label>
                <input
                  type="number"
                  min={0}
                  value={discountMmk || ''}
                  onChange={(e) => setDiscountMmk(Math.max(0, Number(e.target.value) || 0))}
                  placeholder="0"
                  className="mt-1 w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-transparent px-3 py-2 text-sm tabular-nums"
                />
              </div>
              {paymentMethod === 'CASH' && (
                <div>
                  <label className="text-[11px] font-semibold text-slate-500">Cash Received</label>
                  <input
                    type="number"
                    min={0}
                    value={cashReceived}
                    onChange={(e) => setCashReceived(e.target.value)}
                    placeholder={String(total)}
                    className="mt-1 w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-transparent px-3 py-2 text-sm tabular-nums"
                  />
                </div>
              )}
            </div>

            <input
              type="text"
              value={note}
              onChange={(e) => setNote(e.target.value)}
              placeholder="Optional order note..."
              className="w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-transparent px-3 py-2 text-xs"
            />

            {/* Totals */}
            <div className="space-y-1.5 border-t border-slate-200 dark:border-slate-800 pt-3 text-sm">
              <div className="flex justify-between text-slate-500 text-xs">
                <span>Subtotal</span>
                <span className="tabular-nums">{formatMoney(subtotal, currency)}</span>
              </div>
              {safeDiscount > 0 && (
                <div className="flex justify-between text-amber-600 text-xs">
                  <span>Discount</span>
                  <span className="tabular-nums">-{formatMoney(safeDiscount, currency)}</span>
                </div>
              )}
              {tax > 0 && (
                <div className="flex justify-between text-slate-500 text-xs">
                  <span>Tax ({business?.taxRatePercent}%)</span>
                  <span className="tabular-nums">{formatMoney(tax, currency)}</span>
                </div>
              )}
              <div className="flex justify-between font-extrabold text-base pt-1">
                <span>Total</span>
                <span className="tabular-nums text-blue-600 dark:text-blue-400">
                  {formatMoney(total, currency)}
                </span>
              </div>
              {paymentMethod === 'CASH' && change > 0 && (
                <div className="flex justify-between text-emerald-600 text-xs font-semibold">
                  <span>Change Due</span>
                  <span className="tabular-nums">{formatMoney(change, currency)}</span>
                </div>
              )}
            </div>

            <button
              onClick={handleCheckout}
              disabled={cart.length === 0 || submitting}
              className="w-full rounded-2xl bg-blue-600 hover:bg-blue-700 disabled:opacity-50 py-3.5 text-sm font-bold text-white flex items-center justify-center gap-2 cursor-pointer"
            >
              <CreditCard className="h-4 w-4" />
              {submitting
                ? 'Processing...'
                : isOnline
                  ? `Complete Sale • ${formatMoney(total, currency)}`
                  : `Queue Offline Sale • ${formatMoney(total, currency)}`}
            </button>
          </div>

          {/* Pending MM QR Queue */}
          {pendingMmQr.length > 0 && (
            <div className="rounded-2xl bg-amber-50 dark:bg-amber-500/10 border border-amber-300 dark:border-amber-500/30 p-4 space-y-2.5">
              <div className="font-bold text-xs text-amber-900 dark:text-amber-300 flex items-center gap-1.5">
                <QrCode className="h-4 w-4" />
                Pending MM QR Confirmations ({pendingMmQr.length})
              </div>
              {pendingMmQr.map((tx) => (
                <div
                  key={tx.id}
                  className="rounded-xl bg-white dark:bg-[#0E1A2F] p-2.5 flex items-center justify-between gap-2 text-xs"
                >
                  <div>
                    <div className="font-bold tabular-nums">{formatMoney(tx.amountMmk, currency)}</div>
                    <div className="text-slate-500">{tx.cashierName} • {formatDateTime(tx.createdAtMs)}</div>
                  </div>
                  <button
                    onClick={() => onConfirmMmQr(tx)}
                    className="rounded-lg bg-emerald-600 text-white px-2.5 py-1.5 font-bold flex items-center gap-1 cursor-pointer"
                  >
                    <CheckCircle2 className="h-3.5 w-3.5" />
                    Approve
                  </button>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>

      {/* Printable Receipt Modal */}
      {lastReceipt && (
        <div className="fixed inset-0 z-50 bg-black/60 flex items-center justify-center p-4">
          <div className="bg-white dark:bg-[#111E33] rounded-2xl max-w-md w-full p-6 space-y-4 shadow-2xl">
            <div className="text-center border-b border-dashed border-slate-300 dark:border-slate-700 pb-3">
              <div className="font-extrabold text-lg">{business?.name || 'My POS'}</div>
              <div className="text-xs text-slate-500">{lastReceipt.receiptNumber} • {formatDateTime(lastReceipt.createdAtMs)}</div>
            </div>
            <div className="space-y-1.5 text-sm">
              {lastReceipt.items.map((it) => (
                <div key={it.productId} className="flex justify-between">
                  <span>{it.productName} × {it.quantity}</span>
                  <span className="tabular-nums font-medium">{formatMoney(it.lineTotalMmk, currency)}</span>
                </div>
              ))}
            </div>
            <div className="border-t border-dashed border-slate-300 dark:border-slate-700 pt-3 flex justify-between font-extrabold text-base">
              <span>Total Paid ({lastReceipt.paymentMethod})</span>
              <span className="tabular-nums">{formatMoney(lastReceipt.totalMmk, currency)}</span>
            </div>
            <div className="no-print flex gap-2 pt-2">
              <button
                onClick={() => window.print()}
                className="flex-1 rounded-xl bg-blue-600 text-white py-2.5 text-sm font-bold flex items-center justify-center gap-2 cursor-pointer"
              >
                <Printer className="h-4 w-4" />
                Print Receipt
              </button>
              <button
                onClick={() => setLastReceipt(null)}
                className="flex-1 rounded-xl border border-slate-300 dark:border-slate-700 py-2.5 text-sm font-semibold cursor-pointer"
              >
                Close
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
