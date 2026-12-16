import { useRef, useState } from 'react';
import {
  Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem, Slider, Stack, Switch,
  TextField, ToggleButton, ToggleButtonGroup, Typography,
} from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { chartingApi, MARK_KINDS, type BodyMark, type BodyView, type MarkKind } from './chartingApi';

export const MARK_COLOR: Record<MarkKind, string> = {
  PAIN: '#d32f2f', LESION: '#7b1fa2', RASH: '#ef6c00', WOUND: '#c2185b', SWELLING: '#1976d2', SCAR: '#6d4c41', BURN: '#f57c00', OTHER: '#455a64',
};

/** A plain, neutral body outline (viewBox 0 0 200 420). */
function Outline({ view }: { view: BodyView }) {
  const stroke = '#90a4ae';
  return (
    <g fill="#f5f7f8" stroke={stroke} strokeWidth={1.6} strokeLinejoin="round">
      <ellipse cx={100} cy={34} rx={22} ry={26} />
      <rect x={91} y={58} width={18} height={12} rx={3} />
      <path d="M62 72 Q100 64 138 72 L146 150 Q140 200 132 214 L68 214 Q60 200 54 150 Z" />
      <path d="M62 74 Q46 80 42 110 L30 200 Q28 214 36 216 Q44 216 46 204 L60 120" />
      <path d="M138 74 Q154 80 158 110 L170 200 Q172 214 164 216 Q156 216 154 204 L140 120" />
      <path d="M68 212 L66 300 Q64 380 70 404 Q80 412 88 404 L96 300 L100 230 L104 300 L112 404 Q120 412 130 404 Q136 380 134 300 L132 212 Z" />
      {view === 'FRONT' ? (
        <>
          <path d="M84 30 h4 M112 30 h4 M96 44 Q100 47 104 44" fill="none" />
          <circle cx={100} cy={160} r={2} fill={stroke} />
        </>
      ) : (
        <path d="M100 76 L100 206 M80 96 Q86 112 80 128 M120 96 Q114 112 120 128" fill="none" />
      )}
    </g>
  );
}

