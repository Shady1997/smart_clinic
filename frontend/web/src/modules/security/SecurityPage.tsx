import { useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Checkbox, Chip, FormControlLabel, Stack, TextField, Typography,
} from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import QRCode from 'qrcode';
import { useTranslation } from 'react-i18next';
import { YourDataCard } from '@/modules/privacy/YourDataCard';
import { AccountCard } from '@/modules/account/AccountCard';
import { useAuth as useAuthForData } from '@/modules/auth/AuthContext';
import { api } from '@/services/api';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useAuth } from '@/modules/auth/AuthContext';
import type { MfaSetup, MfaStatus } from '@/types/api';

const digitsOnly = (v: string) => v.replace(/\D/g, '').slice(0, 6);
const codeInput = { dir: 'ltr' as const, inputMode: 'numeric' as const, autoComplete: 'one-time-code', style: { letterSpacing: '0.3em' } };

/** Two-step verification management (SC-016). Used by staff and patients. */
export function SecurityPage() {
  const { t } = useTranslation();
  const { user } = useAuthForData();
  const qc = useQueryClient();
  const status = useQuery({ queryKey: ['mfa-status'], queryFn: () => api<MfaStatus>({ url: '/auth/mfa' }) });
  const [recovery, setRecovery] = useState<string[] | null>(null);

  const done = (codes: string[]) => { setRecovery(codes); void qc.invalidateQueries({ queryKey: ['mfa-status'] }); };

  return (
    <Box sx={{ maxWidth: 640 }}>
      <AccountCard />
      <Typography variant="h2" component="h1" sx={{ mb: 1 }}>{t('mfa.title')}</Typography>
      <Typography color="text.secondary" sx={{ mb: 3 }}>{t('mfa.intro')}</Typography>
      <ErrorAlert error={status.error} onRetry={() => status.refetch()} />
      {recovery ? (
        <RecoveryCodes codes={recovery} onDone={() => setRecovery(null)} />
      ) : status.data?.enabled ? (
        <EnabledPanel remaining={status.data.recoveryCodesRemaining} onRegenerated={done}
          onDisabled={() => qc.invalidateQueries({ queryKey: ['mfa-status'] })} />
      ) : status.data ? (
        <SetupPanel onEnabled={done} />
      ) : null}
      <Box sx={{ mt: 4 }}><YourDataCard patient={user?.userType === 'PATIENT'} /></Box>
    </Box>
  );
}

function SetupPanel({ onEnabled }: { onEnabled: (codes: string[]) => void }) {
  const { t } = useTranslation();
  const { replaceAccessToken } = useAuth();
  const [setup, setSetup] = useState<MfaSetup | null>(null);
  const [qr, setQr] = useState<string | null>(null);
  const [code, setCode] = useState('');

  const start = useMutation({
    mutationFn: () => api<MfaSetup>({ method: 'POST', url: '/auth/mfa/setup' }),
    onSuccess: (s) => setSetup(s),
  });
  const enable = useMutation({
    mutationFn: () => api<{ recoveryCodes: string[]; accessToken?: string }>({ method: 'POST', url: '/auth/mfa/enable', data: { code } }),
    onSuccess: (r) => {
      if (r.accessToken) replaceAccessToken(r.accessToken);
      onEnabled(r.recoveryCodes);
    },
  });

  useEffect(() => {
    if (!setup) return;
    // Rendered locally: the secret never leaves the browser for a third-party QR service.
    QRCode.toDataURL(setup.otpauthUri, { margin: 1, width: 200, errorCorrectionLevel: 'M' }).then(setQr).catch(() => setQr(null));
  }, [setup]);

  if (!setup) {
    return (
      <Card>
        <CardContent>
          <Stack sx={{ alignItems: "flex-start" }} spacing={2}>
            <Chip label={t('mfa.off')} size="small" />
            <Typography>{t('mfa.offBody')}</Typography>
            <ErrorAlert error={start.error} />
            <Button variant="contained" onClick={() => start.mutate()} disabled={start.isPending} loading={start.isPending}>{t('mfa.turnOn')}</Button>
          </Stack>
        </CardContent>
      </Card>
    );
  }

  return (
    <Card>
      <CardContent>
        <Stack spacing={2.5}>
          <Typography variant="h4" component="h2">{t('mfa.step1')}</Typography>
          <Box sx={{ display: 'flex', gap: 3, flexWrap: 'wrap', alignItems: 'center' }}>
            {qr && <Box component="img" src={qr} alt={t('mfa.qrAlt')} sx={{ width: 180, height: 180, bgcolor: '#fff', p: 1, borderRadius: 1 }} />}
            <Box sx={{ minWidth: 0, flex: 1 }}>
              <Typography variant="body2" color="text.secondary">{t('mfa.manualKey')}</Typography>
              <Typography component="code" dir="ltr" sx={{ fontFamily: 'monospace', wordBreak: 'break-all', fontSize: '0.95rem' }}>
                {setup.secret.match(/.{1,4}/g)?.join(' ')}
              </Typography>
            </Box>
          </Box>
          <Typography variant="h4" component="h2">{t('mfa.step2')}</Typography>
          <ErrorAlert error={enable.error} />
          <Box component="form" onSubmit={(e) => { e.preventDefault(); enable.mutate(); }} sx={{ display: 'flex', gap: 1.5, flexWrap: 'wrap' }}>
            <TextField slotProps={{ htmlInput: codeInput }} label={t('mfa.code')} value={code} onChange={(e) => setCode(digitsOnly(e.target.value))}
              sx={{ maxWidth: 200 }} autoFocus />
            <Button type="submit" variant="contained" disabled={code.length !== 6 || enable.isPending} loading={enable.isPending}>{t('mfa.confirm')}</Button>
          </Box>
        </Stack>
      </CardContent>
    </Card>
  );
}

