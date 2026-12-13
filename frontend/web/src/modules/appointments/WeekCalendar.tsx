import { useEffect, useMemo, useRef, useState } from 'react';
import { Box, Typography, alpha, useTheme } from '@mui/material';
import { useTranslation } from 'react-i18next';
import type { Appointment, AppointmentStatus } from '@/types/api';
import { addDays, dayKey, timeIn, todayIn } from './appointmentsApi';

const HOUR_PX = 56;

/** First day of the week for the clinic's country (Saturday in most of the region). */
export function weekStartFor(date: string, countryCode = 'EG'): string {
  let first = 6; // ISO: 1 = Monday … 7 = Sunday; 6 = Saturday
  try {
    const info = (new Intl.Locale(`ar-${countryCode}`) as unknown as { getWeekInfo?: () => { firstDay: number }; weekInfo?: { firstDay: number } });
    first = info.getWeekInfo?.().firstDay ?? info.weekInfo?.firstDay ?? 6;
  } catch { /* older browsers: Saturday */ }
  const d = new Date(`${date}T12:00:00Z`);
  const iso = d.getUTCDay() === 0 ? 7 : d.getUTCDay();
  return addDays(date, -((iso - first + 7) % 7));
}

/** Minutes since local midnight of an instant in a zone. */
function minutesIn(iso: string, zone: string) {
  const p = new Intl.DateTimeFormat('en-GB', { timeZone: zone, hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }).formatToParts(new Date(iso));
  return Number(p.find((x) => x.type === 'hour')?.value ?? 0) * 60 + Number(p.find((x) => x.type === 'minute')?.value ?? 0);
}

/**
 * Week view: one column per day, appointments placed by time (side by side when they overlap), a line at the
 * current time, and a click on an empty hour to book it.
 */
