import React, { useEffect } from 'react';
import {
  BarChart3,
  Building2,
  Cloud,
  CloudOff,
  Download,
  FileSpreadsheet,
  Globe,
  LayoutDashboard,
  LogOut,
  Moon,
  Package,
  Receipt,
  Settings,
  ShoppingCart,
  Sun,
  Truck,
  Users,
  Wallet,
} from 'lucide-react';
import type { AppLanguage, Branch, Business } from '../types/pos';
import { tr } from '../lib/i18n';

export type WebRoute =
  | 'dashboard'
  | 'pos'
  | 'analytics'
  | 'exports'
  | 'products'
  | 'purchases'
  | 'expenses'
  | 'sales'
  | 'customers'
  | 'settings';

interface NavItem {
  id: WebRoute;
  labelEn: string;
  labelMy: string;
  icon: React.ComponentType<{ className?: string }>;
  shortcut: string;
}

export const NAV_ITEMS: NavItem[] = [
  { id: 'dashboard', labelEn: 'Dashboard', labelMy: 'ဒက်ရှ်ဘုတ်', icon: LayoutDashboard, shortcut: 'Alt+1' },
  { id: 'pos', labelEn: 'POS Terminal', labelMy: 'အရောင်းကောင်တာ', icon: ShoppingCart, shortcut: 'Alt+2' },
  { id: 'analytics', labelEn: 'Analytics & P&L', labelMy: 'အရှုံးအမြတ်', icon: BarChart3, shortcut: 'Alt+3' },
  { id: 'exports', labelEn: 'Export Center', labelMy: 'အစီရင်ခံစာ', icon: FileSpreadsheet, shortcut: 'Alt+4' },
  { id: 'products', labelEn: 'Products', labelMy: 'ကုန်ပစ္စည်း', icon: Package, shortcut: 'Alt+5' },
  { id: 'purchases', labelEn: 'Purchases', labelMy: 'ကုန်ဝယ်ယူမှု', icon: Truck, shortcut: 'Alt+6' },
  { id: 'expenses', labelEn: 'Expenses', labelMy: 'အသုံးစရိတ်', icon: Wallet, shortcut: 'Alt+7' },
  { id: 'sales', labelEn: 'Sales History', labelMy: 'အရောင်းမှတ်တမ်း', icon: Receipt, shortcut: 'Alt+8' },
  { id: 'customers', labelEn: 'Customers', labelMy: 'ဖောက်သည်', icon: Users, shortcut: 'Alt+9' },
  { id: 'settings', labelEn: 'Settings', labelMy: 'ဆက်တင်', icon: Settings, shortcut: 'Alt+0' },
];

interface AppShellProps {
  route: WebRoute;
  onNavigate: (r: WebRoute) => void;
  businesses: Business[];
  activeBusiness: Business | null;
  onSelectBusiness: (id: string) => void;
  branches: Branch[];
  activeBranchId: string | null;
  onSelectBranch: (id: string | null) => void;
  lang: AppLanguage;
  onToggleLang: () => void;
  dark: boolean;
  onToggleDark: () => void;
  isOnline: boolean;
  queuedCount: number;
  pendingMmQrCount: number;
  isDemoMode: boolean;
  canInstallPwa: boolean;
  onInstallPwa: () => void;
  userEmail: string;
  onSignOut: () => void;
  children: React.ReactNode;
}

