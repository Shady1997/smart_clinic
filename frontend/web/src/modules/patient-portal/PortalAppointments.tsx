import { useState } from 'react';
import {
  Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, TextField, Typography,
} from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import type { ClinicConnection } from '@/types/api';
import { formatMoney } from '@/modules/payments/money';
import { goToCheckout, paymentsApi } from '@/modules/payments/paymentsApi';
import { STATUS_COLOR } from '@/modules/payments/PaymentsPage';
import { appointmentsApi, dateIn, timeIn, todayIn } from '@/modules/appointments/appointmentsApi';
import { SlotPicker } from '@/modules/appointments/SlotPicker';

/** Clinics don't expose a time zone to patients yet; Cairo is the launch market default (blueprint 18). */
const DEFAULT_ZONE = 'Africa/Cairo';

export function PortalBookDialog({ clinic, onClose, onBooked }: { clinic: ClinicConnection; onClose: () => void; onBooked: () => void }) {
  const { t, i18n } = useTranslation();
  const zone = DEFAULT_ZONE;
  const doctors = useQuery({ queryKey: ['my-doctors', clinic.clinicId], queryFn: () => appointmentsApi.myDoctors(clinic.clinicId) });
  const [doctor, setDoctor] = useState('');
  const [date, setDate] = useState(todayIn(zone));
  const [slot, setSlot] = useState<string | undefined>();
  const [reason, setReason] = useState('');
  const [idempotencyKey] = useState(() => crypto.randomUUID());
  const selected = doctors.data?.find((d) => d.userId === doctor);
  const m = useMutation({
    mutationFn: () => appointmentsApi.myBook(clinic.clinicId, doctor, slot!, reason, idempotencyKey),
    onSuccess: (r) => { if (r.checkoutUrl) goToCheckout(r.checkoutUrl); else onBooked(); },
  });

  return (
    <Dialog open onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>{t('appointments.bookAt', { clinic: clinic.clinicName })}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={m.error ?? doctors.error} />
          {doctors.isSuccess && doctors.data.length === 0 && <Typography color="text.secondary">{t('appointments.noOnlineBooking')}</Typography>}
          {(doctors.data?.length ?? 0) > 0 && (
            <TextField select label={t('appointments.doctor')} value={doctor} onChange={(e) => { setDoctor(e.target.value); setSlot(undefined); }}>
              {doctors.data!.map((d) => <MenuItem key={d.userId} value={d.userId}>{d.displayName}</MenuItem>)}
            </TextField>
          )}
          {doctor && (
            <SlotPicker queryKey={['my-availability', clinic.clinicId, doctor]} zone={zone} date={date}
              onDate={(d) => { setDate(d); setSlot(undefined); }} value={slot} onChange={setSlot} minDate={todayIn(zone)}
              load={(f, to) => appointmentsApi.myAvailability(clinic.clinicId, doctor, f, to)} />
          )}
          <TextField label={t('appointments.reasonPatient')} value={reason} onChange={(e) => setReason(e.target.value)} />
          {selected && selected.consultationFeeMinor > 0 && selected.currency && (
            <Typography color={selected.requirePrepayment ? 'text.primary' : 'text.secondary'}>
              {t('payments.fee')}: <b>{formatMoney(selected.consultationFeeMinor, selected.currency, i18n.language)}</b>
              {selected.requirePrepayment ? ` · ${t('payments.payNowToConfirm')}` : ` · ${t('payments.payAtClinic')}`}
            </Typography>
          )}
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" onClick={() => m.mutate()} disabled={!doctor || !slot || m.isPending}>
          {selected?.requirePrepayment ? t('payments.payAndBook') : t('appointments.confirmBook')}
        </Button>
      </DialogActions>
    </Dialog>
  );
}

