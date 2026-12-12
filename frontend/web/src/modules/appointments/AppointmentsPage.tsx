import { useState } from 'react';
import { Link as RouterLink, useNavigate, useSearchParams } from 'react-router-dom';
import {
  Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, Menu, MenuItem, Paper, Snackbar, Stack,
  TextField, Typography,
} from '@mui/material';
import ChevronLeft from '@mui/icons-material/ChevronLeft';
import ChevronRight from '@mui/icons-material/ChevronRight';
import MoreVert from '@mui/icons-material/MoreVert';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { Can, useCan } from '@/permissions/Can';
import WhatsApp from '@mui/icons-material/WhatsApp';
import { cashApi } from '@/modules/cashdesk/cashApi';
import { EntryDialog } from '@/modules/cashdesk/EntryDialog';
import { patientApi } from '@/modules/patients/patientApi';
import { waLink } from '@/services/whatsapp';
import type { Appointment, AppointmentStatus } from '@/types/api';
import { addDays, appointmentsApi, dateIn, timeIn, todayIn } from './appointmentsApi';
import { BookAppointmentDialog } from './BookAppointmentDialog';
import { formatMoney } from '@/modules/payments/money';

const STATUS_COLOR: Record<AppointmentStatus, 'default' | 'primary' | 'success' | 'warning' | 'error'> = {
  PENDING_PAYMENT: 'warning', BOOKED: 'primary', CHECKED_IN: 'warning', COMPLETED: 'success', CANCELLED: 'default', NO_SHOW: 'error',
};

