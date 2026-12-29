import { initializeApp, getApps, type FirebaseApp } from 'firebase/app';
import {
  getAuth,
  GoogleAuthProvider,
  signInWithPopup,
  signInWithRedirect,
  getRedirectResult,
  signOut,
  type Auth,
  type User,
} from 'firebase/auth';
import {
  initializeFirestore,
  getFirestore,
  persistentLocalCache,
  persistentMultipleTabManager,
  type Firestore,
} from 'firebase/firestore';
import { getStorage, type FirebaseStorage } from 'firebase/storage';

// Exact shared Cloud Firestore named database used by My POS Android
export const SHARED_FIRESTORE_DATABASE_ID =
  import.meta.env.VITE_FIREBASE_FIRESTORE_DATABASE_ID ||
  'ai-studio-android-mypos-c516a5cc-dfd5-410e-a932-004b1265fbd1';

const firebaseConfig = {
  apiKey: import.meta.env.VITE_FIREBASE_API_KEY || '',
  authDomain: import.meta.env.VITE_FIREBASE_AUTH_DOMAIN || 'gen-lang-client-0610401638.firebaseapp.com',
  projectId: import.meta.env.VITE_FIREBASE_PROJECT_ID || 'gen-lang-client-0610401638',
  storageBucket:
    import.meta.env.VITE_FIREBASE_STORAGE_BUCKET || 'gen-lang-client-0610401638.firebasestorage.app',
  messagingSenderId: import.meta.env.VITE_FIREBASE_MESSAGING_SENDER_ID || '625778071137',
  appId: import.meta.env.VITE_FIREBASE_APP_ID || '',
};

export const isFirebaseConfigured = Boolean(
  firebaseConfig.apiKey && firebaseConfig.projectId && firebaseConfig.appId
);

let appInstance: FirebaseApp | null = null;
let authInstance: Auth | null = null;
let dbInstance: Firestore | null = null;
let storageInstance: FirebaseStorage | null = null;

if (isFirebaseConfigured) {
  appInstance = getApps().length > 0 ? getApps()[0] : initializeApp(firebaseConfig);
  authInstance = getAuth(appInstance);
  try {
    dbInstance = initializeFirestore(
      appInstance,
      {
        localCache: persistentLocalCache({
          tabManager: persistentMultipleTabManager(),
        }),
      },
      SHARED_FIRESTORE_DATABASE_ID
    );
  } catch {
    // Fallback if already initialized (e.g. HMR) or persistence unavailable in private browsing
    dbInstance = getFirestore(appInstance, SHARED_FIRESTORE_DATABASE_ID);
  }
  storageInstance = getStorage(appInstance);
}

export const firebaseApp = appInstance;
export const firebaseAuth = authInstance;
export const firestoreDb = dbInstance;
export const firebaseStorage = storageInstance;

export function isIosStandalonePwa(): boolean {
  if (typeof window === 'undefined') return false;
  const ua = window.navigator.userAgent || '';
  const isIos = /iPad|iPhone|iPod/.test(ua);
  const standalone =
    (window.navigator as unknown as { standalone?: boolean }).standalone === true ||
    window.matchMedia('(display-mode: standalone)').matches;
  return isIos && standalone;
}

export async function signInWithGoogleAccount(): Promise<User | null> {
  if (!firebaseAuth) {
    throw new Error('Firebase Web credentials are not configured. Set VITE_FIREBASE_* environment variables.');
  }
  const provider = new GoogleAuthProvider();
  provider.setCustomParameters({ prompt: 'select_account' });

  // iOS Safari Home-Screen standalone PWAs block third-party popups — use redirect cleanly
  if (isIosStandalonePwa()) {
    await signInWithRedirect(firebaseAuth, provider);
    return null;
  }

  try {
    const cred = await signInWithPopup(firebaseAuth, provider);
    return cred.user;
  } catch (err: unknown) {
    const code = (err as { code?: string })?.code ?? '';
    if (
      code === 'auth/popup-blocked' ||
      code === 'auth/operation-not-supported-in-this-environment'
    ) {
      await signInWithRedirect(firebaseAuth, provider);
      return null;
    }
    throw err;
  }
}

export async function completeGoogleRedirectSignIn(): Promise<User | null> {
  if (!firebaseAuth) return null;
  try {
    const res = await getRedirectResult(firebaseAuth);
    return res?.user ?? null;
  } catch {
    return null;
  }
}

export async function signOutGoogleAccount(): Promise<void> {
  if (!firebaseAuth) return;
  await signOut(firebaseAuth);
}
