import { useEffect, useRef, useState } from 'react';
import { VideoCallButton } from '@/modules/calls/VideoCall';
import { Box, Chip, CircularProgress, Collapse, IconButton, InputAdornment, Paper, Stack, Tab, Tabs, TextField, Tooltip, Typography } from '@mui/material';
import SearchOutlined from '@mui/icons-material/SearchOutlined';
import PermMediaOutlined from '@mui/icons-material/PermMediaOutlined';
import SendRounded from '@mui/icons-material/SendRounded';
import AttachFileOutlined from '@mui/icons-material/AttachFileOutlined';
import PictureAsPdfOutlined from '@mui/icons-material/PictureAsPdfOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import type { ChatAttachment, ChatMessage, ChatSessionView } from './types';
import { chatApi } from './chatApi';
import { EmergencyBanner } from './EmergencyBanner';

interface Props {
  sessionId: string;
  as: 'doctor' | 'patient';
  header?: (view: ChatSessionView) => React.ReactNode;
}

/** Shared conversation view for doctor and patient. Messages refresh on live events (and every 30 s as a fallback). */
export function ChatConversation({ sessionId, as, header }: Props) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const doctor = as === 'doctor';
  const key = ['chat', as, 'session', sessionId];
  const q = useQuery({
    queryKey: key, queryFn: () => (doctor ? chatApi.doctorSession(sessionId) : chatApi.mySession(sessionId)), refetchInterval: 30_000,
  });
  const [text, setText] = useState('');
  const [search, setSearch] = useState('');
  const [searching, setSearching] = useState(false);
  const [mediaTab, setMediaTab] = useState<'none' | 'IMAGE' | 'PDF'>('none');
  const fileInput = useRef<HTMLInputElement>(null);
  const bottom = useRef<HTMLDivElement>(null);
  const view = q.data;
  const s = view?.session;
  const unread = s ? (doctor ? s.unreadForDoctor : s.unreadForPatient) : 0;

  useEffect(() => { bottom.current?.scrollIntoView({ block: 'end' }); }, [view?.messages.length]);
  useEffect(() => {
    if (!unread) return;
    void (doctor ? chatApi.doctorRead(sessionId) : chatApi.myRead(sessionId)).then(() => qc.invalidateQueries({ queryKey: ['chat'] }));
  }, [unread, doctor, sessionId, qc]);

  const refresh = () => qc.invalidateQueries({ queryKey: ['chat'] });
  const send = useMutation({
    mutationFn: () => (doctor ? chatApi.doctorSend(sessionId, text) : chatApi.mySend(sessionId, text)),
    onSuccess: () => { setText(''); void refresh(); },
  });
  const attach = useMutation({
    mutationFn: (f: File) => (doctor ? chatApi.doctorAttach(sessionId, f, text || undefined) : chatApi.myAttach(sessionId, f, text || undefined)),
    onSuccess: () => { setText(''); void refresh(); },
  });

  if (q.isLoading) return <Box sx={{ display: 'grid', placeItems: 'center', p: 6 }}><CircularProgress /></Box>;
  if (!view || !s) return <ErrorAlert error={q.error} onRetry={() => q.refetch()} />;
  const active = s.status === 'ACTIVE';
  const mine = (m: ChatMessage) => (doctor ? m.sender === 'DOCTOR' : m.sender === 'PATIENT');

  return (
    <Stack sx={{ height: '100%', minHeight: 0 }}>
      {header?.(view)}
      {active && (
        <Box sx={{ px: 2, pt: 1.5, display: 'flex', justifyContent: 'flex-end' }}>
          <VideoCallButton sessionId={s.id} peerName={doctor ? s.patientName : s.doctorName} />
        </Box>
      )}
      <Box sx={{ px: 2, pt: 1.5 }}><EmergencyBanner number={s.emergencyNumber} /></Box>
      <Stack direction="row" sx={{ px: 2, pt: 1, gap: 1, alignItems: 'center' }}>
        <Tooltip title={t('chat.searchMessages')}>
          <IconButton size="small" aria-label={t('chat.searchMessages')} onClick={() => { setSearching(!searching); setSearch(''); }}><SearchOutlined fontSize="small" /></IconButton>
        </Tooltip>
        <Tooltip title={t('chat.shared')}>
          <IconButton size="small" aria-label={t('chat.shared')} onClick={() => setMediaTab(mediaTab === 'none' ? 'IMAGE' : 'none')}><PermMediaOutlined fontSize="small" /></IconButton>
        </Tooltip>
        {searching && (
          <TextField size="small" autoFocus placeholder={t('chat.searchMessages')} value={search} onChange={(e) => setSearch(e.target.value)} sx={{ flex: 1 }}
            slotProps={{ input: { startAdornment: <InputAdornment position="start"><SearchOutlined fontSize="small" /></InputAdornment> } }} />
        )}
      </Stack>
      <Collapse in={mediaTab !== 'none'} unmountOnExit>
        <Box sx={{ px: 2, pb: 1 }}>
          <Tabs value={mediaTab === 'none' ? 'IMAGE' : mediaTab} onChange={(_, v) => setMediaTab(v)} sx={{ minHeight: 36 }}>
            <Tab value="IMAGE" label={t('chat.images', { count: Object.values(view.attachments).filter((a) => a.mediaKind === 'IMAGE').length })} sx={{ minHeight: 36 }} />
            <Tab value="PDF" label={t('chat.files', { count: Object.values(view.attachments).filter((a) => a.mediaKind !== 'IMAGE').length })} sx={{ minHeight: 36 }} />
          </Tabs>
          <Box sx={{ display: 'flex', gap: 1, flexWrap: 'wrap', maxHeight: 220, overflowY: 'auto', pt: 1 }}>
            {Object.values(view.attachments).filter((a) => (mediaTab === 'IMAGE' ? a.mediaKind === 'IMAGE' : a.mediaKind !== 'IMAGE')).map((a) => <Attachment key={a.id} a={a} />)}
            {Object.values(view.attachments).filter((a) => (mediaTab === 'IMAGE' ? a.mediaKind === 'IMAGE' : a.mediaKind !== 'IMAGE')).length === 0 && (
              <Typography variant="body2" color="text.secondary">{t('chat.noShared')}</Typography>
            )}
          </Box>
        </Box>
      </Collapse>
      <Box sx={{ flex: 1, overflowY: 'auto', px: 2, py: 2, display: 'flex', flexDirection: 'column', gap: 1 }} aria-live="polite">
        {searching && search.trim() && view.messages.filter((m) => m.text?.toLowerCase().includes(search.trim().toLowerCase())).length === 0 && (
          <Typography color="text.secondary" sx={{ textAlign: 'center' }}>{t('chat.noMatches')}</Typography>
        )}
        {view.messages.filter((m) => !searching || !search.trim() || (m.text ?? '').toLowerCase().includes(search.trim().toLowerCase())).map((m) => m.sender === 'SYSTEM' ? (
          <Typography key={m.id} variant="body2" color="text.secondary" sx={{ textAlign: 'center', my: 0.5 }}>
            {m.systemKey === 'VIDEO_CALL'
              ? t('chat.system.VIDEO_CALL', { duration: `${Math.floor(Number(m.text ?? 0) / 60)}:${String(Number(m.text ?? 0) % 60).padStart(2, '0')}` })
              : t(`chat.system.${m.systemKey}`, { defaultValue: m.systemKey })}
          </Typography>
        ) : (
          <Box key={m.id} sx={{ alignSelf: mine(m) ? 'flex-end' : 'flex-start', maxWidth: '78%' }}>
            <Paper elevation={0} sx={{
              px: 1.5, py: 1, borderRadius: 2.5,
              bgcolor: mine(m) ? 'primary.main' : 'action.hover', color: mine(m) ? 'primary.contrastText' : 'text.primary',
            }}>
              {m.text && <Typography sx={{ whiteSpace: 'pre-wrap', wordBreak: 'break-word' }} dir="auto">{m.text}</Typography>}
              {m.attachmentIds?.map((id) => view.attachments[id] && <Attachment key={id} a={view.attachments[id]} />)}
            </Paper>
            <Typography variant="caption" color="text.secondary" sx={{ display: 'block', textAlign: mine(m) ? 'end' : 'start', mt: 0.25 }}>
              {new Intl.DateTimeFormat(i18n.language === 'ar' ? 'ar-EG' : 'en-GB', { hour: '2-digit', minute: '2-digit', day: 'numeric', month: 'short' })
                .format(new Date(m.createdAt))}
            </Typography>
          </Box>
        ))}
        {s.summary && (
          <Paper variant="outlined" sx={{ p: 1.5, borderRadius: 2 }}>
            <Typography variant="body2" sx={{ fontWeight: 600 }}>{t('chat.summary')}</Typography>
            <Typography sx={{ whiteSpace: 'pre-wrap' }} dir="auto">{s.summary}</Typography>
          </Paper>
        )}
        <div ref={bottom} />
      </Box>
      <Box sx={{ borderTop: 1, borderColor: 'divider', p: 1.5 }}>
        <ErrorAlert error={send.error ?? attach.error} />
        {active ? (
          <Box component="form" onSubmit={(e) => { e.preventDefault(); if (text.trim()) send.mutate(); }} sx={{ display: 'flex', gap: 1, alignItems: 'flex-end' }}>
            <Tooltip title={t('chat.attach')}>
              <span>
                <IconButton onClick={() => fileInput.current?.click()} disabled={attach.isPending} aria-label={t('chat.attach')}>
                  <AttachFileOutlined />
                </IconButton>
              </span>
            </Tooltip>
            <input ref={fileInput} type="file" hidden accept="image/jpeg,image/png,image/webp,image/heic,application/pdf"
              onChange={(e) => { const f = e.target.files?.[0]; if (f) attach.mutate(f); e.target.value = ''; }} />
            <TextField slotProps={{ htmlInput: { dir: 'auto', maxLength: 4000 } }} multiline maxRows={5} placeholder={t('chat.placeholder')} value={text} onChange={(e) => setText(e.target.value)}
             
              onKeyDown={(e) => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); if (text.trim()) send.mutate(); } }} />
            <IconButton type="submit" color="primary" disabled={!text.trim() || send.isPending} aria-label={t('chat.send')}>
              <SendRounded sx={{ transform: i18n.dir() === 'rtl' ? 'scaleX(-1)' : undefined }} />
            </IconButton>
          </Box>
        ) : (
          <Typography color="text.secondary" sx={{ textAlign: 'center' }}>{t(`chat.closedNote.${s.status}`)}</Typography>
        )}
      </Box>
    </Stack>
  );
}

function Attachment({ a }: { a: ChatAttachment }) {
  const [url, setUrl] = useState<string | null>(null);
  useEffect(() => {
    let u: string | null = null;
    let cancelled = false;
    if (a.mediaKind === 'IMAGE' && a.contentType !== 'image/heic') {
      chatApi.attachmentUrl(a.id).then((x) => { u = x; if (!cancelled) setUrl(x); else URL.revokeObjectURL(x); }).catch(() => undefined);
    }
    return () => { cancelled = true; if (u) URL.revokeObjectURL(u); };
  }, [a.id, a.mediaKind, a.contentType]);
  const open = async () => { const u = await chatApi.attachmentUrl(a.id); window.open(u, '_blank', 'noopener'); };
  return url ? (
    <Box component="img" src={url} alt={a.fileName} onClick={open}
      sx={{ display: 'block', mt: 0.75, maxWidth: 260, maxHeight: 260, borderRadius: 1.5, cursor: 'zoom-in' }} />
  ) : (
    <Chip icon={<PictureAsPdfOutlined />} label={a.fileName} onClick={open} size="small" sx={{ mt: 0.75, bgcolor: 'background.paper' }} />
  );
}
