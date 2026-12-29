import jsPDF from 'jspdf';
import autoTable from 'jspdf-autotable';
import * as XLSX from 'xlsx';
import type {
  AppLanguage,
  Business,
  BusinessAnalyticsReport,
  BusinessReportType,
} from '../types/pos';
import { formatDateTime, formatMargin, formatMoney, REPORT_TYPE_META } from './i18n';

export interface WorksheetMatrix {
  name: string;
  rows: (string | number)[][];
}

function fileTimestamp(nowMs: number): string {
  const d = new Date(nowMs);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}${pad(d.getMonth() + 1)}${pad(d.getDate())}_${pad(d.getHours())}${pad(d.getMinutes())}`;
}

export function buildReportWorksheets(
  business: Business | null,
  reportType: BusinessReportType,
  report: BusinessAnalyticsReport,
  nowMs = Date.now()
): WorksheetMatrix[] {
  const bizName = business?.name || 'My POS';
  const currency = business?.currency || 'MMK';
  const meta = REPORT_TYPE_META[reportType];
  const s = report.summary;

  const header: (string | number)[][] = [
    ['Business', bizName, 'Report', meta.en],
    ['Period', report.periodLabel, 'Generated', formatDateTime(nowMs)],
    ['Currency', currency, 'Transactions', s.completedTransactionCount],
    [],
  ];

  const pnlSheet: WorksheetMatrix = {
    name: 'Profit_and_Loss',
    rows: [
      ...header,
      ['Financial Line Item', `Amount (${currency})`, 'Margin / Notes'],
      ['Gross Revenue', s.grossRevenueMmk, `${s.completedTransactionCount} completed sales`],
      ['Less: Discounts', -s.discountsMmk, 'Promotional & checkout discounts'],
      ['Less: Refunds', -s.refundsMmk, `${s.refundedTransactionCount} refunded orders`],
      ['Net Sales', s.netSalesMmk, 'Gross - Discounts - Refunds'],
      ['Less: Cost of Goods Sold (COGS)', -s.cogsMmk, 'Frozen point-of-sale unit cost'],
      ['Gross Profit', s.grossProfitMmk, formatMargin(s.grossMarginPercent)],
      ['Less: Operating Expenses (OpEx)', -s.operatingExpensesMmk, 'Separate from stock purchases'],
      [s.isProfitable ? 'Net Profit' : 'Net Loss', s.netProfitMmk, formatMargin(s.netMarginPercent)],
      [],
      ['Inventory & Working Capital', '', ''],
      ['Stock Purchases (Period)', s.totalPurchasesMmk, `Paid: ${s.totalPurchasesPaidMmk}`],
      ['Supplier Payables Outstanding', s.outstandingSupplierPayablesMmk, 'Unpaid supplier invoices'],
      ['Inventory Valuation (Cost)', s.inventoryValuationMmk, `Retail value: ${s.inventoryRetailValueMmk}`],
      ['Excluded Pending MM QR', s.excludedPendingMmQrMmk, `${s.excludedPendingMmQrCount} unconfirmed`],
      ['Damaged / Shrinkage Cost', s.damagedInventoryCostMmk, 'Audit movement total'],
    ],
  };

  const productSheet: WorksheetMatrix = {
    name: 'Product_Performance',
    rows: [
      ...header,
      [
        'SKU',
        'Product Name',
        'Category',
        'Units Sold',
        'Refunded',
        'Net Units',
        `Net Sales (${currency})`,
        `COGS (${currency})`,
        `Gross Profit (${currency})`,
        'Margin %',
        'Stock On Hand',
        `Stock Value (${currency})`,
      ],
      ...report.productRows.map((p) => [
        p.sku,
        p.productName,
        p.category,
        p.unitsSold,
        p.unitsRefunded,
        p.netUnitsSold,
        p.netSalesMmk,
        p.cogsMmk,
        p.grossProfitMmk,
        Number(p.marginPercent.toFixed(1)),
        p.currentStock,
        p.stockValueMmk,
      ]),
    ],
  };

  const salesSheet: WorksheetMatrix = {
    name: 'Sales_Transactions',
    rows: [
      ...header,
      [
        'Receipt #',
        'Date / Time',
        'Branch',
        'Cashier',
        'Payment Method',
        'Status',
        `Subtotal (${currency})`,
        `Discount (${currency})`,
        `Refunded (${currency})`,
        `Net Total (${currency})`,
        `COGS (${currency})`,
      ],
      ...report.filteredSales.map((sale) => [
        sale.receiptNumber,
        formatDateTime(sale.createdAtMs),
        sale.branchName || 'Main',
        sale.cashierName,
        sale.paymentMethod,
        sale.status,
        sale.subtotalMmk,
        sale.discountMmk,
        sale.refundedAmountMmk,
        Math.max(0, sale.totalMmk - sale.refundedAmountMmk),
        sale.totalCogsMmk,
      ]),
    ],
  };

  const purchasesSheet: WorksheetMatrix = {
    name: 'Purchases_Suppliers',
    rows: [
      ...header,
      [
        'Date / Time',
        'Invoice #',
        'Supplier',
        'Status',
        `Total Cost (${currency})`,
        `Paid (${currency})`,
        `Outstanding (${currency})`,
        'Recorded By',
      ],
      ...report.filteredPurchases.map((p) => [
        formatDateTime(p.createdAtMs),
        p.invoiceNumber || '—',
        p.supplierName,
        p.paymentStatus,
        p.totalCostMmk,
        p.paidAmountMmk,
        p.outstandingAmountMmk,
        p.recordedByName,
      ]),
    ],
  };

  const expensesSheet: WorksheetMatrix = {
    name: 'Operating_Expenses',
    rows: [
      ...header,
      ['Date', 'Category', 'Title', 'Payment Method', `Amount (${currency})`, 'Note', 'Recorded By'],
      ...report.filteredExpenses.map((e) => [
        formatDateTime(e.incurredAtMs),
        e.category,
        e.title,
        e.paymentMethod,
        e.amountMmk,
        e.note || '',
        e.recordedByName,
      ]),
    ],
  };

  const paymentsSheet: WorksheetMatrix = {
    name: 'Payment_Methods',
    rows: [
      ...header,
      ['Payment Method', 'Transactions', `Net Amount (${currency})`, 'Share %'],
      ...report.paymentBreakdown.map((b) => [
        b.label,
        b.count,
        b.amountMmk,
        Number(b.sharePercent.toFixed(1)),
      ]),
    ],
  };

  switch (reportType) {
    case 'PROFIT_AND_LOSS':
      return [pnlSheet];
    case 'PRODUCT_PERFORMANCE':
    case 'INVENTORY_VALUATION':
      return [pnlSheet, productSheet];
    case 'PURCHASE_AND_SUPPLIER':
      return [pnlSheet, purchasesSheet];
    case 'OPERATING_EXPENSES':
      return [pnlSheet, expensesSheet];
    case 'PAYMENT_METHOD_SUMMARY':
      return [pnlSheet, paymentsSheet];
    case 'COMPLETE_BUSINESS_SUMMARY':
      return [pnlSheet, productSheet, salesSheet, purchasesSheet, expensesSheet, paymentsSheet];
    default:
      return [pnlSheet, salesSheet, productSheet];
  }
}

function escapeCsvCell(value: string | number): string {
  const s = String(value ?? '');
  if (/[",\r\n]/.test(s)) return `"${s.replace(/"/g, '""')}"`;
  return s;
}