export function BodyDiagramPanel({ patientId, clinicId, visitId }: { patientId: string; clinicId?: string; visitId?: string }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const canAdd = useCan('MEDICAL_HISTORY_CREATE');
  const canChange = useCan('MEDICAL_HISTORY_UPDATE');
  const [view, setView] = useState<BodyView>('FRONT');
  const [all, setAll] = useState(false);
  const [draft, setDraft] = useState<{ x: number; y: number } | null>(null);
  const svg = useRef<SVGSVGElement>(null);
  const q = useQuery({ queryKey: ['body-marks', clinicId, patientId, all], queryFn: () => chartingApi.marks(patientId, all), enabled: !!clinicId });
  const status = useMutation({
    mutationFn: ({ id, s }: { id: string; s: BodyMark['status'] }) => chartingApi.markStatus(patientId, id, s),
    onSuccess: () => void qc.invalidateQueries({ queryKey: ['body-marks'] }),
  });
  const marks = (q.data ?? []).filter((m) => m.view === view);
  const click = (e: React.MouseEvent<SVGSVGElement>) => {
    if (!canAdd || !svg.current) return;
    const r = svg.current.getBoundingClientRect();
    setDraft({ x: Math.min(1, Math.max(0, (e.clientX - r.left) / r.width)), y: Math.min(1, Math.max(0, (e.clientY - r.top) / r.height)) });
  };
  return (
    <Stack spacing={2}>
      <ErrorAlert error={q.error ?? status.error} onRetry={() => q.refetch()} />
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', md: '320px 1fr' } }}>
        <Card>
          <CardContent>
            <ToggleButtonGroup size="small" exclusive fullWidth value={view} onChange={(_, v) => v && setView(v)} sx={{ mb: 1.5 }}>
              <ToggleButton value="FRONT">{t('body.front')}</ToggleButton>
              <ToggleButton value="BACK">{t('body.back')}</ToggleButton>
            </ToggleButtonGroup>
            <Box dir="ltr" sx={{ display: 'flex', justifyContent: 'center' }}>
              <svg ref={svg} viewBox="0 0 200 420" width="100%" style={{ maxWidth: 260, cursor: canAdd ? 'crosshair' : 'default' }} onClick={click}
                role="img" aria-label={t('body.diagram', { view: t(view === 'FRONT' ? 'body.front' : 'body.back') })}>
                <Outline view={view} />
                {marks.map((m) => (
                  <g key={m.id} opacity={m.status === 'ACTIVE' ? 1 : 0.4}>
                    <circle cx={m.x * 200} cy={m.y * 420} r={7} fill={MARK_COLOR[m.kind]} stroke="#fff" strokeWidth={2} />
                    <title>{`${t(`body.kind.${m.kind}`)}${m.label ? ` — ${m.label}` : ''}`}</title>
                  </g>
                ))}
                {draft && <circle cx={draft.x * 200} cy={draft.y * 420} r={7} fill="none" stroke="#000" strokeDasharray="2 2" strokeWidth={1.5} />}
              </svg>
            </Box>
            <Typography variant="caption" color="text.secondary" sx={{ display: 'block', textAlign: 'center' }}>
              {t(view === 'FRONT' ? 'body.frontHint' : 'body.backHint')}{canAdd ? ` ${t('body.tapToAdd')}` : ''}
            </Typography>
          </CardContent>
        </Card>
        <Card>
          <CardContent>
            <Stack direction="row" sx={{ alignItems: 'center', mb: 1 }}>
              <Typography variant="h4" component="h2" sx={{ flex: 1 }}>{t('body.title')}</Typography>
              <FormControlLabel control={<Switch checked={all} onChange={(e) => setAll(e.target.checked)} />} label={t('body.showResolved')} />
            </Stack>
            {(q.data ?? []).length === 0 && <Typography color="text.secondary">{t('body.none')}</Typography>}
            <Stack spacing={1}>
              {(q.data ?? []).map((m) => (
                <Stack key={m.id} direction="row" sx={{ gap: 1, alignItems: 'center', opacity: m.status === 'ACTIVE' ? 1 : 0.6 }}>
                  <Box sx={{ width: 12, height: 12, borderRadius: '50%', bgcolor: MARK_COLOR[m.kind], flexShrink: 0 }} />
                  <Box sx={{ flex: 1, minWidth: 0 }}>
                    <Typography sx={{ fontWeight: 600 }}>
                      {t(`body.kind.${m.kind}`)}{m.label && ` — ${m.label}`}{m.severity !== undefined && m.severity !== null && ` · ${t('body.painScore', { n: m.severity })}`}
                      {' '}<Chip size="small" variant="outlined" label={t(m.view === 'FRONT' ? 'body.front' : 'body.back')} />
                    </Typography>
                    {m.note && <Typography variant="body2">{m.note}</Typography>}
                    <Typography variant="caption" color="text.secondary">{m.byName} · {formatDateTime(m.recordedAt, i18n.language)}</Typography>
                  </Box>
                  {canChange && m.status === 'ACTIVE' && <Button size="small" onClick={() => status.mutate({ id: m.id, s: 'RESOLVED' })}>{t('body.resolve')}</Button>}
                  {canChange && m.status === 'RESOLVED' && <Button size="small" onClick={() => status.mutate({ id: m.id, s: 'ACTIVE' })}>{t('body.reopen')}</Button>}
                  {canChange && <Button size="small" color="error" onClick={() => status.mutate({ id: m.id, s: 'ENTERED_IN_ERROR' })}>{t('body.error')}</Button>}
                </Stack>
              ))}
            </Stack>
          </CardContent>
        </Card>
      </Box>
      {draft && <MarkDialog patientId={patientId} view={view} at={draft} visitId={visitId} onClose={() => setDraft(null)}
        onSaved={() => { setDraft(null); void qc.invalidateQueries({ queryKey: ['body-marks'] }); }} />}
    </Stack>
  );
}

function MarkDialog({ patientId, view, at, visitId, onClose, onSaved }: {
  patientId: string; view: BodyView; at: { x: number; y: number }; visitId?: string; onClose: () => void; onSaved: () => void;
}) {
  const { t } = useTranslation();
  const [kind, setKind] = useState<MarkKind>('PAIN');
  const [label, setLabel] = useState('');
  const [note, setNote] = useState('');
  const [severity, setSeverity] = useState(5);
  const save = useMutation({
    mutationFn: () => chartingApi.addMark(patientId, { view, x: at.x, y: at.y, kind, label: label || undefined, note: note || undefined,
      severity: kind === 'PAIN' ? severity : undefined, visitId }),
    onSuccess: onSaved,
  });
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>{t('body.add')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error} />
          <TextField select label={t('body.kindLabel')} value={kind} onChange={(e) => setKind(e.target.value as MarkKind)}>
            {MARK_KINDS.map((k) => <MenuItem key={k} value={k}>{t(`body.kind.${k}`)}</MenuItem>)}
          </TextField>
          <TextField label={t('body.label')} value={label} onChange={(e) => setLabel(e.target.value)} placeholder={t('body.labelExample')} />
          {kind === 'PAIN' && (
            <Box>
              <Typography variant="body2">{t('body.painScore', { n: severity })}</Typography>
              <Slider value={severity} min={0} max={10} step={1} marks onChange={(_, v) => setSeverity(v as number)} aria-label={t('body.pain')} />
            </Box>
          )}
          <TextField label={t('body.note')} value={note} onChange={(e) => setNote(e.target.value)} multiline minRows={2} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" loading={save.isPending} onClick={() => save.mutate()}>{t('common.save')}</Button>
      </DialogActions>
    </Dialog>
  );
}
