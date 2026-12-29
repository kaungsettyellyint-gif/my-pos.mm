import type {
  AnalyticsDatePreset,
  AnalyticsFilter,
  Branch,
  BreakdownEntry,
  BusinessAnalyticsReport,
  OperatingExpense,
  PaymentTransaction,
  Product,
  ProductAnalyticsRow,
  Purchase,
  Sale,
  StockMovement,
  TrendBucket,
} from '../types/pos';
import { DATE_PRESET_LABELS, EXPENSE_CATEGORY_LABELS } from './i18n';

const DAY_MS = 24 * 60 * 60 * 1000;

export function resolveDateWindow(
  preset: AnalyticsDatePreset,
  nowMs: number,
  customStartMs?: number,
  customEndMs?: number
): { startMs: number; endMs: number; prevStartMs: number; prevEndMs: number; label: string } {
  const now = new Date(nowMs);
  const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
  const endOfToday = startOfToday + DAY_MS - 1;

  let startMs = startOfToday;
  let endMs = endOfToday;

  switch (preset) {
    case 'TODAY':
      startMs = startOfToday;
      endMs = endOfToday;
      break;
    case 'YESTERDAY':
      startMs = startOfToday - DAY_MS;
      endMs = startOfToday - 1;
      break;
    case 'THIS_WEEK': {
      const dow = (now.getDay() + 6) % 7; // Monday = 0
      startMs = startOfToday - dow * DAY_MS;
      endMs = endOfToday;
      break;
    }
    case 'LAST_7_DAYS':
      startMs = startOfToday - 6 * DAY_MS;
      endMs = endOfToday;
      break;
    case 'THIS_MONTH':
      startMs = new Date(now.getFullYear(), now.getMonth(), 1).getTime();
      endMs = endOfToday;
      break;
    case 'LAST_30_DAYS':
      startMs = startOfToday - 29 * DAY_MS;
      endMs = endOfToday;
      break;
    case 'THIS_QUARTER': {
      const qMonth = Math.floor(now.getMonth() / 3) * 3;
      startMs = new Date(now.getFullYear(), qMonth, 1).getTime();
      endMs = endOfToday;
      break;
    }
    case 'THIS_YEAR':
      startMs = new Date(now.getFullYear(), 0, 1).getTime();
      endMs = endOfToday;
      break;
    case 'ALL_TIME':
      startMs = 0;
      endMs = endOfToday;
      break;
    case 'CUSTOM':
      startMs = customStartMs ?? startOfToday - 29 * DAY_MS;
      endMs = customEndMs ?? endOfToday;
      break;
  }

  const duration = Math.max(DAY_MS, endMs - startMs + 1);
  const prevEndMs = startMs - 1;
  const prevStartMs = preset === 'ALL_TIME' ? 0 : Math.max(0, startMs - duration);

  return {
    startMs,
    endMs,
    prevStartMs,
    prevEndMs,
    label: DATE_PRESET_LABELS[preset].en,
  };
}

function effectiveItemCost(
  item: { productId: string; unitCostMmk: number },
  productMap: Map<string, Product>
): number {
  if (item.unitCostMmk > 0) return item.unitCostMmk;
  return productMap.get(item.productId)?.purchasePriceMmk ?? 0;
}

