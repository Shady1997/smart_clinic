import type { JSX, ReactNode } from 'react';
import { Link as RouterLink, useNavigate } from 'react-router-dom';
import {
  Avatar, Box, Button, Card, CardContent, Chip, List, ListItem, ListItemAvatar, ListItemText, Skeleton, Stack, Typography, alpha, useTheme,
} from '@mui/material';
import EventAvailableOutlined from '@mui/icons-material/EventAvailableOutlined';
import HourglassTopOutlined from '@mui/icons-material/HourglassTopOutlined';
import PaymentsOutlined from '@mui/icons-material/PaymentsOutlined';
import PersonAddAltOutlined from '@mui/icons-material/PersonAddAltOutlined';
import WarningAmberOutlined from '@mui/icons-material/WarningAmberOutlined';
import PlayArrow from '@mui/icons-material/PlayArrow';
import Add from '@mui/icons-material/Add';
import { useMutation, useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { useAuth } from '@/modules/auth/AuthContext';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { useCan } from '@/permissions/Can';
import { Sparkline, downloadCsv, BarChart, Donut } from '@/components/charts';
import { ErrorAlert } from '@/components/ErrorAlert';
import { addDays, appointmentsApi, timeIn, todayIn } from '@/modules/appointments/appointmentsApi';
import { cashApi } from '@/modules/cashdesk/cashApi';
import { followUpApi } from '@/modules/followup/followUpApi';
import { formatMoney } from '@/modules/payments/money';
import type { Appointment, AppointmentStatus } from '@/types/api';

const DAYS = 14;

/** The clinic at a glance: today's numbers, the waiting room, today's appointments and the last two weeks. */
export function DashboardPage() {
  const { t, i18n } = useTranslation();
  const theme = useTheme();
  const navigate = useNavigate();
  const { user } = useAuth();
  const { clinic } = useWorkspace();
  const zone = clinic?.timezone ?? 'UTC';
  const today = todayIn(zone);
  const lang = i18n.language;
  const canAppointments = useCan('APPOINTMENT_VIEW');
  const canReports = useCan('REPORTS_VIEW');
  const canFollowUps = useCan('FOLLOWUP_VIEW');
  const canStartVisit = useCan('MEDICAL_HISTORY_CREATE');
  const canCreatePatient = useCan('PATIENT_CREATE');

  const monthStart = `${today.slice(0, 8)}01`;
  const from = [monthStart, addDays(today, -(DAYS - 1))].sort()[0];
  const agenda = useQuery({ queryKey: ['agenda', clinic?.id, today, ''], queryFn: () => appointmentsApi.agenda(today, today), enabled: !!clinic && canAppointments, refetchInterval: 30_000 });
  const report = useQuery({ queryKey: ['dashboard-report', clinic?.id, from, today], queryFn: () => cashApi.report(from, today), enabled: !!clinic && canReports, refetchInterval: 120_000 });
  const followUps = useQuery({ queryKey: ['followup', 'board', clinic?.id, false], queryFn: () => followUpApi.list(false), enabled: !!clinic && canFollowUps });
  const start = useMutation({ mutationFn: (a: Appointment) => appointmentsApi.startVisit(a.id),
    onSuccess: (r, a) => navigate(`/patients/${a.patientId}/visits/${r.visitId}`) });

  const appts = (agenda.data ?? []).filter((a) => a.status !== 'CANCELLED' && a.status !== 'PENDING_PAYMENT');
  const waiting = appts.filter((a) => a.status === 'CHECKED_IN').sort((a, b) => (a.checkedInAt ?? '').localeCompare(b.checkedInAt ?? ''));
  const now = Date.now();
  const waitMin = (a: Appointment) => Math.min(999, Math.max(0, Math.round((now - new Date(a.checkedInAt ?? a.startAt).getTime()) / 60000)));
  const upcoming = appts.filter((a) => a.status === 'BOOKED' && new Date(a.endAt).getTime() > now).sort((a, b) => a.startAt.localeCompare(b.startAt));
  const count = (s: AppointmentStatus) => appts.filter((a) => a.status === s).length;

  const r = report.data;
  const currency = r?.currency ?? 'EGP';
  const money = (m: number) => formatMoney(m, currency, lang);
  const days = (r?.days ?? []).slice(-DAYS);
  const dayLabel = (d: string) => new Intl.DateTimeFormat(lang === 'ar' ? 'ar-EG' : 'en-GB', { day: 'numeric', month: 'numeric', timeZone: 'UTC' }).format(new Date(`${d}T12:00:00Z`));
  const income = (d?: { deskIncomeMinor: number; onlineIncomeMinor: number; refundMinor: number }) => d ? d.deskIncomeMinor + d.onlineIncomeMinor - d.refundMinor : 0;
  const todayRow = r?.days.find((d) => d.date === today);
  const yesterdayRow = r?.days.find((d) => d.date === addDays(today, -1));
  const monthNewPatients = (r?.days ?? []).filter((d) => d.date >= monthStart).reduce((s, d) => s + d.newPatients, 0);
  const escalations = (followUps.data ?? []).reduce((s, p) => s + p.openEscalations, 0);
  const last7 = (r?.days ?? []).slice(-7);
  const exportCsv = () => downloadCsv(`smart-clinic-${today}.csv`,
    [t('dashboard.csv.date'), t('dashboard.csv.appointments'), t('dashboard.csv.completed'), t('dashboard.csv.visits'), t('dashboard.csv.newPatients'), t('dashboard.csv.income')],
    (r?.days ?? []).map((d) => [d.date, d.appointments, d.completed, d.visits, d.newPatients, (income(d) / 100).toFixed(2)]));
  // Doctors with a patient now or within the hour (from today's agenda).
  const onDuty = Array.from(new Map(appts.filter((a) => {
    const s = new Date(a.startAt).getTime(), e = new Date(a.endAt).getTime();
    return a.status !== 'NO_SHOW' && e > now - 15 * 60000 && s < now + 60 * 60000;
  }).map((a) => [a.doctorId, a.doctorName ?? ''])).values());
  const pal = theme.palette;
  const statusColors: Record<string, string> = { BOOKED: pal.primary.main, CHECKED_IN: pal.warning.main, COMPLETED: pal.success.main, NO_SHOW: pal.error.main };

  return (
    <Stack spacing={2.5}>
      <Stack direction={{ xs: 'column', sm: 'row' }} sx={{ justifyContent: 'space-between', alignItems: { sm: 'center' }, gap: 1.5 }}>
        <Box>
          <Typography variant="h2" component="h1">{t('dashboard.greeting', { name: user?.displayName })}</Typography>
          <Typography color="text.secondary">
            {new Intl.DateTimeFormat(lang === 'ar' ? 'ar-EG' : 'en-GB', { weekday: 'long', day: 'numeric', month: 'long', timeZone: zone }).format(new Date())}
            {clinic?.name && ` · ${clinic.name}`}
          </Typography>
        </Box>
        <Stack direction="row" spacing={1} sx={{ flexWrap: 'wrap', gap: 1 }}>
          {canAppointments && <Button variant="contained" startIcon={<Add />} component={RouterLink} to="/appointments?book=1">{t('dashboard.newAppointment')}</Button>}
          {canCreatePatient && <Button variant="outlined" startIcon={<PersonAddAltOutlined />} component={RouterLink} to="/patients?new=1">{t('dashboard.registerPatient')}</Button>}
          {canReports && <Button variant="text" disabled={!r} onClick={exportCsv}>{t('dashboard.exportCsv')}</Button>}
        </Stack>
      </Stack>

      <ErrorAlert error={agenda.error ?? report.error} />
      {canAppointments && onDuty.length > 0 && (
        <Stack direction="row" sx={{ gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
          <Typography variant="body2" color="text.secondary">{t('dashboard.onDuty')}:</Typography>
          {onDuty.map((n) => <Chip key={n} size="small" color="success" variant="outlined" label={n} />)}
        </Stack>
      )}

      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: 'repeat(auto-fit, minmax(200px, 1fr))' }}>
        {canAppointments && (
          <Kpi icon={<EventAvailableOutlined />} color={pal.primary.main} label={t('dashboard.kpiAppointments')} loading={agenda.isPending}
            value={String(appts.length)} sub={t('dashboard.kpiAppointmentsSub', { done: count('COMPLETED'), left: count('BOOKED') + count('CHECKED_IN') })} to="/appointments"
            trend={canReports && last7.length > 1 ? last7.map((d) => d.appointments) : undefined} />
        )}
        {canAppointments && (
          <Kpi icon={<HourglassTopOutlined />} color={pal.warning.main} label={t('dashboard.kpiWaiting')} loading={agenda.isPending}
            value={String(waiting.length)} sub={waiting.length ? t('dashboard.kpiWaitingSub', { minutes: waitMin(waiting[0]) }) : t('dashboard.kpiWaitingNone')} />
        )}
        {canReports && (
          <Kpi icon={<PaymentsOutlined />} color={pal.success.main} label={t('dashboard.kpiIncome')} loading={report.isPending}
            value={new Intl.NumberFormat(lang === 'ar' ? 'ar-EG' : 'en-GB', { style: 'currency', currency, maximumFractionDigits: 0 }).format(income(todayRow) / 100)} sub={trend(income(todayRow), income(yesterdayRow), t as never)} to="/reports"
            trend={last7.length > 1 ? last7.map((d) => income(d)) : undefined} />
        )}
        {canReports && (
          <Kpi icon={<PersonAddAltOutlined />} color={pal.info.main} label={t('dashboard.kpiNewPatients')} loading={report.isPending}
            value={String(monthNewPatients)} sub={t('dashboard.kpiNewPatientsSub')} to="/patients"
            trend={last7.length > 1 ? last7.map((d) => d.newPatients) : undefined} />
        )}
        {canFollowUps && escalations > 0 && (
          <Kpi icon={<WarningAmberOutlined />} color={pal.error.main} label={t('dashboard.kpiEscalations')} value={String(escalations)}
            sub={t('dashboard.kpiEscalationsSub')} to="/follow-ups" />
        )}
      </Box>

      {canAppointments && (
        <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', md: '1.4fr 1fr' }, alignItems: 'start' }}>
          <Panel title={t('dashboard.waitingRoom')} action={<Button size="small" component={RouterLink} to="/appointments">{t('dashboard.allAppointments')}</Button>}>
            {agenda.isPending ? <Rows /> : waiting.length === 0 ? (
              <Typography color="text.secondary" sx={{ py: 2 }}>{t('dashboard.nobodyWaiting')}</Typography>
            ) : (
              <List disablePadding>
                {waiting.map((a) => (
                  <ListItem key={a.id} divider disableGutters sx={{ gap: 1, flexWrap: 'wrap' }}>
                    <ListItemAvatar><Avatar sx={{ bgcolor: alpha(pal.warning.main, 0.15), color: 'warning.main', fontWeight: 700 }}>{(a.patientName ?? '?').charAt(0)}</Avatar></ListItemAvatar>
                    <ListItemText sx={{ flex: '1 1 160px' }} primary={<RouterLink to={`/patients/${a.patientId}`} style={{ color: 'inherit' }}>{a.patientName}</RouterLink>}
                      secondary={`${timeIn(a.startAt, zone, lang)} · ${a.doctorName ?? ''}`} />
                    <Chip size="small" color={waitMin(a) > 30 ? 'error' : 'warning'} variant="outlined" label={t('dashboard.waitingFor', { minutes: waitMin(a) })} />
                    {canStartVisit && (
                      <Button size="small" variant="contained" startIcon={<PlayArrow />} loading={start.isPending && start.variables?.id === a.id}
                        onClick={() => start.mutate(a)}>{t('dashboard.startVisit')}</Button>
                    )}
                  </ListItem>
                ))}
              </List>
            )}
            <ErrorAlert error={start.error} />
          </Panel>
          <Panel title={t('dashboard.todayStatus')}>
            {agenda.isPending ? <Skeleton variant="circular" width={160} height={160} /> : (
              <Donut ariaLabel={t('dashboard.todayStatus')} center={String(appts.length)} sub={t('dashboard.appointmentsWord')}
                items={(['BOOKED', 'CHECKED_IN', 'COMPLETED', 'NO_SHOW'] as AppointmentStatus[]).map((s) => ({ key: s, label: t(`appointments.status.${s}`), value: count(s), color: statusColors[s] }))} />
            )}
          </Panel>
        </Box>
      )}

      {canReports && (
        <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' } }}>
          <Panel title={t('dashboard.appointmentsTrend')} subtitle={t('dashboard.lastDays', { days: DAYS })}>
            {report.isPending ? <Skeleton variant="rounded" height={200} /> : (
              <BarChart ariaLabel={t('dashboard.appointmentsTrend')} labels={days.map((d) => dayLabel(d.date))} series={[
                { key: 'done', label: t('dashboard.completed'), color: pal.success.main, values: days.map((d) => d.completed) },
                { key: 'other', label: t('dashboard.notCompleted'), color: alpha(pal.primary.main, 0.55), values: days.map((d) => Math.max(0, d.appointments - d.completed)) },
              ]} />
            )}
          </Panel>
          <Panel title={t('dashboard.incomeTrend')} subtitle={t('dashboard.lastDays', { days: DAYS })}>
            {report.isPending ? <Skeleton variant="rounded" height={200} /> : (
              <BarChart ariaLabel={t('dashboard.incomeTrend')} format={money} labels={days.map((d) => dayLabel(d.date))} series={[
                { key: 'desk', label: t('dashboard.desk'), color: pal.primary.main, values: days.map((d) => d.deskIncomeMinor / 100) },
                { key: 'online', label: t('dashboard.online'), color: pal.info.light, values: days.map((d) => d.onlineIncomeMinor / 100) },
              ]} />
            )}
          </Panel>
        </Box>
      )}

      {canAppointments && (
        <Panel title={t('dashboard.nextUp')} action={<Button size="small" component={RouterLink} to="/appointments?view=week">{t('dashboard.openCalendar')}</Button>}>
          {agenda.isPending ? <Rows /> : upcoming.length === 0 ? (
            <Typography color="text.secondary" sx={{ py: 2 }}>{t('dashboard.noMoreToday')}</Typography>
          ) : (
            <Box sx={{ display: 'grid', gap: 1.5, gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr', lg: 'repeat(3, 1fr)' } }}>
              {upcoming.slice(0, 6).map((a) => (
                <Box key={a.id} component={RouterLink} to={`/patients/${a.patientId}`} sx={{ display: 'flex', gap: 1.5, p: 1.5, borderRadius: 2,
                  border: 1, borderColor: 'divider', color: 'inherit', textDecoration: 'none', borderInlineStart: 4, borderInlineStartColor: 'primary.main',
                  '&:hover': { bgcolor: 'action.hover' } }}>
                  <Box sx={{ minWidth: 0 }}>
                    <Typography sx={{ fontWeight: 600 }} noWrap>{a.patientName}</Typography>
                    <Typography variant="body2" color="text.secondary" noWrap>
                      <bdi>{timeIn(a.startAt, zone, lang)}</bdi> · {a.doctorName}{a.reason ? ` · ${a.reason}` : ''}
                    </Typography>
                  </Box>
                </Box>
              ))}
            </Box>
          )}
        </Panel>
      )}
    </Stack>
  );
}

function trend(today: number, yesterday: number, t: (k: string, o?: Record<string, unknown>) => string) {
  if (!yesterday) return t('dashboard.kpiIncomeSub');
  const pct = Math.round(((today - yesterday) / yesterday) * 100);
  return t(pct >= 0 ? 'dashboard.trendUp' : 'dashboard.trendDown', { percent: Math.abs(pct) });
}

function Kpi({ icon, color, label, value, sub, to, loading, trend: spark }: { icon: JSX.Element; color: string; label: string; value: string; sub?: string; to?: string; loading?: boolean; trend?: number[] }) {
  // Icon and text on one row, the small trend chart under them, so captions get the full width (and may wrap).
  const body = (
    <CardContent>
      <Box sx={{ display: 'flex', gap: 2, alignItems: 'center' }}>
        <Box sx={{ width: 52, height: 52, borderRadius: 3, display: 'grid', placeItems: 'center', bgcolor: alpha(color, 0.14), color, flexShrink: 0, '& svg': { fontSize: 28 } }}>{icon}</Box>
        <Box sx={{ minWidth: 0, flex: 1 }}>
          <Typography variant="body2" color="text.secondary" sx={{ lineHeight: 1.4 }}>{label}</Typography>
          {loading ? <Skeleton width={80} height={40} /> : <Typography sx={{ fontSize: { xs: 26, xl: 28 }, fontWeight: 700, lineHeight: 1.2, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }} title={value}>{value}</Typography>}
          {sub && <Typography variant="body2" color="text.secondary" sx={{ lineHeight: 1.4 }}>{sub}</Typography>}
        </Box>
      </Box>
      {spark && <Box sx={{ mt: 1, display: 'flex', justifyContent: 'flex-end' }}><Sparkline values={spark} color={color} width={120} /></Box>}
    </CardContent>
  );
  return (
    <Card sx={{ borderTop: 3, borderTopColor: color, transition: 'transform .15s, box-shadow .15s', ...(to && { '&:hover': { transform: 'translateY(-2px)', boxShadow: 4 } }) }}>
      {to ? <Box component={RouterLink} to={to} sx={{ color: 'inherit', textDecoration: 'none', display: 'block' }}>{body}</Box> : body}
    </Card>
  );
}

function Panel({ title, subtitle, action, children }: { title: string; subtitle?: string; action?: ReactNode; children: ReactNode }) {
  return (
    <Card>
      <CardContent>
        <Stack direction="row" sx={{ justifyContent: 'space-between', alignItems: 'flex-start', mb: 1.5 }}>
          <Box>
            <Typography variant="h4" component="h2">{title}</Typography>
            {subtitle && <Typography variant="body2" color="text.secondary">{subtitle}</Typography>}
          </Box>
          {action}
        </Stack>
        {children}
      </CardContent>
    </Card>
  );
}

function Rows() {
  return <Stack spacing={1}>{[0, 1, 2].map((i) => <Skeleton key={i} variant="rounded" height={48} />)}</Stack>;
}
