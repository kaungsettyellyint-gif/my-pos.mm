import { useCallback, useEffect, useMemo, useState } from 'react';
import { onAuthStateChanged, type User } from 'firebase/auth';
import {
  completeGoogleRedirectSignIn,
  firebaseAuth,
  isFirebaseConfigured,
  signInWithGoogleAccount,
  signOutGoogleAccount,
} from './firebase';
import type {
  AnalyticsFilter,
  AppLanguage,
  Branch,
  Business,
  CartItem,
  CustomerRecord,
  OperatingExpense,
  PaymentMethod,
  PaymentTransaction,
  Product,
  Purchase,
  Sale,
  StockMovement,
  Supplier,
} from './types/pos';
import { computeBusinessAnalytics } from './lib/analyticsEngine';
import {
  buildQueuedSaleFromCart,
  enqueueOfflineSale,
  listQueuedSales,
  removeQueuedSale,
} from './lib/offlineQueue';
import {
  completeSaleAtomic,
  confirmPendingMmQrAtomic,
  createBusinessShop,
  deleteOperatingExpenseDoc,
  recordPurchaseAtomic,
  refundSaleAtomic,
  saveCustomerDoc,
  saveOperatingExpenseDoc,
  saveProductDoc,
  saveSupplierDoc,
  settlePurchasePayment,
  subscribeBusinessWorkspace,
  subscribeUserBusinesses,
  updateBusinessSettingsDoc,
} from './services/posService';
import { createInitialDemoWorkspace } from './services/demoWorkspace';
import { AppShell, type WebRoute } from './components/AppShell';
import { LandingPage } from './pages/LandingPage';
import { DashboardPage } from './pages/DashboardPage';
import { PosCheckoutPage } from './pages/PosCheckoutPage';
import { AnalyticsCenterPage } from './pages/AnalyticsCenterPage';
import { ExportCenterPage } from './pages/ExportCenterPage';
import {
  CustomersPage,
  ExpensesPage,
  ProductsPage,
  PurchasesPage,
  SalesHistoryPage,
  SettingsPage,
} from './pages/OperationsPages';

interface BeforeInstallPromptEvent extends Event {
  prompt: () => Promise<void>;
}