export function WeekCalendar({ weekStart, appointments, zone, onPick, onEmpty }: {
  weekStart: string; appointments: Appointment[]; zone: string;
  onPick: (a: Appointment, el: HTMLElement) => void; onEmpty: (date: string) => void;
}) {
  const { t, i18n } = useTranslation();
  const theme = useTheme();
  const lang = i18n.language;
  const days = Array.from({ length: 7 }, (_, i) => addDays(weekStart, i));
  const today = todayIn(zone);
  const visible = appointments.filter((a) => a.status !== 'CANCELLED' && a.status !== 'PENDING_PAYMENT');
  const startHour = Math.min(8, ...visible.map((a) => Math.floor(minutesIn(a.startAt, zone) / 60)));
  const endHour = Math.max(21, ...visible.map((a) => Math.ceil(Math.max(minutesIn(a.endAt, zone), minutesIn(a.startAt, zone) + 15) / 60)));
  const hours = Array.from({ length: endHour - startHour }, (_, i) => startHour + i);
  const [now, setNow] = useState(() => new Date().toISOString());
  useEffect(() => { const id = window.setInterval(() => setNow(new Date().toISOString()), 60_000); return () => window.clearInterval(id); }, []);
  const scroller = useRef<HTMLDivElement>(null);
  useEffect(() => { // start the view near the first appointment or 9:00
    const first = Math.min(9, ...visible.map((a) => Math.floor(minutesIn(a.startAt, zone) / 60)));
    scroller.current?.scrollTo({ top: Math.max(0, (first - startHour) * HOUR_PX - 8) });
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [weekStart]);

  const pal = theme.palette;
  const colors: Record<AppointmentStatus, string> = {
    BOOKED: pal.primary.main, CHECKED_IN: pal.warning.main, COMPLETED: pal.success.main, NO_SHOW: pal.error.main,
    CANCELLED: pal.grey[500], PENDING_PAYMENT: pal.grey[500],
  };

  // Lanes for overlapping appointments, per day.
  const placed = useMemo(() => {
    const out: { a: Appointment; day: string; top: number; height: number; lane: number; lanes: number }[] = [];
    for (const day of days) {
      const items = visible.filter((a) => dayKey(a.startAt, zone) === day)
        .map((a) => ({ a, s: minutesIn(a.startAt, zone), e: Math.max(minutesIn(a.endAt, zone), minutesIn(a.startAt, zone) + 15) }))
        .sort((x, y) => x.s - y.s || y.e - x.e);
      let group: typeof items = []; let groupEnd = -1; const laneEnds: number[] = [];
      const flush = () => { const n = Math.max(1, laneEnds.length); group.forEach((g) => { const o = out.find((p) => p.a === g.a); if (o) o.lanes = n; }); group = []; laneEnds.length = 0; };
      for (const it of items) {
        if (it.s >= groupEnd) { flush(); groupEnd = -1; }
        let lane = laneEnds.findIndex((end) => end <= it.s);
        if (lane < 0) { lane = laneEnds.length; laneEnds.push(it.e); } else laneEnds[lane] = it.e;
        groupEnd = Math.max(groupEnd, it.e);
        group.push(it);
        out.push({ a: it.a, day, top: ((it.s - startHour * 60) / 60) * HOUR_PX, height: Math.max(22, ((it.e - it.s) / 60) * HOUR_PX - 2), lane, lanes: 1 });
      }
      flush();
    }
    return out;
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [appointments, weekStart, zone, startHour]);

  const fmtDay = (d: string, opt: Intl.DateTimeFormatOptions) => new Intl.DateTimeFormat(lang === 'ar' ? 'ar-EG' : 'en-GB', { ...opt, timeZone: 'UTC' }).format(new Date(`${d}T12:00:00Z`));
  const hourLabel = (h: number) => new Intl.DateTimeFormat(lang === 'ar' ? 'ar-EG' : 'en-GB', { hour: 'numeric', timeZone: 'UTC' }).format(new Date(Date.UTC(2020, 0, 1, h)));
  const nowTop = ((minutesIn(now, zone) - startHour * 60) / 60) * HOUR_PX;
  const cols = '56px repeat(7, minmax(110px, 1fr))';

  return (
    <Box sx={{ border: 1, borderColor: 'divider', borderRadius: 2.5, bgcolor: 'background.paper', overflow: 'hidden' }}>
      <Box sx={{ overflowX: 'auto' }}>
        <Box sx={{ minWidth: 56 + 7 * 110 }}>
          <Box sx={{ display: 'grid', gridTemplateColumns: cols, borderBottom: 1, borderColor: 'divider' }}>
            <Box />
            {days.map((d) => {
              const n = visible.filter((a) => dayKey(a.startAt, zone) === d).length;
              const isToday = d === today;
              return (
                <Box key={d} sx={{ py: 1.25, textAlign: 'center', borderInlineStart: 1, borderColor: 'divider', borderBottom: isToday ? 3 : 0, borderBottomColor: 'primary.main' }}>
                  <Typography variant="body2" sx={{ fontWeight: isToday ? 700 : 500, color: isToday ? 'primary.main' : 'text.secondary' }}>
                    {fmtDay(d, { weekday: 'short' })} {fmtDay(d, { day: 'numeric' })}
                  </Typography>
                  <Box component="span" sx={{ display: 'inline-block', mt: 0.5, px: 1, borderRadius: 5, fontSize: 12, fontWeight: 700,
                    bgcolor: n ? (isToday ? 'primary.main' : alpha(pal.primary.main, 0.12)) : 'action.hover', color: n && isToday ? '#fff' : 'text.secondary' }}>{n}</Box>
                </Box>
              );
            })}
          </Box>
          <Box ref={scroller} sx={{ maxHeight: 620, overflowY: 'auto', position: 'relative' }}>
            <Box sx={{ display: 'grid', gridTemplateColumns: cols, position: 'relative' }}>
              <Box>
                {hours.map((h) => (
                  <Box key={h} sx={{ height: HOUR_PX, pe: 1, textAlign: 'end' }}>
                    <Typography variant="caption" color="text.secondary" sx={{ position: 'relative', top: -8 }}><bdi>{hourLabel(h)}</bdi></Typography>
                  </Box>
                ))}
              </Box>
              {days.map((d) => (
                <Box key={d} sx={{ position: 'relative', borderInlineStart: 1, borderColor: 'divider',
                  bgcolor: d === today ? alpha(pal.primary.main, 0.035) : undefined }}>
                  {hours.map((h) => (
                    <Box key={h} role="button" tabIndex={-1} aria-label={t('appointments.bookAt')} onClick={() => onEmpty(d)}
                      sx={{ height: HOUR_PX, borderTop: 1, borderColor: 'divider', cursor: 'copy', '&:hover': { bgcolor: 'action.hover' } }} />
                  ))}
                  {d === today && nowTop > 0 && nowTop < hours.length * HOUR_PX && (
                    <Box sx={{ position: 'absolute', insetInline: 0, top: nowTop, height: 2, bgcolor: 'error.main', zIndex: 2, pointerEvents: 'none',
                      '&::before': { content: '""', position: 'absolute', insetInlineStart: -5, top: -4, width: 10, height: 10, borderRadius: '50%', bgcolor: 'error.main' } }} />
                  )}
                  {placed.filter((p) => p.day === d).map((p) => {
                    const c = colors[p.a.status];
                    return (
                      <Box key={p.a.id} component="button" type="button" onClick={(e) => onPick(p.a, e.currentTarget)}
                        sx={{ position: 'absolute', top: p.top + 1, height: p.height, zIndex: 1,
                          insetInlineStart: `calc(${(p.lane / p.lanes) * 100}% + 3px)`, width: `calc(${100 / p.lanes}% - 6px)`,
                          textAlign: 'start', font: 'inherit', cursor: 'pointer', overflow: 'hidden', p: '3px 6px', borderRadius: 1.5,
                          border: 0, borderInlineStart: 3, borderColor: c, bgcolor: alpha(c, theme.palette.mode === 'dark' ? 0.28 : 0.12), color: 'text.primary',
                          opacity: p.a.status === 'NO_SHOW' ? 0.6 : 1, '&:hover': { bgcolor: alpha(c, 0.24) }, '&:focus-visible': { outline: 2, outlineColor: c } }}>
                        <Typography variant="body2" sx={{ fontWeight: 600, lineHeight: 1.25 }} noWrap>{p.a.patientName}</Typography>
                        {p.height > 34 && (
                          <Typography variant="caption" color="text.secondary" noWrap component="div">
                            <bdi>{timeIn(p.a.startAt, zone, lang)}</bdi>{p.a.doctorName ? ` · ${p.a.doctorName}` : ''}
                          </Typography>
                        )}
                      </Box>
                    );
                  })}
                </Box>
              ))}
            </Box>
          </Box>
        </Box>
      </Box>
    </Box>
  );
}
