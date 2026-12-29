import { describe, expect, it } from 'vitest';
import { computeBusinessAnalytics } from '../lib/analyticsEngine';
import type {
  OperatingExpense,
  PaymentTransaction,
  Product,
  Purchase,
  Sale,
  StockMovement,
} from '../types/pos';

const NOW = new Date('2026-06-15T12:00:00Z').getTime();

function makeProduct(overrides: Partial<Product> = {}): Product {
  return {
    id: 'prod_1',
    businessId: 'biz_1',
    branchId: 'branch_1',
    ownerId: 'owner_1',
    memberUids: ['owner_1'],
    name: 'Audit Coffee Bag',
    sku: 'AUD-001',
    barcode: '885000111222',
    category: 'Beverages',
    unit: 'bag',
    variants: [],
    purchasePriceMmk: 5000,
    sellingPriceMmk: 8000,
    stockQuantity: 10,
    minStockAlert: 3,
    active: true,
    createdAtMs: NOW - 86_400_000,
    updatedAtMs: NOW,
    ...overrides,
  };
}

describe('BusinessAnalyticsEngine (Web) — Financial Accounting Scenarios 1–10', () => {
  it('verifies stock purchases do not double-count into OpEx, frozen COGS survives price edits, pending MM QR is excluded, and partial refunds & net loss calculate accurately', () => {
    // Scenario 1: Buy 10 items @ 5,000 MMK (Paid 30,000, Payable 20,000) -> OpEx must stay 0
    const purchase: Purchase = {
      id: 'pur_1',
      businessId: 'biz_1',
      branchId: 'branch_1',
      ownerId: 'owner_1',
      memberUids: ['owner_1'],
      supplierId: 'sup_1',
      supplierName: 'Yangon Roasters',
      invoiceNumber: 'INV-1001',
      items: [
        {
          productId: 'prod_1',
          productName: 'Audit Coffee Bag',
          quantity: 10,
          unitCostMmk: 5000,
          lineTotalMmk: 50000,
        },
      ],
      totalCostMmk: 50000,
      paidAmountMmk: 30000,
      outstandingAmountMmk: 20000,
      paymentStatus: 'PARTIAL',
      note: 'Batch 1',
      recordedBy: 'owner_1',
      recordedByName: 'Owner',
      createdAtMs: NOW - 3_600_000,
      updatedAtMs: NOW - 3_600_000,
    };

    // Scenario 2: Sell 2 items @ 8,000 MMK with frozen unitCostMmk = 5,000
    const sale1: Sale = {
      id: 'sale_1',
      businessId: 'biz_1',
      branchId: 'branch_1',
      branchName: 'Main Branch',
      ownerId: 'owner_1',
      memberUids: ['owner_1'],
      receiptNumber: 'POS-00001',
      cashierId: 'owner_1',
      cashierName: 'Owner',
      items: [
        {
          productId: 'prod_1',
          productName: 'Audit Coffee Bag',
          sku: 'AUD-001',
          unitPriceMmk: 8000,
          unitCostMmk: 5000,
          quantity: 2,
          lineTotalMmk: 16000,
          cogsMmk: 10000,
          refundedQuantity: 0,
        },
      ],
      subtotalMmk: 16000,
      discountMmk: 0,
      taxMmk: 0,
      totalMmk: 16000,
      totalCogsMmk: 10000,
      refundedAmountMmk: 0,
      paymentMethod: 'CASH',
      cashReceivedMmk: 16000,
      changeMmk: 0,
      status: 'COMPLETED',
      itemCount: 2,
      createdAtMs: NOW - 1_800_000,
    };

    // Scenario 3: Later supplier cost increases from 5,000 -> 6,500 on product master
    // Historical sale_1 COGS MUST stay 10,000 (not 13,000!)
    const updatedProduct = makeProduct({ purchasePriceMmk: 6500, stockQuantity: 8 });

    // Scenario 4: Pending MM QR payment MUST be excluded from revenue & profit
    const pendingMmQr: PaymentTransaction = {
      id: 'ptx_1',
      businessId: 'biz_1',
      branchId: 'branch_1',
      branchName: 'Main Branch',
      ownerId: 'owner_1',
      memberUids: ['owner_1'],
      saleDraftId: 'draft_1',
      idempotencyKey: 'idem_1',
      paymentMethod: 'MM_QR',
      amountMmk: 24000,
      subtotalMmk: 24000,
      discountMmk: 0,
      taxMmk: 0,
      itemCount: 3,
      items: [],
      status: 'PENDING',
      cashierId: 'owner_1',
      cashierName: 'Cashier',
      createdAtMs: NOW - 600_000,
    };

    // Scenario 5: Operating Expense = 2,000 MMK
    const exp1: OperatingExpense = {
      id: 'exp_1',
      businessId: 'biz_1',
      branchId: 'branch_1',
      ownerId: 'owner_1',
      memberUids: ['owner_1'],
      category: 'UTILITIES',
      title: 'Electricity',
      amountMmk: 2000,
      paymentMethod: 'CASH',
      note: '',
      incurredAtMs: NOW - 900_000,
      recordedBy: 'owner_1',
      recordedByName: 'Owner',
      createdAtMs: NOW - 900_000,
      updatedAtMs: NOW - 900_000,
    };

    const damagedMov: StockMovement = {
      id: 'mov_dmg_1',
      businessId: 'biz_1',
      branchId: 'branch_1',
      ownerId: 'owner_1',
      memberUids: ['owner_1'],
      productId: 'prod_1',
      productName: 'Audit Coffee Bag',
      type: 'DAMAGED',
      quantityDelta: -1,
      previousStock: 9,
      newStock: 8,
      unitCostMmk: 5000,
      reason: 'Torn bag',
      performedBy: 'owner_1',
      performedByName: 'Owner',
      createdAtMs: NOW - 500_000,
    };

    const reportProfit = computeBusinessAnalytics({
      products: [updatedProduct],
      sales: [sale1],
      purchases: [purchase],
      expenses: [exp1],
      stockMovements: [damagedMov],
      paymentTransactions: [pendingMmQr],
      filter: { datePreset: 'TODAY' },
      nowMs: NOW,
    });

    expect(reportProfit.summary.grossRevenueMmk).toBe(16000);
    expect(reportProfit.summary.netSalesMmk).toBe(16000);
    expect(reportProfit.summary.cogsMmk).toBe(10000); // Frozen 5,000 x 2
    expect(reportProfit.summary.grossProfitMmk).toBe(6000);
    expect(reportProfit.summary.operatingExpensesMmk).toBe(2000); // Purchase 50,000 NOT included!
    expect(reportProfit.summary.netProfitMmk).toBe(4000);
    expect(reportProfit.summary.isProfitable).toBe(true);
    expect(reportProfit.summary.totalPurchasesMmk).toBe(50000);
    expect(reportProfit.summary.outstandingSupplierPayablesMmk).toBe(20000);
    expect(reportProfit.summary.excludedPendingMmQrCount).toBe(1);
    expect(reportProfit.summary.excludedPendingMmQrMmk).toBe(24000);
    expect(reportProfit.summary.damagedInventoryCostMmk).toBe(5000);
    expect(reportProfit.summary.inventoryValuationMmk).toBe(8 * 6500);

    // Scenario 6 & 7: Operating expense pushes business into Net Loss
    const exp2: OperatingExpense = {
      ...exp1,
      id: 'exp_2',
      category: 'RENT',
      title: 'Shop Rent',
      amountMmk: 8000,
    };
    const reportLoss = computeBusinessAnalytics({
      products: [updatedProduct],
      sales: [sale1],
      purchases: [purchase],
      expenses: [exp1, exp2],
      paymentTransactions: [pendingMmQr],
      filter: { datePreset: 'TODAY' },
      nowMs: NOW,
    });
    expect(reportLoss.summary.netProfitMmk).toBe(-4000);
    expect(reportLoss.summary.isProfitable).toBe(false);
    expect(reportLoss.summary.netLossMmk).toBe(4000);

    // Scenario 8: Partial Refund of 1 unit -> Net Sales 8,000, COGS 5,000, Gross Profit 3,000, Net Profit 1,000
    const refundedSale: Sale = {
      ...sale1,
      status: 'PARTIAL_REFUND',
      refundedAmountMmk: 8000,
      items: [{ ...sale1.items[0], refundedQuantity: 1 }],
    };
    const reportRefund = computeBusinessAnalytics({
      products: [makeProduct({ stockQuantity: 9 })],
      sales: [refundedSale],
      purchases: [purchase],
      expenses: [exp1],
      filter: { datePreset: 'TODAY' },
      nowMs: NOW,
    });
    expect(reportRefund.summary.grossRevenueMmk).toBe(16000);
    expect(reportRefund.summary.refundsMmk).toBe(8000);
    expect(reportRefund.summary.netSalesMmk).toBe(8000);
    expect(reportRefund.summary.cogsMmk).toBe(5000);
    expect(reportRefund.summary.grossProfitMmk).toBe(3000);
    expect(reportRefund.summary.netProfitMmk).toBe(1000);
  });
});
