import { useEffect, useRef, useState } from 'react';
import { Link as RouterLink, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { Alert, Box, Button, Divider, Link, Stack, TextField, Typography } from '@mui/material';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { useTranslation } from 'react-i18next';
import { AuthLayout } from '@/layouts/AuthLayout';
import { ErrorAlert } from '@/components/ErrorAlert';
import { Recaptcha, type RecaptchaHandle } from '@/components/Recaptcha';
import { usePublicConfig } from '@/services/publicConfig';
import { useAuth } from './AuthContext';
import { platformApi } from '@/modules/platform/platformApi';
import { arabicServerMessage } from '@/localization/serverMessages';

const schema = z.object({ email: z.email(), password: z.string().min(1) });
type Form = z.infer<typeof schema>;

export function LoginPage() {
  const { t, i18n } = useTranslation();
  const { login, verifyMfa } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [error, setError] = useState<unknown>(null);
  const [mfaToken, setMfaToken] = useState<string | null>(null);
  const [code, setCode] = useState('');
  const [useRecovery, setUseRecovery] = useState(false);
  const [busy, setBusy] = useState(false);
  const { register, handleSubmit, formState, watch } = useForm<Form>({ resolver: zodResolver(schema) });
  const [params] = useSearchParams();
  const ssoError = params.get('sso_error');
  const email = watch('email');
  const [sso, setSso] = useState<{ email: string; label: string } | null>(null);
  useEffect(() => {
    const domain = email?.includes('@') ? email.split('@')[1] : '';
    if (!domain || !domain.includes('.')) { setSso(null); return; }
    const timer = setTimeout(() => {
      platformApi.ssoLookup(email).then((r) => setSso(r.available ? { email, label: r.buttonLabel || r.organizationName || '' } : null)).catch(() => setSso(null));
    }, 400);
    return () => clearTimeout(timer);
  }, [email]);
  const next = (location.state as { from?: string } | null)?.from ?? '/';
  const config = usePublicConfig();
  const captcha = config.data?.captcha?.enabled ? config.data.captcha.siteKey : undefined;
  const [captchaToken, setCaptchaToken] = useState<string | null>(null);
  const captchaRef = useRef<RecaptchaHandle>(null);

  const onSubmit = handleSubmit(async ({ email, password }) => {
    setError(null);
    try {
      const challenge = await login(email, password, captchaToken);
      if (challenge) setMfaToken(challenge);
      else navigate(next, { replace: true });
    } catch (e) {
      setError(e);
      captchaRef.current?.reset(); // a robot-check answer works only once
    }
  });

  const onVerify = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setBusy(true);
    try {
      await verifyMfa(mfaToken!, code);
      navigate(next, { replace: true });
    } catch (err) {
      setError(err);
      setCode('');
    } finally {
      setBusy(false);
    }
  };

  if (mfaToken) {
    return (
      <AuthLayout title={t('mfa.loginTitle')}>
        <Stack component="form" spacing={2.5} onSubmit={onVerify} noValidate>
          <Typography color="text.secondary">{useRecovery ? t('mfa.recoveryPrompt') : t('mfa.loginPrompt')}</Typography>
          <ErrorAlert error={error} />
          <TextField slotProps={{ htmlInput: { dir: 'ltr', inputMode: useRecovery ? 'text' : 'numeric', style: { letterSpacing: '0.3em', fontSize: '1.25rem' } } }}
            label={useRecovery ? t('mfa.recoveryCode') : t('mfa.code')}
            value={code}
            onChange={(e) => setCode(useRecovery ? e.target.value : e.target.value.replace(/\D/g, '').slice(0, 6))}
            autoFocus
            autoComplete="one-time-code"
           
          />
          <Button type="submit" variant="contained" size="large" disabled={busy || (!useRecovery && code.length !== 6) || !code}>
            {t('mfa.verify')}
          </Button>
          <Box sx={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: 1 }}>
            <Link component="button" type="button" variant="body2" onClick={() => { setUseRecovery(!useRecovery); setCode(''); }}>
              {useRecovery ? t('mfa.useApp') : t('mfa.useRecovery')}
            </Link>
            <Link component="button" type="button" variant="body2" onClick={() => { setMfaToken(null); setCode(''); setError(null); }}>
              {t('common.back')}
            </Link>
          </Box>
        </Stack>
      </AuthLayout>
    );
  }

  return (
    <AuthLayout title={t('auth.signInTitle')}>
      <Stack component="form" spacing={2.5} onSubmit={onSubmit} noValidate>
        {ssoError && <Alert severity="error">{i18n.language.startsWith('ar') ? arabicServerMessage(ssoError) ?? ssoError : ssoError}</Alert>}
        <ErrorAlert error={error} />
        <TextField slotProps={{ htmlInput: { dir: 'ltr' } }} label={t('auth.email')} type="email" autoComplete="username"
          error={!!formState.errors.email} helperText={formState.errors.email && t('auth.invalidEmail')}
          {...register('email')} />
        <TextField label={t('auth.password')} type="password" autoComplete="current-password"
          error={!!formState.errors.password} {...register('password')} />
        {captcha && <Recaptcha ref={captchaRef} siteKey={captcha} onToken={setCaptchaToken} />}
        <Button type="submit" variant="contained" size="large" disabled={formState.isSubmitting || config.isLoading || (!!captcha && !captchaToken)} loading={formState.isSubmitting}>
          {t('auth.signIn')}
        </Button>
        {sso && (
          <>
            <Divider>{t('auth.or')}</Divider>
            <Button variant="outlined" size="large" href={`/api/v1/auth/sso/start?email=${encodeURIComponent(sso.email)}`}>
              {t('auth.ssoButton')}{sso.label ? ` · ${sso.label}` : ''}
            </Button>
          </>
        )}
        <Box>
          <Typography variant="body2" component="span" color="text.secondary">{t('auth.noAccount')} </Typography>
          <Link component={RouterLink} to="/register" state={location.state} variant="body2">{t('auth.createAccount')}</Link>
        </Box>
      </Stack>
    </AuthLayout>
  );
}
