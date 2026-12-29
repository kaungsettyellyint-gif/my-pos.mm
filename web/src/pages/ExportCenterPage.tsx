import React, { useState } from 'react';
import { FileSpreadsheet, FileText, Image as ImageIcon, Table } from 'lucide-react';
import type {
  AppLanguage,
  Business,
  BusinessAnalyticsReport,
  BusinessReportType,
} from '../types/pos';
import { REPORT_TYPE_META, tr } from '../lib/i18n';
import {
  exportChartPng,
  exportReportCsv,
  exportReportPdf,
  exportReportXlsx,
} from '../lib/reportExporter';

const ALL_REPORTS: BusinessReportType[] = [
  'COMPLETE_BUSINESS_SUMMARY',
  'PROFIT_AND_LOSS',
  'DAILY_SALES',
  'WEEKLY_SALES',
  'MONTHLY_SALES',
  'QUARTERLY_REPORT',
  'ANNUAL_REPORT',
  'PRODUCT_PERFORMANCE',
  'INVENTORY_VALUATION',
  'PURCHASE_AND_SUPPLIER',
  'OPERATING_EXPENSES',
  'PAYMENT_METHOD_SUMMARY',
];

interface ExportCenterPageProps {
  business: Business | null;
  report: BusinessAnalyticsReport;
  lang: AppLanguage;
}

export const ExportCenterPage: React.FC<ExportCenterPageProps> = ({
  business,
  report,
  lang,
}) => {
  const [lastMessage, setLastMessage] = useState<string | null>(null);

  const runExport = (format: 'pdf' | 'xlsx' | 'csv' | 'png', type: BusinessReportType) => {
    try {
      let filename = '';
      if (format === 'pdf') filename = exportReportPdf(business, type, report, lang);
      if (format === 'xlsx') filename = exportReportXlsx(business, type, report);
      if (format === 'csv') filename = exportReportCsv(business, type, report);
      if (format === 'png') filename = exportChartPng(business, type, report);
      setLastMessage(`Downloaded ${filename}`);
    } catch (err) {
      setLastMessage(`Export failed: ${(err as Error).message}`);
    }
  };

  return (
    <div className="space-y-5">
      <div className="rounded-2xl bg-[#0B1628] text-white p-5 border border-[#D4AF37]/30 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-extrabold">
            {tr(lang, 'Report Export Center (12 Executive Reports)', 'အစီရင်ခံစာ ထုတ်ယူရေးစင်တာ (၁၂ မျိုး)')}
          </h1>
          <p className="text-xs sm:text-sm text-slate-300 mt-1">
            Period: <strong>{report.periodLabel}</strong> • Export any report to printable PDF, multi-sheet Excel (.xlsx), UTF-8 BOM CSV, or 1280×720 Chart PNG.
          </p>
        </div>
        {lastMessage && (
          <div className="rounded-xl bg-emerald-500/20 border border-emerald-400/40 px-3.5 py-2 text-xs text-emerald-200 font-semibold">
            {lastMessage}
          </div>
        )}
      </div>

      <div className="grid sm:grid-cols-2 xl:grid-cols-3 gap-4">
        {ALL_REPORTS.map((type) => {
          const meta = REPORT_TYPE_META[type];
          return (
            <div
              key={type}
              className="rounded-2xl bg-white dark:bg-[#111E33] border border-slate-200 dark:border-slate-800 p-4 flex flex-col justify-between gap-4 shadow-sm"
            >
              <div>
                <h2 className="font-bold text-sm sm:text-base">{lang === 'my' ? meta.my : meta.en}</h2>
                <p className="text-xs text-slate-500 dark:text-slate-400 mt-1 leading-relaxed">{meta.descEn}</p>
              </div>
              <div className="grid grid-cols-4 gap-1.5">
                <button
                  onClick={() => runExport('pdf', type)}
                  className="inline-flex items-center justify-center gap-1 rounded-xl bg-rose-50 hover:bg-rose-100 dark:bg-rose-500/15 text-rose-700 dark:text-rose-300 py-2 text-xs font-bold cursor-pointer"
                >
                  <FileText className="h-3.5 w-3.5" />
                  PDF
                </button>
                <button
                  onClick={() => runExport('xlsx', type)}
                  className="inline-flex items-center justify-center gap-1 rounded-xl bg-emerald-50 hover:bg-emerald-100 dark:bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 py-2 text-xs font-bold cursor-pointer"
                >
                  <FileSpreadsheet className="h-3.5 w-3.5" />
                  XLSX
                </button>
                <button
                  onClick={() => runExport('csv', type)}
                  className="inline-flex items-center justify-center gap-1 rounded-xl bg-blue-50 hover:bg-blue-100 dark:bg-blue-500/15 text-blue-700 dark:text-blue-300 py-2 text-xs font-bold cursor-pointer"
                >
                  <Table className="h-3.5 w-3.5" />
                  CSV
                </button>
                <button
                  onClick={() => runExport('png', type)}
                  className="inline-flex items-center justify-center gap-1 rounded-xl bg-amber-50 hover:bg-amber-100 dark:bg-amber-500/15 text-amber-800 dark:text-amber-300 py-2 text-xs font-bold cursor-pointer"
                >
                  <ImageIcon className="h-3.5 w-3.5" />
                  PNG
                </button>
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
};
