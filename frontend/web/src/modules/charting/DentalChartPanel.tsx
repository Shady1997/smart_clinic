import { useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Stack, TextField, ToggleButton, ToggleButtonGroup,
  Typography,
} from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { chartingApi, TOOTH_CONDITIONS, type Dentition, type Surface, type Tooth, type ToothCondition } from './chartingApi';

export const CONDITION_COLOR: Record<ToothCondition, string> = {
  HEALTHY: '#ffffff', CARIES: '#d32f2f', FILLED: '#1976d2', CROWN: '#f9a825', ROOT_CANAL: '#7b1fa2', FRACTURED: '#ef6c00',
  MISSING: '#9e9e9e', IMPLANT: '#00897b', BRIDGE: '#6d4c41', EXTRACTION_PLANNED: '#c62828', TREATMENT_PLANNED: '#546e7a',
};

/** Patient's right is on the viewer's left (the dentist faces the patient), so the chart is always laid out left-to-right. */
const PERMANENT = { upper: [[18, 17, 16, 15, 14, 13, 12, 11], [21, 22, 23, 24, 25, 26, 27, 28]], lower: [[48, 47, 46, 45, 44, 43, 42, 41], [31, 32, 33, 34, 35, 36, 37, 38]] };
const PRIMARY = { upper: [[55, 54, 53, 52, 51], [61, 62, 63, 64, 65]], lower: [[85, 84, 83, 82, 81], [71, 72, 73, 74, 75]] };
const SURFACES: Surface[] = ['M', 'D', 'O', 'B', 'L'];

/** One tooth: five surfaces (buccal on the outside, lingual towards the tongue, mesial towards the midline). */
export function ToothGlyph({ number, tooth, selected, onClick, size = 40 }: { number: number; tooth?: Tooth; selected?: boolean; onClick?: () => void; size?: number }) {
  const quadrant = Math.floor(number / 10);
  const upper = quadrant === 1 || quadrant === 2 || quadrant === 5 || quadrant === 6;
  const rightSide = quadrant === 1 || quadrant === 4 || quadrant === 5 || quadrant === 8; // patient's right = viewer's left
  const cond = tooth?.condition ?? 'HEALTHY';
  const color = CONDITION_COLOR[cond];
  const whole = cond !== 'HEALTHY' && (!tooth?.surfaces?.length || cond === 'CROWN' || cond === 'IMPLANT' || cond === 'MISSING');
  const fill = (s: Surface) => (whole || tooth?.surfaces?.includes(s) ? color : '#fff');
  const top: Surface = upper ? 'B' : 'L', bottom: Surface = upper ? 'L' : 'B';
  const left: Surface = rightSide ? 'D' : 'M', right: Surface = rightSide ? 'M' : 'D';
  const s = 30, i = 10;
  return (
    <Box component="button" type="button" onClick={onClick} aria-label={`${number}`} aria-pressed={selected}
      sx={{ p: 0.25, border: 0, bgcolor: 'transparent', cursor: onClick ? 'pointer' : 'default', display: 'flex', flexDirection: upper ? 'column' : 'column-reverse', alignItems: 'center', borderRadius: 1, outline: selected ? 2 : 0, outlineColor: 'primary.main' }}>
      <Typography variant="caption" sx={{ lineHeight: 1.2, fontWeight: 600 }}>{number}</Typography>
      <svg width={size} height={size} viewBox="0 0 30 30" opacity={cond === 'MISSING' ? 0.55 : 1}>
        <polygon points={`0,0 ${s},0 ${s - i},${i} ${i},${i}`} fill={fill(top)} stroke="#555" strokeWidth={0.8} />
        <polygon points={`0,${s} ${s},${s} ${s - i},${s - i} ${i},${s - i}`} fill={fill(bottom)} stroke="#555" strokeWidth={0.8} />
        <polygon points={`0,0 ${i},${i} ${i},${s - i} 0,${s}`} fill={fill(left)} stroke="#555" strokeWidth={0.8} />
        <polygon points={`${s},0 ${s - i},${i} ${s - i},${s - i} ${s},${s}`} fill={fill(right)} stroke="#555" strokeWidth={0.8} />
        <rect x={i} y={i} width={s - 2 * i} height={s - 2 * i} fill={fill('O')} stroke="#555" strokeWidth={0.8} />
        {(cond === 'MISSING' || cond === 'EXTRACTION_PLANNED') && <path d="M2 2 L28 28 M28 2 L2 28" stroke={cond === 'MISSING' ? '#333' : '#c62828'} strokeWidth={2.2} />}
        {cond === 'TREATMENT_PLANNED' && <rect x={1} y={1} width={28} height={28} fill="none" stroke="#546e7a" strokeWidth={1.6} strokeDasharray="3 2" />}
        {cond === 'ROOT_CANAL' && <path d="M15 3 L15 27" stroke="#fff" strokeWidth={2} />}
      </svg>
    </Box>
  );
}

