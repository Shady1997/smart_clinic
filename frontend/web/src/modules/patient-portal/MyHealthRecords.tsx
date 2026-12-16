import { Link as RouterLink } from 'react-router-dom';
import { Box, Button, Card, CardContent, Chip, Stack, Typography } from '@mui/material';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { formatDate } from '@/components/format';
import { chartingApi } from '@/modules/charting/chartingApi';

/** My vaccinations (and my children's), from every clinic that recorded them. */
export function MyVaccinations() {
  const { t, i18n } = useTranslation();
  const q = useQuery({ queryKey: ['my-vaccinations'], queryFn: chartingApi.myVaccines, retry: false });
  const people = (q.data ?? []).filter((p) => p.records.length > 0);
  if (people.length === 0) return null;
  return (
    <Card><CardContent>
      <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('portalHealth.vaccines')}</Typography>
      {people.map((p) => (
        <Box key={p.patientId + p.clinicId} sx={{ py: 1, borderTop: 1, borderColor: 'divider' }}>
          <Typography sx={{ fontWeight: 700 }}>{p.self ? t('portalHealth.me') : p.name} <Typography component="span" variant="body2" color="text.secondary">· {p.clinicName}</Typography></Typography>
          <Stack direction="row" sx={{ gap: 0.75, flexWrap: 'wrap', mt: 0.5 }}>
            {p.records.map((r) => <Chip key={r.id} size="small" variant="outlined" label={`${r.name} ${r.doseNumber} · ${formatDate(r.givenOn, i18n.language)}`} />)}
          </Stack>
        </Box>
      ))}
    </CardContent></Card>
  );
}

/** Referral letters my doctors issued, to print or show at the next doctor. */
export function MyReferrals() {
  const { t, i18n } = useTranslation();
  const q = useQuery({ queryKey: ['my-referrals'], queryFn: chartingApi.myReferrals, retry: false });
  if (!q.data || q.data.length === 0) return null;
  return (
    <Card><CardContent>
      <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('portalHealth.referrals')}</Typography>
      {q.data.map((r) => (
        <Stack key={r.id} direction="row" sx={{ alignItems: 'center', gap: 1, py: 1, borderTop: 1, borderColor: 'divider' }}>
          <Box sx={{ flex: 1 }}>
            <Typography>{[r.toSpecialty, r.toName, r.toFacility].filter(Boolean).join(' · ')}</Typography>
            <Typography variant="body2" color="text.secondary">{formatDate(r.issuedAt, i18n.language)}{r.doctorName && ` · ${r.doctorName}`}</Typography>
          </Box>
          <Button component={RouterLink} to={`/me/referrals/${r.id}`} target="_blank">{t('referrals.print')}</Button>
        </Stack>
      ))}
    </CardContent></Card>
  );
}