export const AppShell: React.FC<AppShellProps> = ({
  route,
  onNavigate,
  businesses,
  activeBusiness,
  onSelectBusiness,
  branches,
  activeBranchId,
  onSelectBranch,
  lang,
  onToggleLang,
  dark,
  onToggleDark,
  isOnline,
  queuedCount,
  pendingMmQrCount,
  isDemoMode,
  canInstallPwa,
  onInstallPwa,
  userEmail,
  onSignOut,
  children,
}) => {
  useEffect(() => {
    const handler = (e: KeyboardEvent) => {
      if (!e.altKey) return;
      const idxMap: Record<string, WebRoute> = {
        '1': 'dashboard',
        '2': 'pos',
        '3': 'analytics',
        '4': 'exports',
        '5': 'products',
        '6': 'purchases',
        '7': 'expenses',
        '8': 'sales',
        '9': 'customers',
        '0': 'settings',
      };
      const target = idxMap[e.key];
      if (target) {
        e.preventDefault();
        onNavigate(target);
      }
    };
    window.addEventListener('keydown', handler);
    return () => window.removeEventListener('keydown', handler);
  }, [onNavigate]);

  const mobileNavIds: WebRoute[] = ['dashboard', 'pos', 'analytics', 'products', 'settings'];

  return (
    <div className="flex h-dvh w-full overflow-hidden bg-slate-50 text-slate-900 dark:bg-[#08101E] dark:text-slate-100">
      {/* Tablet Rail (md..xl) & Desktop Sidebar (xl+) */}
      <aside className="no-print hidden md:flex md:w-20 xl:w-64 flex-col border-r border-slate-200 dark:border-slate-800 bg-[#0B1628] text-slate-100 shrink-0">
        <div className="flex items-center gap-3 px-4 py-4 border-b border-slate-800/80">
          <img
            src="/icons/icon-192.png"
            alt="My POS"
            className="h-10 w-10 rounded-xl ring-1 ring-[#D4AF37]/50 shrink-0"
          />
          <div className="hidden xl:block min-w-0">
            <div className="font-bold tracking-tight text-white truncate">My POS</div>
            <div className="text-[11px] text-[#D4AF37] font-medium truncate">
              {isDemoMode ? 'Local Preview Mode' : 'Cloud Synced Ecosystem'}
            </div>
          </div>
        </div>

        <nav className="flex-1 overflow-y-auto px-2 py-3 space-y-1">
          {NAV_ITEMS.map((item) => {
            const Icon = item.icon;
            const active = route === item.id;
            return (
              <button
                key={item.id}
                onClick={() => onNavigate(item.id)}
                title={`${tr(lang, item.labelEn, item.labelMy)} (${item.shortcut})`}
                className={`w-full flex items-center gap-3 px-3 py-2.5 rounded-xl text-sm font-medium transition-colors ${
                  active
                    ? 'bg-blue-600 text-white shadow-sm shadow-blue-900/40'
                    : 'text-slate-300 hover:bg-white/10 hover:text-white'
                }`}
              >
                <Icon className="h-5 w-5 shrink-0" />
                <span className="hidden xl:inline truncate flex-1 text-left">
                  {tr(lang, item.labelEn, item.labelMy)}
                </span>
                {item.id === 'pos' && pendingMmQrCount > 0 && (
                  <span className="hidden xl:inline-flex items-center justify-center rounded-full bg-amber-500 text-[#0B1628] text-[11px] font-bold px-2 py-0.5">
                    {pendingMmQrCount}
                  </span>
                )}
              </button>
            );
          })}
        </nav>

        <div className="p-3 border-t border-slate-800/80 space-y-2">
          <div className="hidden xl:block text-xs text-slate-400 truncate px-2">{userEmail}</div>
          <button
            onClick={onSignOut}
            className="w-full flex items-center justify-center xl:justify-start gap-2.5 px-3 py-2 rounded-xl text-xs font-medium text-rose-300 hover:bg-rose-500/15 transition-colors"
          >
            <LogOut className="h-4 w-4 shrink-0" />
            <span className="hidden xl:inline">{tr(lang, 'Sign Out', 'ထွက်ရန်')}</span>
          </button>
        </div>
      </aside>

      {/* Main Column */}
      <div className="flex-1 flex flex-col min-w-0 h-full overflow-hidden">
        {/* Top Context Bar */}
        <header className="no-print safe-top shrink-0 border-b border-slate-200 dark:border-slate-800 bg-white/95 dark:bg-[#0E1A2F]/95 backdrop-blur px-3 sm:px-5 py-2.5 flex flex-wrap items-center gap-2 justify-between">
          <div className="flex items-center gap-2 min-w-0">
            <img
              src="/icons/icon-192.png"
              alt="My POS"
              className="h-8 w-8 rounded-lg md:hidden shrink-0"
            />
            {businesses.length > 0 && (
              <div className="flex items-center gap-1.5 bg-slate-100 dark:bg-slate-800/80 rounded-xl px-2.5 py-1.5">
                <Building2 className="h-4 w-4 text-blue-600 dark:text-blue-400 shrink-0" />
                <select
                  aria-label="Select business"
                  value={activeBusiness?.id ?? ''}
                  onChange={(e) => onSelectBusiness(e.target.value)}
                  className="bg-transparent text-xs sm:text-sm font-semibold focus:outline-none max-w-[140px] sm:max-w-[220px] truncate"
                >
                  {businesses.map((b) => (
                    <option key={b.id} value={b.id} className="text-slate-900">
                      {b.name}
                    </option>
                  ))}
                </select>
              </div>
            )}

            {branches.length > 1 && (
              <select
                aria-label="Select branch"
                value={activeBranchId ?? ''}
                onChange={(e) => onSelectBranch(e.target.value || null)}
                className="hidden sm:block bg-slate-100 dark:bg-slate-800/80 rounded-xl px-2.5 py-1.5 text-xs font-medium focus:outline-none"
              >
                <option value="" className="text-slate-900">
                  {tr(lang, 'All Branches', 'ဆိုင်ခွဲအားလုံး')}
                </option>
                {branches.map((br) => (
                  <option key={br.id} value={br.id} className="text-slate-900">
                    {br.name}
                  </option>
                ))}
              </select>
            )}
          </div>

          <div className="flex items-center gap-1.5 sm:gap-2">
            <span
              className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 text-xs font-semibold ${
                isOnline
                  ? 'bg-emerald-50 text-emerald-700 dark:bg-emerald-500/15 dark:text-emerald-300'
                  : 'bg-amber-100 text-amber-800 dark:bg-amber-500/20 dark:text-amber-300'
              }`}
            >
              {isOnline ? <Cloud className="h-3.5 w-3.5" /> : <CloudOff className="h-3.5 w-3.5" />}
              <span className="hidden sm:inline">
                {isOnline
                  ? queuedCount > 0
                    ? `Syncing (${queuedCount})`
                    : tr(lang, 'Synced', 'ချိတ်ဆက်ပြီး')
                  : `Offline (${queuedCount})`}
              </span>
            </span>

            {canInstallPwa && (
              <button
                onClick={onInstallPwa}
                className="inline-flex items-center gap-1.5 rounded-xl bg-blue-600 hover:bg-blue-700 text-white px-3 py-1.5 text-xs font-semibold transition-colors"
              >
                <Download className="h-3.5 w-3.5" />
                <span className="hidden sm:inline">Install App</span>
              </button>
            )}

            <button
              onClick={onToggleLang}
              aria-label="Toggle language"
              className="inline-flex items-center gap-1 rounded-xl border border-slate-200 dark:border-slate-700 px-2.5 py-1.5 text-xs font-semibold hover:bg-slate-100 dark:hover:bg-slate-800"
            >
              <Globe className="h-3.5 w-3.5" />
              {lang === 'my' ? 'မြန်မာ' : 'EN'}
            </button>

            <button
              onClick={onToggleDark}
              aria-label="Toggle dark theme"
              className="p-2 rounded-xl border border-slate-200 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800"
            >
              {dark ? <Sun className="h-4 w-4 text-amber-400" /> : <Moon className="h-4 w-4 text-slate-600" />}
            </button>
          </div>
        </header>

        {/* Scrollable Content */}
        <main className="flex-1 overflow-y-auto p-3 sm:p-5 lg:p-6">
          <div className="mx-auto max-w-[1600px] pb-20 md:pb-6">{children}</div>
        </main>

        {/* Mobile Bottom Nav (<768px) */}
        <nav className="no-print md:hidden safe-bottom shrink-0 border-t border-slate-200 dark:border-slate-800 bg-white dark:bg-[#0E1A2F] px-2 pt-1.5 flex items-center justify-around">
          {mobileNavIds.map((id) => {
            const item = NAV_ITEMS.find((n) => n.id === id)!;
            const Icon = item.icon;
            const active = route === id;
            return (
              <button
                key={id}
                onClick={() => onNavigate(id)}
                className={`flex flex-col items-center gap-0.5 px-3 py-1.5 rounded-xl min-w-[56px] ${
                  active ? 'text-blue-600 dark:text-blue-400' : 'text-slate-500 dark:text-slate-400'
                }`}
              >
                <Icon className="h-5 w-5" />
                <span className="text-[10px] font-semibold">
                  {tr(lang, item.labelEn.split(' ')[0], item.labelMy)}
                </span>
              </button>
            );
          })}
        </nav>
      </div>
    </div>
  );
};
