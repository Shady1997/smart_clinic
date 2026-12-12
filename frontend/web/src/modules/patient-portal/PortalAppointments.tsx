import { useEffect, useState } from 'react';
import {
  Box, Button, Card, CardContent, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem, Stack, TextField, Typography,
} from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import type { BookingResult, ClinicConnection, DoctorView, Slot } from '@/types/api';
import { formatMoney } from '@/modules/payments/money';
import { goToCheckout, paymentsApi } from '@/modules/payments/paymentsApi';
import { STATUS_COLOR } from '@/modules/payments/PaymentsPage';
import { loyaltyApi, pointsQuote } from '@/modules/loyalty/loyaltyApi';
import { appointmentsApi, dateIn, timeIn, todayIn } from '@/modules/appointments/appointmentsApi';
import { SlotPicker } from '@/modules/appointments/SlotPicker';

/** Clinics don't expose a time zone to connected patients yet; Cairo is the launch market default (blueprint 18). */
const DEFAULT_ZONE = 'Africa/Cairo';

/** Where a booking goes: a clinic the patient is connected to, or one found in the directory. */
export interface BookingTarget {
  clinicId: string;
  clinicName?: string;
  timezone?: string;
  /** The patient isn't connected yet: booking shares their profile with the clinic, so ask for consent. */
  needsConsent: boolean;
  /** When needsConsent is a guess: asks the server whether the patient is already connected (then no consent box). */
  checkConnected?: () => Promise<boolean>;
  /** Pre-select this doctor (e.g. "Book" on a doctor's card). */
  initialDoctorId?: string;
  /** Offer WhatsApp confirmations and reminders from this clinic. */
  offerWhatsapp?: boolean;
  loadDoctors: () => Promise<DoctorView[]>;
  loadAvailability: (doctorId: string, from: string, to: string) => Promise<Slot[]>;
  book: (doctorId: string, startAt: string, reason: string | undefined, consent: boolean, idempotencyKey: string, whatsapp: boolean,
    redeemPoints: number) => Promise<BookingResult>;
}