export function generateCsvString(
  business: Business | null,
  reportType: BusinessReportType,
  report: BusinessAnalyticsReport,
  nowMs = Date.now()
): string {
  const sheets = buildReportWorksheets(business, reportType, report, nowMs);
  const lines: string[] = [];
  sheets.forEach((sheet, idx) => {
    if (idx > 0) lines.push('');
    if (sheets.length > 1) lines.push(escapeCsvCell(`=== ${sheet.name} ===`));
    for (const row of sheet.rows) {
      lines.push(row.map(escapeCsvCell).join(','));
    }
  });
  return '\uFEFF' + lines.join('\r\n');
}

export function generateXlsxBuffer(
  business: Business | null,
  reportType: BusinessReportType,
  report: BusinessAnalyticsReport,
  nowMs = Date.now()
): Uint8Array {
  const sheets = buildReportWorksheets(business, reportType, report, nowMs);
  const wb = XLSX.utils.book_new();
  for (const sheet of sheets) {
    const ws = XLSX.utils.aoa_to_sheet(sheet.rows);
    ws['!cols'] = [{ wch: 24 }, { wch: 22 }, { wch: 18 }, { wch: 14 }, { wch: 14 }, { wch: 16 }];
    XLSX.utils.book_append_sheet(wb, ws, sheet.name.slice(0, 31));
  }
  const out = XLSX.write(wb, { type: 'array', bookType: 'xlsx' }) as ArrayBuffer;
  return new Uint8Array(out);
}

