import { useEffect, useState } from 'react';
import { MyPoints } from '@/modules/loyalty/MyPoints';
import { Alert, Box, Button, Card, CardContent, MenuItem, Snackbar, Stack, TextField, Typography } from '@mui/material';
import { useForm } from 'react-hook-form';
import { useQuery } from '@tanstack/react-query';
import { PortalHome } from './PortalHome';
import { MyFamily, MyInvoices } from './MyInvoicesAndFamily';
import { MyReferrals, MyVaccinations } from './MyHealthRecords';
import { useTranslation } from 'react-i18next';
import { api } from '@/services/api';
import { useAuth } from '@/modules/auth/AuthContext';
import { ErrorAlert } from '@/components/ErrorAlert';
import { LanguageToggle } from '@/components/LanguageToggle';
import { ThemeModeToggle } from '@/theme/ThemeMode';
import type { Demographics, Gender } from '@/types/api';
import { Link as RouterLink } from 'react-router-dom';
import { ClinicConnections, ShareCodeCard } from './ClinicConnections';
import { MyAppointments, MyPayments } from './PortalAppointments';
import { MyChats } from '@/modules/chat/PatientChat';
import { MyPrescriptions } from '@/modules/prescriptions/PatientPrescriptions';
import { MyFollowUps } from '@/modules/followup/PatientFollowUp';
import { YourDataCard } from '@/modules/privacy/YourDataCard';
import { NotificationBell } from '@/modules/notifications/NotificationBell';
import { privacyApi } from '@/modules/privacy/privacyApi';

interface SelfProfile { patientId: string; profile: Demographics; dateOfBirth?: string; gender: Gender }
interface Form { fullName: string; phone?: string; city?: string; dateOfBirth?: string; gender: Gender; emergencyContactName?: string; emergencyContactPhone?: string }

/** Patient self-registration (SC-040). Clinic connections arrive with the consent workflow (SC-047/048). */
export function PatientProfilePage() {
  const { t } = useTranslation();
  const { user, logout } = useAuth();
  const [saved, setSaved] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const q = useQuery({ queryKey: ['self-profile'], queryFn: () => api<SelfProfile | null>({ url: '/me/patient-profile' }) });
  const requests = useQuery({ queryKey: ['data-requests'], queryFn: privacyApi.myRequests });
  const deletionPending = !!requests.data?.some((r) => r.status === 'PENDING');
  const { register, handleSubmit, reset, formState } = useForm<Form>({ defaultValues: { fullName: user?.displayName ?? '', phone: user?.phone ?? '', gender: 'UNSPECIFIED' } });

  useEffect(() => {
    // Before the first save, start from the account's name and the mobile number given at sign-up.
    if (q.data) reset({ ...q.data.profile, phone: q.data.profile.phone || user?.phone || '', dateOfBirth: q.data.dateOfBirth, gender: q.data.gender });
    else if (q.isSuccess && user) reset({ fullName: user.displayName ?? '', phone: user.phone ?? '', gender: 'UNSPECIFIED' });
  }, [q.data, q.isSuccess, user, reset]);

  const onSubmit = handleSubmit(async (f) => {
    setError(null);
    try {
      await api({ method: 'PUT', url: '/me/patient-profile', data: Object.fromEntries(Object.entries(f).filter(([, v]) => v !== '')) });
      setSaved(true);
      void q.refetch();
    } catch (e) { setError(e); }
  });

  return (
    <Box sx={{ maxWidth: 640, mx: 'auto', px: 2, py: 4 }}>
      <Box sx={{ display: 'flex', alignItems: 'center', mb: 3 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('patientPortal.title')}</Typography>
        <NotificationBell color="primary" allHref="/me/notifications" />
        <ThemeModeToggle color="primary" />
          <LanguageToggle color="primary" />
        <Button component={RouterLink} to="/me/security">{t('nav.security')}</Button>
        <Button onClick={() => void logout()}>{t('common.signOut')}</Button>
      </Box>
      <PortalHome />
      <Card sx={{ mb: 3, bgcolor: 'primary.main', color: 'primary.contrastText' }}>
        <CardContent sx={{ display: 'flex', gap: 2, alignItems: 'center', flexWrap: 'wrap' }}>
          <Box sx={{ flex: 1, minWidth: 220 }}>
            <Typography variant="h4" component="h2">{t('directory.ctaTitle')}</Typography>
            <Typography variant="body2" sx={{ opacity: 0.9 }}>{t('directory.ctaBody')}</Typography>
          </Box>
          <Button component={RouterLink} to="/me/find-clinic" variant="contained" color="inherit" sx={{ color: 'primary.main' }}>
            {t('directory.title')}
          </Button>
        </CardContent>
      </Card>
      <Alert severity="info" sx={{ mb: 3 }}>{t('patientPortal.intro')}</Alert>
      <Stack component="form" spacing={2} onSubmit={onSubmit}>
        {deletionPending && <Alert severity="warning">{t('privacy.locked')}</Alert>}
        <ErrorAlert error={error ?? q.error} />
        <Box component="fieldset" disabled={deletionPending} sx={{ border: 0, p: 0, m: 0, minWidth: 0, display: 'flex', flexDirection: 'column', gap: 2 }}>
        <TextField label={t('patients.fullName')} {...register('fullName', { required: true })} />
        <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 2 }}>
          <TextField slotProps={{ htmlInput: { dir: 'ltr' } }} label={t('patients.phone')} type="tel" {...register('phone')} />
          <TextField label={t('patients.city')} {...register('city')} />
          <TextField slotProps={{ inputLabel: { shrink: true } }} label={t('patients.dob')} type="date" {...register('dateOfBirth')} />
          <TextField select label={t('patients.gender')} defaultValue="UNSPECIFIED" {...register('gender')}>
            {(['UNSPECIFIED', 'FEMALE', 'MALE'] as const).map((g) => <MenuItem key={g} value={g}>{t(`patients.genderValue.${g}`)}</MenuItem>)}
          </TextField>
          <TextField label={t('patients.emergencyName')} {...register('emergencyContactName')} />
          <TextField slotProps={{ htmlInput: { dir: 'ltr' } }} label={t('patients.emergencyPhone')} type="tel" {...register('emergencyContactPhone')} />
        </Box>
        <Box><Button type="submit" variant="contained" disabled={formState.isSubmitting || deletionPending} loading={formState.isSubmitting}>{t('common.save')}</Button></Box>
        </Box>
      </Stack>
      <Stack spacing={3} sx={{ mt: 5 }}>
        <MyFollowUps />
        <MyChats />
        <MyAppointments />
        <MyFamily />
        <MyInvoices />
        <MyVaccinations />
        <MyReferrals />
        <MyPoints />
        <MyPrescriptions />
        <MyPayments />
        <YourDataCard patient />
        <ShareCodeCard hasProfile={!!q.data} locked={deletionPending} />
        <ClinicConnections />
      </Stack>
      <Snackbar open={saved} autoHideDuration={3000} onClose={() => setSaved(false)} message={t('patientPortal.saved')} />
    </Box>
  );
}