export function DentalChartPanel({ patientId, clinicId }: { patientId: string; clinicId?: string }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const canEdit = useCan('MEDICAL_HISTORY_UPDATE');
  const q = useQuery({ queryKey: ['dental', clinicId, patientId], queryFn: () => chartingApi.dental(patientId), enabled: !!clinicId });
  const [editing, setEditing] = useState<number | null>(null);
  const setDentition = useMutation({
    mutationFn: (d: Dentition) => chartingApi.setDentition(patientId, d),
    onSuccess: (c) => qc.setQueryData(['dental', clinicId, patientId], c),
  });
  const chart = q.data;
  const dentition = chart?.dentition ?? 'PERMANENT';
  const sets = dentition === 'PRIMARY' ? [PRIMARY] : dentition === 'MIXED' ? [PERMANENT, PRIMARY] : [PERMANENT];
  const counts = Object.values(chart?.teeth ?? {}).reduce<Record<string, number>>((m, x) => ({ ...m, [x.condition]: (m[x.condition] ?? 0) + 1 }), {});

  const row = (teeth: number[][]) => (
    <Box sx={{ display: 'flex', justifyContent: 'center', gap: 1.5 }}>
      {teeth.map((half, h) => (
        <Box key={h} sx={{ display: 'flex', gap: 0.25, ...(h === 0 ? { borderRight: 2, borderColor: 'divider', pr: 1.5 } : {}) }}>
          {half.map((n) => <ToothGlyph key={n} number={n} tooth={chart?.teeth[String(n)]} selected={editing === n} onClick={canEdit ? () => setEditing(n) : undefined} />)}
        </Box>
      ))}
    </Box>
  );

  return (
    <Stack spacing={2}>
      <ErrorAlert error={q.error ?? setDentition.error} onRetry={() => q.refetch()} />
      <Card>
        <CardContent>
          <Stack direction={{ xs: 'column', sm: 'row' }} sx={{ gap: 1.5, alignItems: { sm: 'center' }, mb: 2 }}>
            <Typography variant="h4" component="h2" sx={{ flex: 1 }}>{t('dental.title')}</Typography>
            <ToggleButtonGroup size="small" exclusive value={dentition} disabled={!canEdit} onChange={(_, v) => v && setDentition.mutate(v)}>
              {(['PERMANENT', 'MIXED', 'PRIMARY'] as const).map((d) => <ToggleButton key={d} value={d}>{t(`dental.dentition.${d}`)}</ToggleButton>)}
            </ToggleButtonGroup>
          </Stack>
          <Box dir="ltr" sx={{ overflowX: 'auto', pb: 1 }}>
            <Stack spacing={1} sx={{ minWidth: 'max-content', mx: 'auto' }}>
              {sets.map((set, k) => <Box key={`u${k}`}>{row(set.upper)}</Box>)}
              <Box sx={{ borderTop: 2, borderColor: 'divider', my: 0.5 }} />
              {[...sets].reverse().map((set, k) => <Box key={`l${k}`}>{row(set.lower)}</Box>)}
            </Stack>
          </Box>
          <Stack direction="row" sx={{ gap: 1, flexWrap: 'wrap', mt: 2 }}>
            {TOOTH_CONDITIONS.filter((c) => c !== 'HEALTHY').map((c) => (
              <Chip key={c} size="small" variant="outlined" label={`${t(`dental.condition.${c}`)}${counts[c] ? ` · ${counts[c]}` : ''}`}
                icon={<Box sx={{ width: 12, height: 12, borderRadius: 0.5, bgcolor: CONDITION_COLOR[c], ms: 1 }} />} />
            ))}
          </Stack>
          {canEdit && <Typography variant="body2" color="text.secondary" sx={{ mt: 1.5 }}>{t('dental.hint')}</Typography>}
        </CardContent>
      </Card>
      <Card>
        <CardContent>
          <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('dental.history')}</Typography>
          {(chart?.history ?? []).length === 0 && <Typography color="text.secondary">{t('dental.noHistory')}</Typography>}
          <Stack spacing={0.75}>
            {(chart?.history ?? []).slice(0, 30).map((h, i) => (
              <Typography key={i} variant="body2">
                <b>{h.tooth}</b> · {h.from ? `${t(`dental.condition.${h.from}`)} → ` : ''}{t(`dental.condition.${h.to}`)}
                {h.surfaces.length > 0 && <> (<bdi>{h.surfaces.join('')}</bdi>)</>}
                {h.note && <> — {h.note}</>}
                <Typography component="span" variant="caption" color="text.secondary"> · {h.byName} · {formatDateTime(h.at, i18n.language)}</Typography>
              </Typography>
            ))}
          </Stack>
        </CardContent>
      </Card>
      {editing !== null && <ToothDialog patientId={patientId} number={editing} tooth={chart?.teeth[String(editing)]} onClose={() => setEditing(null)}
        onSaved={(c) => { qc.setQueryData(['dental', clinicId, patientId], c); setEditing(null); }} />}
    </Stack>
  );
}

