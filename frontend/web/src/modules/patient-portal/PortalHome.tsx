import { Box, Button, Card, CardActionArea, CardContent, Chip, Stack, Typography } from '@mui/material';
import ChildCareOutlined from '@mui/icons-material/ChildCareOutlined';
import FavoriteBorderOutlined from '@mui/icons-material/FavoriteBorderOutlined';
import FaceRetouchingNaturalOutlined from '@mui/icons-material/FaceRetouchingNaturalOutlined';
import MedicalServicesOutlined from '@mui/icons-material/MedicalServicesOutlined';
import VisibilityOutlined from '@mui/icons-material/VisibilityOutlined';
import WomanOutlined from '@mui/icons-material/WomanOutlined';
import { Link as RouterLink } from 'react-router-dom';
import { useMutation, useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { appointmentsApi } from '@/modules/appointments/appointmentsApi';
import { goToCheckout, paymentsApi } from '@/modules/payments/paymentsApi';
import { formatMoney } from '@/modules/payments/money';
import { invoiceApi } from '@/modules/invoicing/invoicingApi';

const SPECIALTIES = [
  { code: 'GENERAL_PRACTICE', icon: <MedicalServicesOutlined /> },
  { code: 'PEDIATRICS', icon: <ChildCareOutlined /> },
  { code: 'CARDIOLOGY', icon: <FavoriteBorderOutlined /> },
  { code: 'DERMATOLOGY', icon: <FaceRetouchingNaturalOutlined /> },
  { code: 'GYNECOLOGY', icon: <WomanOutlined /> },
  { code: 'OPHTHALMOLOGY', icon: <VisibilityOutlined /> },
];

/** Portal home for phones: next appointment (with Pay now), the coming 7 days, money owed and specialties to book. */
export function PortalHome() {
  const { t, i18n } = useTranslation();
  const appts = useQuery({ queryKey: ['my-appointments'], queryFn: appointmentsApi.myAppointments });
  const bills = useQuery({ queryKey: ['my-invoices'], queryFn: invoiceApi.mine, retry: false });
  const pay = useMutation({ mutationFn: (id: string) => paymentsApi.resumeAppointment(id), onSuccess: (r) => r.checkoutUrl && goToCheckout(r.checkoutUrl) });
  const now = Date.now();
  const upcoming = (appts.data ?? []).filter((a) => new Date(a.startAt).getTime() > now && ['BOOKED', 'CHECKED_IN', 'PENDING_PAYMENT'].includes(a.status))
    .sort((a, b) => a.startAt.localeCompare(b.startAt));
  const next = upcoming[0];
  const locale = i18n.language === 'ar' ? 'ar-EG' : 'en-GB';
  const days = Array.from({ length: 7 }, (_, i) => { const d = new Date(); d.setDate(d.getDate() + i); return d; });
  const key = (d: Date) => d.toISOString().slice(0, 10);
  const busy = new Set(upcoming.map((a) => key(new Date(a.startAt))));
  return (
    <Stack spacing={2} sx={{ mb: 3 }}>
      {next && (
        <Card sx={{ bgcolor: 'primary.main', color: 'primary.contrastText' }}>
          <CardContent>
            <Typography variant="body2" sx={{ opacity: 0.85 }}>{t('portalHome.next')}</Typography>
            <Typography variant="h4" component="p" sx={{ mt: 0.5 }}>
              {new Date(next.startAt).toLocaleString(locale, { weekday: 'long', day: 'numeric', month: 'long', hour: 'numeric', minute: '2-digit' })}
            </Typography>
            <Typography sx={{ opacity: 0.9 }}>{next.doctorName} · {next.clinicName}</Typography>
            {next.status === 'PENDING_PAYMENT' && (
              <Button variant="contained" color="inherit" sx={{ mt: 1.5, color: 'primary.main' }} loading={pay.isPending} onClick={() => pay.mutate(next.id)}>
                {t('portalHome.payNow')}{next.priceMinor && next.currency ? ` · ${formatMoney(next.priceMinor, next.currency, i18n.language)}` : ''}
              </Button>
            )}
          </CardContent>
        </Card>
      )}
      <Box sx={{ display: 'grid', gridTemplateColumns: 'repeat(7, 1fr)', gap: 0.75 }} aria-label={t('portalHome.week')}>
        {days.map((d) => (
          <Box key={key(d)} sx={{ textAlign: 'center', py: 1, borderRadius: 2, bgcolor: busy.has(key(d)) ? 'primary.main' : 'action.hover', color: busy.has(key(d)) ? 'primary.contrastText' : 'text.primary' }}>
            <Typography variant="caption" sx={{ display: 'block' }}>{d.toLocaleDateString(locale, { weekday: 'short' })}</Typography>
            <Typography sx={{ fontWeight: 700 }}>{d.toLocaleDateString(locale, { day: 'numeric' })}</Typography>
          </Box>
        ))}
      </Box>
      {bills.data && bills.data.balanceMinor > 0 && bills.data.currency && (
        <Card variant="outlined"><CardContent sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
          <Typography sx={{ flex: 1 }}>{t('portalHome.owed', { amount: formatMoney(bills.data.balanceMinor, bills.data.currency, i18n.language) })}</Typography>
          {bills.data.overdueMinor > 0 && <Chip color="error" size="small" label={t('invoices.overdue')} />}
        </CardContent></Card>
      )}
      <Typography variant="h6" component="h2">{t('portalHome.book')}</Typography>
      <Box sx={{ display: 'grid', gap: 1, gridTemplateColumns: 'repeat(auto-fill, minmax(140px, 1fr))' }}>
        {SPECIALTIES.map((s) => (
          <Card key={s.code} variant="outlined">
            <CardActionArea component={RouterLink} to={`/me/find-clinic?specialty=${s.code}`} sx={{ p: 1.5, display: 'flex', flexDirection: 'column', gap: 0.5 }}>
              <Box sx={{ color: 'primary.main' }}>{s.icon}</Box>
              <Typography variant="body2" sx={{ textAlign: 'center' }}>{t(`specialties.${s.code}`)}</Typography>
            </CardActionArea>
          </Card>
        ))}
      </Box>
    </Stack>
  );
}
