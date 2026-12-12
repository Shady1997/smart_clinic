import { useState } from 'react';
import { Link as RouterLink, useNavigate, useParams } from 'react-router-dom';
import {
  Alert, Badge, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, List, ListItemButton,
  Paper, Radio, Stack, TextField, Typography,
} from '@mui/material';
import ArrowBack from '@mui/icons-material/ArrowBack';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ApiError } from '@/services/api';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatMoney } from '@/modules/payments/money';
import { goToCheckout } from '@/modules/payments/paymentsApi';
import type { ClinicConnection } from '@/types/api';
import { chatApi } from './chatApi';
import { ChatConversation } from './ChatConversation';
import { EmergencyBanner } from './EmergencyBanner';

export function StartChatDialog({ clinic, onClose }: { clinic: ClinicConnection; onClose: () => void }) {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const offers = useQuery({ queryKey: ['chat', 'offers', clinic.clinicId], queryFn: () => chatApi.offers(clinic.clinicId) });
  const [doctor, setDoctor] = useState('');
  const [message, setMessage] = useState('');
  const [key] = useState(() => crypto.randomUUID());
  const m = useMutation({
    mutationFn: () => chatApi.request(clinic.clinicId, doctor, message, key),
    onSuccess: (r) => { if (r.checkoutUrl) goToCheckout(r.checkoutUrl); else navigate(`/me/chat/${r.session.id}`); },
    onError: (e) => {
      if (e instanceof ApiError && e.code === 'CHAT_ALREADY_OPEN') navigate(`/me/chat/${(e.details as { sessionId: string }).sessionId}`);
    },
  });
  const selected = offers.data?.find((o) => o.doctorId === doctor);
  return (
    <Dialog open onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>{t('chat.startTitle', { clinic: clinic.clinicName })}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <EmergencyBanner />
          <ErrorAlert error={offers.error ?? m.error} />
          {offers.isSuccess && offers.data.length === 0 && <Typography color="text.secondary">{t('chat.noOffers')}</Typography>}
          <List disablePadding>
            {(offers.data ?? []).map((o) => (
              <ListItemButton key={o.doctorId} selected={doctor === o.doctorId} disabled={!o.acceptingNow} onClick={() => setDoctor(o.doctorId)}
                sx={{ borderRadius: 2, gap: 1 }}>
                <Radio checked={doctor === o.doctorId} size="small" />
                <Box sx={{ flex: 1 }}>
                  <Typography sx={{ fontWeight: 600 }}>{o.doctorName}</Typography>
                  <Typography variant="body2" color="text.secondary">
                    {o.acceptingNow ? t('chat.replyWithin', { minutes: o.expectedReplyMinutes }) : t('chat.notNow')} · {t('chat.openFor', { hours: o.maxDurationHours })}
                  </Typography>
                </Box>
                <Typography sx={{ fontWeight: 600 }}>{o.priceMinor > 0 && o.currency ? formatMoney(o.priceMinor, o.currency, i18n.language) : t('chat.free')}</Typography>
              </ListItemButton>
            ))}
          </List>
          <TextField slotProps={{ htmlInput: { dir: 'auto', maxLength: 4000 } }} label={t('chat.firstMessage')} helperText={t('chat.firstMessageHint')} value={message} onChange={(e) => setMessage(e.target.value)}
            multiline minRows={3} />
          {selected && selected.priceMinor > 0 && <Alert severity="info">{t('chat.refundPromise')}</Alert>}
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" onClick={() => m.mutate()} disabled={!doctor || !message.trim() || m.isPending} loading={m.isPending}>
          {selected && selected.priceMinor > 0 ? t('chat.payAndStart') : t('chat.start')}
        </Button>
      </DialogActions>
    </Dialog>
  );
}

export function MyChats() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const q = useQuery({ queryKey: ['chat', 'patient', 'sessions'], queryFn: chatApi.mySessions });
  const rows = (q.data ?? []).filter((s) => s.status !== 'CANCELLED' && s.status !== 'PENDING_PAYMENT');
  if (!rows.length) return null;
  return (
    <Card>
      <CardContent>
        <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('chat.myChats')}</Typography>
        <List disablePadding>
          {rows.map((s) => (
            <ListItemButton key={s.id} onClick={() => navigate(`/me/chat/${s.id}`)} sx={{ borderRadius: 2, gap: 1 }}>
              <Box sx={{ flex: 1 }}>
                <Typography sx={{ fontWeight: s.unreadForPatient ? 700 : 500 }}>{s.doctorName}</Typography>
                <Typography variant="body2" color="text.secondary">{s.clinicName}</Typography>
              </Box>
              <Chip size="small" variant="outlined" color={s.status === 'ACTIVE' ? 'success' : 'default'} label={t(`chat.status.${s.status}`)} />
              {s.unreadForPatient > 0 && <Badge badgeContent={s.unreadForPatient} color="error" sx={{ mx: 1 }} />}
            </ListItemButton>
          ))}
        </List>
      </CardContent>
    </Card>
  );
}

export function PatientChatPage() {
  const { sessionId = '' } = useParams();
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const close = useMutation({ mutationFn: () => chatApi.myClose(sessionId), onSuccess: () => qc.invalidateQueries({ queryKey: ['chat'] }) });
  return (
    <Box sx={{ maxWidth: 820, mx: 'auto', px: { xs: 0, sm: 2 }, py: { xs: 0, sm: 3 }, height: { xs: '100vh', sm: 'calc(100vh - 48px)' } }}>
      <Paper variant="outlined" sx={{ height: '100%', display: 'flex', flexDirection: 'column', borderRadius: { xs: 0, sm: 2.5 }, overflow: 'hidden' }}>
        <ChatConversation sessionId={sessionId} as="patient" header={(v) => (
          <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, px: 2, py: 1.25, borderBottom: 1, borderColor: 'divider' }}>
            <Button component={RouterLink} to="/me" startIcon={<ArrowBack sx={{ transform: i18n.dir() === 'rtl' ? 'scaleX(-1)' : undefined }} />}>
              {t('common.back')}
            </Button>
            <Box sx={{ flex: 1, minWidth: 0 }}>
              <Typography sx={{ fontWeight: 600 }} noWrap>{v.session.doctorName}</Typography>
              <Typography variant="body2" color="text.secondary">{v.session.clinicName} · {t(`chat.status.${v.session.status}`)}</Typography>
            </Box>
            {v.session.status === 'ACTIVE' && <Button size="small" onClick={() => close.mutate()}>{t('chat.endChat')}</Button>}
          </Box>
        )} />
      </Paper>
    </Box>
  );
}
