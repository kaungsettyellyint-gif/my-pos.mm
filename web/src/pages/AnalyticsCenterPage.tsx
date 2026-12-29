import React, { useMemo, useState } from 'react';
import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Legend,
  Line,
  LineChart,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { ArrowUpDown, Filter, TrendingDown, TrendingUp } from 'lucide-react';
import type {
  AnalyticsDatePreset,
  AnalyticsFilter,
  AppLanguage,
  Branch,
  Business,
  BusinessAnalyticsReport,
  PaymentMethod,
} from '../types/pos';
import { DATE_PRESET_LABELS, formatMargin, formatMoney, formatPercent, tr } from '../lib/i18n';

const COLORS = ['#2563EB', '#10B981', '#D4AF37', '#8B5CF6', '#EC4899', '#06B6D4'];

const PRESETS: AnalyticsDatePreset[] = [
  'TODAY',
  'YESTERDAY',
  'THIS_WEEK',
  'LAST_7_DAYS',
  'THIS_MONTH',
  'LAST_30_DAYS',
  'THIS_QUARTER',
  'THIS_YEAR',
  'ALL_TIME',
  'CUSTOM',
];

interface AnalyticsCenterPageProps {
  business: Business | null;
  branches: Branch[];
  categories: string[];
  filter: AnalyticsFilter;
  report: BusinessAnalyticsReport;
  lang: AppLanguage;
  onUpdateFilter: (patch: Partial<AnalyticsFilter>) => void;
}

type ProductSortKey = 'netSalesMmk' | 'grossProfitMmk' | 'netUnitsSold' | 'marginPercent' | 'currentStock';

