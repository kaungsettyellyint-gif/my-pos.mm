import React from 'react';
import {
  BarChart3,
  CheckCircle2,
  FileSpreadsheet,
  Laptop,
  ShieldCheck,
  Smartphone,
  Sparkles,
  WifiOff,
} from 'lucide-react';
import type { AppLanguage } from '../types/pos';
import { tr } from '../lib/i18n';
import { isFirebaseConfigured } from '../firebase';

interface LandingPageProps {
  lang: AppLanguage;
  onToggleLang: () => void;
  onGoogleSignIn: () => void;
  onOpenDemo: () => void;
  signingIn: boolean;
  authError: string | null;
}

export const LandingPage: React.FC<LandingPageProps> = ({
  lang,
  onToggleLang,
  onGoogleSignIn,
  onOpenDemo,
  signingIn,
  authError,
}) => {
  return (
    <div className="min-h-dvh bg-[#0B1628] text-slate-100 flex flex-col">
      {/* Header */}
      <header className="safe-top border-b border-white/10 px-4 sm:px-8 py-4 flex items-center justify-between max-w-7xl w-full mx-auto">
        <div className="flex items-center gap-3">
          <img
            src="/icons/icon-192.png"
            alt="My POS"
            className="h-11 w-11 rounded-2xl ring-2 ring-[#D4AF37]/60 shadow-lg"
          />
          <div>
            <div className="text-lg font-extrabold tracking-tight text-white">My POS</div>
            <div className="text-xs text-[#D4AF37] font-medium">Android • iOS PWA • Desktop</div>
          </div>
        </div>
        <button
          onClick={onToggleLang}
          className="rounded-xl border border-white/20 px-3 py-1.5 text-xs font-semibold text-white hover:bg-white/10"
        >
          {lang === 'my' ? 'English' : 'မြန်မာ'}
        </button>
      </header>

      {/* Hero */}
      <main className="flex-1 max-w-7xl w-full mx-auto px-4 sm:px-8 py-10 lg:py-16 grid lg:grid-cols-12 gap-10 items-center">
        <div className="lg:col-span-7 space-y-6">
          <div className="inline-flex items-center gap-2 rounded-full bg-blue-500/15 border border-blue-400/30 px-3.5 py-1 text-xs font-semibold text-blue-300">
            <Sparkles className="h-3.5 w-3.5 text-[#D4AF37]" />
            {tr(
              lang,
              'Unified Real-Time Cloud Sync Across Every Device',
              'Android ၊ iOS နှင့် PC ကွန်ပျူတာအားလုံး တစ်ပြိုင်နက်တည်း Sync ချိတ်ဆက်မှု'
            )}
          </div>

          <h1 className="text-3xl sm:text-5xl font-extrabold tracking-tight leading-tight text-white">
            {tr(
              lang,
              'Point of Sale, Inventory & Executive Profit Intelligence.',
              'အရောင်းကောင်တာ၊ ကုန်ပစ္စည်းလက်ကျန်နှင့် အရှုံးအမြတ် ခွဲခြမ်းစိတ်ဖြာမှုစနစ်'
            )}
          </h1>

          <p className="text-slate-300 text-base sm:text-lg max-w-2xl leading-relaxed">
            {tr(
              lang,
              'Sign in with the exact same Google Account used on your My POS Android app. Every product, sale, MM QR confirmation, stock purchase, operating expense, and P&L report stays synchronized in real time.',
              'My POS Android အက်ပ်တွင် အသုံးပြုသော Google Account ဖြင့် တိုက်ရိုက်ဝင်ရောက်ပါ။ ကုန်ပစ္စည်း၊ အရောင်း၊ MM QR အတည်ပြုချက်နှင့် P&L အစီရင်ခံစာများအားလုံး အချိန်နှင့်တပြေးညီ ချိတ်ဆက်နေမည်ဖြစ်သည်။'
            )}
          </p>

          {authError && (
            <div className="rounded-xl bg-rose-500/15 border border-rose-400/40 px-4 py-3 text-sm text-rose-200">
              {authError}
            </div>
          )}

          {!isFirebaseConfigured && (
            <div className="rounded-xl bg-amber-500/15 border border-amber-400/40 px-4 py-3 text-xs sm:text-sm text-amber-200">
              <strong>Firebase Web Env Setup Needed for Live Sync:</strong> Add{' '}
              <code className="text-amber-100">VITE_FIREBASE_API_KEY</code> and{' '}
              <code className="text-amber-100">VITE_FIREBASE_APP_ID</code> in Cloudflare Pages
              environment variables (see <code className="text-amber-100">web/.env.example</code>).
              You can explore the full interface right now in Local Preview Mode below.
            </div>
          )}

          <div className="flex flex-wrap items-center gap-3 pt-2">
            <button
              onClick={onGoogleSignIn}
              disabled={signingIn || !isFirebaseConfigured}
              className="inline-flex items-center justify-center gap-2.5 rounded-2xl bg-blue-600 hover:bg-blue-500 disabled:opacity-50 px-6 py-3.5 text-sm sm:text-base font-bold text-white shadow-lg shadow-blue-900/40 transition-all cursor-pointer"
            >
              <ShieldCheck className="h-5 w-5" />
              {signingIn
                ? tr(lang, 'Signing in...', 'ဝင်ရောက်နေသည်...')
                : tr(lang, 'Continue with Google', 'Google Account ဖြင့် ဝင်ရောက်မည်')}
            </button>

            <button
              onClick={onOpenDemo}
              className="inline-flex items-center justify-center gap-2 rounded-2xl border border-white/20 hover:bg-white/10 px-5 py-3.5 text-sm font-semibold text-slate-200 transition-colors cursor-pointer"
            >
              {tr(lang, 'Explore Interactive Demo', 'စမ်းသပ်ကြည့်ရှုရန် (Demo)')}
            </button>
          </div>

          {/* iOS Install Guide */}
          <div className="rounded-2xl bg-white/5 border border-white/10 p-4 text-xs sm:text-sm text-slate-300 space-y-1.5">
            <div className="font-bold text-[#D4AF37] flex items-center gap-2">
              <Smartphone className="h-4 w-4" />
              {tr(lang, 'Install on iPhone & iPad (iOS PWA)', 'iPhone / iPad တွင် App အဖြစ် ထည့်သွင်းနည်း')}
            </div>
            <p>
              {tr(
                lang,
                'Open in Safari → tap the Share button → tap "Add to Home Screen". My POS launches full-screen with offline caching and seamless Google Sign-In.',
                'Safari ဖြင့်ဖွင့်ပါ → Share ခလုတ်ကိုနှိပ်ပါ → "Add to Home Screen" ကိုရွေးချယ်ပါ။'
              )}
            </p>
          </div>
        </div>

        {/* Feature Cards */}
        <div className="lg:col-span-5 grid sm:grid-cols-2 gap-4">
          {[
            {
              icon: BarChart3,
              title: 'Auditable P&L Accounting',
              desc: 'Frozen point-of-sale COGS, Gross & Net Profit/Loss, and strict OpEx vs Stock Purchase separation.',
            },
            {
              icon: FileSpreadsheet,
              title: '12 Reports → PDF, XLSX, CSV, PNG',
              desc: 'One-click executive exports with Burmese Unicode UTF-8 BOM support and visual charts.',
            },
            {
              icon: Laptop,
              title: 'Desktop & Tablet Optimized',
              desc: 'Keyboard shortcuts (Alt+1..0), barcode scanner ready POS counter, and multi-branch dashboards.',
            },
            {
              icon: WifiOff,
              title: 'Offline-First Resilience',
              desc: 'IndexedDB offline sale queue with idempotency keys & Firestore multi-tab persistent cache.',
            },
          ].map((f) => {
            const Icon = f.icon;
            return (
              <div
                key={f.title}
                className="rounded-2xl bg-[#132238] border border-white/10 p-5 space-y-2.5 shadow-lg"
              >
                <div className="h-10 w-10 rounded-xl bg-blue-500/15 text-blue-400 flex items-center justify-center">
                  <Icon className="h-5 w-5" />
                </div>
                <h2 className="font-bold text-white text-sm">{f.title}</h2>
                <p className="text-xs text-slate-300 leading-relaxed">{f.desc}</p>
              </div>
            );
          })}
          <div className="sm:col-span-2 rounded-2xl bg-emerald-500/10 border border-emerald-400/25 p-4 flex items-center gap-3 text-xs text-emerald-200">
            <CheckCircle2 className="h-5 w-5 shrink-0 text-emerald-400" />
            <span>
              Zero-trust Firestore security rules enforce strict multi-tenant shop isolation &amp;
              owner-controlled MM QR payment verification.
            </span>
          </div>
        </div>
      </main>
    </div>
  );
};
