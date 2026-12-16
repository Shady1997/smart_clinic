import { Box, Tooltip, Typography, alpha, useTheme } from '@mui/material';
import { useTranslation } from 'react-i18next';
import type { Appointment } from '@/types/api';
import { addDays, dayKey, timeIn, todayIn } from './appointmentsApi';
import { weekStartFor } from './WeekCalendar';

/** First visible day of a month grid (the week containing the 1st). */
export function monthGridStart(date: string, countryCode = 'EG') { return weekStartFor(`${date.slice(0, 7)}-01`, countryCode); }

/**
 * Month view: six weeks of days, each showing how many patients are booked and the first few names. Hovering shows
 * the list; clicking a day opens it in the day view.
 */
export function MonthCalendar({ month, appointments, zone, countryCode, onDay }: {
  month: string; appointments: Appointment[]; zone: string; countryCode?: string; onDay: (date: string) => void;
}) {
  const { t, i18n } = useTranslation();
  const theme = useTheme();
  const start = monthGridStart(month, countryCode);
  const days = Array.from({ length: 42 }, (_, i) => addDays(start, i));
  const today = todayIn(zone);
  const byDay = new Map<string, Appointment[]>();
  appointments.filter((a) => a.status !== 'CANCELLED' && a.status !== 'PENDING_PAYMENT').forEach((a) => {
    const k = dayKey(a.startAt, zone);
    byDay.set(k, [...(byDay.get(k) ?? []), a]);
  });
  const max = Math.max(1, ...Array.from(byDay.values()).map((l) => l.length));
  const locale = i18n.language === 'ar' ? 'ar-EG' : 'en-GB';
  return (
    <Box sx={{ display: 'grid', gridTemplateColumns: 'repeat(7, minmax(0, 1fr))', gap: 0.5, mb: 2 }} role="grid" aria-label={t('appointments.monthView')}>
      {days.slice(0, 7).map((d) => (
        <Typography key={`h-${d}`} variant="caption" color="text.secondary" sx={{ textAlign: 'center', fontWeight: 600 }}>
          {new Date(`${d}T12:00:00Z`).toLocaleDateString(locale, { weekday: 'short', timeZone: 'UTC' })}
        </Typography>
      ))}
      {days.map((d) => {
        const list = (byDay.get(d) ?? []).sort((a, b) => a.startAt.localeCompare(b.startAt));
        const inMonth = d.slice(0, 7) === month.slice(0, 7);
        const shade = list.length ? 0.06 + 0.24 * (list.length / max) : 0;
        return (
          <Tooltip key={d} placement="top" disableHoverListener={list.length === 0} title={
            <Box>{list.slice(0, 12).map((a) => <div key={a.id}>{timeIn(a.startAt, zone, i18n.language)} · {a.patientName} · {a.doctorName}</div>)}
              {list.length > 12 && <div>…</div>}</Box>}>
            <Box role="gridcell" tabIndex={0} onClick={() => onDay(d)} onKeyDown={(e) => { if (e.key === 'Enter') onDay(d); }}
              sx={{
                minHeight: 92, p: 0.75, borderRadius: 1.5, cursor: 'pointer', border: 1, opacity: inMonth ? 1 : 0.45,
                borderColor: d === today ? 'primary.main' : 'divider', bgcolor: shade ? alpha(theme.palette.primary.main, shade) : 'background.paper',
                '&:hover': { borderColor: 'primary.main' },
              }}>
              <Typography variant="body2" sx={{ fontWeight: d === today ? 800 : 600 }}>{new Date(`${d}T12:00:00Z`).toLocaleDateString(locale, { day: 'numeric', timeZone: 'UTC' })}</Typography>
              {list.length > 0 && <Typography variant="caption" sx={{ fontWeight: 700, color: 'primary.main' }}>{t('appointments.countShort', { count: list.length })}</Typography>}
              {list.slice(0, 2).map((a) => (
                <Typography key={a.id} variant="caption" noWrap sx={{ display: 'block' }}>{timeIn(a.startAt, zone, i18n.language)} {a.patientName}</Typography>
              ))}
            </Box>
          </Tooltip>
        );
      })}
    </Box>
  );
}
