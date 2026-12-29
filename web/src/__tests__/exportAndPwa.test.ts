import { describe, expect, it } from 'vitest';
import fs from 'node:fs';
import path from 'node:path';
import * as XLSX from 'xlsx';
import { computeBusinessAnalytics } from '../lib/analyticsEngine';
import { generateCsvString, generateXlsxBuffer } from '../lib/reportExporter';
import { createInitialDemoWorkspace } from '../services/demoWorkspace';

const WEB_ROOT = path.resolve(__dirname, '../..');

describe('Report Exports & PWA / Cloudflare Pages Deliverables', () => {
  it('generates valid UTF-8 BOM CSV and multi-sheet XLSX workbook for Complete Business Summary', () => {
    const demo = createInitialDemoWorkspace();
    const report = computeBusinessAnalytics({
      products: demo.products,
      sales: demo.sales,
      purchases: demo.purchases,
      expenses: demo.expenses,
      paymentTransactions: demo.paymentTransactions,
      branches: demo.branches,
      filter: { datePreset: 'LAST_30_DAYS' },
    });

    const csv = generateCsvString(demo.business, 'COMPLETE_BUSINESS_SUMMARY', report);
    expect(csv.charCodeAt(0)).toBe(0xfeff); // UTF-8 BOM for Burmese Unicode in Excel
    expect(csv).toContain(demo.business.name);
    expect(csv).toContain('Profit_and_Loss');
    expect(csv).toContain('Product_Performance');

    const xlsxBytes = generateXlsxBuffer(demo.business, 'COMPLETE_BUSINESS_SUMMARY', report);
    expect(xlsxBytes.byteLength).toBeGreaterThan(500);
    // ZIP magic bytes "PK"
    expect(xlsxBytes[0]).toBe(0x50);
    expect(xlsxBytes[1]).toBe(0x4b);

    const wb = XLSX.read(xlsxBytes, { type: 'array' });
    expect(wb.SheetNames).toContain('Profit_and_Loss');
    expect(wb.SheetNames).toContain('Product_Performance');
    expect(wb.SheetNames).toContain('Purchases_Suppliers');
    expect(wb.SheetNames).toContain('Operating_Expenses');
  });

  it('contains valid installable PWA manifest, service worker, icons, and Cloudflare Pages config', () => {
    const manifestPath = path.join(WEB_ROOT, 'public/manifest.webmanifest');
    const manifest = JSON.parse(fs.readFileSync(manifestPath, 'utf8'));
    expect(manifest.name).toBe('My POS');
    expect(manifest.display).toBe('standalone');
    expect(manifest.icons.length).toBeGreaterThanOrEqual(2);

    expect(fs.existsSync(path.join(WEB_ROOT, 'public/icons/icon-192.png'))).toBe(true);
    expect(fs.existsSync(path.join(WEB_ROOT, 'public/icons/icon-512.png'))).toBe(true);
    expect(fs.existsSync(path.join(WEB_ROOT, 'public/icons/apple-touch-icon.png'))).toBe(true);
    expect(fs.existsSync(path.join(WEB_ROOT, 'public/sw.js'))).toBe(true);
    expect(fs.existsSync(path.join(WEB_ROOT, 'public/offline.html'))).toBe(true);

    const headers = fs.readFileSync(path.join(WEB_ROOT, 'public/_headers'), 'utf8');
    expect(headers).toContain('Content-Security-Policy');
    expect(headers).toContain('Service-Worker-Allowed');

    const redirects = fs.readFileSync(path.join(WEB_ROOT, 'public/_redirects'), 'utf8');
    expect(redirects).toContain('/* /index.html 200');

    const wrangler = fs.readFileSync(path.join(WEB_ROOT, 'wrangler.toml'), 'utf8');
    expect(wrangler).toContain('name = "my-pos"');
    expect(wrangler).toContain('pages_build_output_dir = "dist"');

    const envExample = fs.readFileSync(path.join(WEB_ROOT, '.env.example'), 'utf8');
    expect(envExample).toContain(
      'ai-studio-android-mypos-c516a5cc-dfd5-410e-a932-004b1265fbd1'
    );
  });
});