function triggerDownload(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export function exportReportCsv(
  business: Business | null,
  reportType: BusinessReportType,
  report: BusinessAnalyticsReport
): string {
  const nowMs = Date.now();
  const csv = generateCsvString(business, reportType, report, nowMs);
  const filename = `MyPOS_${REPORT_TYPE_META[reportType].slug}_${fileTimestamp(nowMs)}.csv`;
  triggerDownload(new Blob([csv], { type: 'text/csv;charset=utf-8;' }), filename);
  return filename;
}

export function exportReportXlsx(
  business: Business | null,
  reportType: BusinessReportType,
  report: BusinessAnalyticsReport
): string {
  const nowMs = Date.now();
  const bytes = generateXlsxBuffer(business, reportType, report, nowMs);
  const filename = `MyPOS_${REPORT_TYPE_META[reportType].slug}_${fileTimestamp(nowMs)}.xlsx`;
  const copy = new Uint8Array(bytes.byteLength);
  copy.set(bytes);
  triggerDownload(
    new Blob([copy], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }),
    filename
  );
  return filename;
}

export function exportReportPdf(
  business: Business | null,
  reportType: BusinessReportType,
  report: BusinessAnalyticsReport,
  _lang: AppLanguage = 'en'
): string {
  const nowMs = Date.now();
  const currency = business?.currency || 'MMK';
  const bizName = business?.name || 'My POS';
  const meta = REPORT_TYPE_META[reportType];
  const s = report.summary;

  const doc = new jsPDF({ orientation: 'portrait', unit: 'pt', format: 'a4' });

  // Executive Navy Banner
  doc.setFillColor(11, 22, 40);
  doc.rect(0, 0, 595, 86, 'F');
  doc.setFillColor(212, 175, 55);
  doc.rect(0, 86, 595, 4, 'F');

  doc.setTextColor(255, 255, 255);
  doc.setFontSize(18);
  doc.text(`My POS — ${meta.en}`, 36, 38);
  doc.setFontSize(10);
  doc.setTextColor(203, 213, 225);
  doc.text(
    `${bizName}  |  Period: ${report.periodLabel}  |  Generated: ${formatDateTime(nowMs)}`,
    36,
    60
  );

  // KPI Summary Table
  autoTable(doc, {
    startY: 108,
    head: [['Executive Metric', `Amount (${currency})`, 'Margin / Audit Note']],
    body: [
      ['Gross Revenue', formatMoney(s.grossRevenueMmk, currency), `${s.completedTransactionCount} completed sales`],
      ['Discounts & Refunds', formatMoney(-(s.discountsMmk + s.refundsMmk), currency), `${s.refundedTransactionCount} refunds`],
      ['Net Sales', formatMoney(s.netSalesMmk, currency), `AOV: ${formatMoney(s.averageOrderValueMmk, currency)}`],
      ['Cost of Goods Sold (COGS)', formatMoney(s.cogsMmk, currency), 'Frozen cost at sale time'],
      ['Gross Profit', formatMoney(s.grossProfitMmk, currency), `Gross Margin: ${formatMargin(s.grossMarginPercent)}`],
      ['Operating Expenses (OpEx)', formatMoney(s.operatingExpensesMmk, currency), 'Strictly separated from stock purchases'],
      [s.isProfitable ? 'NET PROFIT' : 'NET LOSS', formatMoney(s.netProfitMmk, currency), `Net Margin: ${formatMargin(s.netMarginPercent)}`],
      ['Stock Purchases (Period)', formatMoney(s.totalPurchasesMmk, currency), `Payables: ${formatMoney(s.outstandingSupplierPayablesMmk, currency)}`],
      ['Inventory Valuation (Cost)', formatMoney(s.inventoryValuationMmk, currency), `Retail: ${formatMoney(s.inventoryRetailValueMmk, currency)}`],
    ],
    theme: 'grid',
    headStyles: { fillColor: [19, 34, 56], textColor: [255, 255, 255] },
    styles: { fontSize: 9, cellPadding: 5 },
  });

  // Secondary Detail Table (Products / Sales / Purchases / Expenses)
  const sheets = buildReportWorksheets(business, reportType, report, nowMs);
  const detailSheet = sheets[1];
  if (detailSheet && detailSheet.rows.length > 5) {
    const tableHead = [detailSheet.rows[4].map(String)];
    const tableBody = detailSheet.rows.slice(5, 40).map((r) => r.map(String));
    const finalY = (doc as unknown as { lastAutoTable?: { finalY?: number } }).lastAutoTable?.finalY ?? 360;
    autoTable(doc, {
      startY: finalY + 18,
      head: tableHead,
      body: tableBody,
      theme: 'striped',
      headStyles: { fillColor: [37, 99, 235], textColor: [255, 255, 255] },
      styles: { fontSize: 8, cellPadding: 4 },
    });
  }

  const filename = `MyPOS_${meta.slug}_${fileTimestamp(nowMs)}.pdf`;
  doc.save(filename);
  return filename;
}

