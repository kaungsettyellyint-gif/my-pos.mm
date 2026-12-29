export type UserRole = 'OWNER' | 'MANAGER' | 'CASHIER';
export type AppLanguage = 'my' | 'en';
export type PaymentMethod = 'CASH' | 'MM_QR' | 'BANK_QR' | 'SPLIT';
export type SaleStatus = 'COMPLETED' | 'REFUNDED' | 'PARTIAL_REFUND';
export type StockMovementType =
  | 'INITIAL'
  | 'SALE'
  | 'RESTOCK'
  | 'PURCHASE'
  | 'ADJUSTMENT'
  | 'REFUND'
  | 'DAMAGED';

export type ExpenseCategory =
  | 'RENT'
  | 'UTILITIES'
  | 'SALARIES'
  | 'MARKETING'
  | 'SUPPLIES'
  | 'TRANSPORT'
  | 'MAINTENANCE'
  | 'TAX_FEE'
  | 'OTHER';

export type PurchasePaymentStatus = 'PAID' | 'PARTIAL' | 'UNPAID';

export type PaymentTransactionStatus =
  | 'PENDING'
  | 'CONFIRMED'
  | 'CANCELLED'
  | 'EXPIRED'
  | 'FAILED';

export interface Business {
  id: string;
  name: string;
  businessType: string;
  address: string;
  phone: string;
  ownerId: string;
  ownerName: string;
  ownerEmail: string;
  memberUids: string[];
  roles: Record<string, string>;
  currency: string;
  timezone: string;
  taxRatePercent: number;
  receiptFooter: string;
  nextReceiptSeq: number;
  createdAtMs: number;
  updatedAtMs: number;
}

export interface Branch {
  id: string;
  businessId: string;
  ownerId: string;
  memberUids: string[];
  name: string;
  address: string;
  phone: string;
  isDefault: boolean;
  createdAtMs: number;
}

export interface Product {
  id: string;
  businessId: string;
  branchId: string;
  ownerId: string;
  memberUids: string[];
  name: string;
  sku: string;
  barcode: string;
  category: string;
  unit: string;
  variants: string[];
  imageUrl?: string;
  purchasePriceMmk: number;
  sellingPriceMmk: number;
  stockQuantity: number;
  minStockAlert: number;
  active: boolean;
  createdAtMs: number;
  updatedAtMs: number;
}

export interface SaleItem {
  productId: string;
  productName: string;
  sku: string;
  unitPriceMmk: number;
  unitCostMmk: number;
  quantity: number;
  lineTotalMmk: number;
  cogsMmk: number;
  refundedQuantity: number;
}

export interface Sale {
  id: string;
  businessId: string;
  branchId: string;
  branchName: string;
  ownerId: string;
  memberUids: string[];
  receiptNumber: string;
  cashierId: string;
  cashierName: string;
  items: SaleItem[];
  subtotalMmk: number;
  discountMmk: number;
  taxMmk: number;
  totalMmk: number;
  totalCogsMmk: number;
  refundedAmountMmk: number;
  paymentMethod: PaymentMethod;
  cashReceivedMmk: number;
  changeMmk: number;
  status: SaleStatus;
  itemCount: number;
  note?: string;
  paymentTransactionId?: string;
  customerId?: string;
  customerName?: string;
  createdAtMs: number;
}

export interface BusinessPaymentSettings {
  id: string;
  businessId: string;
  branchId: string;
  ownerId: string;
  memberUids: string[];
  mmQrImageUrl?: string;
  mmQrConfigured: boolean;
  updatedAtMs: number;
}

export interface PaymentTransaction {
  id: string;
  businessId: string;
  branchId: string;
  branchName: string;
  ownerId: string;
  memberUids: string[];
  saleDraftId: string;
  idempotencyKey: string;
  paymentMethod: PaymentMethod;
  amountMmk: number;
  subtotalMmk: number;
  discountMmk: number;
  taxMmk: number;
  itemCount: number;
  items: SaleItem[];
  mmQrImageUrlSnapshot?: string;
  status: PaymentTransactionStatus;
  cashierId: string;
  cashierName: string;
  confirmedByUid?: string;
  confirmedByName?: string;
  linkedSaleId?: string;
  createdAtMs: number;
  confirmedAtMs?: number;
}

export interface Supplier {
  id: string;
  businessId: string;
  ownerId: string;
  memberUids: string[];
  name: string;
  phone: string;
  email: string;
  address: string;
  note: string;
  active: boolean;
  createdAtMs: number;
  updatedAtMs: number;
}

export interface PurchaseItem {
  productId: string;
  productName: string;
  quantity: number;
  unitCostMmk: number;
  lineTotalMmk: number;
}

export interface Purchase {
  id: string;
  businessId: string;
  branchId: string;
  ownerId: string;
  memberUids: string[];
  supplierId: string;
  supplierName: string;
  invoiceNumber: string;
  items: PurchaseItem[];
  totalCostMmk: number;
  paidAmountMmk: number;
  outstandingAmountMmk: number;
  paymentStatus: PurchasePaymentStatus;
  note: string;
  recordedBy: string;
  recordedByName: string;
  createdAtMs: number;
  updatedAtMs: number;
}

export interface OperatingExpense {
  id: string;
  businessId: string;
  branchId: string;
  ownerId: string;
  memberUids: string[];
  category: ExpenseCategory;
  title: string;
  amountMmk: number;
  paymentMethod: PaymentMethod;
  note: string;
  incurredAtMs: number;
  recordedBy: string;
  recordedByName: string;
  createdAtMs: number;
  updatedAtMs: number;
}