export function App() {
  const [user, setUser] = useState<User | null>(null);
  const [authLoading, setAuthLoading] = useState(isFirebaseConfigured);
  const [signingIn, setSigningIn] = useState(false);
  const [authError, setAuthError] = useState<string | null>(null);
  const [isDemoMode, setIsDemoMode] = useState(false);

  const [route, setRoute] = useState<WebRoute>('dashboard');
  const [lang, setLang] = useState<AppLanguage>('en');
  const [dark, setDark] = useState(() => {
    if (typeof window === 'undefined') return false;
    return localStorage.getItem('mypos_theme') === 'dark';
  });
  const [isOnline, setIsOnline] = useState(() => (typeof navigator !== 'undefined' ? navigator.onLine : true));
  const [queuedCount, setQueuedCount] = useState(0);
  const [toast, setToast] = useState<string | null>(null);
  const [installPrompt, setInstallPrompt] = useState<BeforeInstallPromptEvent | null>(null);

  // Business workspace state
  const [businesses, setBusinesses] = useState<Business[]>([]);
  const [activeBusinessId, setActiveBusinessId] = useState<string | null>(null);
  const [branches, setBranches] = useState<Branch[]>([]);
  const [activeBranchId, setActiveBranchId] = useState<string | null>(null);
  const [products, setProducts] = useState<Product[]>([]);
  const [sales, setSales] = useState<Sale[]>([]);
  const [stockMovements, setStockMovements] = useState<StockMovement[]>([]);
  const [paymentTransactions, setPaymentTransactions] = useState<PaymentTransaction[]>([]);
  const [suppliers, setSuppliers] = useState<Supplier[]>([]);
  const [purchases, setPurchases] = useState<Purchase[]>([]);
  const [expenses, setExpenses] = useState<OperatingExpense[]>([]);
  const [customers, setCustomers] = useState<CustomerRecord[]>([]);

  const [analyticsFilter, setAnalyticsFilter] = useState<AnalyticsFilter>({
    datePreset: 'LAST_30_DAYS',
  });

  const notify = useCallback((msg: string) => {
    setToast(msg);
    setTimeout(() => setToast((cur) => (cur === msg ? null : cur)), 4000);
  }, []);

  // Theme class sync
  useEffect(() => {
    document.documentElement.classList.toggle('dark', dark);
    localStorage.setItem('mypos_theme', dark ? 'dark' : 'light');
  }, [dark]);

  // PWA install prompt & online/offline listeners
  useEffect(() => {
    const onOnline = () => setIsOnline(true);
    const onOffline = () => setIsOnline(false);
    const onBeforeInstall = (e: Event) => {
      e.preventDefault();
      setInstallPrompt(e as BeforeInstallPromptEvent);
    };
    window.addEventListener('online', onOnline);
    window.addEventListener('offline', onOffline);
    window.addEventListener('beforeinstallprompt', onBeforeInstall);
    listQueuedSales().then((list) => setQueuedCount(list.length)).catch(() => {});
    return () => {
      window.removeEventListener('online', onOnline);
      window.removeEventListener('offline', onOffline);
      window.removeEventListener('beforeinstallprompt', onBeforeInstall);
    };
  }, []);

  // Firebase Auth listener + iOS redirect completion
  useEffect(() => {
    if (!firebaseAuth) {
      setAuthLoading(false);
      return;
    }
    completeGoogleRedirectSignIn().catch(() => {});
    return onAuthStateChanged(firebaseAuth, (u) => {
      setUser(u);
      setAuthLoading(false);
    });
  }, []);

  // Subscribe to user's shops when signed in
  useEffect(() => {
    if (!user || isDemoMode) return;
    return subscribeUserBusinesses(
      user.uid,
      (list) => {
        setBusinesses(list);
        setActiveBusinessId((prev) => (prev && list.some((b) => b.id === prev) ? prev : list[0]?.id ?? null));
      },
      (err) => notify(`Sync error: ${err.message}`)
    );
  }, [user, isDemoMode, notify]);

  // Subscribe to active business collections in real time
  useEffect(() => {
    if (!user || !activeBusinessId || isDemoMode) return;
    const sub = subscribeBusinessWorkspace(activeBusinessId, user.uid, {
      onBranches: setBranches,
      onProducts: setProducts,
      onSales: setSales,
      onStockMovements: setStockMovements,
      onPaymentSettings: () => {},
      onPaymentTransactions: setPaymentTransactions,
      onSuppliers: setSuppliers,
      onPurchases: setPurchases,
      onExpenses: setExpenses,
      onCustomers: setCustomers,
      onAuditLogs: () => {},
      onError: (err) => notify(`Firestore sync warning: ${err.message}`),
    });
    return () => sub.unsubscribeAll();
  }, [user, activeBusinessId, isDemoMode, notify]);

  const activeBusiness = useMemo(
    () => businesses.find((b) => b.id === activeBusinessId) ?? businesses[0] ?? null,
    [businesses, activeBusinessId]
  );

  // Auto-sync queued offline sales when internet returns
  useEffect(() => {
    if (!isOnline || !user || !activeBusiness || isDemoMode) return;
    (async () => {
      const queued = await listQueuedSales();
      const forBiz = queued.filter((q) => q.businessId === activeBusiness.id);
      if (forBiz.length === 0) return;
      for (const item of forBiz) {
        try {
          const cart: CartItem[] = item.items.map((it) => ({
            product:
              products.find((p) => p.id === it.productId) ?? {
                id: it.productId,
                businessId: activeBusiness.id,
                branchId: item.branchId,
                ownerId: activeBusiness.ownerId,
                memberUids: activeBusiness.memberUids,
                name: it.productName,
                sku: it.sku,
                barcode: '',
                category: 'General',
                unit: 'pcs',
                variants: [],
                purchasePriceMmk: it.unitCostMmk,
                sellingPriceMmk: it.unitPriceMmk,
                stockQuantity: it.quantity,
                minStockAlert: 0,
                active: true,
                createdAtMs: item.createdAtMs,
                updatedAtMs: item.createdAtMs,
              },
            quantity: it.quantity,
          }));
          await completeSaleAtomic({
            business: activeBusiness,
            branchId: item.branchId,
            branchName: item.branchName,
            user,
            cart,
            discountMmk: item.discountMmk,
            paymentMethod: item.paymentMethod,
            cashReceivedMmk: item.cashReceivedMmk,
            saleId: item.idempotencyKey,
            note: item.note,
          });
          await removeQueuedSale(item.id);
        } catch {
          // Keep in queue for retry if stock or network fails temporarily
        }
      }
      const remaining = await listQueuedSales();
      setQueuedCount(remaining.length);
      if (remaining.length < queued.length) {
        notify(`Synced ${queued.length - remaining.length} offline sale(s) to cloud.`);
      }
    })();
  }, [isOnline, user, activeBusiness, products, isDemoMode, notify]);

  const effectiveFilter = useMemo<AnalyticsFilter>(
    () => ({ ...analyticsFilter, branchId: analyticsFilter.branchId ?? activeBranchId }),
    [analyticsFilter, activeBranchId]
  );

  const analyticsReport = useMemo(
    () =>
      computeBusinessAnalytics({
        products,
        sales,
        purchases,
        expenses,
        stockMovements,
        paymentTransactions,
        branches,
        filter: effectiveFilter,
      }),
    [products, sales, purchases, expenses, stockMovements, paymentTransactions, branches, effectiveFilter]
  );

  const pendingMmQr = useMemo(
    () => paymentTransactions.filter((t) => t.status === 'PENDING'),
    [paymentTransactions]
  );

  const categories = useMemo(
    () => Array.from(new Set(products.map((p) => p.category || 'General'))).sort(),
    [products]
  );

  const enterDemoMode = () => {
    const demo = createInitialDemoWorkspace();
    setIsDemoMode(true);
    setBusinesses([demo.business]);
    setActiveBusinessId(demo.business.id);
    setBranches(demo.branches);
    setProducts(demo.products);
    setSales(demo.sales);
    setPurchases(demo.purchases);
    setExpenses(demo.expenses);
    setSuppliers(demo.suppliers);
    setCustomers(demo.customers);
    setPaymentTransactions(demo.paymentTransactions);
    notify('Local Preview Mode active (changes stay in memory).');
  };

  const handleGoogleSignIn = async () => {
    setSigningIn(true);
    setAuthError(null);
    try {
      await signInWithGoogleAccount();
      setIsDemoMode(false);
    } catch (err) {
      setAuthError((err as Error).message);
    } finally {
      setSigningIn(false);
    }
  };

  const handleSignOut = async () => {
    if (isDemoMode) {
      setIsDemoMode(false);
      setBusinesses([]);
      return;
    }
    await signOutGoogleAccount();
  };

  const handleCompleteSale = async (params: {
    cart: CartItem[];
    discountMmk: number;
    paymentMethod: PaymentMethod;
    cashReceivedMmk: number;
    note?: string;
  }): Promise<Sale | null> => {
    if (!activeBusiness) return null;
    const branchId = activeBranchId || branches[0]?.id || 'default';
    const branchName = branches.find((b) => b.id === branchId)?.name || 'Main Branch';

    if (isDemoMode) {
      const subtotal = params.cart.reduce((s, c) => s + c.product.sellingPriceMmk * c.quantity, 0);
      const totalCogs = params.cart.reduce((s, c) => s + c.product.purchasePriceMmk * c.quantity, 0);
      const total = Math.max(0, subtotal - params.discountMmk);
      const sale: Sale = {
        id: `demo_sale_${Date.now()}`,
        businessId: activeBusiness.id,
        branchId,
        branchName,
        ownerId: activeBusiness.ownerId,
        memberUids: activeBusiness.memberUids,
        receiptNumber: `POS-${String(sales.length + 104).padStart(5, '0')}`,
        cashierId: 'demo_owner',
        cashierName: 'Demo Owner',
        items: params.cart.map((c) => ({
          productId: c.product.id,
          productName: c.product.name,
          sku: c.product.sku,
          unitPriceMmk: c.product.sellingPriceMmk,
          unitCostMmk: c.product.purchasePriceMmk,
          quantity: c.quantity,
          lineTotalMmk: c.product.sellingPriceMmk * c.quantity,
          cogsMmk: c.product.purchasePriceMmk * c.quantity,
          refundedQuantity: 0,
        })),
        subtotalMmk: subtotal,
        discountMmk: params.discountMmk,
        taxMmk: 0,
        totalMmk: total,
        totalCogsMmk: totalCogs,
        refundedAmountMmk: 0,
        paymentMethod: params.paymentMethod,
        cashReceivedMmk: params.cashReceivedMmk,
        changeMmk: Math.max(0, params.cashReceivedMmk - total),
        status: 'COMPLETED',
        itemCount: params.cart.reduce((a, c) => a + c.quantity, 0),
        createdAtMs: Date.now(),
      };
      setSales((prev) => [sale, ...prev]);
      setProducts((prev) =>
        prev.map((p) => {
          const item = params.cart.find((c) => c.product.id === p.id);
          return item ? { ...p, stockQuantity: Math.max(0, p.stockQuantity - item.quantity) } : p;
        })
      );
      notify(`Sale ${sale.receiptNumber} completed.`);
      return sale;
    }

    if (!isOnline) {
      const queued = buildQueuedSaleFromCart({
        businessId: activeBusiness.id,
        branchId,
        branchName,
        cart: params.cart,
        discountMmk: params.discountMmk,
        paymentMethod: params.paymentMethod,
        cashReceivedMmk: params.cashReceivedMmk,
        cashierName: user?.displayName || 'Staff',
        note: params.note,
      });
      await enqueueOfflineSale(queued);
      const list = await listQueuedSales();
      setQueuedCount(list.length);
      notify('Offline sale saved to queue. It will auto-sync when online.');
      return null;
    }

    if (!user) return null;
    const sale = await completeSaleAtomic({
      business: activeBusiness,
      branchId,
      branchName,
      user,
      ...params,
    });
    notify(`Sale ${sale.receiptNumber} synced to Firestore.`);
    return sale;
  };

  const handleConfirmMmQr = async (tx: PaymentTransaction) => {
    if (!activeBusiness) return;
    if (isDemoMode) {
      setPaymentTransactions((prev) =>
        prev.map((p) => (p.id === tx.id ? { ...p, status: 'CONFIRMED', confirmedAtMs: Date.now() } : p))
      );
      const sale: Sale = {
        id: `mmqr_${tx.id}`,
        businessId: activeBusiness.id,
        branchId: tx.branchId,
        branchName: tx.branchName,
        ownerId: activeBusiness.ownerId,
        memberUids: activeBusiness.memberUids,
        receiptNumber: `POS-${String(sales.length + 105).padStart(5, '0')}`,
        cashierId: tx.cashierId,
        cashierName: tx.cashierName,
        items: tx.items,
        subtotalMmk: tx.subtotalMmk,
        discountMmk: tx.discountMmk,
        taxMmk: tx.taxMmk,
        totalMmk: tx.amountMmk,
        totalCogsMmk: tx.items.reduce((a, i) => a + i.unitCostMmk * i.quantity, 0),
        refundedAmountMmk: 0,
        paymentMethod: 'MM_QR',
        cashReceivedMmk: tx.amountMmk,
        changeMmk: 0,
        status: 'COMPLETED',
        itemCount: tx.itemCount,
        paymentTransactionId: tx.id,
        createdAtMs: Date.now(),
      };
      setSales((prev) => [sale, ...prev]);
      notify('MM QR payment confirmed and counted in sales.');
      return;
    }
    if (!user) return;
    await confirmPendingMmQrAtomic({ business: activeBusiness, paymentTx: tx, user });
    notify('MM QR payment confirmed atomically.');
  };

  if (authLoading) {
    return (
      <div className="min-h-dvh bg-[#0B1628] text-white flex items-center justify-center">
        <div className="text-sm font-semibold animate-pulse">Connecting to My POS Cloud...</div>
      </div>
    );
  }

  if (!user && !isDemoMode) {
    return (
      <LandingPage
        lang={lang}
        onToggleLang={() => setLang((l) => (l === 'en' ? 'my' : 'en'))}
        onGoogleSignIn={handleGoogleSignIn}
        onOpenDemo={enterDemoMode}
        signingIn={signingIn}
        authError={authError}
      />
    );
  }

  return (
    <AppShell
      route={route}
      onNavigate={setRoute}
      businesses={businesses}
      activeBusiness={activeBusiness}
      onSelectBusiness={(id) => {
        setActiveBusinessId(id);
        setActiveBranchId(null);
      }}
      branches={branches}
      activeBranchId={activeBranchId}
      onSelectBranch={setActiveBranchId}
      lang={lang}
      onToggleLang={() => setLang((l) => (l === 'en' ? 'my' : 'en'))}
      dark={dark}
      onToggleDark={() => setDark((d) => !d)}
      isOnline={isOnline}
      queuedCount={queuedCount}
      pendingMmQrCount={pendingMmQr.length}
      isDemoMode={isDemoMode}
      canInstallPwa={Boolean(installPrompt)}
      onInstallPwa={async () => {
        if (!installPrompt) return;
        await installPrompt.prompt();
        setInstallPrompt(null);
      }}
      userEmail={isDemoMode ? 'owner@mypos.demo (Preview)' : user?.email || 'Signed In'}
      onSignOut={handleSignOut}
    >
      {toast && (
        <div className="no-print mb-4 rounded-xl bg-[#0B1628] text-white border border-[#D4AF37]/40 px-4 py-2.5 text-xs sm:text-sm font-semibold shadow-lg">
          {toast}
        </div>
      )}

      {!activeBusiness && !isDemoMode ? (
        <SettingsPage
          business={null}
          onUpdateSettings={async () => {}}
          onCreateShop={async (shop) => {
            if (!user) return;
            const id = await createBusinessShop(user, shop);
            setActiveBusinessId(id);
            notify(`Shop "${shop.name}" created!`);
          }}
        />
      ) : (
        <>
          {route === 'dashboard' && (
            <DashboardPage
              business={activeBusiness}
              report={analyticsReport}
              pendingMmQr={pendingMmQr}
              lang={lang}
              onNavigate={setRoute}
              onConfirmMmQr={handleConfirmMmQr}
            />
          )}

          {route === 'pos' && (
            <PosCheckoutPage
              business={activeBusiness}
              products={products}
              pendingMmQr={pendingMmQr}
              isOnline={isOnline}
              lang={lang}
              onCompleteSale={handleCompleteSale}
              onConfirmMmQr={handleConfirmMmQr}
            />
          )}

          {route === 'analytics' && (
            <AnalyticsCenterPage
              business={activeBusiness}
              branches={branches}
              categories={categories}
              filter={effectiveFilter}
              report={analyticsReport}
              lang={lang}
              onUpdateFilter={(patch) => setAnalyticsFilter((prev) => ({ ...prev, ...patch }))}
            />
          )}

          {route === 'exports' && (
            <ExportCenterPage business={activeBusiness} report={analyticsReport} lang={lang} />
          )}

          {route === 'products' && (
            <ProductsPage
              business={activeBusiness}
              products={products}
              lang={lang}
              onSaveProduct={async (p) => {
                if (!activeBusiness) return;
                if (isDemoMode) {
                  setProducts((prev) => [
                    {
                      id: `p_${Date.now()}`,
                      businessId: activeBusiness.id,
                      branchId: activeBranchId || branches[0]?.id || 'default',
                      ownerId: activeBusiness.ownerId,
                      memberUids: activeBusiness.memberUids,
                      variants: [],
                      active: true,
                      createdAtMs: Date.now(),
                      updatedAtMs: Date.now(),
                      ...p,
                    },
                    ...prev,
                  ]);
                  notify(`Saved ${p.name}`);
                  return;
                }
                if (!user) return;
                await saveProductDoc(activeBusiness, activeBranchId || branches[0]?.id || 'default', user, p);
                notify(`Saved ${p.name} to Firestore.`);
              }}
            />
          )}

          {route === 'purchases' && (
            <PurchasesPage
              business={activeBusiness}
              products={products}
              suppliers={suppliers}
              purchases={purchases}
              onRecordPurchase={async (p) => {
                if (!activeBusiness) return;
                const total = p.quantity * p.unitCostMmk;
                const outstanding = Math.max(0, total - p.paidAmountMmk);
                if (isDemoMode) {
                  const nextPurchase: Purchase = {
                    id: `pur_${Date.now()}`,
                    businessId: activeBusiness.id,
                    branchId: activeBranchId || branches[0]?.id || 'default',
                    ownerId: activeBusiness.ownerId,
                    memberUids: activeBusiness.memberUids,
                    supplierId: p.supplierId,
                    supplierName: p.supplierName,
                    invoiceNumber: p.invoiceNumber,
                    items: [{ productId: p.productId, productName: p.productName, quantity: p.quantity, unitCostMmk: p.unitCostMmk, lineTotalMmk: total }],
                    totalCostMmk: total,
                    paidAmountMmk: Math.min(total, p.paidAmountMmk),
                    outstandingAmountMmk: outstanding,
                    paymentStatus: outstanding === 0 ? 'PAID' : p.paidAmountMmk > 0 ? 'PARTIAL' : 'UNPAID',
                    note: p.note,
                    recordedBy: 'demo_owner',
                    recordedByName: 'Demo Owner',
                    createdAtMs: Date.now(),
                    updatedAtMs: Date.now(),
                  };
                  setPurchases((prev) => [nextPurchase, ...prev]);
                  setProducts((prev) =>
                    prev.map((prod) =>
                      prod.id === p.productId
                        ? { ...prod, stockQuantity: prod.stockQuantity + p.quantity }
                        : prod
                    )
                  );
                  notify('Purchase recorded & inventory updated.');
                  return;
                }
                if (!user) return;
                await recordPurchaseAtomic({
                  business: activeBusiness,
                  branchId: activeBranchId || branches[0]?.id || 'default',
                  user,
                  supplierId: p.supplierId,
                  supplierName: p.supplierName,
                  invoiceNumber: p.invoiceNumber,
                  items: [{ productId: p.productId, productName: p.productName, quantity: p.quantity, unitCostMmk: p.unitCostMmk, lineTotalMmk: total }],
                  paidAmountMmk: p.paidAmountMmk,
                  note: p.note,
                });
                notify('Purchase synced & inventory updated.');
              }}
              onAddSupplier={async (s) => {
                if (!activeBusiness) return;
                if (isDemoMode) {
                  setSuppliers((prev) => [
                    { id: `sup_${Date.now()}`, businessId: activeBusiness.id, ownerId: activeBusiness.ownerId, memberUids: activeBusiness.memberUids, active: true, createdAtMs: Date.now(), updatedAtMs: Date.now(), ...s },
                    ...prev,
                  ]);
                  notify(`Supplier ${s.name} saved.`);
                  return;
                }
                await saveSupplierDoc(activeBusiness, s);
                notify(`Supplier ${s.name} synced.`);
              }}
              onSettlePayable={async (purchase, amt) => {
                if (isDemoMode) {
                  setPurchases((prev) =>
                    prev.map((x) =>
                      x.id === purchase.id
                        ? { ...x, paidAmountMmk: x.totalCostMmk, outstandingAmountMmk: 0, paymentStatus: 'PAID' }
                        : x
                    )
                  );
                  notify('Supplier payable marked PAID.');
                  return;
                }
                await settlePurchasePayment(purchase, amt);
                notify('Supplier payable settled in Firestore.');
              }}
            />
          )}

          {route === 'expenses' && (
            <ExpensesPage
              business={activeBusiness}
              expenses={expenses}
              onAddExpense={async (e) => {
                if (!activeBusiness) return;
                if (isDemoMode) {
                  setExpenses((prev) => [
                    {
                      id: `exp_${Date.now()}`,
                      businessId: activeBusiness.id,
                      branchId: activeBranchId || branches[0]?.id || 'default',
                      ownerId: activeBusiness.ownerId,
                      memberUids: activeBusiness.memberUids,
                      incurredAtMs: Date.now(),
                      recordedBy: 'demo_owner',
                      recordedByName: 'Demo Owner',
                      createdAtMs: Date.now(),
                      updatedAtMs: Date.now(),
                      ...e,
                    },
                    ...prev,
                  ]);
                  notify('Operating expense added.');
                  return;
                }
                if (!user) return;
                await saveOperatingExpenseDoc(activeBusiness, activeBranchId || branches[0]?.id || 'default', user, e);
                notify('Operating expense synced.');
              }}
              onDeleteExpense={async (id) => {
                if (isDemoMode) {
                  setExpenses((prev) => prev.filter((x) => x.id !== id));
                  return;
                }
                await deleteOperatingExpenseDoc(id);
                notify('Expense deleted.');
              }}
            />
          )}

          {route === 'sales' && (
            <SalesHistoryPage
              business={activeBusiness}
              sales={sales}
              onRefundSale={async (sale) => {
                if (!activeBusiness) return;
                const returned: Record<string, number> = {};
                sale.items.forEach((it) => {
                  const rem = Math.max(0, it.quantity - it.refundedQuantity);
                  if (rem > 0) returned[it.productId] = rem;
                });
                if (isDemoMode) {
                  setSales((prev) =>
                    prev.map((s) =>
                      s.id === sale.id
                        ? {
                            ...s,
                            status: 'REFUNDED',
                            refundedAmountMmk: s.totalMmk,
                            items: s.items.map((i) => ({ ...i, refundedQuantity: i.quantity })),
                          }
                        : s
                    )
                  );
                  notify(`Refunded ${sale.receiptNumber}.`);
                  return;
                }
                if (!user) return;
                await refundSaleAtomic({
                  business: activeBusiness,
                  sale,
                  returnedQuantities: returned,
                  reason: 'Full refund via Web POS',
                  user,
                });
                notify(`Refunded ${sale.receiptNumber} & restored inventory.`);
              }}
            />
          )}

          {route === 'customers' && (
            <CustomersPage
              business={activeBusiness}
              customers={customers}
              onAddCustomer={async (c) => {
                if (!activeBusiness) return;
                if (isDemoMode) {
                  setCustomers((prev) => [
                    {
                      id: `c_${Date.now()}`,
                      businessId: activeBusiness.id,
                      ownerId: activeBusiness.ownerId,
                      memberUids: activeBusiness.memberUids,
                      totalSpentMmk: 0,
                      visitCount: 0,
                      createdAtMs: Date.now(),
                      updatedAtMs: Date.now(),
                      ...c,
                    },
                    ...prev,
                  ]);
                  notify(`Customer ${c.name} added.`);
                  return;
                }
                await saveCustomerDoc(activeBusiness, c);
                notify(`Customer ${c.name} synced.`);
              }}
            />
          )}

          {route === 'settings' && (
            <SettingsPage
              business={activeBusiness}
              onUpdateSettings={async (updates) => {
                if (!activeBusiness) return;
                if (isDemoMode) {
                  setBusinesses((prev) =>
                    prev.map((b) => (b.id === activeBusiness.id ? { ...b, ...updates } : b))
                  );
                  notify('Business profile updated.');
                  return;
                }
                await updateBusinessSettingsDoc(activeBusiness.id, updates);
                notify('Business settings synced.');
              }}
              onCreateShop={async (shop) => {
                if (isDemoMode) {
                  const id = `demo_shop_${Date.now()}`;
                  setBusinesses((prev) => [
                    ...prev,
                    {
                      ...activeBusiness!,
                      id,
                      name: shop.name,
                      businessType: shop.businessType,
                      currency: shop.currency,
                    },
                  ]);
                  setActiveBusinessId(id);
                  notify(`Created demo shop ${shop.name}.`);
                  return;
                }
                if (!user) return;
                const id = await createBusinessShop(user, shop);
                setActiveBusinessId(id);
                notify(`Created shop "${shop.name}" in Firestore.`);
              }}
            />
          )}
        </>
      )}
    </AppShell>
  );
}

export default App;