function RecoveryCodes({ codes, onDone }: { codes: string[]; onDone: () => void }) {
  const { t } = useTranslation();
  const [saved, setSaved] = useState(false);
  const [copied, setCopied] = useState(false);
  return (
    <Card>
      <CardContent>
        <Stack spacing={2}>
          <Alert severity="success">{t('mfa.enabledNow')}</Alert>
          <Typography variant="h4" component="h2">{t('mfa.recoveryTitle')}</Typography>
          <Typography color="text.secondary">{t('mfa.recoveryBody')}</Typography>
          <Box dir="ltr" sx={{ display: 'grid', gridTemplateColumns: 'repeat(2, max-content)', gap: '6px 32px', fontFamily: 'monospace', fontSize: '1rem', p: 2, bgcolor: 'action.hover', borderRadius: 1 }}>
            {codes.map((c) => <span key={c}>{c}</span>)}
          </Box>
          <Box>
            <Button onClick={() => { void navigator.clipboard?.writeText(codes.join('\n')); setCopied(true); }}>
              {copied ? t('mfa.copied') : t('mfa.copy')}
            </Button>
          </Box>
          <FormControlLabel control={<Checkbox checked={saved} onChange={(e) => setSaved(e.target.checked)} />} label={t('mfa.savedThem')} />
          <Box><Button variant="contained" disabled={!saved} onClick={onDone}>{t('common.close')}</Button></Box>
        </Stack>
      </CardContent>
    </Card>
  );
}

function EnabledPanel({ remaining, onRegenerated, onDisabled }: { remaining: number; onRegenerated: (c: string[]) => void; onDisabled: () => void }) {
  const { t } = useTranslation();
  const [mode, setMode] = useState<'idle' | 'regenerate' | 'disable'>('idle');
  const [code, setCode] = useState('');
  const [password, setPassword] = useState('');
  const regenerate = useMutation({
    mutationFn: () => api<string[]>({ method: 'POST', url: '/auth/mfa/recovery-codes', data: { code } }),
    onSuccess: (c) => { setMode('idle'); setCode(''); onRegenerated(c); },
  });
  const disable = useMutation({
    mutationFn: () => api({ method: 'POST', url: '/auth/mfa/disable', data: { password, code } }),
    onSuccess: () => { setMode('idle'); setCode(''); setPassword(''); onDisabled(); },
  });

  return (
    <Card>
      <CardContent>
        <Stack sx={{ alignItems: "flex-start" }} spacing={2}>
          <Chip label={t('mfa.on')} color="success" size="small" />
          <Typography>{t('mfa.onBody', { count: remaining })}</Typography>
          {remaining <= 3 && <Alert severity="warning">{t('mfa.lowRecovery')}</Alert>}
          {mode === 'idle' && (
            <Stack sx={{ flexWrap: "wrap" }} direction="row" spacing={1.5}>
              <Button variant="outlined" onClick={() => setMode('regenerate')}>{t('mfa.newRecovery')}</Button>
              <Button color="error" onClick={() => setMode('disable')}>{t('mfa.turnOff')}</Button>
            </Stack>
          )}
          {mode !== 'idle' && (
            <Stack component="form" spacing={2} sx={{ width: '100%', maxWidth: 360 }}
              onSubmit={(e) => { e.preventDefault(); (mode === 'disable' ? disable : regenerate).mutate(); }}>
              <ErrorAlert error={mode === 'disable' ? disable.error : regenerate.error} />
              {mode === 'disable' && (
                <TextField label={t('auth.password')} type="password" autoComplete="current-password"
                  value={password} onChange={(e) => setPassword(e.target.value)} />
              )}
              <TextField slotProps={{ htmlInput: { dir: 'ltr', autoComplete: 'one-time-code' } }} label={t('mfa.codeOrRecovery')} value={code} onChange={(e) => setCode(e.target.value.trim())}
                />
              <Stack direction="row" spacing={1.5}>
                <Button type="submit" variant="contained" color={mode === 'disable' ? 'error' : 'primary'}
                  disabled={!code || (mode === 'disable' && !password)}>
                  {mode === 'disable' ? t('mfa.turnOff') : t('mfa.newRecovery')}
                </Button>
                <Button onClick={() => { setMode('idle'); setCode(''); setPassword(''); }}>{t('common.cancel')}</Button>
              </Stack>
            </Stack>
          )}
        </Stack>
      </CardContent>
    </Card>
  );
}