export function MyAppointments() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['my-appointments'], queryFn: appointmentsApi.myAppointments });
  const cancel = useMutation({ mutationFn: (id: string) => appointmentsApi.myCancel(id), onSuccess: () => qc.invalidateQueries({ queryKey: ['my-appointments'] }) });
  const pay = useMutation({
    mutationFn: (id: string) => paymentsApi.resumeAppointment(id),
    onSuccess: (r) => r.checkoutUrl && goToCheckout(r.checkoutUrl),
  });
  const now = Date.now();
  const upcoming = (q.data ?? []).filter((a) => new Date(a.startAt).getTime() > now && (a.status === 'BOOKED' || a.status === 'CHECKED_IN' || a.status === 'PENDING_PAYMENT'))
    .sort((a, b) => a.startAt.localeCompare(b.startAt));
  if (!q.data?.length) return null;
  return (
    <Card>
      <CardContent>
        <Typography variant="h4" component="h2" sx={{ mb: 1.5 }}>{t('appointments.myUpcoming')}</Typography>
        <ErrorAlert error={q.error ?? cancel.error ?? pay.error} />
        {upcoming.length === 0 && <Typography color="text.secondary">{t('appointments.noUpcoming')}</Typography>}
        <Stack spacing={1}>
          {upcoming.map((a) => (
            <Box key={a.id} sx={{ display: 'flex', gap: 2, alignItems: 'center', flexWrap: 'wrap' }}>
              <Box sx={{ flex: 1, minWidth: 200 }}>
                <Typography sx={{ fontWeight: 600 }}>
                  {dateIn(a.startAt, a.timezone, i18n.language)} · <bdi>{timeIn(a.startAt, a.timezone, i18n.language)}</bdi>
                </Typography>
                <Typography variant="body2" color="text.secondary">{a.doctorName} · {a.clinicName}</Typography>
              </Box>
              <Chip size="small" variant="outlined" color={a.status === 'PENDING_PAYMENT' ? 'warning' : 'default'} label={t(`appointments.status.${a.status}`)} />
              {a.status === 'PENDING_PAYMENT' && (
                <Button size="small" variant="contained" onClick={() => pay.mutate(a.id)} disabled={pay.isPending}>{t('payments.payNow')}</Button>
              )}
              {(a.status === 'BOOKED' || a.status === 'PENDING_PAYMENT') && (
                <Button size="small" color="error" onClick={() => cancel.mutate(a.id)} disabled={cancel.isPending}>{t('appointments.cancel')}</Button>
              )}
            </Box>
          ))}
        </Stack>
      </CardContent>
    </Card>
  );
}


export function MyPayments() {
  const { t, i18n } = useTranslation();
  const q = useQuery({ queryKey: ['my-payments'], queryFn: paymentsApi.mine });
  const rows = (q.data ?? []).filter((p) => p.status !== 'CREATED');
  if (!rows.length) return null;
  return (
    <Card>
      <CardContent>
        <Typography variant="h4" component="h2" sx={{ mb: 1.5 }}>{t('payments.myPayments')}</Typography>
        <Stack spacing={1}>
          {rows.map((p) => (
            <Box key={p.id} sx={{ display: 'flex', gap: 2, alignItems: 'center', flexWrap: 'wrap' }}>
              <Box sx={{ flex: 1, minWidth: 200 }}>
                <Typography sx={{ fontWeight: 600 }}>{formatMoney(p.amountMinor, p.currency, i18n.language, p.currencyDigits)}</Typography>
                <Typography variant="body2" color="text.secondary">
                  {p.clinicName} · {dateIn(p.paidAt ?? p.createdAt, 'Africa/Cairo', i18n.language)}
                  {p.refundedMinor > 0 && ` · ${t('payments.refunded')} ${formatMoney(p.refundedMinor, p.currency, i18n.language, p.currencyDigits)}`}
                </Typography>
              </Box>
              <Chip size="small" variant="outlined" color={STATUS_COLOR[p.status]} label={t(`payments.statusValue.${p.status}`)} />
            </Box>
          ))}
        </Stack>
      </CardContent>
    </Card>
  );
}
