import { useEffect, useRef } from 'react';
import { Alert, Button } from '@mui/material';
import { markErrorShown } from '@/services/activity';
import { useTranslation } from 'react-i18next';
import i18n from '@/localization/i18n';
import { ApiError } from '@/services/api';
import { arabicServerMessage } from '@/localization/serverMessages';

/** Codes whose message explains the specific case; the server writes it in English, the app translates it. */
export const SERVER_WORDED_CODES = new Set(['VALIDATION_FAILED', 'SCHEDULE_INVALID', 'APPOINTMENT_STATE', 'PAYMENT_STATE']);

type T = (k: string, values?: Record<string, unknown>) => string;

export function errorMessage(err: unknown, t: T, language: string = i18n.language ?? 'ar') {
  if (!(err instanceof ApiError)) return t('common.unexpected');
  const arabic = language.startsWith('ar');
  // The server already answers in Arabic when the app asks for it (Accept-Language).
  if (arabic && /[\u0600-\u06FF]/.test(err.message ?? '')) return err.message;
  const key = `errors.${err.code}`;
  const general = t(key) !== key ? t(key) : t('common.unexpected');
  if (SERVER_WORDED_CODES.has(err.code)) {
    if (!arabic) return err.message || general;
    // Values the server filled in (e.g. a weekday) are shown in Arabic too.
    const value = (v: string) => { const k = `schedule.day.${v}`; return t(k) !== k ? t(k) : v; };
    return arabicServerMessage(err.message, value) ?? general;
  }
  // Values the server sends with the code (e.g. {minutes} for IP_BLOCKED) fill the translated text.
  const values = err.details && typeof err.details === 'object' ? (err.details as Record<string, unknown>) : {};
  if (t(key) !== key) return t(key, values);
  // Unknown code: never show untranslated server text to an Arabic reader.
  return arabic ? t('common.unexpected') : err.message || t('common.unexpected');
}

export function ErrorAlert({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  const { t, i18n: inst } = useTranslation();
  const ref = useRef<HTMLDivElement>(null);
  // A new error is brought into view (it may be at the top of a long page or dialog). If it can't be seen at all,
  // it isn't marked as shown, so the app-wide message appears instead.
  useEffect(() => {
    const el = ref.current;
    if (!error || !el || (typeof el.checkVisibility === 'function' && !el.checkVisibility())) return;
    markErrorShown(error);
    const r = el.getBoundingClientRect();
    if (r.top < 64 || r.bottom > window.innerHeight) el.scrollIntoView?.({ behavior: 'smooth', block: 'center' });
  }, [error]);
  if (!error) return null;
  return (
    <Alert
      ref={ref}
      severity="error"
      action={onRetry ? <Button color="inherit" size="small" onClick={onRetry}>{t('common.retry')}</Button> : undefined}
    >
      {errorMessage(error, t as unknown as T, inst.language)}
    </Alert>
  );
}
