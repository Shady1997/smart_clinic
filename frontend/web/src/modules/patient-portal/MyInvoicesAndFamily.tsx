import { useState } from 'react';
import { Box, Button, Card, CardContent, Chip, Stack, Typography } from '@mui/material';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { formatDate } from '@/components/format';
import { appointmentsApi } from '@/modules/appointments/appointmentsApi';
import { familyApi, type Dependent } from '@/modules/family/familyApi';
import { invoiceApi } from '@/modules/invoicing/invoicingApi';
import { statusColor } from '@/modules/invoicing/InvoiceEditor';
import { formatMoney } from '@/modules/payments/money';
import { BookingDialog } from './PortalAppointments';

/** My invoices from every clinic, with what is still to pay. */
export function MyInvoices() {
  const { t, i18n } = useTranslation();
  const q = useQuery({ queryKey: ['my-invoices'], queryFn: invoiceApi.mine, retry: false });
  if (!q.data || q.data.invoices.length === 0) return null;
  const money = (v: number, c: string) => formatMoney(v, c, i18n.language);
  return (
    <Card><CardContent>
      <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('portalInvoices.title')}</Typography>
      {q.data.currency && <Typography color="text.secondary" sx={{ mb: 1 }}>{t('portalInvoices.balance', { amount: money(q.data.balanceMinor, q.data.currency) })}</Typography>}
      {q.data.invoices.map((i) => (
        <Stack key={i.id} direction="row" sx={{ alignItems: 'center', gap: 1, py: 1, borderTop: 1, borderColor: 'divider' }}>
          <Box sx={{ flex: 1 }}>
            <Typography><bdi dir="ltr">{i.number}</bdi> · {formatDate(i.issuedAt, i18n.language)}</Typography>
            <Typography variant="body2" color="text.secondary">{i.lines.map((l) => l.description).join('، ')}</Typography>
          </Box>
          <Typography sx={{ fontWeight: 600 }}>{money(i.totalMinor, i.currency)}</Typography>
          <Chip size="small" color={statusColor(i.status)} label={t(`invoices.status.${i.status}`)} />
        </Stack>
      ))}
      <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>{t('portalInvoices.payAtClinic')}</Typography>
    </CardContent></Card>
  );
}

/** Family members the clinic linked to my account: their next appointments, and booking for them. */
export function MyFamily() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['my-family'], queryFn: familyApi.mine, retry: false });
  const [booking, setBooking] = useState<Dependent | null>(null);
  if (!q.data || q.data.length === 0) return null;
  return (
    <Card><CardContent>
      <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('family.myFamily')}</Typography>
      {q.data.map((d) => (
        <Box key={`${d.clinicId}-${d.patientId}`} sx={{ py: 1, borderTop: 1, borderColor: 'divider' }}>
          <Stack direction="row" sx={{ alignItems: 'center', gap: 1 }}>
            <Box sx={{ flex: 1 }}>
              <Typography sx={{ fontWeight: 600 }}>{d.name}</Typography>
              <Typography variant="body2" color="text.secondary">{t(`family.relationship.${d.relationship}`)} · {d.clinicName}</Typography>
            </Box>
            <Button size="small" variant="outlined" onClick={() => setBooking(d)}>{t('family.bookFor')}</Button>
          </Stack>
          {d.upcoming.map((a) => (
            <Typography key={a.id} variant="body2" sx={{ mt: 0.5 }}>• {formatDate(a.startAt, i18n.language)} {new Date(a.startAt).toLocaleTimeString(i18n.language === 'ar' ? 'ar-EG' : 'en-GB', { hour: 'numeric', minute: '2-digit' })} — {a.doctorName}</Typography>
          ))}
        </Box>
      ))}
      {booking && (
        <BookingDialog onClose={() => setBooking(null)} onBooked={() => { setBooking(null); void qc.invalidateQueries({ queryKey: ['my-family'] }); }} target={{
          clinicId: booking.clinicId, clinicName: `${booking.clinicName ?? ''} — ${booking.name}`, needsConsent: false,
          loadDoctors: () => appointmentsApi.myDoctors(booking.clinicId),
          loadAvailability: (doctorId, from, to) => appointmentsApi.myAvailability(booking.clinicId, doctorId, from, to),
          book: (doctorId, startAt, reason, _c, key) => appointmentsApi.myBook(booking.clinicId, doctorId, startAt, reason, key, 0, booking.patientId),
        }} />
      )}
    </CardContent></Card>
  );
}
