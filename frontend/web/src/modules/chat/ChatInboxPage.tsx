import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import {
  Badge, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, IconButton, List, ListItemButton,
  Paper, Snackbar, Stack, Switch, TextField, Tooltip, Typography, useMediaQuery, useTheme,
} from '@mui/material';
import NotificationsOffOutlined from '@mui/icons-material/NotificationsOffOutlined';
import NotificationsActiveOutlined from '@mui/icons-material/NotificationsActiveOutlined';
import ArrowBack from '@mui/icons-material/ArrowBack';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useAuth } from '@/modules/auth/AuthContext';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { formatMoney, toMajor, toMinor } from '@/modules/payments/money';
import { useRealtime } from '@/modules/realtime/RealtimeProvider';
import type { ChatSession, ChatSettings } from './types';
import { chatApi } from './chatApi';
import { ChatConversation } from './ChatConversation';
import { timeAgo } from '@/modules/notifications/render';

export function ChatInboxPage() {
  const { t, i18n } = useTranslation();
  const theme = useTheme();
  const wide = useMediaQuery(theme.breakpoints.up('md'));
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const { connected, error: liveError } = useRealtime();
  const [params, setParams] = useSearchParams();
  const selected = params.get('session');
  const [settingsOpen, setSettingsOpen] = useState(false);
  const q = useQuery({ queryKey: ['chat', 'doctor', 'sessions', clinic?.id], queryFn: chatApi.doctorSessions, enabled: !!clinic, refetchInterval: 60_000 });
  const rows = q.data ?? [];
  const open = (id: string) => setParams({ session: id });

  const list = (
    <Paper variant="outlined" sx={{ borderRadius: 2.5, overflow: 'hidden', height: '100%' }}>
      {q.isSuccess && rows.length === 0 && <Typography color="text.secondary" sx={{ p: 3 }}>{t('chat.noChats')}</Typography>}
      <List disablePadding>
        {rows.map((s) => (
          <ListItemButton key={s.id} selected={s.id === selected} onClick={() => open(s.id)} divider sx={{ alignItems: 'flex-start', gap: 1 }}>
            <Box sx={{ flex: 1, minWidth: 0 }}>
              <Typography sx={{ fontWeight: s.unreadForDoctor ? 700 : 500 }} noWrap>{s.patientName}</Typography>
              <Typography variant="body2" color="text.secondary">
                {t(`chat.status.${s.status}`)}{s.lastMessageAt && ` · ${timeAgo(s.lastMessageAt, i18n.language)}`}
              </Typography>
            </Box>
            {s.doctorNotificationsMuted && <NotificationsOffOutlined fontSize="small" color="disabled" />}
            {s.unreadForDoctor > 0 && <Badge badgeContent={s.unreadForDoctor} color="error" sx={{ mt: 1.5, mx: 1 }} />}
          </ListItemButton>
        ))}
      </List>
    </Paper>
  );

  return (
    <>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 2, mb: 2, flexWrap: 'wrap' }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('chat.title')}</Typography>
        <Tooltip title={!connected && liveError ? liveError : ''}>
          <Chip size="small" variant="outlined" color={connected ? 'success' : liveError ? 'warning' : 'default'} label={connected ? t('chat.live') : t('chat.reconnecting')} />
        </Tooltip>
        <Button variant="outlined" onClick={() => setSettingsOpen(true)}>{t('chat.settings')}</Button>
      </Box>
      <ErrorAlert error={q.error} onRetry={() => q.refetch()} />
      <Box sx={{ display: 'grid', gridTemplateColumns: wide ? '320px 1fr' : '1fr', gap: 2, height: 'calc(100vh - 210px)', minHeight: 420 }}>
        {(wide || !selected) && list}
        {selected ? (
          <Paper variant="outlined" sx={{ borderRadius: 2.5, overflow: 'hidden', display: 'flex', flexDirection: 'column', minHeight: 0 }}>
            <ChatConversation key={selected} sessionId={selected} as="doctor"
              header={(v) => <DoctorHeader session={v.session} onBack={wide ? undefined : () => setParams({})}
                onChanged={() => qc.invalidateQueries({ queryKey: ['chat'] })} />} />
          </Paper>
        ) : wide ? (
          <Paper variant="outlined" sx={{ borderRadius: 2.5, display: 'grid', placeItems: 'center', color: 'text.secondary' }}>
            {t('chat.pick')}
          </Paper>
        ) : null}
      </Box>
      {settingsOpen && <SettingsDialog onClose={() => setSettingsOpen(false)} />}
    </>
  );
}