export const AnalyticsCenterPage: React.FC<AnalyticsCenterPageProps> = ({
  business,
  branches,
  categories,
  filter,
  report,
  lang,
  onUpdateFilter,
}) => {
  const [subTab, setSubTab] = useState<'charts' | 'pnl' | 'products' | 'rankings'>('charts');
  const [sortKey, setSortKey] = useState<ProductSortKey>('netSalesMmk');
  const [sortAsc, setSortAsc] = useState(false);

  const currency = business?.currency || 'MMK';
  const s = report.summary;

  const sortedProducts = useMemo(() => {
    return [...report.productRows].sort((a, b) => {
      const diff = a[sortKey] - b[sortKey];
      return sortAsc ? diff : -diff;
    });
  }, [report.productRows, sortKey, sortAsc]);

  const toggleSort = (key: ProductSortKey) => {
    if (sortKey === key) setSortAsc((v) => !v);
    else {
      setSortKey(key);
      setSortAsc(false);
    }
  };

  return (
    <div className="space-y-5">
      {/* Filter Bar */}
      <section className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2 font-bold text-sm">
            <Filter className="h-4 w-4 text-blue-600" />
            {tr(lang, 'Business Intelligence & Profit/Loss Filters', 'ဘဏ္ဍာရေးခွဲခြမ်းစိတ်ဖြာမှု စစ်ထုတ်ရန်')}
          </div>
          <div className="flex flex-wrap gap-2 text-xs">
            <select
              value={filter.branchId ?? ''}
              onChange={(e) => onUpdateFilter({ branchId: e.target.value || null })}
              className="rounded-xl border border-slate-200 dark:border-slate-700 bg-transparent px-2.5 py-1.5"
            >
              <option value="" className="text-slate-900">All Branches</option>
              {branches.map((b) => (
                <option key={b.id} value={b.id} className="text-slate-900">{b.name}</option>
              ))}
            </select>
            <select
              value={filter.category ?? ''}
              onChange={(e) => onUpdateFilter({ category: e.target.value || null })}
              className="rounded-xl border border-slate-200 dark:border-slate-700 bg-transparent px-2.5 py-1.5"
            >
              <option value="" className="text-slate-900">All Categories</option>
              {categories.map((c) => (
                <option key={c} value={c} className="text-slate-900">{c}</option>
              ))}
            </select>
            <select
              value={filter.paymentMethod ?? ''}
              onChange={(e) =>
                onUpdateFilter({ paymentMethod: (e.target.value || null) as PaymentMethod | null })
              }
              className="rounded-xl border border-slate-200 dark:border-slate-700 bg-transparent px-2.5 py-1.5"
            >
              <option value="" className="text-slate-900">All Payments</option>
              <option value="CASH" className="text-slate-900">CASH</option>
              <option value="MM_QR" className="text-slate-900">MM QR</option>
              <option value="BANK_QR" className="text-slate-900">BANK QR</option>
              <option value="SPLIT" className="text-slate-900">SPLIT</option>
            </select>
          </div>
        </div>

        <div className="flex flex-wrap gap-1.5">
          {PRESETS.map((preset) => (
            <button
              key={preset}
              onClick={() => onUpdateFilter({ datePreset: preset })}
              className={`px-3 py-1.5 rounded-xl text-xs font-semibold cursor-pointer ${
                filter.datePreset === preset
                  ? 'bg-blue-600 text-white'
                  : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300'
              }`}
            >
              {lang === 'my' ? DATE_PRESET_LABELS[preset].my : DATE_PRESET_LABELS[preset].en}
            </button>
          ))}
        </div>

        {filter.datePreset === 'CUSTOM' && (
          <div className="flex flex-wrap gap-3 pt-1 text-xs">
            <label className="flex items-center gap-2">
              <span>From:</span>
              <input
                type="date"
                onChange={(e) => {
                  const ms = new Date(`${e.target.value}T00:00:00`).getTime();
                  if (!Number.isNaN(ms)) onUpdateFilter({ customStartMs: ms });
                }}
                className="rounded-lg border border-slate-300 dark:border-slate-700 bg-transparent px-2 py-1"
              />
            </label>
            <label className="flex items-center gap-2">
              <span>To:</span>
              <input
                type="date"
                onChange={(e) => {
                  const ms = new Date(`${e.target.value}T23:59:59`).getTime();
                  if (!Number.isNaN(ms)) onUpdateFilter({ customEndMs: ms });
                }}
                className="rounded-lg border border-slate-300 dark:border-slate-700 bg-transparent px-2 py-1"
              />
            </label>
          </div>
        )}
      </section>

      {/* Summary Strip */}
      <section className="grid grid-cols-2 lg:grid-cols-6 gap-3">
        {[
          { label: 'Net Sales', val: formatMoney(s.netSalesMmk, currency), sub: formatPercent(s.salesChangePercent), color: 'text-blue-600 dark:text-blue-400' },
          { label: 'COGS', val: formatMoney(s.cogsMmk, currency), sub: `${s.unitsSold} net units`, color: 'text-slate-700 dark:text-slate-200' },
          { label: 'Gross Profit', val: formatMoney(s.grossProfitMmk, currency), sub: `Margin ${formatMargin(s.grossMarginPercent)}`, color: 'text-emerald-600 dark:text-emerald-400' },
          { label: 'Operating Exp.', val: formatMoney(s.operatingExpensesMmk, currency), sub: 'OpEx only', color: 'text-amber-600 dark:text-amber-400' },
          {
            label: s.isProfitable ? 'Net Profit' : 'Net Loss',
            val: formatMoney(s.netProfitMmk, currency),
            sub: `Margin ${formatMargin(s.netMarginPercent)}`,
            color: s.isProfitable ? 'text-emerald-600 dark:text-emerald-400' : 'text-rose-600 dark:text-rose-400',
          },
          { label: 'Purchases', val: formatMoney(s.totalPurchasesMmk, currency), sub: `Payables ${formatMoney(s.outstandingSupplierPayablesMmk, currency)}`, color: 'text-indigo-600 dark:text-indigo-400' },
        ].map((card) => (
          <div key={card.label} className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-3.5">
            <div className="text-[11px] font-semibold text-slate-500">{card.label}</div>
            <div className={`text-lg font-extrabold tabular-nums mt-1 ${card.color}`}>{card.val}</div>
            <div className="text-[11px] text-slate-500 mt-0.5 truncate">{card.sub}</div>
          </div>
        ))}
      </section>

      {/* Sub-Tabs */}
      <div className="flex gap-2 border-b border-slate-200 dark:border-slate-800 pb-2 overflow-x-auto">
        {[
          { id: 'charts', label: tr(lang, 'Visual Charts', 'ဂရပ်ဖ်များ') },
          { id: 'pnl', label: tr(lang, 'Auditable P&L Statement', 'အရှုံးအမြတ်စာရင်း') },
          { id: 'products', label: tr(lang, 'Product Table', 'ကုန်ပစ္စည်းဇယား') },
          { id: 'rankings', label: tr(lang, '7 Smart Rankings', 'အဆင့်သတ်မှတ်ချက်များ') },
        ].map((t) => (
          <button
            key={t.id}
            onClick={() => setSubTab(t.id as typeof subTab)}
            className={`px-4 py-2 rounded-xl text-xs sm:text-sm font-bold shrink-0 cursor-pointer ${
              subTab === t.id
                ? 'bg-[#0B1628] text-[#D4AF37] dark:bg-blue-600 dark:text-white'
                : 'text-slate-600 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800'
            }`}
          >
            {t.label}
          </button>
        ))}
      </div>

      {/* Tab 1: Charts */}
      {subTab === 'charts' && (
        <div className="grid lg:grid-cols-2 gap-4">
          <div className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4">
            <h3 className="font-bold text-sm mb-3">Sales vs COGS vs Net Profit</h3>
            <div className="h-72">
              <ResponsiveContainer width="100%" height="100%">
                <LineChart data={report.trends}>
                  <CartesianGrid strokeDasharray="3 3" opacity={0.2} />
                  <XAxis dataKey="label" tick={{ fontSize: 11 }} />
                  <YAxis tick={{ fontSize: 11 }} />
                  <Tooltip formatter={(v: number) => formatMoney(Number(v), currency)} />
                  <Legend />
                  <Line type="monotone" dataKey="netSalesMmk" name="Net Sales" stroke="#2563EB" strokeWidth={2.5} dot={false} />
                  <Line type="monotone" dataKey="cogsMmk" name="COGS" stroke="#64748B" strokeWidth={2} dot={false} />
                  <Line type="monotone" dataKey="netProfitMmk" name="Net Profit" stroke="#10B981" strokeWidth={2.5} dot={false} />
                </LineChart>
              </ResponsiveContainer>
            </div>
          </div>

          <div className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4">
            <h3 className="font-bold text-sm mb-3">Sales vs Stock Purchases vs OpEx</h3>
            <div className="h-72">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={report.trends}>
                  <CartesianGrid strokeDasharray="3 3" opacity={0.2} />
                  <XAxis dataKey="label" tick={{ fontSize: 11 }} />
                  <YAxis tick={{ fontSize: 11 }} />
                  <Tooltip formatter={(v: number) => formatMoney(Number(v), currency)} />
                  <Legend />
                  <Bar dataKey="netSalesMmk" name="Net Sales" fill="#2563EB" radius={[4, 4, 0, 0]} />
                  <Bar dataKey="purchasesMmk" name="Purchases" fill="#8B5CF6" radius={[4, 4, 0, 0]} />
                  <Bar dataKey="expensesMmk" name="OpEx" fill="#F59E0B" radius={[4, 4, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
            </div>
          </div>

          <div className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4">
            <h3 className="font-bold text-sm mb-3">Revenue by Category</h3>
            <div className="h-64">
              <ResponsiveContainer width="100%" height="100%">
                <PieChart>
                  <Pie data={report.categoryBreakdown} dataKey="amountMmk" nameKey="label" outerRadius={85} label>
                    {report.categoryBreakdown.map((e, i) => (
                      <Cell key={e.key} fill={COLORS[i % COLORS.length]} />
                    ))}
                  </Pie>
                  <Tooltip formatter={(v: number) => formatMoney(Number(v), currency)} />
                </PieChart>
              </ResponsiveContainer>
            </div>
          </div>

          <div className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4">
            <h3 className="font-bold text-sm mb-3">Operating Expense Breakdown</h3>
            {report.expenseCategoryBreakdown.length === 0 ? (
              <div className="h-64 flex items-center justify-center text-xs text-slate-500">
                No operating expenses recorded in this period.
              </div>
            ) : (
              <div className="h-64">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={report.expenseCategoryBreakdown} layout="vertical">
                    <CartesianGrid strokeDasharray="3 3" opacity={0.2} />
                    <XAxis type="number" tick={{ fontSize: 11 }} />
                    <YAxis type="category" dataKey="label" width={120} tick={{ fontSize: 11 }} />
                    <Tooltip formatter={(v: number) => formatMoney(Number(v), currency)} />
                    <Bar dataKey="amountMmk" name="Expense" fill="#F59E0B" radius={[0, 4, 4, 0]} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            )}
          </div>
        </div>
      )}

      {/* Tab 2: P&L Statement */}
      {subTab === 'pnl' && (
        <div className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-5 max-w-3xl">
          <div className="flex items-center justify-between pb-3 border-b border-slate-200 dark:border-slate-800">
            <div>
              <h3 className="font-extrabold text-base">Profit &amp; Loss Statement (P&amp;L)</h3>
              <p className="text-xs text-slate-500">
                {business?.name} • {report.periodLabel} • Stock purchases tracked strictly separate from OpEx
              </p>
            </div>
            <span
              className={`inline-flex items-center gap-1 rounded-full px-3 py-1 text-xs font-bold ${
                s.isProfitable
                  ? 'bg-emerald-100 text-emerald-700 dark:bg-emerald-500/20 dark:text-emerald-300'
                  : 'bg-rose-100 text-rose-700 dark:bg-rose-500/20 dark:text-rose-300'
              }`}
            >
              {s.isProfitable ? <TrendingUp className="h-3.5 w-3.5" /> : <TrendingDown className="h-3.5 w-3.5" />}
              {s.isProfitable ? 'PROFITABLE' : 'NET LOSS'}
            </span>
          </div>

          <div className="divide-y divide-slate-100 dark:divide-slate-800 text-sm mt-2">
            {[
              { label: 'Gross Revenue', val: s.grossRevenueMmk, bold: false },
              { label: 'Less: Discounts', val: -s.discountsMmk, bold: false },
              { label: 'Less: Refunds', val: -s.refundsMmk, bold: false },
              { label: 'Net Sales', val: s.netSalesMmk, bold: true },
              { label: 'Less: Cost of Goods Sold (Frozen COGS)', val: -s.cogsMmk, bold: false },
              { label: `Gross Profit (${formatMargin(s.grossMarginPercent)})`, val: s.grossProfitMmk, bold: true },
              { label: 'Less: Operating Expenses (OpEx)', val: -s.operatingExpensesMmk, bold: false },
              {
                label: `${s.isProfitable ? 'Net Profit' : 'Net Loss'} (${formatMargin(s.netMarginPercent)})`,
                val: s.netProfitMmk,
                bold: true,
                highlight: true,
              },
            ].map((row) => (
              <div
                key={row.label}
                className={`flex justify-between py-2.5 ${row.bold ? 'font-bold' : ''} ${
                  row.highlight
                    ? s.isProfitable
                      ? 'text-emerald-600 dark:text-emerald-400 text-base'
                      : 'text-rose-600 dark:text-rose-400 text-base'
                    : ''
                }`}
              >
                <span>{row.label}</span>
                <span className="tabular-nums">{formatMoney(row.val, currency)}</span>
              </div>
            ))}
          </div>

          <div className="mt-4 pt-3 border-t border-slate-200 dark:border-slate-800 text-xs text-slate-500 space-y-1">
            <div>Stock Purchases (Asset Acquisition): {formatMoney(s.totalPurchasesMmk, currency)} (Payables: {formatMoney(s.outstandingSupplierPayablesMmk, currency)})</div>
            <div>On-Hand Inventory Valuation (Cost): {formatMoney(s.inventoryValuationMmk, currency)} | Retail Value: {formatMoney(s.inventoryRetailValueMmk, currency)}</div>
            <div>Excluded Pending MM QR: {s.excludedPendingMmQrCount} ({formatMoney(s.excludedPendingMmQrMmk, currency)})</div>
          </div>
        </div>
      )}

      {/* Tab 3: Sortable Product Performance Table */}
      {subTab === 'products' && (
        <div className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 overflow-x-auto">
          <table className="w-full text-left text-xs sm:text-sm">
            <thead className="bg-slate-50 dark:bg-slate-800/70 text-slate-500 border-b border-slate-200 dark:border-slate-800">
              <tr>
                <th className="p-3">Product</th>
                <th className="p-3">Category</th>
                <th className="p-3 cursor-pointer" onClick={() => toggleSort('netUnitsSold')}>
                  <span className="inline-flex items-center gap-1">Units <ArrowUpDown className="h-3 w-3" /></span>
                </th>
                <th className="p-3 cursor-pointer" onClick={() => toggleSort('netSalesMmk')}>
                  <span className="inline-flex items-center gap-1">Net Sales <ArrowUpDown className="h-3 w-3" /></span>
                </th>
                <th className="p-3">COGS</th>
                <th className="p-3 cursor-pointer" onClick={() => toggleSort('grossProfitMmk')}>
                  <span className="inline-flex items-center gap-1">Gross Profit <ArrowUpDown className="h-3 w-3" /></span>
                </th>
                <th className="p-3 cursor-pointer" onClick={() => toggleSort('marginPercent')}>
                  <span className="inline-flex items-center gap-1">Margin <ArrowUpDown className="h-3 w-3" /></span>
                </th>
                <th className="p-3 cursor-pointer" onClick={() => toggleSort('currentStock')}>
                  <span className="inline-flex items-center gap-1">Stock <ArrowUpDown className="h-3 w-3" /></span>
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 dark:divide-slate-800 tabular-nums">
              {sortedProducts.map((p) => (
                <tr key={p.productId} className="hover:bg-slate-50 dark:hover:bg-slate-800/40">
                  <td className="p-3 font-semibold">
                    <div>{p.productName}</div>
                    <div className="text-[11px] text-slate-500 font-normal">SKU {p.sku}</div>
                  </td>
                  <td className="p-3 text-slate-500">{p.category}</td>
                  <td className="p-3">{p.netUnitsSold}</td>
                  <td className="p-3 font-semibold">{formatMoney(p.netSalesMmk, currency)}</td>
                  <td className="p-3 text-slate-500">{formatMoney(p.cogsMmk, currency)}</td>
                  <td className={`p-3 font-bold ${p.grossProfitMmk >= 0 ? 'text-emerald-600' : 'text-rose-500'}`}>
                    {formatMoney(p.grossProfitMmk, currency)}
                  </td>
                  <td className="p-3">{formatMargin(p.marginPercent)}</td>
                  <td className="p-3">{p.currentStock}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {/* Tab 4: 7 Smart Product Rankings */}
      {subTab === 'rankings' && (
        <div className="grid md:grid-cols-2 xl:grid-cols-3 gap-4">
          {[
            { title: 'Best-Selling (Qty)', rows: report.bestSellingByQty, metric: (r: typeof report.productRows[0]) => `${r.netUnitsSold} units` },
            { title: 'Highest Revenue', rows: report.highestRevenueProducts, metric: (r: typeof report.productRows[0]) => formatMoney(r.netSalesMmk, currency) },
            { title: 'Most Profitable', rows: report.mostProfitableProducts, metric: (r: typeof report.productRows[0]) => formatMoney(r.grossProfitMmk, currency) },
            { title: 'Lowest Margin', rows: report.lowestMarginProducts, metric: (r: typeof report.productRows[0]) => formatMargin(r.marginPercent) },
            { title: 'Slow-Moving (In Stock)', rows: report.slowMovingProducts, metric: (r: typeof report.productRows[0]) => `${r.netUnitsSold} sold (${r.currentStock} left)` },
            { title: 'Low & Out of Stock', rows: [...report.outOfStockProducts, ...report.lowStockProducts].slice(0, 10), metric: (r: typeof report.productRows[0]) => `${r.currentStock} / min ${r.minStockAlert}` },
          ].map((panel) => (
            <div key={panel.title} className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4 space-y-2.5">
              <h3 className="font-bold text-sm">{panel.title}</h3>
              {panel.rows.length === 0 ? (
                <div className="text-xs text-slate-500 py-4">No items in this category.</div>
              ) : (
                panel.rows.slice(0, 5).map((r, idx) => (
                  <div key={r.productId} className="flex items-center justify-between text-xs py-1 border-b border-slate-100 dark:border-slate-800 last:border-0">
                    <span className="truncate pr-2 font-medium">{idx + 1}. {r.productName}</span>
                    <span className="font-bold tabular-nums shrink-0 text-blue-600 dark:text-blue-400">{panel.metric(r)}</span>
                  </div>
                ))
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  );
};