function ToothDialog({ patientId, number, tooth, onClose, onSaved }: {
  patientId: string; number: number; tooth?: Tooth; onClose: () => void; onSaved: (c: Awaited<ReturnType<typeof chartingApi.setTooth>>) => void;
}) {
  const { t } = useTranslation();
  const [cond, setCond] = useState<ToothCondition>(tooth?.condition ?? 'CARIES');
  const [surfaces, setSurfaces] = useState<Surface[]>(tooth?.surfaces ?? []);
  const [note, setNote] = useState(tooth?.note ?? '');
  const save = useMutation({ mutationFn: () => chartingApi.setTooth(patientId, String(number), { condition: cond, surfaces, note: note || undefined }), onSuccess: onSaved });
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{t('dental.tooth', { n: number })}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error} />
          <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 1 }}>
            {TOOTH_CONDITIONS.map((c) => (
              <Chip key={c} label={t(`dental.condition.${c}`)} onClick={() => setCond(c)} color={cond === c ? 'primary' : 'default'} variant={cond === c ? 'filled' : 'outlined'}
                icon={<Box sx={{ width: 12, height: 12, borderRadius: 0.5, bgcolor: CONDITION_COLOR[c], border: 1, borderColor: 'divider', ms: 1 }} />} />
            ))}
          </Box>
          <Box>
            <Typography variant="body2" sx={{ mb: 0.75 }}>{t('dental.surfaces')}</Typography>
            <ToggleButtonGroup value={surfaces} onChange={(_, v) => setSurfaces(v)} size="small" dir="ltr">
              {SURFACES.map((s) => <ToggleButton key={s} value={s} title={t(`dental.surface.${s}`)}>{s}</ToggleButton>)}
            </ToggleButtonGroup>
            <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 0.5 }}>{SURFACES.map((s) => `${s} = ${t(`dental.surface.${s}`)}`).join(' · ')}</Typography>
          </Box>
          <TextField label={t('dental.note')} value={note} onChange={(e) => setNote(e.target.value)} multiline minRows={2} slotProps={{ htmlInput: { maxLength: 300 } }} />
          {cond === 'HEALTHY' && <Alert severity="info">{t('dental.healthyHint')}</Alert>}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" loading={save.isPending} onClick={() => save.mutate()}>{t('common.save')}</Button>
      </DialogActions>
    </Dialog>
  );
}
