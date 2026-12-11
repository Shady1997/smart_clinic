import { useState } from 'react';
import { Link as RouterLink, useNavigate, useSearchParams } from 'react-router-dom';
import {
  Alert, Avatar, Box, Button, Card, CardActions, CardContent, Chip, FormControlLabel, MenuItem, Pagination, Skeleton, Snackbar,
  Stack, Switch, TextField, Typography,
} from '@mui/material';
import ArrowBack from '@mui/icons-material/ArrowBack';
import LocationOnOutlined from '@mui/icons-material/LocationOnOutlined';
import LocalOfferOutlined from '@mui/icons-material/LocalOfferOutlined';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatMoney } from '@/modules/payments/money';
import { SpecialtyField } from '@/modules/specialty/SpecialtyField';
import { BookingDialog } from '@/modules/patient-portal/PortalAppointments';
import type { DirectoryClinic } from '@/types/api';
import { directoryApi } from './directoryApi';

/** Patients find clinics by city, area and specialty and book a free time — with the doctor's online discount. */
export function FindClinicPage() {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const [params, setParams] = useSearchParams();
  const filters = {
    city: params.get('city') ?? '', area: params.get('area') ?? '', specialty: params.get('specialty') ?? '',
    q: params.get('q') ?? '', bookableOnly: params.get('bookable') === '1', page: Number(params.get('page') ?? '1') - 1,
  };
  // Typed filters are applied when the person stops typing (on blur / Enter), not on every key.
  const [area, setArea] = useState(filters.area);
  const [q, setQ] = useState(filters.q);
  const set = (patch: Record<string, string | undefined>) => {
    const next = new URLSearchParams(params);
    Object.entries({ ...patch, page: patch.page }).forEach(([k, v]) => (v ? next.set(k, v) : next.delete(k)));
    if (!('page' in patch)) next.delete('page');
    setParams(next, { replace: true });
  };
  const cities = useQuery({ queryKey: ['directory-cities'], queryFn: directoryApi.cities });
  const results = useQuery({ queryKey: ['directory', filters], queryFn: () => directoryApi.search(filters) });
  const [booking, setBooking] = useState<DirectoryClinic | null>(null);
  const [booked, setBooked] = useState(false);
  const pages = results.data ? Math.max(1, Math.ceil(results.data.total / results.data.size)) : 1;

  return (
    <Box sx={{ maxWidth: 960, mx: 'auto', px: 2, py: 4 }}>
      <Button component={RouterLink} to="/me" startIcon={<ArrowBack sx={{ transform: i18n.dir() === 'rtl' ? 'scaleX(-1)' : undefined }} />} sx={{ mb: 1 }}>
        {t('patientPortal.title')}
      </Button>
      <Typography variant="h2" component="h1" sx={{ mb: 1 }}>{t('directory.title')}</Typography>
      <Typography color="text.secondary" sx={{ mb: 3 }}>{t('directory.intro')}</Typography>

      <Card variant="outlined" sx={{ mb: 3 }}>
        <CardContent>
          <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr', md: '1fr 1fr 1fr 1fr' }, gap: 2 }}>
            <TextField select label={t('directory.city')} value={filters.city} onChange={(e) => set({ city: e.target.value })}>
              <MenuItem value="">{t('directory.allCities')}</MenuItem>
              {(cities.data ?? []).map((c) => <MenuItem key={c} value={c}>{c}</MenuItem>)}
            </TextField>
            <TextField label={t('directory.area')} value={area} onChange={(e) => setArea(e.target.value)}
              onBlur={() => set({ area: area.trim() })} onKeyDown={(e) => e.key === 'Enter' && set({ area: area.trim() })} />
            <SpecialtyField label={t('directory.specialty')} value={filters.specialty} emptyLabel={t('directory.allSpecialties')}
              onChange={(v) => set({ specialty: v || undefined })} />
            <TextField label={t('directory.search')} value={q} onChange={(e) => setQ(e.target.value)}
              onBlur={() => set({ q: q.trim() })} onKeyDown={(e) => e.key === 'Enter' && set({ q: q.trim() })} />
          </Box>
          <FormControlLabel sx={{ mt: 1 }} label={t('directory.bookableOnly')}
            control={<Switch checked={filters.bookableOnly} onChange={(e) => set({ bookable: e.target.checked ? '1' : undefined })} />} />
        </CardContent>
      </Card>

      <ErrorAlert error={results.error ?? cities.error} onRetry={() => results.refetch()} />
      {results.isLoading && <Stack spacing={2}>{[0, 1, 2].map((i) => <Skeleton key={i} variant="rounded" height={140} />)}</Stack>}
      {results.isSuccess && results.data.items.length === 0 && <Alert severity="info">{t('directory.none')}</Alert>}
      {results.isSuccess && results.data.total > 0 && (
        <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>{t('directory.count', { count: results.data.total })}</Typography>
      )}

      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' }, gap: 2 }}>
        {(results.data?.items ?? []).map((c) => (
          <ClinicCard key={c.id} c={c} onBook={() => setBooking(c)} />
        ))}
      </Box>
      {pages > 1 && (
        <Box sx={{ display: 'flex', justifyContent: 'center', mt: 3 }}>
          <Pagination count={pages} page={filters.page + 1} onChange={(_, p) => set({ page: p > 1 ? String(p) : undefined })} />
        </Box>
      )}

      {booking && (
        <BookingDialog onClose={() => setBooking(null)} onBooked={() => {
          setBooking(null); setBooked(true);
          void qc.invalidateQueries({ queryKey: ['my-appointments'] });
          void qc.invalidateQueries({ queryKey: ['directory'] });
        }} target={{
          clinicId: booking.id, clinicName: booking.name, timezone: booking.timezone, needsConsent: !booking.connected, offerWhatsapp: true,
          loadDoctors: () => directoryApi.clinic(booking.id).then((d) => d.doctors),
          loadAvailability: (doctorId, from, to) => directoryApi.availability(booking.id, doctorId, from, to),
          book: (doctorId, startAt, reason, consent, key, whatsapp, redeem) => directoryApi.book(booking.id, doctorId, startAt, reason, consent, key, whatsapp, redeem),
        }} />
      )}
      <Snackbar open={booked} autoHideDuration={5000} onClose={() => setBooked(false)} message={t('appointments.booked')}
        action={<Button color="inherit" size="small" onClick={() => navigate('/me')}>{t('directory.seeAppointments')}</Button>} />
    </Box>
  );
}

