import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { api, onSessionExpired, refreshAccessToken } from '@/services/api';
import { tokenStore } from '@/services/tokenStore';
import { workspaceStore } from '@/services/workspaceStore';
import type { LoginResponse, Me } from '@/types/api';

type Status = 'loading' | 'anonymous' | 'authenticated';

interface AuthValue {
  status: Status;
  user: Me | null;
  /** True after the person pressed "Sign out" — the next sign-in must not return to the previous person's page. */
  signedOut: boolean;
  /** Resolves to an MFA challenge token when two-step verification is required, otherwise null. */
  login: (email: string, password: string, captchaToken?: string | null) => Promise<string | null>;
  verifyMfa: (mfaToken: string, code: string) => Promise<void>;
  /** Swap in a new access token (e.g. after enabling MFA upgrades the session). */
  replaceAccessToken: (token: string) => void;
  logout: () => Promise<void>;
  reload: () => Promise<void>;
}

const AuthContext = createContext<AuthValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<Status>('loading');
  const [user, setUser] = useState<Me | null>(null);
  const [signedOut, setSignedOut] = useState(false);
  const qc = useQueryClient();

  const loadMe = useCallback(async () => {
    const me = await api<Me>({ url: '/auth/me' });
    workspaceStore.setUser(me.id);
    setUser(me);
    setSignedOut(false);
    setStatus('authenticated');
  }, []);

  const clear = useCallback(() => {
    tokenStore.set(null);
    setUser(null);
    setStatus('anonymous');
    qc.clear();
  }, [qc]);

  // On load, try to restore the session from the httpOnly refresh cookie.
  useEffect(() => {
    let cancelled = false;
    (async () => {
      const token = await refreshAccessToken();
      if (cancelled) return;
      if (!token) return clear();
      try {
        await loadMe();
      } catch {
        clear();
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [clear, loadMe]);

  useEffect(() => {
    const unsubscribe = onSessionExpired(clear);
    return () => { unsubscribe(); };
  }, [clear]);

  const login = useCallback(async (email: string, password: string, captchaToken?: string | null) => {
    const r = await api<LoginResponse>({
      method: 'POST', url: '/auth/login', data: { email, password },
      headers: captchaToken ? { 'X-Captcha-Token': captchaToken } : undefined,
    });
    if (r.mfaRequired) return r.mfaToken ?? null;
    tokenStore.set(r.accessToken!);
    await loadMe();
    return null;
  }, [loadMe]);

  const verifyMfa = useCallback(async (mfaToken: string, code: string) => {
    const r = await api<{ accessToken: string }>({ method: 'POST', url: '/auth/mfa/verify', data: { mfaToken, code } });
    tokenStore.set(r.accessToken);
    await loadMe();
  }, [loadMe]);

  const replaceAccessToken = useCallback((token: string) => {
    tokenStore.set(token);
    // Permissions and MFA-gated workspace access depend on the token; refetch them.
    void qc.invalidateQueries();
  }, [qc]);

  const logout = useCallback(async () => {
    try {
      await api({ method: 'POST', url: '/auth/logout' });
    } finally {
      workspaceStore.set(null);
      workspaceStore.setUser(null);
      setSignedOut(true);
      clear();
    }
  }, [clear]);

  const value = useMemo(
    () => ({ status, user, signedOut, login, verifyMfa, replaceAccessToken, logout, reload: loadMe }),
    [status, user, signedOut, login, verifyMfa, replaceAccessToken, logout, loadMe],
  );
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider');
  return ctx;
}