function computeSaleMetrics(
  sale: Sale,
  productMap: Map<string, Product>,
  categoryFilter: string | null | undefined
): {
  gross: number;
  discount: number;
  refund: number;
  netSales: number;
  tax: number;
  cogs: number;
  netUnits: number;
} {
  const relevantItems = categoryFilter
    ? sale.items.filter((i) => (productMap.get(i.productId)?.category ?? 'General') === categoryFilter)
    : sale.items;

  if (relevantItems.length === 0) {
    return { gross: 0, discount: 0, refund: 0, netSales: 0, tax: 0, cogs: 0, netUnits: 0 };
  }

  const fullSaleSubtotal = sale.subtotalMmk > 0
    ? sale.subtotalMmk
    : sale.items.reduce((acc, i) => acc + i.lineTotalMmk, 0);

  let gross = 0;
  let itemRefundAmount = 0;
  let cogs = 0;
  let netUnits = 0;

  for (const item of relevantItems) {
    const qty = Math.max(0, item.quantity);
    const refQty = Math.min(qty, Math.max(0, item.refundedQuantity || 0));
    const netQty = Math.max(0, qty - refQty);
    const unitCost = effectiveItemCost(item, productMap);
    const lineGross = item.lineTotalMmk > 0 ? item.lineTotalMmk : item.unitPriceMmk * qty;

    gross += lineGross;
    itemRefundAmount += refQty * item.unitPriceMmk;
    cogs += netQty * unitCost;
    netUnits += netQty;
  }

  const proportion = fullSaleSubtotal > 0 ? Math.min(1, gross / fullSaleSubtotal) : 1;
  const discount = categoryFilter ? Math.round(sale.discountMmk * proportion) : sale.discountMmk;
  const tax = categoryFilter ? Math.round(sale.taxMmk * proportion) : sale.taxMmk;

  let refund = itemRefundAmount;
  if (!categoryFilter) {
    if (sale.refundedAmountMmk > 0) {
      refund = sale.refundedAmountMmk;
    } else if (sale.status === 'REFUNDED' && refund === 0) {
      refund = Math.max(0, sale.totalMmk);
      cogs = 0;
      netUnits = 0;
    }
  }

  const netSales = Math.max(0, gross - discount - refund);
  return { gross, discount, refund, netSales, tax, cogs, netUnits };
}

function formatBucketKey(ms: number, mode: 'HOURLY' | 'DAILY' | 'MONTHLY'): { key: string; label: string } {
  const d = new Date(ms);
  if (mode === 'HOURLY') {
    const h = String(d.getHours()).padStart(2, '0');
    return { key: `${d.getFullYear()}-${d.getMonth()}-${d.getDate()}-${h}`, label: `${h}:00` };
  }
  if (mode === 'MONTHLY') {
    const m = d.toLocaleString('en-US', { month: 'short' });
    return { key: `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`, label: `${m} ${String(d.getFullYear()).slice(-2)}` };
  }
  const m = d.toLocaleString('en-US', { month: 'short' });
  const day = String(d.getDate()).padStart(2, '0');
  return {
    key: `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${day}`,
    label: `${day} ${m}`,
  };
}

function toBreakdown(map: Map<string, { label: string; amountMmk: number; count: number }>): BreakdownEntry[] {
  const total = Array.from(map.values()).reduce((sum, e) => sum + Math.max(0, e.amountMmk), 0);
  return Array.from(map.entries())
    .map(([key, v]) => ({
      key,
      label: v.label,
      amountMmk: v.amountMmk,
      count: v.count,
      sharePercent: total > 0 ? (v.amountMmk / total) * 100 : 0,
    }))
    .sort((a, b) => b.amountMmk - a.amountMmk);
}

