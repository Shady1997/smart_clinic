import { useRef, useState } from 'react';
import { Link as RouterLink, useLocation, useNavigate } from 'react-router-dom';
import {
  Alert, Box, Button, FormControl, FormControlLabel, FormLabel, Link, Radio, RadioGroup, Stack, TextField, Typography,
} from '@mui/material';
import { Controller, useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { useTranslation } from 'react-i18next';
import { AuthLayout } from '@/layouts/AuthLayout';
import { ErrorAlert } from '@/components/ErrorAlert';
import { Recaptcha, type RecaptchaHandle } from '@/components/Recaptcha';
import { usePublicConfig } from '@/services/publicConfig';
import { api } from '@/services/api';
import { useAuth } from './AuthContext';

const schema = z.object({
  displayName: z.string().trim().min(2).max(120),
  email: z.email(),
  phone: z.string().regex(/^\+[1-9]\d{6,14}$/).optional().or(z.literal('')),
  password: z.string().min(10).max(128),
  userType: z.enum(['DOCTOR', 'ORGANIZATION_OWNER', 'PATIENT']),
});
type Form = z.infer<typeof schema>;

export function RegisterPage() {
  const { t, i18n } = useTranslation();
  const { login } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [error, setError] = useState<unknown>(null);
  const [sentTo, setSentTo] = useState<string | null>(null);
  const { register, handleSubmit, control, formState } = useForm<Form>({
    resolver: zodResolver(schema),
    // Coming from a clinic's page to book → most likely a patient.
    defaultValues: { userType: (location.state as { asPatient?: boolean } | null)?.asPatient ? 'PATIENT' : 'DOCTOR', phone: '' },
  });

  const config = usePublicConfig();
  const captcha = config.data?.captcha?.enabled ? config.data.captcha.siteKey : undefined;
  const [captchaToken, setCaptchaToken] = useState<string | null>(null);
  const captchaRef = useRef<RecaptchaHandle>(null);

  const onSubmit = handleSubmit(async (f) => {
    setError(null);
    let registered = false;
    try {
      const r = await api<{ emailVerificationRequired: boolean }>({
        method: 'POST', url: '/auth/register',
        data: { ...f, phone: f.phone || undefined, preferredLanguage: i18n.language },
        headers: captchaToken ? { 'X-Captcha-Token': captchaToken } : undefined,
      });
      registered = true;
      if (r.emailVerificationRequired) return setSentTo(f.email);
      // The same robot-check answer is accepted once more for this automatic sign-in.
      await login(f.email, f.password, captchaToken);
      navigate((location.state as { from?: string } | null)?.from ?? '/', { replace: true });
    } catch (e) {
      if (registered) { navigate('/login', { replace: true, state: location.state }); return; }
      setError(e);
      captchaRef.current?.reset();
    }
  });

  if (sentTo) {
    return (
      <AuthLayout title={t('auth.checkEmailTitle')}>
        <Alert severity="success">{t('auth.checkEmailBody', { email: sentTo })}</Alert>
      </AuthLayout>
    );
  }

  const err = formState.errors;
  return (
    <AuthLayout title={t('auth.registerTitle')}>
      <Stack component="form" spacing={2.5} onSubmit={onSubmit} noValidate>
        <ErrorAlert error={error} />
        <FormControl>
          <FormLabel>{t('auth.iAm')}</FormLabel>
          <Controller name="userType" control={control} render={({ field }) => (
            <RadioGroup {...field}>
              {(['DOCTOR', 'ORGANIZATION_OWNER', 'PATIENT'] as const).map((v) => (
                <FormControlLabel key={v} value={v} control={<Radio size="small" />} label={t(`auth.type.${v}`)} />
              ))}
            </RadioGroup>
          )} />
        </FormControl>
        <TextField label={t('auth.displayName')} autoComplete="name" error={!!err.displayName} {...register('displayName')} />
        <TextField slotProps={{ htmlInput: { dir: 'ltr' } }} label={t('auth.email')} type="email" autoComplete="email"
          error={!!err.email} helperText={err.email && t('auth.invalidEmail')} {...register('email')} />
        <TextField slotProps={{ htmlInput: { dir: 'ltr' } }} label={`${t('auth.phone')} (${t('common.optional')})`} type="tel" autoComplete="tel"
          error={!!err.phone} helperText={err.phone ? t('auth.invalidPhone') : t('auth.phoneHint')} {...register('phone')} />
        <TextField label={t('auth.password')} type="password" autoComplete="new-password"
          error={!!err.password} helperText={t('auth.passwordHint')} {...register('password')} />
        {captcha && <Recaptcha ref={captchaRef} siteKey={captcha} onToken={setCaptchaToken} />}
        <Button type="submit" variant="contained" size="large" disabled={formState.isSubmitting || config.isLoading || (!!captcha && !captchaToken)} loading={formState.isSubmitting}>{t('auth.register')}</Button>
        <Typography variant="body2" color="text.secondary" sx={{ textAlign: 'center' }}>
          {t('privacy.agreePrefix')} <Link component={RouterLink} to="/terms">{t('privacy.termsLink')}</Link> {t('privacy.and')}{' '}
          <Link component={RouterLink} to="/privacy">{t('privacy.policyLink')}</Link>.
        </Typography>
        <Box>
          <Typography variant="body2" component="span" color="text.secondary">{t('auth.haveAccount')} </Typography>
          <Link component={RouterLink} to="/login" state={location.state} variant="body2">{t('auth.signIn')}</Link>
        </Box>
      </Stack>
    </AuthLayout>
  );
}
