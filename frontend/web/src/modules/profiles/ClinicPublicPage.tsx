import { useEffect, useState } from 'react';
import { Link as RouterLink, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { Alert, AppBar, Box, Button, Container, Skeleton, Snackbar, Toolbar } from '@mui/material';
import ShareOutlined from '@mui/icons-material/ShareOutlined';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { LanguageToggle } from '@/components/LanguageToggle';
import { ThemeModeToggle } from '@/theme/ThemeMode';
import { BrandLogo } from '@/components/BrandLogo';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useAuth } from '@/modules/auth/AuthContext';
import { BookingDialog } from '@/modules/patient-portal/PortalAppointments';
import { directoryApi } from '@/modules/directory/directoryApi';
import { ApiError } from '@/services/api';
import type { PublicDoctor } from '@/types/api';
import { PublicClinicView } from './PublicClinicView';
import { clinicPageUrl, profilesApi } from './profilesApi';

/** The clinic's own web page: anyone can open it; booking asks the visitor to sign in (or sign up) as a patient. */
export function ClinicPublicPage() {
  const { slug = '' } = useParams();
  const { t } = useTranslation();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const { status, user } = useAuth();
  const [params, setParams] = useSearchParams();
  const [booking, setBooking] = useState<string | null>(null);
  const [booked, setBooked] = useState(false);
  const [copied, setCopied] = useState(false);
  const page = useQuery({ queryKey: ['public-clinic', slug], queryFn: () => profilesApi.publicClinic(slug), retry: false });

  useEffect(() => { if (page.data) document.title = `${page.data.name} · ${t('app.name')}`; }, [page.data, t]);

  const isPatient = status === 'authenticated' && user?.userType === 'PATIENT';
  const startBooking = (d: PublicDoctor) => {
    if (status !== 'authenticated') {
      navigate('/login', { state: { from: `/c/${slug}?book=${d.userId}`, asPatient: true } });
      return;
    }
    setBooking(d.userId);
  };

  // After signing in, continue the booking the visitor started.
  const pendingDoctor = params.get('book');
  useEffect(() => {
    if (pendingDoctor && isPatient && page.data) {
      setBooking(pendingDoctor);
      params.delete('book');
      setParams(params, { replace: true });
    }
  }, [pendingDoctor, isPatient, page.data, params, setParams]);

  const share = async () => {
    const url = clinicPageUrl(slug);
    try {
      if (navigator.share) await navigator.share({ title: page.data?.name, url });
      else { await navigator.clipboard.writeText(url); setCopied(true); }
    } catch { /* closed the share sheet */ }
  };

  const notFound = page.error instanceof ApiError && page.error.status === 404;
  const clinic = page.data;
  return (
    <Box sx={{ minHeight: '100vh', bgcolor: 'background.default' }}>
      <AppBar position="sticky" color="inherit" elevation={0} sx={{ borderBottom: 1, borderColor: 'divider' }}>
        <Toolbar sx={{ gap: 1 }}>
          <Box component={RouterLink} to="/" sx={{ flex: 1, minWidth: 0, textDecoration: 'none' }}><BrandLogo size={30} /></Box>
          {clinic && (
            <Button startIcon={<ShareOutlined />} onClick={share} aria-label={t('publicPage.share')}
              sx={{ minWidth: 0, '& .MuiButton-startIcon': { mx: { xs: 0, sm: undefined } } }}>
              <Box component="span" sx={{ display: { xs: 'none', sm: 'inline' } }}>{t('publicPage.share')}</Box>
            </Button>
          )}
          <ThemeModeToggle color="primary" />
          <LanguageToggle color="primary" />
          {status !== 'authenticated' && <Button component={RouterLink} to="/login" state={{ from: `/c/${slug}` }}>{t('auth.signIn')}</Button>}
          {isPatient && <Button component={RouterLink} to="/me">{t('publicPage.myAccount')}</Button>}
        </Toolbar>
      </AppBar>
      <Container maxWidth="lg" sx={{ py: 3 }}>
        {page.isLoading && <Skeleton variant="rounded" height={320} />}
        {notFound && <Alert severity="info">{t('publicPage.notFound')}</Alert>}
        {!notFound && <ErrorAlert error={page.error} onRetry={() => page.refetch()} />}
        {status === 'authenticated' && !isPatient && clinic && (
          <Alert severity="info" sx={{ mb: 2 }}>{t('publicPage.staffViewing')}</Alert>
        )}
        {clinic && <PublicClinicView page={clinic} onBook={isPatient || status !== 'authenticated' ? startBooking : undefined} />}
      </Container>

      {booking && clinic && (
        <BookingDialog onClose={() => setBooking(null)} onBooked={() => {
          setBooking(null); setBooked(true);
          void qc.invalidateQueries({ queryKey: ['my-appointments'] });
        }} target={{
          clinicId: clinic.clinicId, clinicName: clinic.name, timezone: clinic.timezone, initialDoctorId: booking, offerWhatsapp: true,
          needsConsent: true, checkConnected: () => directoryApi.clinic(clinic.clinicId).then((d) => d.clinic.connected),
          loadDoctors: () => directoryApi.clinic(clinic.clinicId).then((d) => d.doctors),
          loadAvailability: (doctorId, from, to) => directoryApi.availability(clinic.clinicId, doctorId, from, to),
          book: (doctorId, startAt, reason, consent, key, whatsapp, redeem) =>
            directoryApi.book(clinic.clinicId, doctorId, startAt, reason, consent, key, whatsapp, redeem),
        }} />
      )}
      <Snackbar open={booked} autoHideDuration={6000} onClose={() => setBooked(false)} message={t('appointments.booked')}
        action={<Button color="inherit" size="small" onClick={() => navigate('/me')}>{t('directory.seeAppointments')}</Button>} />
      <Snackbar open={copied} autoHideDuration={3000} onClose={() => setCopied(false)} message={t('publicPage.linkCopied')} />
    </Box>
  );
}