/** Fee line: the online price, the regular fee struck through, and the saving. */
export function DoctorPrice({ d }: { d: DoctorView }) {
  const { t, i18n } = useTranslation();
  if (!d.consultationFeeMinor || !d.currency) return null;
  const money = (v: number) => formatMoney(v, d.currency!, i18n.language);
  const discounted = d.onlineDiscountPercent > 0 && d.onlinePriceMinor < d.consultationFeeMinor;
  return (
    <Box sx={{ display: 'flex', gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
      <Typography component="span">{t('payments.fee')}:</Typography>
      {discounted && <Typography component="span" color="text.secondary" sx={{ textDecoration: 'line-through' }}>{money(d.consultationFeeMinor)}</Typography>}
      <Typography component="span" sx={{ fontWeight: 700 }}>{money(discounted ? d.onlinePriceMinor : d.consultationFeeMinor)}</Typography>
      {discounted && (
        <Chip size="small" color="success" label={t('directory.saveOnline', { percent: d.onlineDiscountPercent, amount: money(d.consultationFeeMinor - d.onlinePriceMinor) })} />
      )}
      <Typography component="span" variant="body2" color="text.secondary">
        {d.requirePrepayment ? t('payments.payNowToConfirm') : t('payments.payAtClinic')}
      </Typography>
    </Box>
  );
}

export function BookingDialog({ target, onClose, onBooked }: { target: BookingTarget; onClose: () => void; onBooked: () => void }) {
  const { t, i18n } = useTranslation();
  const zone = target.timezone || DEFAULT_ZONE;
  const doctors = useQuery({ queryKey: ['booking-doctors', target.clinicId, target.needsConsent], queryFn: target.loadDoctors });
  const [doctor, setDoctor] = useState(target.initialDoctorId ?? '');
  const [whatsapp, setWhatsapp] = useState(false);
  const connected = useQuery({ queryKey: ['booking-connected', target.clinicId], queryFn: target.checkConnected ?? (() => Promise.resolve(false)), enabled: !!target.checkConnected });
  const needsConsent = target.needsConsent && connected.data !== true;
  const [date, setDate] = useState(todayIn(zone));
  const [slot, setSlot] = useState<string | undefined>();
  const [reason, setReason] = useState('');
  const [consent, setConsent] = useState(false);
  const [idempotencyKey] = useState(() => crypto.randomUUID());
  useEffect(() => { if (!doctor && doctors.data?.length === 1) setDoctor(doctors.data[0].userId); }, [doctors.data, doctor]);
  const selected = doctors.data?.find((d) => d.userId === doctor);
  // Points the patient has at this clinic (only if they are already its patient and it runs a points program).
  const points = useQuery({ queryKey: ['my-loyalty'], queryFn: loyaltyApi.mine, retry: false, staleTime: 30_000 });
  const mine = points.data?.find((x) => x.clinicId === target.clinicId);
  const [usePoints, setUsePoints] = useState(false);
  const price = selected ? (selected.onlineDiscountPercent > 0 ? selected.onlinePriceMinor : selected.consultationFeeMinor) : 0;
  const quote = mine && mine.program.onlineRedemption ? pointsQuote(mine.program, mine.points, mine.points, price) : { points: 0, discountMinor: 0 };
  const m = useMutation({
    mutationFn: () => target.book(doctor, slot!, reason || undefined, consent, idempotencyKey, whatsapp, usePoints ? quote.points : 0),
    onSuccess: (r) => { if (r.checkoutUrl) goToCheckout(r.checkoutUrl); else onBooked(); },
  });

  return (
    <Dialog open onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>{t('appointments.bookAt', { clinic: target.clinicName ?? '' })}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={m.error ?? doctors.error} />
          {doctors.isSuccess && doctors.data.length === 0 && <Typography color="text.secondary">{t('appointments.noOnlineBooking')}</Typography>}
          {(doctors.data?.length ?? 0) > 0 && (
            <TextField select label={t('appointments.doctor')} value={doctor} onChange={(e) => { setDoctor(e.target.value); setSlot(undefined); }}>
              {doctors.data!.map((d) => (
                <MenuItem key={d.userId} value={d.userId}>
                  {d.displayName}{d.position ? ` · ${t(`positions.${d.position}`)}` : ''}{d.onlineDiscountPercent > 0 ? ` · −${d.onlineDiscountPercent}%` : ''}
                </MenuItem>
              ))}
            </TextField>
          )}
          {selected && <DoctorPrice d={selected} />}
          {selected && quote.points > 0 && (
            <FormControlLabel
              control={<Checkbox checked={usePoints} onChange={(e) => setUsePoints(e.target.checked)} />}
              label={<Typography variant="body2">{t('loyalty.useOnBooking', {
                points: quote.points, amount: formatMoney(quote.discountMinor, selected.currency ?? mine?.currency ?? 'EGP', i18n.language),
                pay: formatMoney(price - quote.discountMinor, selected.currency ?? mine?.currency ?? 'EGP', i18n.language),
              })}</Typography>} />
          )}
          {doctor && (
            <SlotPicker queryKey={['booking-availability', target.clinicId, doctor]} zone={zone} date={date}
              onDate={(d) => { setDate(d); setSlot(undefined); }} value={slot} onChange={setSlot} minDate={todayIn(zone)}
              load={(f, to) => target.loadAvailability(doctor, f, to)} />
          )}
          <TextField label={t('appointments.reasonPatient')} value={reason} onChange={(e) => setReason(e.target.value)} />
          {needsConsent && (
            <FormControlLabel
              control={<Checkbox checked={consent} onChange={(e) => setConsent(e.target.checked)} />}
              label={<Typography variant="body2">{t('directory.consent', { clinic: target.clinicName ?? '' })}</Typography>} />
          )}
          {target.offerWhatsapp && (
            <FormControlLabel
              control={<Checkbox checked={whatsapp} onChange={(e) => setWhatsapp(e.target.checked)} />}
              label={<Typography variant="body2">{t('directory.whatsappOptIn')}</Typography>} />
          )}
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" onClick={() => m.mutate()} disabled={!doctor || !slot || m.isPending || (needsConsent && !consent)} loading={m.isPending}>
          {selected?.requirePrepayment ? t('payments.payAndBook') : t('appointments.confirmBook')}
        </Button>
      </DialogActions>
    </Dialog>
  );
}

/** Booking at a clinic the patient is already connected to. */
export function PortalBookDialog({ clinic, onClose, onBooked }: { clinic: ClinicConnection; onClose: () => void; onBooked: () => void }) {
  return (
    <BookingDialog onClose={onClose} onBooked={onBooked} target={{
      clinicId: clinic.clinicId, clinicName: clinic.clinicName, needsConsent: false,
      loadDoctors: () => appointmentsApi.myDoctors(clinic.clinicId),
      loadAvailability: (doctorId, from, to) => appointmentsApi.myAvailability(clinic.clinicId, doctorId, from, to),
      book: (doctorId, startAt, reason, _consent, key, _whatsapp, redeem) => appointmentsApi.myBook(clinic.clinicId, doctorId, startAt, reason, key, redeem),
    }} />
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
                <Typography variant="body2" color="text.secondary">
                  {a.doctorName} · {a.clinicName}
                  {a.priceMinor != null && a.currency && ` · ${formatMoney(a.priceMinor, a.currency, i18n.language)}`}
                  {!!a.onlineDiscountPercent && ` (${t('directory.discountApplied', { percent: a.onlineDiscountPercent })})`}
                </Typography>
              </Box>
              <Chip size="small" variant="outlined" color={a.status === 'PENDING_PAYMENT' ? 'warning' : 'default'} label={t(`appointments.status.${a.status}`)} />
              {a.status === 'PENDING_PAYMENT' && (
                <Button size="small" variant="contained" onClick={() => pay.mutate(a.id)} disabled={pay.isPending} loading={pay.isPending}>{t('payments.payNow')}</Button>
              )}
              {(a.status === 'BOOKED' || a.status === 'PENDING_PAYMENT') && (
                <Button size="small" color="error" onClick={() => cancel.mutate(a.id)} disabled={cancel.isPending} loading={cancel.isPending}>{t('appointments.cancel')}</Button>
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
