import type { TFunction } from 'i18next';
import type { AppNotification } from '@/types/api';

/** Renders a notification in the reader's current language from its type and parameters. */
export function renderNotification(n: AppNotification, t: TFunction, lang: string) {
  const p = n.params ?? {};
  let when = p.when ?? '';
  if (p.startAt) {
    when = new Intl.DateTimeFormat(lang === 'ar' ? 'ar-EG' : 'en-GB', {
      timeZone: p.timezone || undefined, weekday: 'long', day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit',
    }).format(new Date(p.startAt));
  }
  let amount = '';
  if (p.amount && p.currency) {
    amount = new Intl.NumberFormat(lang === 'ar' ? 'ar-EG' : 'en-GB', { style: 'currency', currency: p.currency })
      .format(Number(p.amount) / 10 ** Number(p.digits ?? 2));
  }
  const vars = { ...p, when, amount, abnormalNote: p.abnormal === 'true' ? t('notify.abnormalNote') : '' };
  return { title: t(`notify.${n.type}.title`, vars), body: t(`notify.${n.type}.body`, vars) };
}

export function timeAgo(iso: string, lang: string) {
  const diff = (new Date(iso).getTime() - Date.now()) / 1000;
  const rtf = new Intl.RelativeTimeFormat(lang === 'ar' ? 'ar' : 'en', { numeric: 'auto' });
  const abs = Math.abs(diff);
  if (abs < 60) return rtf.format(Math.round(diff), 'second');
  if (abs < 3600) return rtf.format(Math.round(diff / 60), 'minute');
  if (abs < 86400) return rtf.format(Math.round(diff / 3600), 'hour');
  return rtf.format(Math.round(diff / 86400), 'day');
}
