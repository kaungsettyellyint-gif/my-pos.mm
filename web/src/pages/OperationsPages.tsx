import React, { useState } from 'react';
import { Building2, CheckCircle2, Plus, RotateCcw, Trash2, Users } from 'lucide-react';
import type {
  AppLanguage,
  Business,
  CustomerRecord,
  ExpenseCategory,
  OperatingExpense,
  PaymentMethod,
  Product,
  Purchase,
  Sale,
  Supplier,
} from '../types/pos';
import { EXPENSE_CATEGORY_LABELS, formatDateTime, formatMoney, tr } from '../lib/i18n';

// ---- PRODUCTS PAGE ----
export const ProductsPage: React.FC<{
  business: Business | null;
  products: Product[];
  lang: AppLanguage;
  onSaveProduct: (p: {
    name: string;
    sku: string;
    barcode: string;
    category: string;
    unit: string;
    purchasePriceMmk: number;
    sellingPriceMmk: number;
    stockQuantity: number;
    minStockAlert: number;
  }) => Promise<void>;
}> = ({ business, products, lang, onSaveProduct }) => {
  const [showForm, setShowForm] = useState(false);
  const [name, setName] = useState('');
  const [sku, setSku] = useState('');
  const [barcode, setBarcode] = useState('');
  const [category, setCategory] = useState('General');
  const [unit, setUnit] = useState('pcs');
  const [cost, setCost] = useState('');
  const [price, setPrice] = useState('');
  const [stock, setStock] = useState('10');
  const [minStock, setMinStock] = useState('5');
  const currency = business?.currency || 'MMK';

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!name.trim()) return;
    await onSaveProduct({
      name,
      sku: sku || `SKU-${Date.now().toString().slice(-4)}`,
      barcode,
      category,
      unit,
      purchasePriceMmk: Number(cost) || 0,
      sellingPriceMmk: Number(price) || 0,
      stockQuantity: Number(stock) || 0,
      minStockAlert: Number(minStock) || 5,
    });
    setName('');
    setSku('');
    setBarcode('');
    setCost('');
    setPrice('');
    setShowForm(false);
  };

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-extrabold">{tr(lang, 'Products & Inventory', 'ကုန်ပစ္စည်းနှင့် လက်ကျန်စာရင်း')} ({products.length})</h1>
        <button
          onClick={() => setShowForm((v) => !v)}
          className="inline-flex items-center gap-1.5 rounded-xl bg-blue-600 text-white px-4 py-2 text-xs sm:text-sm font-bold cursor-pointer"
        >
          <Plus className="h-4 w-4" /> Add Product
        </button>
      </div>

      {showForm && (
        <form onSubmit={submit} className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4 grid sm:grid-cols-3 gap-3">
          <input required value={name} onChange={(e) => setName(e.target.value)} placeholder="Product Name *" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
          <input value={sku} onChange={(e) => setSku(e.target.value)} placeholder="SKU (e.g. COF-01)" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
          <input value={barcode} onChange={(e) => setBarcode(e.target.value)} placeholder="Barcode" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
          <input value={category} onChange={(e) => setCategory(e.target.value)} placeholder="Category" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
          <input type="number" required value={cost} onChange={(e) => setCost(e.target.value)} placeholder={`Purchase Cost (${currency}) *`} className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
          <input type="number" required value={price} onChange={(e) => setPrice(e.target.value)} placeholder={`Selling Price (${currency}) *`} className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
          <input type="number" value={stock} onChange={(e) => setStock(e.target.value)} placeholder="Initial Stock" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
          <input type="number" value={minStock} onChange={(e) => setMinStock(e.target.value)} placeholder="Low Stock Alert" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
          <input value={unit} onChange={(e) => setUnit(e.target.value)} placeholder="Unit (pcs/bag/box)" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
          <div className="sm:col-span-3 flex justify-end gap-2">
            <button type="button" onClick={() => setShowForm(false)} className="px-4 py-2 rounded-xl border border-slate-300 dark:border-slate-700 text-xs font-semibold">Cancel</button>
            <button type="submit" className="px-5 py-2 rounded-xl bg-blue-600 text-white text-xs font-bold">Save Product</button>
          </div>
        </form>
      )}

      <div className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 overflow-x-auto">
        <table className="w-full text-left text-xs sm:text-sm">
          <thead className="bg-slate-50 dark:bg-slate-800/70 text-slate-500">
            <tr>
              <th className="p-3">Product</th>
              <th className="p-3">SKU / Barcode</th>
              <th className="p-3">Cost</th>
              <th className="p-3">Selling Price</th>
              <th className="p-3">Stock</th>
              <th className="p-3">Stock Value</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100 dark:divide-slate-800 tabular-nums">
            {products.map((p) => (
              <tr key={p.id}>
                <td className="p-3 font-semibold">{p.name}<div className="text-[11px] text-slate-500 font-normal">{p.category}</div></td>
                <td className="p-3 text-slate-500">{p.sku}{p.barcode ? ` • ${p.barcode}` : ''}</td>
                <td className="p-3">{formatMoney(p.purchasePriceMmk, currency)}</td>
                <td className="p-3 font-bold text-blue-600 dark:text-blue-400">{formatMoney(p.sellingPriceMmk, currency)}</td>
                <td className="p-3">
                  <span className={`px-2 py-0.5 rounded-full text-xs font-bold ${p.stockQuantity <= 0 ? 'bg-rose-100 text-rose-700' : p.stockQuantity <= p.minStockAlert ? 'bg-amber-100 text-amber-800' : 'bg-emerald-100 text-emerald-700 dark:bg-emerald-500/20 dark:text-emerald-300'}`}>
                    {p.stockQuantity} {p.unit}
                  </span>
                </td>
                <td className="p-3 font-semibold">{formatMoney(p.stockQuantity * p.purchasePriceMmk, currency)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
};

// ---- PURCHASES & SUPPLIERS PAGE ----
export const PurchasesPage: React.FC<{
  business: Business | null;
  products: Product[];
  suppliers: Supplier[];
  purchases: Purchase[];
  onRecordPurchase: (p: {
    supplierId: string;
    supplierName: string;
    invoiceNumber: string;
    productId: string;
    productName: string;
    quantity: number;
    unitCostMmk: number;
    paidAmountMmk: number;
    note: string;
  }) => Promise<void>;
  onAddSupplier: (s: { name: string; phone: string; email: string; address: string; note: string }) => Promise<void>;
  onSettlePayable: (purchase: Purchase, amount: number) => Promise<void>;
}> = ({ business, products, suppliers, purchases, onRecordPurchase, onAddSupplier, onSettlePayable }) => {
  const [selectedProdId, setSelectedProdId] = useState(products[0]?.id ?? '');
  const [supplierName, setSupplierName] = useState('');
  const [invoiceNumber, setInvoiceNumber] = useState('');
  const [qty, setQty] = useState('10');
  const [unitCost, setUnitCost] = useState('');
  const [paid, setPaid] = useState('');
  const [supName, setSupName] = useState('');
  const [supPhone, setSupPhone] = useState('');
  const currency = business?.currency || 'MMK';

  const submitPurchase = async (e: React.FormEvent) => {
    e.preventDefault();
    const prod = products.find((p) => p.id === (selectedProdId || products[0]?.id));
    if (!prod) return;
    const q = Math.max(1, Number(qty) || 1);
    const uc = Number(unitCost) || prod.purchasePriceMmk;
    const total = q * uc;
    const paidNum = paid === '' ? total : Math.max(0, Number(paid) || 0);
    await onRecordPurchase({
      supplierId: suppliers.find((s) => s.name === supplierName)?.id || '',
      supplierName: supplierName || suppliers[0]?.name || 'Supplier',
      invoiceNumber: invoiceNumber || `INV-${Date.now().toString().slice(-5)}`,
      productId: prod.id,
      productName: prod.name,
      quantity: q,
      unitCostMmk: uc,
      paidAmountMmk: paidNum,
      note: 'Recorded via Web POS',
    });
    setInvoiceNumber('');
    setPaid('');
  };

  return (
    <div className="space-y-5">
      <h1 className="text-xl font-extrabold">Stock Purchases &amp; Suppliers</h1>
      <div className="grid lg:grid-cols-2 gap-4">
        <form onSubmit={submitPurchase} className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4 space-y-3">
          <h2 className="font-bold text-sm">Record Stock Purchase (Updates Weighted-Avg Cost &amp; Stock)</h2>
          <div className="grid sm:grid-cols-2 gap-2.5">
            <select value={selectedProdId || products[0]?.id || ''} onChange={(e) => setSelectedProdId(e.target.value)} className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm">
              {products.map((p) => <option key={p.id} value={p.id} className="text-slate-900">{p.name}</option>)}
            </select>
            <input value={supplierName} onChange={(e) => setSupplierName(e.target.value)} placeholder="Supplier Name" list="sup-list" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
            <datalist id="sup-list">{suppliers.map((s) => <option key={s.id} value={s.name} />)}</datalist>
            <input value={invoiceNumber} onChange={(e) => setInvoiceNumber(e.target.value)} placeholder="Invoice #" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
            <input type="number" min={1} value={qty} onChange={(e) => setQty(e.target.value)} placeholder="Quantity" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
            <input type="number" min={0} value={unitCost} onChange={(e) => setUnitCost(e.target.value)} placeholder={`Unit Cost (${currency})`} className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
            <input type="number" min={0} value={paid} onChange={(e) => setPaid(e.target.value)} placeholder="Paid Now (blank = Full)" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
          </div>
          <button type="submit" disabled={products.length === 0} className="rounded-xl bg-blue-600 text-white px-4 py-2 text-xs font-bold cursor-pointer">
            Record Stock Purchase
          </button>
        </form>

        <form
          onSubmit={async (e) => {
            e.preventDefault();
            if (!supName.trim()) return;
            await onAddSupplier({ name: supName, phone: supPhone, email: '', address: '', note: '' });
            setSupName('');
            setSupPhone('');
          }}
          className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4 space-y-3"
        >
          <h2 className="font-bold text-sm">Add Supplier ({suppliers.length})</h2>
          <div className="grid sm:grid-cols-2 gap-2.5">
            <input required value={supName} onChange={(e) => setSupName(e.target.value)} placeholder="Supplier Company Name *" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
            <input value={supPhone} onChange={(e) => setSupPhone(e.target.value)} placeholder="Phone" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
          </div>
          <button type="submit" className="rounded-xl bg-slate-900 dark:bg-slate-700 text-white px-4 py-2 text-xs font-bold cursor-pointer">
            Save Supplier
          </button>
        </form>
      </div>

      <div className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 overflow-x-auto">
        <table className="w-full text-left text-xs sm:text-sm">
          <thead className="bg-slate-50 dark:bg-slate-800/70 text-slate-500">
            <tr>
              <th className="p-3">Date / Invoice</th>
              <th className="p-3">Supplier</th>
              <th className="p-3">Total Cost</th>
              <th className="p-3">Paid</th>
              <th className="p-3">Payable</th>
              <th className="p-3">Action</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100 dark:divide-slate-800 tabular-nums">
            {purchases.map((p) => (
              <tr key={p.id}>
                <td className="p-3 font-semibold">{p.invoiceNumber || p.id.slice(0, 8)}<div className="text-[11px] text-slate-500 font-normal">{formatDateTime(p.createdAtMs)}</div></td>
                <td className="p-3">{p.supplierName}</td>
                <td className="p-3 font-bold">{formatMoney(p.totalCostMmk, currency)}</td>
                <td className="p-3 text-emerald-600">{formatMoney(p.paidAmountMmk, currency)}</td>
                <td className="p-3 font-bold text-amber-600">{formatMoney(p.outstandingAmountMmk, currency)}</td>
                <td className="p-3">
                  {p.outstandingAmountMmk > 0 ? (
                    <button
                      onClick={() => onSettlePayable(p, p.outstandingAmountMmk)}
                      className="inline-flex items-center gap-1 rounded-lg bg-emerald-600 text-white px-2.5 py-1 text-xs font-bold cursor-pointer"
                    >
                      <CheckCircle2 className="h-3.5 w-3.5" /> Mark Paid
                    </button>
                  ) : (
                    <span className="text-xs text-emerald-600 font-semibold">PAID</span>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
};

// ---- EXPENSES PAGE ----
export const ExpensesPage: React.FC<{
  business: Business | null;
  expenses: OperatingExpense[];
  onAddExpense: (e: { category: ExpenseCategory; title: string; amountMmk: number; paymentMethod: PaymentMethod; note: string }) => Promise<void>;
  onDeleteExpense: (id: string) => Promise<void>;
}> = ({ business, expenses, onAddExpense, onDeleteExpense }) => {
  const [category, setCategory] = useState<ExpenseCategory>('UTILITIES');
  const [title, setTitle] = useState('');
  const [amount, setAmount] = useState('');
  const [note, setNote] = useState('');
  const currency = business?.currency || 'MMK';

  return (
    <div className="space-y-5">
      <h1 className="text-xl font-extrabold">Operating Expenses (Separate from Stock Purchases)</h1>
      <form
        onSubmit={async (e) => {
          e.preventDefault();
          if (!title.trim() || !(Number(amount) > 0)) return;
          await onAddExpense({ category, title, amountMmk: Number(amount), paymentMethod: 'CASH', note });
          setTitle('');
          setAmount('');
          setNote('');
        }}
        className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4 grid sm:grid-cols-4 gap-3"
      >
        <select value={category} onChange={(e) => setCategory(e.target.value as ExpenseCategory)} className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm">
          {(Object.keys(EXPENSE_CATEGORY_LABELS) as ExpenseCategory[]).map((c) => (
            <option key={c} value={c} className="text-slate-900">{EXPENSE_CATEGORY_LABELS[c].en}</option>
          ))}
        </select>
        <input required value={title} onChange={(e) => setTitle(e.target.value)} placeholder="Expense Title (e.g. Shop Rent) *" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
        <input required type="number" min={1} value={amount} onChange={(e) => setAmount(e.target.value)} placeholder={`Amount (${currency}) *`} className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
        <button type="submit" className="rounded-xl bg-amber-600 hover:bg-amber-700 text-white text-sm font-bold cursor-pointer">
          Add Expense
        </button>
      </form>

      <div className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 divide-y divide-slate-100 dark:divide-slate-800">
        {expenses.map((exp) => (
          <div key={exp.id} className="p-4 flex items-center justify-between gap-3">
            <div>
              <div className="font-bold text-sm">{exp.title}</div>
              <div className="text-xs text-slate-500">
                {EXPENSE_CATEGORY_LABELS[exp.category]?.en ?? exp.category} • {formatDateTime(exp.incurredAtMs)}
              </div>
            </div>
            <div className="flex items-center gap-3">
              <span className="font-extrabold text-amber-600 tabular-nums">{formatMoney(exp.amountMmk, currency)}</span>
              <button onClick={() => onDeleteExpense(exp.id)} className="p-1.5 text-rose-500 hover:bg-rose-500/10 rounded-lg cursor-pointer">
                <Trash2 className="h-4 w-4" />
              </button>
            </div>
          </div>
        ))}
        {expenses.length === 0 && <div className="p-6 text-center text-xs text-slate-500">No operating expenses recorded yet.</div>}
      </div>
    </div>
  );
};

// ---- SALES HISTORY & REFUNDS PAGE ----
export const SalesHistoryPage: React.FC<{
  business: Business | null;
  sales: Sale[];
  onRefundSale: (sale: Sale) => Promise<void>;
}> = ({ business, sales, onRefundSale }) => {
  const currency = business?.currency || 'MMK';
  return (
    <div className="space-y-4">
      <h1 className="text-xl font-extrabold">Sales History &amp; Refunds ({sales.length})</h1>
      <div className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 overflow-x-auto">
        <table className="w-full text-left text-xs sm:text-sm">
          <thead className="bg-slate-50 dark:bg-slate-800/70 text-slate-500">
            <tr>
              <th className="p-3">Receipt</th>
              <th className="p-3">Items</th>
              <th className="p-3">Payment</th>
              <th className="p-3">Total</th>
              <th className="p-3">COGS</th>
              <th className="p-3">Status</th>
              <th className="p-3">Action</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100 dark:divide-slate-800 tabular-nums">
            {sales.map((sale) => (
              <tr key={sale.id}>
                <td className="p-3 font-semibold">{sale.receiptNumber}<div className="text-[11px] text-slate-500 font-normal">{formatDateTime(sale.createdAtMs)}</div></td>
                <td className="p-3">{sale.itemCount} items</td>
                <td className="p-3">{sale.paymentMethod}</td>
                <td className="p-3 font-bold">{formatMoney(sale.totalMmk, currency)}</td>
                <td className="p-3 text-slate-500">{formatMoney(sale.totalCogsMmk, currency)}</td>
                <td className="p-3">
                  <span className={`px-2 py-0.5 rounded-full text-[11px] font-bold ${sale.status === 'COMPLETED' ? 'bg-emerald-100 text-emerald-700' : 'bg-rose-100 text-rose-700'}`}>
                    {sale.status}
                  </span>
                </td>
                <td className="p-3">
                  {sale.status !== 'REFUNDED' && (
                    <button
                      onClick={() => onRefundSale(sale)}
                      className="inline-flex items-center gap-1 rounded-lg border border-rose-300 text-rose-600 px-2.5 py-1 text-xs font-semibold hover:bg-rose-50 cursor-pointer"
                    >
                      <RotateCcw className="h-3.5 w-3.5" /> Refund
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
};

// ---- CUSTOMERS PAGE ----
export const CustomersPage: React.FC<{
  business: Business | null;
  customers: CustomerRecord[];
  onAddCustomer: (c: { name: string; phone: string; email: string; address: string; notes: string }) => Promise<void>;
}> = ({ business, customers, onAddCustomer }) => {
  const [name, setName] = useState('');
  const [phone, setPhone] = useState('');
  const [address, setAddress] = useState('');
  const currency = business?.currency || 'MMK';

  return (
    <div className="space-y-4">
      <h1 className="text-xl font-extrabold flex items-center gap-2"><Users className="h-5 w-5 text-blue-600" /> Customers ({customers.length})</h1>
      <form
        onSubmit={async (e) => {
          e.preventDefault();
          if (!name.trim()) return;
          await onAddCustomer({ name, phone, email: '', address, notes: '' });
          setName('');
          setPhone('');
          setAddress('');
        }}
        className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4 grid sm:grid-cols-4 gap-3"
      >
        <input required value={name} onChange={(e) => setName(e.target.value)} placeholder="Customer Name *" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
        <input value={phone} onChange={(e) => setPhone(e.target.value)} placeholder="Phone" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
        <input value={address} onChange={(e) => setAddress(e.target.value)} placeholder="Address" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
        <button type="submit" className="rounded-xl bg-blue-600 text-white text-sm font-bold cursor-pointer">Add Customer</button>
      </form>
      <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-3">
        {customers.map((c) => (
          <div key={c.id} className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4">
            <div className="font-bold">{c.name}</div>
            <div className="text-xs text-slate-500">{c.phone || 'No phone'} • {c.address || 'No address'}</div>
            <div className="mt-2 text-xs font-semibold text-blue-600 tabular-nums">
              {c.visitCount} visits • {formatMoney(c.totalSpentMmk, currency)}
            </div>
          </div>
        ))}
      </div>
    </div>
  );
};

// ---- SETTINGS & MULTI-SHOP PAGE ----
export const SettingsPage: React.FC<{
  business: Business | null;
  onUpdateSettings: (updates: { name: string; currency: string; taxRatePercent: number }) => Promise<void>;
  onCreateShop: (shop: { name: string; businessType: string; phone: string; address: string; currency: string }) => Promise<void>;
}> = ({ business, onUpdateSettings, onCreateShop }) => {
  const [name, setName] = useState(business?.name || '');
  const [currency, setCurrency] = useState(business?.currency || 'MMK');
  const [taxRate, setTaxRate] = useState(String(business?.taxRatePercent ?? 0));
  const [newShopName, setNewShopName] = useState('');
  const [newShopType, setNewShopType] = useState('Retail');

  return (
    <div className="space-y-5 max-w-3xl">
      <h1 className="text-xl font-extrabold">Business Settings &amp; Multi-Shop Management</h1>

      {business && (
        <form
          onSubmit={async (e) => {
            e.preventDefault();
            await onUpdateSettings({ name: name || business.name, currency, taxRatePercent: Number(taxRate) || 0 });
          }}
          className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-5 space-y-3"
        >
          <h2 className="font-bold text-sm">Active Business Profile</h2>
          <div className="grid sm:grid-cols-3 gap-3">
            <input value={name} onChange={(e) => setName(e.target.value)} placeholder="Shop Name" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
            <select value={currency} onChange={(e) => setCurrency(e.target.value)} className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm">
              <option value="MMK" className="text-slate-900">MMK (Myanmar Kyat)</option>
              <option value="USD" className="text-slate-900">USD ($)</option>
              <option value="THB" className="text-slate-900">THB (฿)</option>
              <option value="SGD" className="text-slate-900">SGD (S$)</option>
            </select>
            <input type="number" min={0} max={50} value={taxRate} onChange={(e) => setTaxRate(e.target.value)} placeholder="Tax %" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
          </div>
          <button type="submit" className="rounded-xl bg-blue-600 text-white px-4 py-2 text-xs font-bold cursor-pointer">
            Save Business Settings
          </button>
        </form>
      )}

      <form
        onSubmit={async (e) => {
          e.preventDefault();
          if (!newShopName.trim()) return;
          await onCreateShop({ name: newShopName, businessType: newShopType, phone: '', address: '', currency: 'MMK' });
          setNewShopName('');
        }}
        className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-5 space-y-3"
      >
        <h2 className="font-bold text-sm flex items-center gap-2"><Building2 className="h-4 w-4 text-blue-600" /> Create Additional Shop (Multi-Tenant Isolation)</h2>
        <div className="grid sm:grid-cols-2 gap-3">
          <input required value={newShopName} onChange={(e) => setNewShopName(e.target.value)} placeholder="New Shop Name *" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
          <input value={newShopType} onChange={(e) => setNewShopType(e.target.value)} placeholder="Business Type (Retail / Cafe / Pharmacy)" className="rounded-xl border border-slate-300 dark:border-slate-700 bg-transparent px-3 py-2 text-sm" />
        </div>
        <button type="submit" className="rounded-xl bg-slate-900 dark:bg-slate-700 text-white px-4 py-2 text-xs font-bold cursor-pointer">
          Create Isolated Shop
        </button>
      </form>
    </div>
  );
};
