import { useEffect, useRef, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Checkbox, CircularProgress, FormControlLabel, List, ListItem, Stack, TextField, Typography,
} from '@mui/material';
import MicOutlined from '@mui/icons-material/MicOutlined';
import StopCircleOutlined from '@mui/icons-material/StopCircleOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { api } from '@/services/api';
import { useAuth } from '@/modules/auth/AuthContext';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { appointmentsApi } from '@/modules/appointments/appointmentsApi';
import type { VoiceInterpretation } from '@/types/api';
import { applyToSchedule, describe, isScheduleChange } from './voiceApply';

const MAX_SECONDS = 60;

/**
 * Set up the clinic by voice: "من السبت للخميس من 5 لـ 10 بالليل والجمعة إجازة", "إجازة من 20 لحد 25 ديسمبر",
 * "ضيف سكرتيرة sara@gmail.com". Speech is turned into text on your own server (open-source Whisper); the
 * changes are shown first and saved only after you tick and confirm them.
 */
export function VoiceAssistantPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { user } = useAuth();
  const { clinic } = useWorkspace();
  const status = useQuery({ queryKey: ['voice-status', clinic?.id], queryFn: () => api<{ speechToText: boolean }>({ url: '/voice/status' }), enabled: !!clinic });
  const [text, setText] = useState('');
  const [result, setResult] = useState<VoiceInterpretation | null>(null);
  const [chosen, setChosen] = useState<boolean[]>([]);
  const [recording, setRecording] = useState(false);
  const [seconds, setSeconds] = useState(0);
  const [done, setDone] = useState<string[] | null>(null);
  const recorder = useRef<MediaRecorder | null>(null);
  const chunks = useRef<Blob[]>([]);
  const [micError, setMicError] = useState<string | null>(null);

  const show = (r: VoiceInterpretation) => { setResult(r); setText(r.text); setChosen(r.commands.map(() => true)); setDone(null); };
  const interpret = useMutation({ mutationFn: () => api<VoiceInterpretation>({ method: 'POST', url: '/voice/interpret', data: { text } }), onSuccess: show });
  const transcribe = useMutation({
    mutationFn: (blob: Blob) => {
      const data = new FormData();
      data.append('audio', blob, blob.type.includes('ogg') ? 'voice.ogg' : 'voice.webm');
      return api<VoiceInterpretation>({ method: 'POST', url: '/voice/transcribe', params: { language: i18n.language === 'ar' ? 'ar' : 'en' }, data, timeout: 180_000 });
    },
    onSuccess: show,
  });

  useEffect(() => {
    if (!recording) return;
    const id = window.setInterval(() => setSeconds((s) => {
      if (s + 1 >= MAX_SECONDS) recorder.current?.stop();
      return s + 1;
    }), 1000);
    return () => window.clearInterval(id);
  }, [recording]);

  const start = async () => {
    setMicError(null);
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      const r = new MediaRecorder(stream);
      chunks.current = [];
      r.ondataavailable = (e) => { if (e.data.size) chunks.current.push(e.data); };
      r.onstop = () => {
        stream.getTracks().forEach((tr) => tr.stop());
        setRecording(false);
        const blob = new Blob(chunks.current, { type: r.mimeType || 'audio/webm' });
        if (blob.size > 0) transcribe.mutate(blob);
      };
      recorder.current = r;
      r.start();
      setSeconds(0);
      setRecording(true);
    } catch {
      setMicError(t('voice.micBlocked'));
    }
  };

  const apply = useMutation({
    mutationFn: async () => {
      const picked = result!.commands.filter((_, i) => chosen[i]);
      const out: string[] = [];
      const scheduleChanges = picked.filter(isScheduleChange);
      if (scheduleChanges.length) {
        const current = await appointmentsApi.schedule(clinic!.id, user!.id);
        await appointmentsApi.saveSchedule(clinic!.id, user!.id, applyToSchedule(current, scheduleChanges, clinic!.currency));
        out.push(t('voice.savedSchedule', { count: scheduleChanges.length }));
      }
      for (const c of picked.filter((x) => x.kind === 'INVITE')) {
        await api({ method: 'POST', url: `/clinics/${clinic!.id}/members`, data: { email: c.email, roles: [c.role] } });
        out.push(t('staff.invited', { email: c.email }));
      }
      return out;
    },
    onSuccess: (out) => {
      setDone(out);
      void qc.invalidateQueries({ queryKey: ['schedule'] });
      void qc.invalidateQueries({ queryKey: ['members'] });
    },
  });

  const busy = transcribe.isPending || interpret.isPending;
  return (
    <Box sx={{ maxWidth: 820 }}>
      <Typography variant="h2" component="h1" sx={{ mb: 1 }}>{t('voice.title')}</Typography>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('voice.intro')}</Typography>
      <Card sx={{ mb: 2 }}>
        <CardContent>
          <Stack spacing={2}>
            {status.data?.speechToText ? (
              <Box sx={{ display: 'flex', gap: 2, alignItems: 'center', flexWrap: 'wrap' }}>
                {!recording ? (
                  <Button size="large" variant="contained" startIcon={<MicOutlined />} disabled={busy} onClick={() => void start()}>{t('voice.speak')}</Button>
                ) : (
                  <Button size="large" color="error" variant="contained" startIcon={<StopCircleOutlined />} onClick={() => recorder.current?.stop()}>
                    {t('voice.stop', { seconds: MAX_SECONDS - seconds })}
                  </Button>
                )}
                {transcribe.isPending && <><CircularProgress size={22} /><Typography color="text.secondary">{t('voice.listening')}</Typography></>}
              </Box>
            ) : status.isSuccess && <Alert severity="info">{t('voice.noSpeech')}</Alert>}
            {micError && <Alert severity="warning">{micError}</Alert>}
            <ErrorAlert error={transcribe.error ?? interpret.error} />
            <TextField label={t('voice.textLabel')} value={text} onChange={(e) => setText(e.target.value)} multiline minRows={2}
              placeholder={t('voice.examples')} />
            <Box><Button variant="outlined" disabled={!text.trim() || busy} onClick={() => interpret.mutate()}>{t('voice.understand')}</Button></Box>
            <Typography variant="body2" color="text.secondary">{t('voice.examplesTitle')} {t('voice.examples')}</Typography>
          </Stack>
        </CardContent>
      </Card>

      {result && (
        <Card>
          <CardContent>
            <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('voice.proposed')}</Typography>
            {result.commands.length === 0 && <Alert severity="warning">{t('voice.nothing')}</Alert>}
            <List dense>
              {result.commands.map((c, i) => (
                <ListItem key={i} disableGutters>
                  <FormControlLabel control={<Checkbox checked={!!chosen[i]} onChange={(e) => setChosen((x) => x.map((v, j) => (j === i ? e.target.checked : v)))} />}
                    label={describe(c, t, i18n.language)} />
                </ListItem>
              ))}
            </List>
            {result.notUnderstood.length > 0 && (
              <Alert severity="warning" sx={{ mb: 1 }}>{t('voice.notUnderstood')}: «{result.notUnderstood.join('»، «')}»</Alert>
            )}
            <ErrorAlert error={apply.error} />
            {done && <Alert severity="success" sx={{ mb: 1 }}>{done.join(' · ')}</Alert>}
            {result.commands.length > 0 && (
              <Button variant="contained" disabled={!chosen.some(Boolean) || apply.isPending || !!done} loading={apply.isPending} onClick={() => apply.mutate()}>{t('voice.apply')}</Button>
            )}
          </CardContent>
        </Card>
      )}
    </Box>
  );
}