function ClinicCard({ c, onBook }: { c: DirectoryClinic; onBook: () => void }) {
  const { t, i18n } = useTranslation();
  const money = (v: number) => (c.currency ? formatMoney(v, c.currency, i18n.language) : '');
  const discounted = c.bestOnlineDiscountPercent > 0 && c.lowestOnlinePriceMinor > 0 && c.lowestOnlinePriceMinor < c.lowestFeeMinor;
  const place = [c.city, c.area, c.street].filter(Boolean).join(' · ');
  return (
    <Card sx={{ display: 'flex', flexDirection: 'column' }}>
      <CardContent sx={{ flex: 1 }}>
        <Box sx={{ display: 'flex', gap: 1.5, alignItems: 'flex-start' }}>
          <Avatar src={c.logoUrl} alt={c.name} variant="rounded" sx={{ width: 48, height: 48, bgcolor: 'primary.light' }}>{c.name.trim().charAt(0)}</Avatar>
          <Box sx={{ flex: 1, minWidth: 0 }}>
            <Typography variant="h4" component="h2">{c.name}</Typography>
            {c.tagline && <Typography variant="body2" color="text.secondary">{c.tagline}</Typography>}
          </Box>
          {c.connected && <Chip size="small" variant="outlined" label={t('directory.yourClinic')} />}
        </Box>
        {c.organizationName && c.organizationName !== c.name && <Typography variant="body2" color="text.secondary">{c.organizationName}</Typography>}
        {place && (
          <Typography variant="body2" color="text.secondary" sx={{ display: 'flex', alignItems: 'center', gap: 0.5, mt: 0.5 }}>
            <LocationOnOutlined fontSize="small" /> {place}
          </Typography>
        )}
        <Stack direction="row" sx={{ gap: 1, flexWrap: 'wrap', mt: 1.5 }}>
          {[c.specialtyCode, ...(c.extraSpecialtyCodes ?? [])].filter((x, i, a): x is string => !!x && a.indexOf(x) === i).slice(0, 4).map((s) => (
            <Chip key={s} size="small" label={t(`specialties.${s}`, { defaultValue: s })} />
          ))}
          {discounted && <Chip size="small" color="success" icon={<LocalOfferOutlined />} label={t('directory.offChip', { percent: c.bestOnlineDiscountPercent })} />}
        </Stack>
        {c.lowestFeeMinor > 0 && (
          <Box sx={{ mt: 1.5, display: 'flex', gap: 1, alignItems: 'baseline', flexWrap: 'wrap' }}>
            <Typography variant="body2" color="text.secondary">{t('directory.from')}</Typography>
            {discounted && <Typography variant="body2" color="text.secondary" sx={{ textDecoration: 'line-through' }}>{money(c.lowestFeeMinor)}</Typography>}
            <Typography sx={{ fontWeight: 700 }}>{money(discounted ? c.lowestOnlinePriceMinor : c.lowestFeeMinor)}</Typography>
            {discounted && <Typography variant="body2" color="success.main">{t('directory.onlineBenefit', { percent: c.bestOnlineDiscountPercent })}</Typography>}
          </Box>
        )}
      </CardContent>
      <CardActions sx={{ px: 2, pb: 2 }}>
        {c.slug && <Button component={RouterLink} to={`/c/${c.slug}`}>{t('directory.viewPage')}</Button>}
        {c.bookableDoctors > 0 ? (
          <Button variant="contained" onClick={onBook}>{t('directory.book')}</Button>
        ) : (
          <Typography variant="body2" color="text.secondary">
            {t('directory.noOnline')}{c.phone && <> · <bdi dir="ltr">{c.phone}</bdi></>}
          </Typography>
        )}
      </CardActions>
    </Card>
  );
}
