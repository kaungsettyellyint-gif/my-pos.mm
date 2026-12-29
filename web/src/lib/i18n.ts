import type { AppLanguage, AnalyticsDatePreset, BusinessReportType, ExpenseCategory } from '../types/pos';

export function formatMoney(amount: number, currency = 'MMK'): string {
  const safe = Number.isFinite(amount) ? Math.round(amount) : 0;
  const formatted = new Intl.NumberFormat('en-US').format(Math.abs(safe));
  const prefix = safe < 0 ? '-' : '';
  if (currency === 'MMK') return `${prefix}${formatted} Ks`;
  return `${prefix}${currency} ${formatted}`;
}

export function formatPercent(value: number | null | undefined): string {
  if (value === null || value === undefined || !Number.isFinite(value)) return '—';
  return `${value >= 0 ? '+' : ''}${value.toFixed(1)}%`;
}

export function formatMargin(value: number): string {
  if (!Number.isFinite(value)) return '0.0%';
  return `${value.toFixed(1)}%`;
}

export function formatDateTime(ms: number): string {
  if (!ms) return '—';
  return new Date(ms).toLocaleString('en-GB', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
}

export const DATE_PRESET_LABELS: Record<AnalyticsDatePreset, { en: string; my: string }> = {
  TODAY: { en: 'Today', my: 'ယနေ့' },
  YESTERDAY: { en: 'Yesterday', my: 'မနေ့က' },
  THIS_WEEK: { en: 'This Week', my: 'ယခုအပတ်' },
  LAST_7_DAYS: { en: 'Last 7 Days', my: '၇ ရက်အတွင်း' },
  THIS_MONTH: { en: 'This Month', my: 'ယခုလ' },
  LAST_30_DAYS: { en: 'Last 30 Days', my: '၃၀ ရက်အတွင်း' },
  THIS_QUARTER: { en: 'This Quarter', my: 'ယခုသုံးလပတ်' },
  THIS_YEAR: { en: 'This Year', my: 'ယခုနှစ်' },
  ALL_TIME: { en: 'All Time', my: 'အားလုံး' },
  CUSTOM: { en: 'Custom Range', my: 'ရက်စွဲရွေးချယ်ရန်' },
};

export const EXPENSE_CATEGORY_LABELS: Record<ExpenseCategory, { en: string; my: string }> = {
  RENT: { en: 'Rent', my: 'ဆိုင်ခန်းငှားရမ်းခ' },
  UTILITIES: { en: 'Utilities & Internet', my: 'မီတာခနှင့် အင်တာနက်' },
  SALARIES: { en: 'Staff Salaries', my: 'ဝန်ထမ်းလစာ' },
  MARKETING: { en: 'Marketing & Ads', my: 'ကြော်ငြာစရိတ်' },
  SUPPLIES: { en: 'Shop Supplies', my: 'ဆိုင်သုံးပစ္စည်း' },
  TRANSPORT: { en: 'Delivery & Transport', my: 'သယ်ယူပို့ဆောင်ခ' },
  MAINTENANCE: { en: 'Maintenance & Repair', my: 'ပြုပြင်ထိန်းသိမ်းခ' },
  TAX_FEE: { en: 'Taxes & Bank Fees', my: 'အခွန်နှင့် ဘဏ်ဝန်ဆောင်ခ' },
  OTHER: { en: 'Other Expenses', my: 'အခြားအသုံးစရိတ်' },
};

export const REPORT_TYPE_META: Record<
  BusinessReportType,
  { en: string; my: string; descEn: string; slug: string }
> = {
  DAILY_SALES: {
    en: 'Daily Sales Report',
    my: 'နေ့စဉ်အရောင်းအစီရင်ခံစာ',
    descEn: 'Transaction-level revenue, discounts, COGS & payment mix',
    slug: 'daily_sales',
  },
  WEEKLY_SALES: {
    en: 'Weekly Sales Report',
    my: 'အပတ်စဉ်အရောင်းအစီရင်ခံစာ',
    descEn: '7-day sales velocity, gross margin & net profit trends',
    slug: 'weekly_sales',
  },
  MONTHLY_SALES: {
    en: 'Monthly Sales Report',
    my: 'လစဉ်အရောင်းအစီရင်ခံစာ',
    descEn: 'Monthly commercial performance, refunds & top items',
    slug: 'monthly_sales',
  },
  QUARTERLY_REPORT: {
    en: 'Quarterly Financial Report',
    my: 'သုံးလပတ်ဘဏ္ဍာရေးအစီရင်ခံစာ',
    descEn: 'Quarterly revenue growth, operating expenses & profit margin',
    slug: 'quarterly_report',
  },
  ANNUAL_REPORT: {
    en: 'Annual Business Report',
    my: 'နှစ်ချုပ်စီးပွားရေးအစီရင်ခံစာ',
    descEn: 'Full-year P&L, purchases, inventory valuation & trends',
    slug: 'annual_report',
  },
  PROFIT_AND_LOSS: {
    en: 'Profit & Loss Statement (P&L)',
    my: 'အရှုံးအမြတ်စာရင်း (P&L)',
    descEn: 'Auditable Revenue → Net Sales → COGS → Gross Profit → OpEx → Net Profit/Loss',
    slug: 'profit_and_loss',
  },
  PRODUCT_PERFORMANCE: {
    en: 'Product Performance Report',
    my: 'ကုန်ပစ္စည်းအရောင်းစွမ်းဆောင်ရည်',
    descEn: 'SKU-by-SKU units sold, net sales, COGS, profit & margin %',
    slug: 'product_performance',
  },
  INVENTORY_VALUATION: {
    en: 'Inventory Valuation & Stock',
    my: 'ကုန်ပစ္စည်းလက်ကျန်နှင့် တန်ဖိုးစာရင်း',
    descEn: 'On-hand stock cost value, retail value & low/out-of-stock alerts',
    slug: 'inventory_valuation',
  },
  PURCHASE_AND_SUPPLIER: {
    en: 'Purchases & Supplier Payables',
    my: 'ကုန်ဝယ်ယူမှုနှင့် ပေးရန်ကျန်စာရင်း',
    descEn: 'Stock purchase invoices, paid amounts & outstanding payables',
    slug: 'purchase_supplier',
  },
  OPERATING_EXPENSES: {
    en: 'Operating Expenses Report',
    my: 'လုပ်ငန်းအသုံးစရိတ်စာရင်း',
    descEn: 'Categorized operating overhead strictly separated from stock purchases',
    slug: 'operating_expenses',
  },
  PAYMENT_METHOD_SUMMARY: {
    en: 'Payment Method Summary',
    my: 'ငွေပေးချေမှုနည်းလမ်းအနှစ်ချုပ်',
    descEn: 'Cash, MM QR, Bank QR & Split payment breakdown + pending MM QR audit',
    slug: 'payment_summary',
  },
  COMPLETE_BUSINESS_SUMMARY: {
    en: 'Complete Executive Summary',
    my: 'စီးပွားရေးအနှစ်ချုပ်အပြည့်အစုံ',
    descEn: 'All-in-one multi-sheet management pack (P&L, Products, Purchases, OpEx & Payments)',
    slug: 'complete_business_summary',
  },
};

export function tr(lang: AppLanguage, en: string, my: string): string {
  return lang === 'my' ? my : en;
}