export function computeBusinessAnalytics(params: {
  products: Product[];
  sales: Sale[];
  purchases: Purchase[];
  expenses: OperatingExpense[];
  stockMovements?: StockMovement[];
  paymentTransactions?: PaymentTransaction[];
  branches?: Branch[];
  filter: AnalyticsFilter;
  nowMs?: number;
}): BusinessAnalyticsReport {
  const {
    products,
    sales,
    purchases,
    expenses,
    stockMovements = [],
    paymentTransactions = [],
    branches = [],
    filter,
    nowMs = Date.now(),
  } = params;

  const productMap = new Map(products.map((p) => [p.id, p]));
  const branchNameMap = new Map(branches.map((b) => [b.id, b.name]));
  const window = resolveDateWindow(
    filter.datePreset,
    nowMs,
    filter.customStartMs,
    filter.customEndMs
  );

  const matchesCommonSaleFilter = (sale: Sale): boolean => {
    if (filter.branchId && sale.branchId !== filter.branchId) return false;
    if (filter.paymentMethod && sale.paymentMethod !== filter.paymentMethod) return false;
    if (filter.cashierId && sale.cashierId !== filter.cashierId) return false;
    return true;
  };

  const filteredSales = sales.filter(
    (s) => s.createdAtMs >= window.startMs && s.createdAtMs <= window.endMs && matchesCommonSaleFilter(s)
  );
  const filteredPurchases = purchases.filter(
    (p) =>
      p.createdAtMs >= window.startMs &&
      p.createdAtMs <= window.endMs &&
      (!filter.branchId || p.branchId === filter.branchId)
  );
  const filteredExpenses = expenses.filter(
    (e) =>
      e.incurredAtMs >= window.startMs &&
      e.incurredAtMs <= window.endMs &&
      (!filter.branchId || e.branchId === filter.branchId)
  );

  // Pending MM QR transactions strictly EXCLUDED from completed sales
  const pendingMmQr = paymentTransactions.filter(
    (tx) =>
      tx.status === 'PENDING' &&
      tx.createdAtMs >= window.startMs &&
      tx.createdAtMs <= window.endMs &&
      (!filter.branchId || tx.branchId === filter.branchId)
  );
  const excludedPendingMmQrCount = pendingMmQr.length;
  const excludedPendingMmQrMmk = pendingMmQr.reduce((sum, tx) => sum + tx.amountMmk, 0);

  // Damaged / shrinkage audit
  const damagedInventoryCostMmk = stockMovements
    .filter(
      (m) =>
        m.type === 'DAMAGED' &&
        m.createdAtMs >= window.startMs &&
        m.createdAtMs <= window.endMs &&
        (!filter.branchId || m.branchId === filter.branchId)
    )
    .reduce((sum, m) => {
      const unitCost = m.unitCostMmk > 0 ? m.unitCostMmk : productMap.get(m.productId)?.purchasePriceMmk ?? 0;
      return sum + Math.abs(m.quantityDelta) * unitCost;
    }, 0);

  let grossRevenueMmk = 0;
  let discountsMmk = 0;
  let refundsMmk = 0;
  let netSalesMmk = 0;
  let taxCollectedMmk = 0;
  let cogsMmk = 0;
  let unitsSold = 0;
  let completedTransactionCount = 0;
  let refundedTransactionCount = 0;

  const spanDays = Math.max(1, Math.ceil((window.endMs - window.startMs) / DAY_MS));
  const bucketMode: 'HOURLY' | 'DAILY' | 'MONTHLY' =
    filter.datePreset === 'TODAY' || filter.datePreset === 'YESTERDAY'
      ? 'HOURLY'
      : spanDays > 95
        ? 'MONTHLY'
        : 'DAILY';

  const trendMap = new Map<string, TrendBucket>();
  const ensureBucket = (ms: number): TrendBucket => {
    const { key, label } = formatBucketKey(ms, bucketMode);
    let existing = trendMap.get(key);
    if (!existing) {
      existing = {
        key,
        label,
        startMs: ms,
        grossSalesMmk: 0,
        netSalesMmk: 0,
        cogsMmk: 0,
        grossProfitMmk: 0,
        expensesMmk: 0,
        netProfitMmk: 0,
        purchasesMmk: 0,
        transactionCount: 0,
      };
      trendMap.set(key, existing);
    }
    return existing;
  };

  const productAgg = new Map<
    string,
    {
      productId: string;
      productName: string;
      sku: string;
      category: string;
      unitsSold: number;
      unitsRefunded: number;
      netUnitsSold: number;
      grossSalesMmk: number;
      netSalesMmk: number;
      cogsMmk: number;
    }
  >();

  // Pre-seed all active products so slow-moving / low-stock / out-of-stock analytics include 0-sale SKUs
  for (const prod of products) {
    if (filter.branchId && prod.branchId && prod.branchId !== filter.branchId) continue;
    if (filter.category && prod.category !== filter.category) continue;
    productAgg.set(prod.id, {
      productId: prod.id,
      productName: prod.name,
      sku: prod.sku,
      category: prod.category || 'General',
      unitsSold: 0,
      unitsRefunded: 0,
      netUnitsSold: 0,
      grossSalesMmk: 0,
      netSalesMmk: 0,
      cogsMmk: 0,
    });
  }

  const paymentMap = new Map<string, { label: string; amountMmk: number; count: number }>();
  const categoryMap = new Map<string, { label: string; amountMmk: number; count: number }>();
  const branchMap = new Map<string, { label: string; amountMmk: number; count: number }>();
  const cashierMap = new Map<string, { label: string; amountMmk: number; count: number }>();

  for (const sale of filteredSales) {
    const m = computeSaleMetrics(sale, productMap, filter.category);
    if (filter.category && m.gross === 0 && m.netSales === 0) continue;

    grossRevenueMmk += m.gross;
    discountsMmk += m.discount;
    refundsMmk += m.refund;
    netSalesMmk += m.netSales;
    taxCollectedMmk += m.tax;
    cogsMmk += m.cogs;
    unitsSold += m.netUnits;

    if (sale.status === 'REFUNDED') {
      refundedTransactionCount += 1;
    } else {
      completedTransactionCount += 1;
    }

    const bucket = ensureBucket(sale.createdAtMs);
    bucket.grossSalesMmk += m.gross;
    bucket.netSalesMmk += m.netSales;
    bucket.cogsMmk += m.cogs;
    bucket.grossProfitMmk = bucket.netSalesMmk - bucket.cogsMmk;
    bucket.transactionCount += 1;

    // Breakdowns
    const pmKey = sale.paymentMethod;
    const pmEntry = paymentMap.get(pmKey) ?? { label: pmKey.replace('_', ' '), amountMmk: 0, count: 0 };
    pmEntry.amountMmk += m.netSales;
    pmEntry.count += 1;
    paymentMap.set(pmKey, pmEntry);

    const brKey = sale.branchId || 'default';
    const brLabel = sale.branchName || branchNameMap.get(brKey) || 'Main Branch';
    const brEntry = branchMap.get(brKey) ?? { label: brLabel, amountMmk: 0, count: 0 };
    brEntry.amountMmk += m.netSales;
    brEntry.count += 1;
    branchMap.set(brKey, brEntry);

    const cashKey = sale.cashierId || sale.cashierName || 'staff';
    const cashLabel = sale.cashierName || 'Staff';
    const cashEntry = cashierMap.get(cashKey) ?? { label: cashLabel, amountMmk: 0, count: 0 };
    cashEntry.amountMmk += m.netSales;
    cashEntry.count += 1;
    cashierMap.set(cashKey, cashEntry);

    const saleSubtotal = sale.subtotalMmk > 0 ? sale.subtotalMmk : sale.items.reduce((a, i) => a + i.lineTotalMmk, 0);
    for (const item of sale.items) {
      const prod = productMap.get(item.productId);
      const cat = prod?.category || 'General';
      if (filter.category && cat !== filter.category) continue;

      const qty = Math.max(0, item.quantity);
      const refQty = sale.status === 'REFUNDED' && item.refundedQuantity === 0 ? qty : Math.min(qty, Math.max(0, item.refundedQuantity));
      const netQty = Math.max(0, qty - refQty);
      const unitCost = effectiveItemCost(item, productMap);
      const lineGross = item.lineTotalMmk > 0 ? item.lineTotalMmk : item.unitPriceMmk * qty;
      const lineDisc = saleSubtotal > 0 ? Math.round((sale.discountMmk * lineGross) / saleSubtotal) : 0;
      const lineRefund = refQty * item.unitPriceMmk;
      const lineNet = Math.max(0, lineGross - lineDisc - lineRefund);
      const lineCogs = netQty * unitCost;

      const existing = productAgg.get(item.productId) ?? {
        productId: item.productId,
        productName: item.productName,
        sku: item.sku,
        category: cat,
        unitsSold: 0,
        unitsRefunded: 0,
        netUnitsSold: 0,
        grossSalesMmk: 0,
        netSalesMmk: 0,
        cogsMmk: 0,
      };
      existing.unitsSold += qty;
      existing.unitsRefunded += refQty;
      existing.netUnitsSold += netQty;
      existing.grossSalesMmk += lineGross;
      existing.netSalesMmk += lineNet;
      existing.cogsMmk += lineCogs;
      productAgg.set(item.productId, existing);

      const cEntry = categoryMap.get(cat) ?? { label: cat, amountMmk: 0, count: 0 };
      cEntry.amountMmk += lineNet;
      cEntry.count += netQty;
      categoryMap.set(cat, cEntry);
    }
  }

  // Operating Expenses (strictly separate from Stock Purchases!)
  let operatingExpensesMmk = 0;
  const expenseCatMap = new Map<string, { label: string; amountMmk: number; count: number }>();
  for (const exp of filteredExpenses) {
    operatingExpensesMmk += exp.amountMmk;
    const bucket = ensureBucket(exp.incurredAtMs);
    bucket.expensesMmk += exp.amountMmk;

    const eEntry = expenseCatMap.get(exp.category) ?? {
      label: EXPENSE_CATEGORY_LABELS[exp.category]?.en ?? exp.category,
      amountMmk: 0,
      count: 0,
    };
    eEntry.amountMmk += exp.amountMmk;
    eEntry.count += 1;
    expenseCatMap.set(exp.category, eEntry);
  }

  // Purchases (Inventory Acquisition — tracked separately, NEVER added to OpEx!)
  let totalPurchasesMmk = 0;
  let totalPurchasesPaidMmk = 0;
  let outstandingSupplierPayablesMmk = 0;
  for (const pur of filteredPurchases) {
    totalPurchasesMmk += pur.totalCostMmk;
    totalPurchasesPaidMmk += pur.paidAmountMmk;
    outstandingSupplierPayablesMmk += pur.outstandingAmountMmk;
    const bucket = ensureBucket(pur.createdAtMs);
    bucket.purchasesMmk += pur.totalCostMmk;
  }

  const grossProfitMmk = netSalesMmk - cogsMmk;
  const netProfitMmk = grossProfitMmk - operatingExpensesMmk;
  const grossMarginPercent = netSalesMmk > 0 ? (grossProfitMmk / netSalesMmk) * 100 : 0;
  const netMarginPercent = netSalesMmk > 0 ? (netProfitMmk / netSalesMmk) * 100 : 0;
  const isProfitable = netProfitMmk >= 0;
  const netLossMmk = netProfitMmk < 0 ? Math.abs(netProfitMmk) : 0;

  // Inventory Valuation
  let inventoryValuationMmk = 0;
  let inventoryRetailValueMmk = 0;
  for (const prod of products) {
    if (filter.branchId && prod.branchId && prod.branchId !== filter.branchId) continue;
    if (filter.category && prod.category !== filter.category) continue;
    const qty = Math.max(0, prod.stockQuantity);
    inventoryValuationMmk += qty * prod.purchasePriceMmk;
    inventoryRetailValueMmk += qty * prod.sellingPriceMmk;
  }

  // Previous Period Comparison
  let previousNetSalesMmk = 0;
  let previousCogsMmk = 0;
  let previousOpExMmk = 0;
  if (filter.datePreset !== 'ALL_TIME') {
    for (const s of sales) {
      if (s.createdAtMs >= window.prevStartMs && s.createdAtMs <= window.prevEndMs && matchesCommonSaleFilter(s)) {
        const pm = computeSaleMetrics(s, productMap, filter.category);
        previousNetSalesMmk += pm.netSales;
        previousCogsMmk += pm.cogs;
      }
    }
    for (const e of expenses) {
      if (
        e.incurredAtMs >= window.prevStartMs &&
        e.incurredAtMs <= window.prevEndMs &&
        (!filter.branchId || e.branchId === filter.branchId)
      ) {
        previousOpExMmk += e.amountMmk;
      }
    }
  }
  const previousNetProfitMmk = previousNetSalesMmk - previousCogsMmk - previousOpExMmk;
  const salesChangePercent =
    previousNetSalesMmk > 0 ? ((netSalesMmk - previousNetSalesMmk) / previousNetSalesMmk) * 100 : null;
  const profitChangePercent =
    previousNetProfitMmk !== 0
      ? ((netProfitMmk - previousNetProfitMmk) / Math.abs(previousNetProfitMmk)) * 100
      : null;

  const trends = Array.from(trendMap.values())
    .sort((a, b) => a.startMs - b.startMs)
    .map((b) => ({
      ...b,
      grossProfitMmk: b.netSalesMmk - b.cogsMmk,
      netProfitMmk: b.netSalesMmk - b.cogsMmk - b.expensesMmk,
    }));

  const productRows: ProductAnalyticsRow[] = Array.from(productAgg.values()).map((a) => {
    const prod = productMap.get(a.productId);
    const grossProfit = a.netSalesMmk - a.cogsMmk;
    const stock = Math.max(0, prod?.stockQuantity ?? 0);
    const unitCost = prod?.purchasePriceMmk ?? 0;
    return {
      ...a,
      grossProfitMmk: grossProfit,
      marginPercent: a.netSalesMmk > 0 ? (grossProfit / a.netSalesMmk) * 100 : 0,
      currentStock: stock,
      minStockAlert: prod?.minStockAlert ?? 5,
      unitCostMmk: unitCost,
      unitSellingPriceMmk: prod?.sellingPriceMmk ?? 0,
      stockValueMmk: stock * unitCost,
      revenueSharePercent: netSalesMmk > 0 ? (a.netSalesMmk / netSalesMmk) * 100 : 0,
    };
  });

  const soldRows = productRows.filter((r) => r.netUnitsSold > 0);
  const bestSellingByQty = [...soldRows].sort((a, b) => b.netUnitsSold - a.netUnitsSold).slice(0, 10);
  const highestRevenueProducts = [...soldRows].sort((a, b) => b.netSalesMmk - a.netSalesMmk).slice(0, 10);
  const mostProfitableProducts = [...soldRows].sort((a, b) => b.grossProfitMmk - a.grossProfitMmk).slice(0, 10);
  const lowestMarginProducts = [...soldRows].sort((a, b) => a.marginPercent - b.marginPercent).slice(0, 10);
  const slowMovingProducts = [...productRows]
    .filter((r) => r.currentStock > 0)
    .sort((a, b) => a.netUnitsSold - b.netUnitsSold || b.stockValueMmk - a.stockValueMmk)
    .slice(0, 10);
  const lowStockProducts = productRows
    .filter((r) => r.currentStock > 0 && r.currentStock <= r.minStockAlert)
    .sort((a, b) => a.currentStock - b.currentStock);
  const outOfStockProducts = productRows.filter((r) => r.currentStock <= 0);

  return {
    filter,
    windowStartMs: window.startMs,
    windowEndMs: window.endMs,
    periodLabel: window.label,
    summary: {
      grossRevenueMmk,
      discountsMmk,
      refundsMmk,
      netSalesMmk,
      taxCollectedMmk,
      cogsMmk,
      grossProfitMmk,
      grossMarginPercent,
      operatingExpensesMmk,
      netProfitMmk,
      netMarginPercent,
      isProfitable,
      netLossMmk,
      totalPurchasesMmk,
      totalPurchasesPaidMmk,
      outstandingSupplierPayablesMmk,
      inventoryValuationMmk,
      inventoryRetailValueMmk,
      completedTransactionCount,
      refundedTransactionCount,
      unitsSold,
      averageOrderValueMmk:
        completedTransactionCount > 0 ? Math.round(netSalesMmk / completedTransactionCount) : 0,
      excludedPendingMmQrCount,
      excludedPendingMmQrMmk,
      damagedInventoryCostMmk,
      previousNetSalesMmk,
      previousNetProfitMmk,
      salesChangePercent,
      profitChangePercent,
    },
    trends,
    productRows: [...productRows].sort((a, b) => b.netSalesMmk - a.netSalesMmk),
    bestSellingByQty,
    highestRevenueProducts,
    mostProfitableProducts,
    lowestMarginProducts,
    slowMovingProducts,
    lowStockProducts,
    outOfStockProducts,
    paymentBreakdown: toBreakdown(paymentMap),
    categoryBreakdown: toBreakdown(categoryMap),
    expenseCategoryBreakdown: toBreakdown(expenseCatMap),
    branchBreakdown: toBreakdown(branchMap),
    cashierBreakdown: toBreakdown(cashierMap),
    filteredSales,
    filteredPurchases,
    filteredExpenses,
  };
}