export interface CustomerRecord {
  id: string;
  businessId: string;
  ownerId: string;
  memberUids: string[];
  name: string;
  phone: string;
  email: string;
  address: string;
  notes: string;
  totalSpentMmk: number;
  visitCount: number;
  createdAtMs: number;
  updatedAtMs: number;
}

export interface StockMovement {
  id: string;
  businessId: string;
  branchId: string;
  ownerId: string;
  memberUids: string[];
  productId: string;
  productName: string;
  type: StockMovementType;
  quantityDelta: number;
  previousStock: number;
  newStock: number;
  unitCostMmk: number;
  reason: string;
  performedBy: string;
  performedByName: string;
  createdAtMs: number;
}

export interface AuditLogEntry {
  id: string;
  businessId: string;
  branchId: string;
  ownerId: string;
  memberUids: string[];
  actorUid: string;
  actorName: string;
  action: string;
  entityType: string;
  entityId: string;
  summary: string;
  createdAtMs: number;
}

export interface CartItem {
  product: Product;
  quantity: number;
}

export type AnalyticsDatePreset =
  | 'TODAY'
  | 'YESTERDAY'
  | 'THIS_WEEK'
  | 'LAST_7_DAYS'
  | 'THIS_MONTH'
  | 'LAST_30_DAYS'
  | 'THIS_QUARTER'
  | 'THIS_YEAR'
  | 'ALL_TIME'
  | 'CUSTOM';

export type BusinessReportType =
  | 'DAILY_SALES'
  | 'WEEKLY_SALES'
  | 'MONTHLY_SALES'
  | 'QUARTERLY_REPORT'
  | 'ANNUAL_REPORT'
  | 'PROFIT_AND_LOSS'
  | 'PRODUCT_PERFORMANCE'
  | 'INVENTORY_VALUATION'
  | 'PURCHASE_AND_SUPPLIER'
  | 'OPERATING_EXPENSES'
  | 'PAYMENT_METHOD_SUMMARY'
  | 'COMPLETE_BUSINESS_SUMMARY';

export interface AnalyticsFilter {
  datePreset: AnalyticsDatePreset;
  customStartMs?: number;
  customEndMs?: number;
  branchId?: string | null;
  category?: string | null;
  paymentMethod?: PaymentMethod | null;
  cashierId?: string | null;
}

export interface FinancialSummary {
  grossRevenueMmk: number;
  discountsMmk: number;
  refundsMmk: number;
  netSalesMmk: number;
  taxCollectedMmk: number;
  cogsMmk: number;
  grossProfitMmk: number;
  grossMarginPercent: number;
  operatingExpensesMmk: number;
  netProfitMmk: number;
  netMarginPercent: number;
  isProfitable: boolean;
  netLossMmk: number;
  totalPurchasesMmk: number;
  totalPurchasesPaidMmk: number;
  outstandingSupplierPayablesMmk: number;
  inventoryValuationMmk: number;
  inventoryRetailValueMmk: number;
  completedTransactionCount: number;
  refundedTransactionCount: number;
  unitsSold: number;
  averageOrderValueMmk: number;
  excludedPendingMmQrCount: number;
  excludedPendingMmQrMmk: number;
  damagedInventoryCostMmk: number;
  previousNetSalesMmk: number;
  previousNetProfitMmk: number;
  salesChangePercent: number | null;
  profitChangePercent: number | null;
}

export interface TrendBucket {
  key: string;
  label: string;
  startMs: number;
  grossSalesMmk: number;
  netSalesMmk: number;
  cogsMmk: number;
  grossProfitMmk: number;
  expensesMmk: number;
  netProfitMmk: number;
  purchasesMmk: number;
  transactionCount: number;
}

export interface ProductAnalyticsRow {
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
  grossProfitMmk: number;
  marginPercent: number;
  currentStock: number;
  minStockAlert: number;
  unitCostMmk: number;
  unitSellingPriceMmk: number;
  stockValueMmk: number;
  revenueSharePercent: number;
}

export interface BreakdownEntry {
  key: string;
  label: string;
  amountMmk: number;
  count: number;
  sharePercent: number;
}

export interface BusinessAnalyticsReport {
  filter: AnalyticsFilter;
  windowStartMs: number;
  windowEndMs: number;
  periodLabel: string;
  summary: FinancialSummary;
  trends: TrendBucket[];
  productRows: ProductAnalyticsRow[];
  bestSellingByQty: ProductAnalyticsRow[];
  highestRevenueProducts: ProductAnalyticsRow[];
  mostProfitableProducts: ProductAnalyticsRow[];
  lowestMarginProducts: ProductAnalyticsRow[];
  slowMovingProducts: ProductAnalyticsRow[];
  lowStockProducts: ProductAnalyticsRow[];
  outOfStockProducts: ProductAnalyticsRow[];
  paymentBreakdown: BreakdownEntry[];
  categoryBreakdown: BreakdownEntry[];
  expenseCategoryBreakdown: BreakdownEntry[];
  branchBreakdown: BreakdownEntry[];
  cashierBreakdown: BreakdownEntry[];
  filteredSales: Sale[];
  filteredPurchases: Purchase[];
  filteredExpenses: OperatingExpense[];
}