export function AppointmentsPage() {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const zone = clinic?.timezone ?? 'UTC';
  const [params] = useSearchParams();
  const [date, setDate] = useState(() => {
    const d = params.get('date');
    return d && /^\d{4}-\d{2}-\d{2}$/.test(d) ? d : todayIn(zone);
  });
  const [doctorId, setDoctorId] = useState('');
  const [booking, setBooking] = useState(false);
  const [rescheduling, setRescheduling] = useState<Appointment | null>(null);
  const [cancelling, setCancelling] = useState<Appointment | null>(null);
  const [menu, setMenu] = useState<{ el: HTMLElement; a: Appointment } | null>(null);
  const [toast, setToast] = useState<string | null>(null);
  const canUpdate = useCan('APPOINTMENT_UPDATE');
  const canStartVisit = useCan('MEDICAL_HISTORY_CREATE');
  const canCash = useCan('CASH_MANAGE');
  const canSeeCash = useCan('CASH_VIEW');
  const canSeePatient = useCan('PATIENT_VIEW');
  const [collecting, setCollecting] = useState<Appointment | null>(null);
  const { organization } = useWorkspace();

  const doctors = useQuery({ queryKey: ['doctors', clinic?.id], queryFn: () => appointmentsApi.doctors(clinic!.id), enabled: !!clinic });
  const agenda = useQuery({
    queryKey: ['agenda', clinic?.id, date, doctorId], queryFn: () => appointmentsApi.agenda(date, date, doctorId), enabled: !!clinic,
    refetchInterval: 30_000,
  });
  const refresh = () => { void qc.invalidateQueries({ queryKey: ['agenda', clinic?.id] }); void qc.invalidateQueries({ queryKey: ['availability'] }); };

  const action = useMutation({
    mutationFn: async ({ kind, a }: { kind: 'checkIn' | 'noShow' | 'startVisit'; a: Appointment }) => {
      if (kind === 'startVisit') return appointmentsApi.startVisit(a.id);
      return kind === 'checkIn' ? appointmentsApi.checkIn(a.id) : appointmentsApi.noShow(a.id);
    },
    onSuccess: (r, v) => {
      refresh();
      if (v.kind === 'startVisit' && 'visitId' in r) navigate(`/patients/${v.a.patientId}/visits/${r.visitId}`);
    },
  });

  const flip = i18n.dir() === 'rtl' ? { transform: 'scaleX(-1)' } : undefined;
  const rows = agenda.data ?? [];
  const ids = rows.filter((a) => a.status !== 'CANCELLED' && a.status !== 'PENDING_PAYMENT').map((a) => a.id);
  const paid = useQuery({
    queryKey: ['paid-appointments', clinic?.id, ids.join(',')], queryFn: () => cashApi.paidAppointments(ids),
    enabled: canSeeCash && ids.length > 0,
  });

  /** Opens WhatsApp with a ready reminder for this patient — works without any WhatsApp setup. */
  const whatsapp = async (a: Appointment) => {
    const win = window.open('', '_blank'); // open now so the browser doesn't block it after the lookup
    try {
      const p = await patientApi.get(a.patientId);
      const when = `${dateIn(a.startAt, zone, i18n.language)} ${timeIn(a.startAt, zone, i18n.language)}`;
      const text = t('appointments.waReminder', { name: p.demographics.fullName, doctor: a.doctorName ?? '', clinic: clinic?.name ?? '', when });
      const link = waLink(p.demographics.phone, text, organization?.countryCode ?? 'EG');
      if (link && win) win.location.href = link;
      else { win?.close(); setToast(t('appointments.noPhone')); }
    } catch {
      win?.close();
      setToast(t('appointments.noPhone'));
    }
  };

  return (
    <>
      <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 2, alignItems: 'center', mb: 3 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('appointments.title')}</Typography>
        <Button component={RouterLink} to="/schedule">{t('appointments.workingHours')}</Button>
        <Can perform="APPOINTMENT_CREATE"><Button variant="contained" onClick={() => setBooking(true)}>{t('appointments.book')}</Button></Can>
      </Box>

      <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 1.5, alignItems: 'center', mb: 2 }}>
        <IconButton aria-label={t('appointments.prevDay')} onClick={() => setDate(addDays(date, -1))}><ChevronLeft sx={flip} /></IconButton>
        <TextField type="date" fullWidth={false} value={date} onChange={(e) => e.target.value && setDate(e.target.value)} sx={{ width: 180 }} />
        <IconButton aria-label={t('appointments.nextDay')} onClick={() => setDate(addDays(date, 1))}><ChevronRight sx={flip} /></IconButton>
        <Button onClick={() => setDate(todayIn(zone))}>{t('appointments.today')}</Button>
        <TextField slotProps={{ inputLabel: { shrink: true }, select: { displayEmpty: true } }} select fullWidth={false} label={t('appointments.doctor')} value={doctorId} onChange={(e) => setDoctorId(e.target.value)}
          sx={{ minWidth: 220 }}>
          <MenuItem value="">{t('appointments.allDoctors')}</MenuItem>
          {(doctors.data ?? []).map((d) => <MenuItem key={d.userId} value={d.userId}>{d.displayName}</MenuItem>)}
        </TextField>
        <Typography color="text.secondary" sx={{ ml: 'auto' }}>{dateIn(`${date}T12:00:00Z`, 'UTC', i18n.language)}</Typography>
      </Box>

      <ErrorAlert error={agenda.error ?? action.error} onRetry={() => agenda.refetch()} />
      {agenda.isSuccess && rows.length === 0 && (
        <Paper variant="outlined" sx={{ p: 4, borderRadius: 2.5, color: 'text.secondary' }}>{t('appointments.emptyDay')}</Paper>
      )}
      <Stack spacing={1}>
        {rows.map((a) => (
          <Paper key={a.id} variant="outlined" sx={{ p: 1.5, borderRadius: 2, display: 'flex', gap: 2, alignItems: 'center', flexWrap: 'wrap',
            opacity: a.status === 'CANCELLED' || a.status === 'NO_SHOW' ? 0.6 : 1 }}>
            <Box sx={{ minWidth: 72 }}>
              <Typography sx={{ fontWeight: 700 }}><bdi>{timeIn(a.startAt, zone, i18n.language)}</bdi></Typography>
              <Typography variant="body2" color="text.secondary"><bdi>{timeIn(a.endAt, zone, i18n.language)}</bdi></Typography>
            </Box>
            <Box sx={{ flex: 1, minWidth: 180 }}>
              <Typography component={RouterLink} to={`/patients/${a.patientId}`} sx={{ fontWeight: 600, color: 'text.primary', textDecoration: 'none' }}>
                {a.patientName}
              </Typography>
              <Typography variant="body2" color="text.secondary">
                <bdi>{a.medicalRecordNumber}</bdi>{a.reason && ` · ${a.reason}`}{!doctorId && a.doctorName && ` · ${a.doctorName}`}
              </Typography>
            </Box>
            {a.source === 'PATIENT_PORTAL' && <Chip size="small" variant="outlined" label={t('appointments.online')} />}
            {a.priceMinor != null && a.currency && (
              <Chip size="small" color={a.onlineDiscountPercent ? 'success' : 'default'} variant="outlined"
                label={a.onlineDiscountPercent
                  ? t('appointments.onlinePrice', { price: formatMoney(a.priceMinor, a.currency, i18n.language), percent: a.onlineDiscountPercent })
                  : formatMoney(a.priceMinor, a.currency, i18n.language)} />
            )}
            <Chip size="small" color={STATUS_COLOR[a.status]} variant={a.status === 'BOOKED' ? 'outlined' : 'filled'} label={t(`appointments.status.${a.status}`)} />
            {paid.data?.[a.id] != null && (
              <Chip size="small" color="success" label={t('cash.paidChip', { number: paid.data[a.id] })} onClick={() => navigate('/cash')} />
            )}
            {canCash && paid.isSuccess && paid.data?.[a.id] == null && ['BOOKED', 'CHECKED_IN', 'COMPLETED'].includes(a.status) && (
              <Button size="small" onClick={() => setCollecting(a)}>{t('cash.collect')}</Button>
            )}
            {canSeePatient && (a.status === 'BOOKED' || a.status === 'CHECKED_IN') && (
              <IconButton size="small" color="success" aria-label={t('appointments.whatsappRemind')} title={t('appointments.whatsappRemind')} onClick={() => void whatsapp(a)}>
                <WhatsApp fontSize="small" />
              </IconButton>
            )}
            {a.status === 'BOOKED' && canUpdate && (
              <Button size="small" variant="outlined" onClick={() => action.mutate({ kind: 'checkIn', a })}>{t('appointments.checkIn')}</Button>
            )}
            {(a.status === 'BOOKED' || a.status === 'CHECKED_IN') && canStartVisit && (
              <Button size="small" variant={a.status === 'CHECKED_IN' ? 'contained' : 'text'} onClick={() => action.mutate({ kind: 'startVisit', a })}>
                {t('appointments.startVisit')}
              </Button>
            )}
            {a.status === 'COMPLETED' && a.visitId && (
              <Button size="small" component={RouterLink} to={`/patients/${a.patientId}/visits/${a.visitId}`}>{t('appointments.openVisit')}</Button>
            )}
            {(a.status === 'BOOKED' || a.status === 'CHECKED_IN') && canUpdate && (
              <IconButton size="small" aria-label={t('clinical.actions')} onClick={(e) => setMenu({ el: e.currentTarget, a })}><MoreVert fontSize="small" /></IconButton>
            )}
          </Paper>
        ))}
      </Stack>

      <Menu anchorEl={menu?.el} open={!!menu} onClose={() => setMenu(null)}>
        {menu?.a.status === 'BOOKED' && <MenuItem onClick={() => { setRescheduling(menu.a); setMenu(null); }}>{t('appointments.reschedule')}</MenuItem>}
        {menu?.a.status === 'BOOKED' && <MenuItem onClick={() => { action.mutate({ kind: 'noShow', a: menu.a }); setMenu(null); }}>{t('appointments.markNoShow')}</MenuItem>}
        <MenuItem sx={{ color: 'error.main' }} onClick={() => { setCancelling(menu!.a); setMenu(null); }}>{t('appointments.cancel')}</MenuItem>
      </Menu>

      {booking && <BookAppointmentDialog initialDate={date} doctorId={doctorId || undefined} onClose={() => setBooking(false)}
        onBooked={() => { setBooking(false); refresh(); setToast(t('appointments.booked')); }} />}
      {rescheduling && <BookAppointmentDialog reschedule={rescheduling} initialDate={date} onClose={() => setRescheduling(null)}
        onBooked={() => { setRescheduling(null); refresh(); setToast(t('appointments.rescheduled')); }} />}
      {collecting && clinic && (
        <EntryDialog currency={collecting.currency ?? clinic.currency} onClose={() => setCollecting(null)}
          prefill={{ type: 'INCOME', amountMinor: collecting.priceMinor ?? undefined, appointmentId: collecting.id, patientId: collecting.patientId, patientName: collecting.patientName, doctorName: collecting.doctorName }}
          onSaved={(e) => { setCollecting(null); void qc.invalidateQueries({ queryKey: ['paid-appointments'] }); navigate(`/cash/receipts/${e.id}`); }} />
      )}
      {cancelling && <CancelDialog a={cancelling} onClose={() => setCancelling(null)} onDone={() => { setCancelling(null); refresh(); }} />}
      <Snackbar open={!!toast} autoHideDuration={3000} onClose={() => setToast(null)} message={toast} />
    </>
  );
}

function CancelDialog({ a, onClose, onDone }: { a: Appointment; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation();
  const [reason, setReason] = useState('');
  const m = useMutation({ mutationFn: () => appointmentsApi.cancel(a.id, reason), onSuccess: onDone });
  return (
    <Dialog open onClose={onClose} maxWidth="xs" fullWidth>
      <DialogTitle>{t('appointments.cancelTitle', { name: a.patientName })}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={m.error} />
          <TextField label={t('appointments.cancelReason')} value={reason} onChange={(e) => setReason(e.target.value)} autoFocus />
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.back')}</Button>
        <Button color="error" variant="contained" onClick={() => m.mutate()} disabled={m.isPending} loading={m.isPending}>{t('appointments.cancel')}</Button>
      </DialogActions>
    </Dialog>
  );
}
