import axios, { AxiosError, type AxiosRequestConfig } from 'axios';
import type { ApiEnvelope } from '@/types/api';
import { tokenStore } from './tokenStore';
import { workspaceStore } from './workspaceStore';
import i18n from '@/localization/i18n';

export class ApiError extends Error {
  constructor(
    public readonly code: string,
    message: string,
    public readonly status: number,
    public readonly details?: unknown,
    public readonly requestId?: string,
  ) {
    super(message);
  }
}

export const http = axios.create({ baseURL: '/api/v1', withCredentials: true, timeout: 20000 });

http.interceptors.request.use((config) => {
  const token = tokenStore.get();
  if (token) config.headers.set('Authorization', `Bearer ${token}`);
  const ws = workspaceStore.get();
  if (ws?.organizationId) config.headers.set('X-Organization-Id', ws.organizationId);
  if (ws?.clinicId) config.headers.set('X-Clinic-Id', ws.clinicId);
  config.headers.set('Accept-Language', i18n.language);
  return config;
});

// Single-flight refresh: concurrent 401s wait for one /auth/refresh call.
let refreshing: Promise<string | null> | null = null;
const sessionListeners = new Set<() => void>();
export const onSessionExpired = (fn: () => void) => {
  sessionListeners.add(fn);
  return () => sessionListeners.delete(fn);
};

export async function refreshAccessToken(): Promise<string | null> {
  if (!refreshing) {
    refreshing = axios
      .post<ApiEnvelope<{ accessToken: string }>>('/api/v1/auth/refresh', null, { withCredentials: true })
      .then((r) => {
        tokenStore.set(r.data.data.accessToken);
        return r.data.data.accessToken;
      })
      .catch(() => {
        tokenStore.set(null);
        return null;
      })
      .finally(() => {
        refreshing = null;
      });
  }
  return refreshing;
}

http.interceptors.response.use(
  (r) => r,
  async (error: AxiosError<ApiEnvelope<unknown>>) => {
    const original = error.config as (AxiosRequestConfig & { _retried?: boolean }) | undefined;
    const isAuthCall = original?.url?.startsWith('/auth/');
    if (error.response?.status === 401 && original && !original._retried && !isAuthCall) {
      original._retried = true;
      const token = await refreshAccessToken();
      if (token) return http(original);
      sessionListeners.forEach((fn) => fn());
    }
    const body = error.response?.data;
    if (body?.error) {
      throw new ApiError(body.error.code, body.error.message, error.response!.status, body.error.details, body.meta?.requestId);
    }
    throw new ApiError('NETWORK', i18n.t('errors.NETWORK'), 0);
  },
);

/**
 * Unwraps the { success, data } envelope. The server omits null fields, so "no data" (e.g. a new patient with no
 * profile yet) arrives without a `data` key — return null, never undefined (React Query rejects undefined results).
 */
export async function api<T>(config: AxiosRequestConfig): Promise<T> {
  const r = await http.request<ApiEnvelope<T>>(config);
  return (r.data?.data ?? null) as T;
}
