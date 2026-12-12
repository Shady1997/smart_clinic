import { useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, FormControlLabel, Stack, Switch, Typography,
} from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { api } from '@/services/api';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import type { ClinicConnection, ConsentType, ShareCode } from '@/types/api';
import { PortalBookDialog } from './PortalAppointments';
import { StartChatDialog } from '@/modules/chat/PatientChat';

const TOGGLEABLE: ConsentType[] = ['COMMUNICATIONS', 'AI_PROCESSING', 'EXTERNAL_AI_PROCESSING', 'CROSS_CLINIC_SHARING'];

function useCountdown(until?: string) {
  const [left, setLeft] = useState(0);
  useEffect(() => {
    if (!until) return;
    const tick = () => setLeft(Math.max(0, Math.round((new Date(until).getTime() - Date.now()) / 1000)));
    tick();
    const id = setInterval(tick, 1000);
    return () => clearInterval(id);
  }, [until]);
  return left;
}

export function ShareCodeCard({ hasProfile, locked = false }: { hasProfile: boolean; locked?: boolean }) {
  const { t } = useTranslation();
  const [code, setCode] = useState<ShareCode | null>(null);
  const issue = useMutation({
    mutationFn: () => api<ShareCode>({ method: 'POST', url: '/me/patient-profile/share-code' }),
    onSuccess: setCode,
  });
  const left = useCountdown(code?.expiresAt);
  const active = code && left > 0;

  return (
    <Card>
      <CardContent>
        <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('connect.portalTitle')}</Typography>
        <Typography color="text.secondary" sx={{ mb: 2 }}>{t('connect.portalBody')}</Typography>
        <ErrorAlert error={issue.error} />
        {active ? (
          <Stack sx={{ alignItems: "flex-start" }} spacing={1}>
            <Typography dir="ltr" aria-live="polite"
              sx={{ fontFamily: 'monospace', fontSize: '2.2rem', fontWeight: 600, letterSpacing: '0.18em' }}>
              {code.code}
            </Typography>
            <Typography variant="body2" color="text.secondary">
              {t('connect.expiresIn', { m: Math.floor(left / 60), s: String(left % 60).padStart(2, '0') })}
            </Typography>
            <Typography variant="body2">{t('connect.consentNote')}</Typography>
          </Stack>
        ) : (
          <Button variant="contained" disabled={!hasProfile || locked || issue.isPending} loading={issue.isPending} onClick={() => issue.mutate()}>
            {code ? t('connect.newCode') : t('connect.showCode')}
          </Button>
        )}
        {!hasProfile && <Alert severity="info" sx={{ mt: 2 }}>{t('connect.profileFirst')}</Alert>}
      </CardContent>
    </Card>
  );
}

export function ClinicConnections() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const [booking, setBooking] = useState<ClinicConnection | null>(null);
  const [chatting, setChatting] = useState<ClinicConnection | null>(null);
  const q = useQuery({ queryKey: ['clinic-connections'], queryFn: () => api<ClinicConnection[]>({ url: '/me/clinic-connections' }) });
  const change = useMutation({
    mutationFn: (v: { clinicId: string; type: ConsentType; granted: boolean }) =>
      api({ method: 'PUT', url: `/me/clinic-connections/${v.clinicId}/consents`, data: { type: v.type, granted: v.granted } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['clinic-connections'] }),
  });

  if (!q.data?.length) return null;
  return (
    <Stack spacing={2}>
      <Typography variant="h3" component="h2">{t('connect.myClinics')}</Typography>
      <ErrorAlert error={q.error ?? change.error} />
      {q.data.map((c) => {
        const active = (type: ConsentType) => c.consents.some((x) => x.type === type && x.status === 'GRANTED');
        return (
          <Card key={c.clinicId}>
            <CardContent>
              <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
                <Typography sx={{ fontWeight: 600, flex: 1 }}>{c.clinicName}</Typography>
                <Button size="small" variant="outlined" color="error" onClick={() => setChatting(c)}>{t('chat.urgent')}</Button>
                <Button variant="contained" size="small" onClick={() => setBooking(c)}>{t('appointments.book')}</Button>
              </Box>
              <Typography variant="body2" color="text.secondary" sx={{ mb: 1.5 }}>
                {[c.organizationName, c.city].filter(Boolean).join(' · ')} · {t('connect.since', { date: formatDate(c.connectedAt, i18n.language) })}
              </Typography>
              <Box sx={{ display: 'grid', gap: 0.5 }}>
                {TOGGLEABLE.map((type) => (
                  <FormControlLabel key={type}
                    control={<Switch size="small" checked={active(type)} disabled={change.isPending}
                      onChange={(e) => change.mutate({ clinicId: c.clinicId, type, granted: e.target.checked })} />}
                    label={<Box><Typography variant="body2" sx={{ fontWeight: 500 }}>{t(`consent.type.${type}`)}</Typography>
                      <Typography variant="body2" color="text.secondary">{t(`consent.explain.${type}`)}</Typography></Box>}
                    sx={{ alignItems: 'flex-start', '& .MuiSwitch-root': { mt: 0.25 }, mb: 1 }}
                  />
                ))}
              </Box>
            </CardContent>
          </Card>
        );
      })}
      {chatting && <StartChatDialog clinic={chatting} onClose={() => setChatting(null)} />}
      {booking && <PortalBookDialog clinic={booking} onClose={() => setBooking(null)}
        onBooked={() => { setBooking(null); void qc.invalidateQueries({ queryKey: ['my-appointments'] }); }} />}
    </Stack>
  );
}
