import React from 'react';
import {
  AlertTriangle,
  ArrowUpRight,
  CheckCircle2,
  Package,
  QrCode,
  TrendingDown,
  TrendingUp,
} from 'lucide-react';
import {
  Area,
  AreaChart,
  CartesianGrid,
  Cell,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import type { AppLanguage, Business, BusinessAnalyticsReport, PaymentTransaction } from '../types/pos';
import { formatMargin, formatMoney, formatPercent, tr } from '../lib/i18n';
import type { WebRoute } from '../components/AppShell';

const PIE_COLORS = ['#2563EB', '#10B981', '#F59E0B', '#8B5CF6', '#EC4899'];

interface DashboardPageProps {
  business: Business | null;
  report: BusinessAnalyticsReport;
  pendingMmQr: PaymentTransaction[];
  lang: AppLanguage;
  onNavigate: (r: WebRoute) => void;
  onConfirmMmQr: (tx: PaymentTransaction) => void;
}

export const DashboardPage: React.FC<DashboardPageProps> = ({
  business,
  report,
  pendingMmQr,
  lang,
  onNavigate,
  onConfirmMmQr,
}) => {
  const s = report.summary;
  const currency = business?.currency || 'MMK';

  const kpis = [
    {
      label: tr(lang, 'Net Sales', 'အသားတင်ရောင်းရငွေ'),
      value: formatMoney(s.netSalesMmk, currency),
      sub: `${s.completedTransactionCount} sales • ${formatPercent(s.salesChangePercent)}`,
      tone: 'text-blue-600 dark:text-blue-400',
    },
    {
      label: tr(lang, 'Gross Profit', 'အကြမ်းအမြတ်'),
      value: formatMoney(s.grossProfitMmk, currency),
      sub: `Margin ${formatMargin(s.grossMarginPercent)} • COGS ${formatMoney(s.cogsMmk, currency)}`,
      tone: 'text-emerald-600 dark:text-emerald-400',
    },
    {
      label: tr(lang, 'Operating Expenses', 'လုပ်ငန်းအသုံးစရိတ်'),
      value: formatMoney(s.operatingExpensesMmk, currency),
      sub: `Stock Purchases: ${formatMoney(s.totalPurchasesMmk, currency)}`,
      tone: 'text-amber-600 dark:text-amber-400',
    },
    {
      label: tr(lang, 'Inventory Valuation', 'ကုန်ပစ္စည်းတန်ဖိုး'),
      value: formatMoney(s.inventoryValuationMmk, currency),
      sub: `Retail Value: ${formatMoney(s.inventoryRetailValueMmk, currency)}`,
      tone: 'text-indigo-600 dark:text-indigo-400',
    },
  ];

  return (
    <div className="space-y-5">
      {/* Executive Net Profit / Loss Hero */}
      <section className="rounded-3xl bg-[#0B1628] text-white p-5 sm:p-7 border border-[#D4AF37]/30 shadow-xl">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="space-y-1.5">
            <div className="inline-flex items-center gap-2 text-xs font-semibold uppercase tracking-wider text-[#D4AF37]">
              {s.isProfitable ? <TrendingUp className="h-4 w-4" /> : <TrendingDown className="h-4 w-4 text-rose-400" />}
              {report.periodLabel} • {tr(lang, s.isProfitable ? 'Net Profit' : 'Net Loss', s.isProfitable ? 'အသားတင်အမြတ်' : 'အသားတင်အရှုံး')}
            </div>
            <div
              className={`text-3xl sm:text-4xl font-extrabold tabular-nums ${
                s.isProfitable ? 'text-emerald-400' : 'text-rose-400'
              }`}
            >
              {formatMoney(s.netProfitMmk, currency)}
            </div>
            <p className="text-xs sm:text-sm text-slate-300">
              Net Margin {formatMargin(s.netMarginPercent)} • AOV {formatMoney(s.averageOrderValueMmk, currency)} •
              Supplier Payables {formatMoney(s.outstandingSupplierPayablesMmk, currency)}
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <button
              onClick={() => onNavigate('pos')}
              className="rounded-xl bg-blue-600 hover:bg-blue-500 px-4 py-2.5 text-xs sm:text-sm font-bold text-white cursor-pointer"
            >
              {tr(lang, 'Open POS Terminal', 'အရောင်းကောင်တာဖွင့်ရန်')}
            </button>
            <button
              onClick={() => onNavigate('analytics')}
              className="inline-flex items-center gap-1.5 rounded-xl bg-white/10 hover:bg-white/15 px-4 py-2.5 text-xs sm:text-sm font-semibold text-white cursor-pointer"
            >
              {tr(lang, 'Full BI & P&L', 'အသေးစိတ်ကြည့်ရန်')}
              <ArrowUpRight className="h-4 w-4" />
            </button>
          </div>
        </div>
      </section>

      {/* Pending MM QR Owner Approval Alert */}
      {pendingMmQr.length > 0 && (
        <section className="rounded-2xl bg-amber-50 dark:bg-amber-500/10 border border-amber-300 dark:border-amber-500/30 p-4 space-y-3">
          <div className="flex items-center justify-between gap-2">
            <div className="flex items-center gap-2 font-bold text-amber-900 dark:text-amber-300 text-sm">
              <QrCode className="h-5 w-5" />
              {pendingMmQr.length} Pending MM QR Payment{pendingMmQr.length > 1 ? 's' : ''} Awaiting Owner Confirmation
              (Excluded from Completed Sales)
            </div>
          </div>
          <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-3">
            {pendingMmQr.slice(0, 3).map((tx) => (
              <div
                key={tx.id}
                className="rounded-xl bg-white dark:bg-[#0E1A2F] border border-amber-200 dark:border-slate-700 p-3 flex items-center justify-between gap-3"
              >
                <div className="min-w-0">
                  <div className="font-bold tabular-nums text-sm">{formatMoney(tx.amountMmk, currency)}</div>
                  <div className="text-xs text-slate-500 truncate">
                    {tx.cashierName} • {tx.itemCount} items
                  </div>
                </div>
                <button
                  onClick={() => onConfirmMmQr(tx)}
                  className="inline-flex items-center gap-1 rounded-lg bg-emerald-600 hover:bg-emerald-700 text-white px-3 py-1.5 text-xs font-bold shrink-0 cursor-pointer"
                >
                  <CheckCircle2 className="h-3.5 w-3.5" />
                  Confirm
                </button>
              </div>
            ))}
          </div>
        </section>
      )}

      {/* 4 KPI Cards */}
      <section className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-4">
        {kpis.map((k) => (
          <div
            key={k.label}
            className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4 shadow-sm"
          >
            <div className="text-xs font-semibold text-slate-500 dark:text-slate-400">{k.label}</div>
            <div className={`mt-1.5 text-2xl font-extrabold tabular-nums ${k.tone}`}>{k.value}</div>
            <div className="mt-1 text-xs text-slate-500 dark:text-slate-400 truncate">{k.sub}</div>
          </div>
        ))}
      </section>

      {/* Charts Row */}
      <section className="grid lg:grid-cols-12 gap-4">
        <div className="lg:col-span-8 rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4 sm:p-5">
          <div className="flex items-center justify-between mb-4">
            <h2 className="font-bold text-sm sm:text-base">
              {tr(lang, 'Sales vs Gross Profit vs Net Profit Trend', 'အရောင်းနှင့် အမြတ်နှိုင်းယှဉ်ချက်')}
            </h2>
            <span className="text-xs text-slate-500">{report.periodLabel}</span>
          </div>
          <div className="h-72 w-full">
            <ResponsiveContainer width="100%" height="100%">
              <AreaChart data={report.trends}>
                <CartesianGrid strokeDasharray="3 3" stroke="#334155" opacity={0.2} />
                <XAxis dataKey="label" tick={{ fontSize: 11 }} />
                <YAxis tick={{ fontSize: 11 }} />
                <Tooltip formatter={(val: number) => formatMoney(Number(val), currency)} />
                <Area type="monotone" dataKey="netSalesMmk" name="Net Sales" stroke="#2563EB" fill="#2563EB" fillOpacity={0.18} strokeWidth={2.5} />
                <Area type="monotone" dataKey="grossProfitMmk" name="Gross Profit" stroke="#10B981" fill="#10B981" fillOpacity={0.12} strokeWidth={2} />
                <Area type="monotone" dataKey="netProfitMmk" name="Net Profit" stroke="#D4AF37" fill="#D4AF37" fillOpacity={0.08} strokeWidth={2} />
              </AreaChart>
            </ResponsiveContainer>
          </div>
        </div>

        <div className="lg:col-span-4 rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4 sm:p-5">
          <h2 className="font-bold text-sm sm:text-base mb-4">
            {tr(lang, 'Payment Method Mix', 'ငွေပေးချေမှုအချိုးအစား')}
          </h2>
          {report.paymentBreakdown.length === 0 ? (
            <div className="h-64 flex items-center justify-center text-xs text-slate-500">
              No completed sales in selected period
            </div>
          ) : (
            <>
              <div className="h-48 w-full">
                <ResponsiveContainer width="100%" height="100%">
                  <PieChart>
                    <Pie
                      data={report.paymentBreakdown}
                      dataKey="amountMmk"
                      nameKey="label"
                      innerRadius={45}
                      outerRadius={75}
                      paddingAngle={3}
                    >
                      {report.paymentBreakdown.map((entry, idx) => (
                        <Cell key={entry.key} fill={PIE_COLORS[idx % PIE_COLORS.length]} />
                      ))}
                    </Pie>
                    <Tooltip formatter={(val: number) => formatMoney(Number(val), currency)} />
                  </PieChart>
                </ResponsiveContainer>
              </div>
              <div className="space-y-1.5 mt-2">
                {report.paymentBreakdown.map((b, idx) => (
                  <div key={b.key} className="flex items-center justify-between text-xs">
                    <span className="flex items-center gap-2 font-medium">
                      <span
                        className="h-2.5 w-2.5 rounded-full"
                        style={{ backgroundColor: PIE_COLORS[idx % PIE_COLORS.length] }}
                      />
                      {b.label} ({b.count})
                    </span>
                    <span className="font-bold tabular-nums">
                      {formatMoney(b.amountMmk, currency)} ({b.sharePercent.toFixed(0)}%)
                    </span>
                  </div>
                ))}
              </div>
            </>
          )}
        </div>
      </section>

      {/* Top Products & Low Stock */}
      <section className="grid lg:grid-cols-2 gap-4">
        <div className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4 sm:p-5">
          <div className="flex items-center justify-between mb-3">
            <h2 className="font-bold text-sm sm:text-base flex items-center gap-2">
              <Package className="h-4 w-4 text-blue-500" />
              {tr(lang, 'Most Profitable Products', 'အမြတ်အများဆုံးကုန်ပစ္စည်းများ')}
            </h2>
            <button onClick={() => onNavigate('analytics')} className="text-xs text-blue-600 font-semibold">
              View All
            </button>
          </div>
          <div className="space-y-2.5">
            {report.mostProfitableProducts.slice(0, 5).map((p) => (
              <div key={p.productId} className="flex items-center justify-between gap-2 text-xs sm:text-sm py-1.5 border-b border-slate-100 dark:border-slate-800 last:border-0">
                <div className="min-w-0">
                  <div className="font-semibold truncate">{p.productName}</div>
                  <div className="text-xs text-slate-500">
                    {p.netUnitsSold} sold • Margin {formatMargin(p.marginPercent)}
                  </div>
                </div>
                <div className="text-right tabular-nums shrink-0">
                  <div className="font-bold text-emerald-600 dark:text-emerald-400">
                    +{formatMoney(p.grossProfitMmk, currency)}
                  </div>
                  <div className="text-[11px] text-slate-500">Rev {formatMoney(p.netSalesMmk, currency)}</div>
                </div>
              </div>
            ))}
            {report.mostProfitableProducts.length === 0 && (
              <div className="text-xs text-slate-500 py-6 text-center">No sales recorded in this period.</div>
            )}
          </div>
        </div>

        <div className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4 sm:p-5">
          <div className="flex items-center justify-between mb-3">
            <h2 className="font-bold text-sm sm:text-base flex items-center gap-2">
              <AlertTriangle className="h-4 w-4 text-amber-500" />
              {tr(lang, 'Low & Out-of-Stock Alerts', 'လက်ကျန်နည်း/ကုန်နေသောပစ္စည်းများ')}
            </h2>
            <button onClick={() => onNavigate('purchases')} className="text-xs text-blue-600 font-semibold">
              Restock Now
            </button>
          </div>
          <div className="space-y-2.5">
            {[...report.outOfStockProducts, ...report.lowStockProducts].slice(0, 6).map((p) => (
              <div key={p.productId} className="flex items-center justify-between gap-2 text-xs sm:text-sm py-1.5 border-b border-slate-100 dark:border-slate-800 last:border-0">
                <div className="min-w-0">
                  <div className="font-semibold truncate">{p.productName}</div>
                  <div className="text-xs text-slate-500">SKU {p.sku} • Min alert: {p.minStockAlert}</div>
                </div>
                <span
                  className={`px-2.5 py-1 rounded-full text-xs font-bold shrink-0 ${
                    p.currentStock <= 0
                      ? 'bg-rose-100 text-rose-700 dark:bg-rose-500/20 dark:text-rose-300'
                      : 'bg-amber-100 text-amber-800 dark:bg-amber-500/20 dark:text-amber-300'
                  }`}
                >
                  {p.currentStock <= 0 ? 'OUT OF STOCK' : `${p.currentStock} left`}
                </span>
              </div>
            ))}
            {report.outOfStockProducts.length === 0 && report.lowStockProducts.length === 0 && (
              <div className="text-xs text-emerald-600 py-6 text-center font-medium">
                All SKUs are above minimum stock alert thresholds.
              </div>
            )}
          </div>
        </div>
      </section>
    </div>
  );
};