export function exportChartPng(
  business: Business | null,
  reportType: BusinessReportType,
  report: BusinessAnalyticsReport
): string {
  const nowMs = Date.now();
  const canvas = document.createElement('canvas');
  canvas.width = 1280;
  canvas.height = 720;
  const ctx = canvas.getContext('2d');
  if (!ctx) throw new Error('Canvas 2D context unavailable');

  const currency = business?.currency || 'MMK';
  const bizName = business?.name || 'My POS';
  const meta = REPORT_TYPE_META[reportType];
  const s = report.summary;

  // Deep Navy background
  ctx.fillStyle = '#0B1628';
  ctx.fillRect(0, 0, canvas.width, canvas.height);

  // Header & Gold rule
  ctx.fillStyle = '#FFFFFF';
  ctx.font = 'bold 28px system-ui, sans-serif';
  ctx.fillText(`My POS — ${meta.en}`, 48, 58);
  ctx.fillStyle = '#94A3B8';
  ctx.font = '16px system-ui, sans-serif';
  ctx.fillText(`${bizName}  •  ${report.periodLabel}  •  ${formatDateTime(nowMs)}`, 48, 86);
  ctx.fillStyle = '#D4AF37';
  ctx.fillRect(48, 102, canvas.width - 96, 3);

  // KPI strip
  const kpis = [
    { label: 'Net Sales', value: formatMoney(s.netSalesMmk, currency), color: '#38BDF8' },
    { label: 'Gross Profit', value: formatMoney(s.grossProfitMmk, currency), color: '#34D399' },
    { label: 'Operating Expenses', value: formatMoney(s.operatingExpensesMmk, currency), color: '#F59E0B' },
    {
      label: s.isProfitable ? 'Net Profit' : 'Net Loss',
      value: formatMoney(s.netProfitMmk, currency),
      color: s.isProfitable ? '#22C55E' : '#F43F5E',
    },
  ];
  kpis.forEach((k, i) => {
    const x = 48 + i * 300;
    ctx.fillStyle = '#132238';
    ctx.fillRect(x, 126, 280, 90);
    ctx.fillStyle = '#94A3B8';
    ctx.font = '14px system-ui, sans-serif';
    ctx.fillText(k.label, x + 18, 156);
    ctx.fillStyle = k.color;
    ctx.font = 'bold 22px system-ui, sans-serif';
    ctx.fillText(k.value, x + 18, 194);
  });

  // Bar chart area
  const chartX = 72;
  const chartY = 250;
  const chartW = canvas.width - 144;
  const chartH = 380;
  ctx.fillStyle = '#0F1E36';
  ctx.fillRect(chartX, chartY, chartW, chartH);

  const buckets = report.trends.slice(-14);
  const maxVal = Math.max(
    1,
    ...buckets.flatMap((b) => [b.netSalesMmk, Math.abs(b.netProfitMmk), b.purchasesMmk])
  );

  if (buckets.length === 0) {
    ctx.fillStyle = '#94A3B8';
    ctx.font = '18px system-ui, sans-serif';
    ctx.fillText('No trend buckets available for selected period', chartX + 40, chartY + 190);
  } else {
    const groupW = chartW / buckets.length;
    buckets.forEach((b, i) => {
      const baseX = chartX + i * groupW + 10;
      const barW = Math.max(8, (groupW - 26) / 2);
      const salesH = (Math.max(0, b.netSalesMmk) / maxVal) * (chartH - 70);
      const profitH = (Math.max(0, b.netProfitMmk) / maxVal) * (chartH - 70);

      ctx.fillStyle = '#38BDF8';
      ctx.fillRect(baseX, chartY + chartH - 36 - salesH, barW, salesH);

      ctx.fillStyle = b.netProfitMmk >= 0 ? '#22C55E' : '#F43F5E';
      ctx.fillRect(baseX + barW + 4, chartY + chartH - 36 - profitH, barW, profitH);

      ctx.fillStyle = '#CBD5E1';
      ctx.font = '12px system-ui, sans-serif';
      ctx.fillText(b.label.slice(0, 7), baseX, chartY + chartH - 12);
    });
  }

  // Legend
  ctx.fillStyle = '#38BDF8';
  ctx.fillRect(72, 656, 16, 16);
  ctx.fillStyle = '#E2E8F0';
  ctx.font = '14px system-ui, sans-serif';
  ctx.fillText('Net Sales', 96, 669);

  ctx.fillStyle = '#22C55E';
  ctx.fillRect(210, 656, 16, 16);
  ctx.fillStyle = '#E2E8F0';
  ctx.fillText('Net Profit', 234, 669);

  const filename = `MyPOS_${meta.slug}_chart_${fileTimestamp(nowMs)}.png`;
  canvas.toBlob((blob) => {
    if (blob) triggerDownload(blob, filename);
  }, 'image/png');
  return filename;
}
