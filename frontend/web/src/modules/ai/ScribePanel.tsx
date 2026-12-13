import { useEffect, useRef, useState, type ReactNode } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Checkbox, Chip, FormControlLabel, Stack, TextField, Typography, alpha, useTheme,
} from '@mui/material';
import Mic from '@mui/icons-material/Mic';
import Pause from '@mui/icons-material/Pause';
import Stop from '@mui/icons-material/Stop';
import AutoAwesome from '@mui/icons-material/AutoAwesome';
import Check from '@mui/icons-material/Check';
import { useMutation, useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { api } from '@/services/api';
import type { Diagnosis, ScribeResult, VisitContent } from '@/types/api';

const CHUNK_MS = 45_000;

type Part = 'chiefComplaint' | 'subjective' | 'objective' | 'assessment' | 'plan' | 'diagnoses';

/**
 * AI visit scribe. With the patient's agreement the conversation is recorded in short pieces, each turned into text
 * by the clinic's own speech service (or typed/pasted), then the clinic's AI drafts a note. The doctor applies each
 * part into the visit form and edits it; nothing is saved until the doctor saves the visit.
 */
export function ScribePanel({ visitId, onApply }: { visitId: string; onApply: (patch: Partial<VisitContent>, diagnoses?: Diagnosis[]) => void }) {
  const { t, i18n } = useTranslation();
  const theme = useTheme();
  const lang = i18n.language === 'ar' ? 'ar' : 'en';
  const voice = useQuery({ queryKey: ['voice-status'], queryFn: () => api<{ enabled: boolean }>({ url: '/voice/status' }), meta: { silent: true } });
  const [consent, setConsent] = useState(false);
  const [state, setState] = useState<'idle' | 'recording' | 'paused'>('idle');
  const [seconds, setSeconds] = useState(0);
  const [transcript, setTranscript] = useState('');
  const [pending, setPending] = useState(0);
  const [micError, setMicError] = useState<string | null>(null);
  const [levels, setLevels] = useState<number[]>(Array(40).fill(0));
  const [result, setResult] = useState<ScribeResult | null>(null);
  const [applied, setApplied] = useState<Set<string>>(new Set());
  const stream = useRef<MediaStream | null>(null);
  const recorder = useRef<MediaRecorder | null>(null);
  const timer = useRef<number | null>(null);
  const audioCtx = useRef<AudioContext | null>(null);
  const raf = useRef<number | null>(null);
  const queue = useRef<Promise<void>>(Promise.resolve());
  const stopping = useRef(false);

  const transcribe = (blob: Blob) => {
    setPending((n) => n + 1);
    queue.current = queue.current.then(async () => {
      try {
        const data = new FormData();
        data.append('audio', blob, blob.type.includes('ogg') ? 'visit.ogg' : 'visit.webm');
        const r = await api<{ text: string }>({ method: 'POST', url: '/voice/transcribe', params: { language: lang }, data, timeout: 300_000 });
        if (r.text?.trim()) setTranscript((x) => (x ? `${x}\n${r.text.trim()}` : r.text.trim()));
      } catch {
        setMicError(t('scribe.chunkFailed'));
      } finally {
        setPending((n) => n - 1);
      }
    });
  };

  // One recorder per piece, so each piece is a complete audio file the speech service can read.
  const startPiece = () => {
    if (!stream.current) return;
    const r = new MediaRecorder(stream.current);
    const parts: Blob[] = [];
    r.ondataavailable = (e) => { if (e.data.size) parts.push(e.data); };
    r.onstop = () => {
      const blob = new Blob(parts, { type: r.mimeType });
      if (blob.size > 2000) transcribe(blob);
      if (!stopping.current && stream.current) startPiece();
    };
    r.start();
    recorder.current = r;
    window.setTimeout(() => { if (r.state === 'recording') r.stop(); }, CHUNK_MS);
  };

  const start = async () => {
    setMicError(null);
    try {
      if (!stream.current) {
        stream.current = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true } });
        const ctx = new AudioContext();
        const an = ctx.createAnalyser();
        an.fftSize = 256;
        ctx.createMediaStreamSource(stream.current).connect(an);
        audioCtx.current = ctx;
        const buf = new Uint8Array(an.frequencyBinCount);
        const tick = () => {
          an.getByteTimeDomainData(buf);
          let peak = 0;
          for (const v of buf) peak = Math.max(peak, Math.abs(v - 128));
          setLevels((l) => [...l.slice(1), Math.min(1, peak / 64)]);
          raf.current = requestAnimationFrame(tick);
        };
        tick();
      }
      stopping.current = false;
      startPiece();
      setState('recording');
      timer.current = window.setInterval(() => setSeconds((s) => s + 1), 1000);
    } catch {
      setMicError(t('scribe.micBlocked'));
    }
  };

  const pause = () => {
    stopping.current = true;
    if (recorder.current?.state === 'recording') recorder.current.stop();
    if (timer.current) window.clearInterval(timer.current);
    setState('paused');
  };

  const stop = () => {
    pause();
    stream.current?.getTracks().forEach((tr) => tr.stop());
    stream.current = null;
    if (raf.current) cancelAnimationFrame(raf.current);
    void audioCtx.current?.close();
    audioCtx.current = null;
    setLevels(Array(40).fill(0));
    setState('idle');
  };

  useEffect(() => () => { stopping.current = true; recorder.current?.state === 'recording' && recorder.current.stop(); stream.current?.getTracks().forEach((tr) => tr.stop());
    if (timer.current) window.clearInterval(timer.current); if (raf.current) cancelAnimationFrame(raf.current); void audioCtx.current?.close(); }, []);

  const draft = useMutation({
    mutationFn: () => api<ScribeResult>({ method: 'POST', url: `/visits/${visitId}/scribe`, data: { transcript, language: lang }, timeout: 300_000 }),
    onSuccess: (r) => { setResult(r); setApplied(new Set()); },
  });

  const apply = (part: Part) => {
    if (!result) return;
    if (part === 'diagnoses') {
      onApply({}, result.diagnoses.map((d, i) => ({ description: d.description, code: d.icd10, kind: i === 0 ? 'PRIMARY' : 'SECONDARY', certainty: d.certainty })));
    } else {
      const map: Record<Exclude<Part, 'diagnoses'>, keyof VisitContent> = {
        chiefComplaint: 'chiefComplaint', subjective: 'chiefComplaint', objective: 'examinationFindings', assessment: 'assessment', plan: 'plan',
      };
      onApply({ [map[part]]: result[part] } as Partial<VisitContent>);
    }
    setApplied((s) => new Set(s).add(part));
    void api({ method: 'POST', url: `/scribe/${result.id}/applied`, data: { parts: [part] } }).catch(() => undefined);
  };

  const mmss = `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
  const ai = theme.palette.secondary?.main ?? '#5B4A9E';
  const canRecord = voice.data?.enabled && typeof MediaRecorder !== 'undefined';

  return (
    <Card variant="outlined" sx={{ borderColor: alpha(ai, 0.5), bgcolor: alpha(ai, 0.03) }}>
      <CardContent>
        <Stack direction="row" spacing={1} sx={{ alignItems: 'center', mb: 1 }}>
          <AutoAwesome sx={{ color: ai }} />
          <Typography variant="h4" component="h3" sx={{ flex: 1 }}>{t('scribe.title')}</Typography>
          {result?.demo && <Chip size="small" color="warning" variant="outlined" label={t('scribe.demo')} />}
        </Stack>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 1.5 }}>{t('scribe.intro')}</Typography>

        <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' } }}>
          <Box>
            {canRecord ? (
              <>
                <FormControlLabel control={<Checkbox checked={consent} onChange={(e) => setConsent(e.target.checked)} disabled={state !== 'idle'} />}
                  label={<Typography variant="body2">{t('scribe.consent')}</Typography>} />
                <Stack direction="row" spacing={1} sx={{ alignItems: 'center', my: 1, flexWrap: 'wrap', gap: 1 }}>
                  {state !== 'recording' ? (
                    <Button variant="contained" color="error" startIcon={<Mic />} disabled={!consent} onClick={() => void start()}>
                      {state === 'paused' ? t('scribe.resume') : t('scribe.record')}
                    </Button>
                  ) : (
                    <Button variant="outlined" startIcon={<Pause />} onClick={pause}>{t('scribe.pause')}</Button>
                  )}
                  {state !== 'idle' && <Button startIcon={<Stop />} onClick={stop}>{t('scribe.stop')}</Button>}
                  {state !== 'idle' && (
                    <Stack direction="row" spacing={0.75} sx={{ alignItems: 'center' }}>
                      {state === 'recording' && <Box sx={{ width: 10, height: 10, borderRadius: '50%', bgcolor: 'error.main', animation: 'scPulse 1s infinite', '@keyframes scPulse': { '50%': { opacity: 0.3 } } }} />}
                      <Typography sx={{ fontWeight: 700 }}><bdi>{mmss}</bdi></Typography>
                    </Stack>
                  )}
                </Stack>
                <Box aria-hidden sx={{ display: 'flex', alignItems: 'center', gap: '3px', height: 40, direction: 'ltr' }}>
                  {levels.map((v, i) => <Box key={i} sx={{ width: 4, borderRadius: 2, height: `${Math.max(6, v * 100)}%`, bgcolor: state === 'recording' ? 'error.main' : 'divider', transition: 'height .08s' }} />)}
                </Box>
                {pending > 0 && <Typography variant="body2" color="text.secondary">{t('scribe.transcribing', { count: pending })}</Typography>}
              </>
            ) : (
              <Alert severity="info" sx={{ mb: 1 }}>{t('scribe.noSpeech')}</Alert>
            )}
            {micError && <Alert severity="warning" sx={{ mt: 1 }}>{micError}</Alert>}
          </Box>
          <TextField label={t('scribe.transcript')} value={transcript} onChange={(e) => setTranscript(e.target.value)} multiline minRows={5} maxRows={14}
            placeholder={t('scribe.transcriptPh')} slotProps={{ htmlInput: { dir: 'auto', maxLength: 30000 } }} />
        </Box>

        <Stack direction="row" spacing={1} sx={{ mt: 1.5, alignItems: 'center' }}>
          <Button variant="contained" startIcon={<AutoAwesome />} disabled={transcript.trim().length < 20 || state === 'recording' || pending > 0}
            loading={draft.isPending} onClick={() => draft.mutate()} sx={{ bgcolor: ai, '&:hover': { bgcolor: alpha(ai, 0.85) } }}>{t('scribe.generate')}</Button>
          <Typography variant="caption" color="text.secondary">{t('scribe.notStored')}</Typography>
        </Stack>
        <ErrorAlert error={draft.error} />

        {result && (
          <Box sx={{ mt: 2, display: 'grid', gap: 1.5, gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' } }}>
            {(['chiefComplaint', 'subjective', 'objective', 'assessment', 'plan'] as const).filter((k) => result[k]).map((k) => (
              <NotePart key={k} title={t(`scribe.part.${k}`)} done={applied.has(k)} onApply={() => apply(k)} applyLabel={t('scribe.apply')}>
                <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }} dir="auto">{result[k]}</Typography>
              </NotePart>
            ))}
            {result.diagnoses.length > 0 && (
              <NotePart title={t('scribe.part.diagnoses')} done={applied.has('diagnoses')} onApply={() => apply('diagnoses')} applyLabel={t('scribe.addDiagnoses')}>
                <Stack spacing={0.75}>
                  {result.diagnoses.map((d, i) => (
                    <Stack key={i} direction="row" spacing={1} sx={{ alignItems: 'center' }}>
                      {d.icd10 && <Chip size="small" label={d.icd10} sx={{ fontFamily: 'monospace', direction: 'ltr' }} />}
                      <Typography variant="body2" sx={{ flex: 1 }} dir="auto">{d.description}</Typography>
                      <Typography variant="caption" color="text.secondary">{t(`scribe.certainty.${d.certainty}`)}</Typography>
                    </Stack>
                  ))}
                </Stack>
              </NotePart>
            )}
            {result.questions.length > 0 && (
              <NotePart title={t('scribe.part.questions')}>
                <Box component="ul" sx={{ m: 0, ps: 2.5 }}>{result.questions.map((q, i) => <li key={i}><Typography variant="body2" dir="auto">{q}</Typography></li>)}</Box>
              </NotePart>
            )}
            {result.medications.length > 0 && (
              <NotePart title={t('scribe.part.medications')}>
                <Stack spacing={0.5}>
                  {result.medications.map((m, i) => <Typography key={i} variant="body2"><b dir="ltr">{m.genericName}</b>{m.rationale && ` — ${m.rationale}`}</Typography>)}
                  <Typography variant="caption" color="text.secondary">{t('scribe.medsHint')}</Typography>
                </Stack>
              </NotePart>
            )}
            {result.gaps.length > 0 && <Alert severity="info" sx={{ gridColumn: { md: 'span 2' } }}>{result.gaps.join(' · ')}</Alert>}
          </Box>
        )}
      </CardContent>
    </Card>
  );
}

function NotePart({ title, children, onApply, applyLabel, done }: { title: string; children: ReactNode; onApply?: () => void; applyLabel?: string; done?: boolean }) {
  const { t } = useTranslation();
  return (
    <Box sx={{ border: 1, borderColor: 'divider', borderRadius: 2, p: 1.5, bgcolor: 'background.paper' }}>
      <Stack direction="row" sx={{ alignItems: 'center', mb: 0.75 }}>
        <Typography variant="body2" sx={{ fontWeight: 700, flex: 1 }}>{title}</Typography>
        {onApply && (done
          ? <Chip size="small" color="success" icon={<Check />} label={t('scribe.applied')} />
          : <Button size="small" onClick={onApply}>{applyLabel}</Button>)}
      </Stack>
      {children}
    </Box>
  );
}