function DoctorHeader({ session: s, onBack, onChanged }: { session: ChatSession; onBack?: () => void; onChanged: () => void }) {
  const { t, i18n } = useTranslation();
  const [closing, setClosing] = useState(false);
  const [blocking, setBlocking] = useState(false);
  const [summary, setSummary] = useState('');
  const [reason, setReason] = useState('');
  const mute = useMutation({ mutationFn: () => chatApi.mute(s.id, !s.doctorNotificationsMuted), onSuccess: onChanged });
  const close = useMutation({ mutationFn: () => chatApi.close(s.id, summary), onSuccess: () => { setClosing(false); onChanged(); } });
  const block = useMutation({ mutationFn: () => chatApi.block(s.patientId, reason), onSuccess: () => { setBlocking(false); onChanged(); } });
  return (
    <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, px: 2, py: 1.25, borderBottom: 1, borderColor: 'divider', flexWrap: 'wrap' }}>
      {onBack && <IconButton onClick={onBack} aria-label={t('common.back')}><ArrowBack sx={{ transform: i18n.dir() === 'rtl' ? 'scaleX(-1)' : undefined }} /></IconButton>}
      <Box sx={{ flex: 1, minWidth: 0 }}>
        <Typography sx={{ fontWeight: 600 }} noWrap>{s.patientName}</Typography>
        <Typography variant="body2" color="text.secondary">
          {t(`chat.status.${s.status}`)} · {formatMoney(s.priceMinor, s.currency, i18n.language)}
          {s.expiresAt && s.status === 'ACTIVE' && ` · ${t('chat.endsAt', { time: new Date(s.expiresAt).toLocaleString(i18n.language === 'ar' ? 'ar-EG' : 'en-GB', { dateStyle: 'short', timeStyle: 'short' }) })}`}
        </Typography>
      </Box>
      {s.status === 'ACTIVE' && (
        <>
          <Tooltip title={s.doctorNotificationsMuted ? t('chat.unmute') : t('chat.mute')}>
            <IconButton onClick={() => mute.mutate()} aria-pressed={s.doctorNotificationsMuted} aria-label={s.doctorNotificationsMuted ? t('chat.unmute') : t('chat.mute')}>
              {s.doctorNotificationsMuted ? <NotificationsOffOutlined /> : <NotificationsActiveOutlined />}
            </IconButton>
          </Tooltip>
          <Button size="small" onClick={() => setClosing(true)}>{t('chat.close')}</Button>
        </>
      )}
      <Button size="small" color="error" onClick={() => setBlocking(true)}>{t('chat.block')}</Button>

      <Dialog open={closing} onClose={() => setClosing(false)} maxWidth="sm" fullWidth>
        <DialogTitle>{t('chat.closeTitle')}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ pt: 1 }}>
            <ErrorAlert error={close.error} />
            <TextField slotProps={{ htmlInput: { dir: 'auto' } }} label={t('chat.summaryLabel')} helperText={t('chat.summaryHint')} value={summary} onChange={(e) => setSummary(e.target.value)}
              multiline minRows={3} />
          </Stack>
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={() => setClosing(false)}>{t('common.cancel')}</Button>
          <Button variant="contained" onClick={() => close.mutate()} disabled={close.isPending} loading={close.isPending}>{t('chat.close')}</Button>
        </DialogActions>
      </Dialog>
      <Dialog open={blocking} onClose={() => setBlocking(false)} maxWidth="xs" fullWidth>
        <DialogTitle>{t('chat.blockTitle', { name: s.patientName })}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ pt: 1 }}>
            <Typography color="text.secondary">{t('chat.blockBody')}</Typography>
            <ErrorAlert error={block.error} />
            <TextField label={t('chat.blockReason')} value={reason} onChange={(e) => setReason(e.target.value)} />
          </Stack>
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={() => setBlocking(false)}>{t('common.cancel')}</Button>
          <Button color="error" variant="contained" onClick={() => block.mutate()} disabled={block.isPending} loading={block.isPending}>{t('chat.block')}</Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}

function SettingsDialog({ onClose }: { onClose: () => void }) {
  const { t } = useTranslation();
  const { clinic } = useWorkspace();
  const { user } = useAuth();
  const currency = clinic?.currency ?? 'EGP';
  const q = useQuery({ queryKey: ['chat-settings', clinic?.id, user?.id], queryFn: () => chatApi.settings(clinic!.id, user!.id), enabled: !!clinic && !!user });
  const [s, setS] = useState<ChatSettings | null>(null);
  const [price, setPrice] = useState('');
  const [saved, setSaved] = useState(false);
  useEffect(() => { if (q.data) { setS(q.data); setPrice(q.data.priceMinor ? toMajor(q.data.priceMinor, currency) : ''); } }, [q.data, currency]);
  const priceMinor = price.trim() === '' ? 0 : toMinor(price, currency);
  const save = useMutation({ mutationFn: () => chatApi.saveSettings(clinic!.id, user!.id, { ...s!, priceMinor }), onSuccess: () => setSaved(true) });
  return (
    <Dialog open onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>{t('chat.settings')}</DialogTitle>
      <DialogContent>
        <ErrorAlert error={q.error ?? save.error} />
        {s && (
          <Stack spacing={2} sx={{ pt: 1 }}>
            <FormControlLabel label={t('chat.offer')} control={<Switch checked={s.enabled} onChange={(e) => setS({ ...s, enabled: e.target.checked })} />} />
            <FormControlLabel label={t('chat.acceptingNow')} disabled={!s.enabled}
              control={<Switch checked={s.acceptingNow} onChange={(e) => setS({ ...s, acceptingNow: e.target.checked })} />} />
            <TextField slotProps={{ htmlInput: { inputMode: 'decimal', dir: 'ltr' } }} label={t('chat.price', { currency })} value={price} onChange={(e) => setPrice(e.target.value)}
              error={!Number.isFinite(priceMinor)} helperText={t('chat.priceHint')} />
            <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: '1fr 1fr' }}>
              <TextField slotProps={{ htmlInput: { min: 1, max: 168 } }} type="number" label={t('chat.duration')} value={s.maxDurationHours}
                onChange={(e) => setS({ ...s, maxDurationHours: Number(e.target.value) })} />
              <TextField slotProps={{ htmlInput: { min: 5, max: 2880 } }} type="number" label={t('chat.replyTime')} value={s.expectedReplyMinutes}
                onChange={(e) => setS({ ...s, expectedReplyMinutes: Number(e.target.value) })} />
            </Box>
            <Typography variant="body2" color="text.secondary">{t('chat.refundRule')}</Typography>
          </Stack>
        )}
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.close')}</Button>
        <Button variant="contained" onClick={() => save.mutate()} disabled={!s || save.isPending || !Number.isFinite(priceMinor)} loading={save.isPending}>{t('common.save')}</Button>
      </DialogActions>
      <Snackbar open={saved} autoHideDuration={2500} onClose={() => setSaved(false)} message={t('chat.saved')} />
    </Dialog>
  );
}
