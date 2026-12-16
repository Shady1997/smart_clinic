import { useMemo, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, Stack, Table, TableBody, TableCell,
  TableHead, TableRow, TextField, ToggleButton, ToggleButtonGroup, Tooltip, Typography, useTheme,
} from '@mui/material';
import Add from '@mui/icons-material/Add';
import DeleteOutlineOutlined from '@mui/icons-material/DeleteOutlineOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { chartingApi, type CurvePoint, type GrowthPoint, type Indicator } from './chartingApi';

const VALUE: Record<Indicator, (p: GrowthPoint) => number | undefined> = { WFA: (p) => p.weightKg, LHFA: (p) => p.heightCm, HCFA: (p) => p.headCm };
const UNIT: Record<Indicator, string> = { WFA: 'kg', LHFA: 'cm', HCFA: 'cm' };

/** Percentile chart for one measure: the WHO 3rd–97th and 15th–85th bands, the median, and the child's points. */
export function GrowthChart({ curve, points, indicator, ariaLabel }: { curve: CurvePoint[]; points: GrowthPoint[]; indicator: Indicator; ariaLabel: string }) {
  const theme = useTheme();
  const W = 640, H = 320, L = 44, R = 12, T = 12, B = 32;
  const pts = points.filter((p) => VALUE[indicator](p) !== undefined && p.ageMonths >= 0 && p.ageMonths <= 60);
  const maxAge = Math.min(60, Math.max(24, Math.ceil(Math.max(0, ...pts.map((p) => p.ageMonths)) / 6) * 6 + 6));
  const shown = curve.filter((c) => c.month <= maxAge);
  const vals = [...shown.flatMap((c) => [c.p3, c.p97]), ...pts.map((p) => VALUE[indicator](p)!)];
  const lo = Math.floor(Math.min(...vals) * 0.95), hi = Math.ceil(Math.max(...vals) * 1.03);
  const x = (m: number) => L + (m / maxAge) * (W - L - R);
  const y = (v: number) => T + (1 - (v - lo) / (hi - lo)) * (H - T - B);
  const path = (k: keyof CurvePoint) => shown.map((c, i) => `${i ? 'L' : 'M'}${x(c.month).toFixed(1)},${y(c[k]).toFixed(1)}`).join(' ');
  const band = (a: keyof CurvePoint, b: keyof CurvePoint) =>
    `${path(a)} ${[...shown].reverse().map((c) => `L${x(c.month).toFixed(1)},${y(c[b]).toFixed(1)}`).join(' ')} Z`;
  const step = hi - lo > 40 ? 10 : hi - lo > 15 ? 5 : hi - lo > 6 ? 2 : 1;
  const ticks = Array.from({ length: Math.floor((hi - lo) / step) + 1 }, (_, i) => Math.ceil(lo / step) * step + i * step).filter((v) => v <= hi);
  const main = theme.palette.primary.main;
  return (
    <Box dir="ltr" sx={{ width: '100%', overflowX: 'auto' }}>
      <svg viewBox={`0 0 ${W} ${H}`} width="100%" role="img" aria-label={ariaLabel} style={{ minWidth: 480 }}>
        {ticks.map((v) => <g key={v}><line x1={L} x2={W - R} y1={y(v)} y2={y(v)} stroke={theme.palette.divider} /><text x={L - 6} y={y(v) + 4} fontSize={11} textAnchor="end" fill={theme.palette.text.secondary}>{v}</text></g>)}
        {Array.from({ length: maxAge / 6 + 1 }, (_, i) => i * 6).map((m) => (
          <text key={m} x={x(m)} y={H - 10} fontSize={11} textAnchor="middle" fill={theme.palette.text.secondary}>{m}</text>
        ))}
        <path d={band('p3', 'p97')} fill={main} opacity={0.09} />
        <path d={band('p15', 'p85')} fill={main} opacity={0.12} />
        {(['p3', 'p97'] as const).map((k) => <path key={k} d={path(k)} fill="none" stroke={main} strokeOpacity={0.45} strokeDasharray="4 3" />)}
        <path d={path('p50')} fill="none" stroke={main} strokeWidth={2} strokeOpacity={0.7} />
        {pts.length > 1 && <path d={pts.map((p, i) => `${i ? 'L' : 'M'}${x(p.ageMonths)},${y(VALUE[indicator](p)!)}`).join(' ')} fill="none" stroke={theme.palette.secondary.main} strokeWidth={2} />}
        {pts.map((p) => (
          <circle key={p.id + p.date} cx={x(p.ageMonths)} cy={y(VALUE[indicator](p)!)} r={5} fill={theme.palette.secondary.main} stroke="#fff" strokeWidth={1.5}>
            <title>{`${p.date}: ${VALUE[indicator](p)} ${UNIT[indicator]} (P${p.percentile[indicator] ?? '—'})`}</title>
          </circle>
        ))}
        {(['p97', 'p85', 'p50', 'p15', 'p3'] as const).map((k) => shown.length > 0 && (
          <text key={k} x={W - R - 2} y={y(shown[shown.length - 1][k]) - 3} fontSize={10} textAnchor="end" fill={main}>{k.slice(1)}</text>
        ))}
      </svg>
    </Box>
  );
}

export function GrowthPanel({ patientId, clinicId }: { patientId: string; clinicId?: string }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const canAdd = useCan('MEDICAL_HISTORY_CREATE');
  const canRemove = useCan('MEDICAL_HISTORY_UPDATE');
  const [ind, setInd] = useState<Indicator>('WFA');
  const [adding, setAdding] = useState(false);
  const q = useQuery({ queryKey: ['growth', clinicId, patientId], queryFn: () => chartingApi.growth(patientId), enabled: !!clinicId });
  const remove = useMutation({ mutationFn: (id: string) => chartingApi.unmeasure(patientId, id), onSuccess: () => void qc.invalidateQueries({ queryKey: ['growth'] }) });
  const g = q.data;
  const over5 = useMemo(() => (g?.points ?? []).length > 0 && (g!.points.every((p) => p.ageMonths > 60)), [g]);
  return (
    <Stack spacing={2}>
      <ErrorAlert error={q.error ?? remove.error} onRetry={() => q.refetch()} />
      {g && !g.canChart && <Alert severity="info">{t('growth.needDobSex')}</Alert>}
      {g?.canChart && !g.officialTables && <Alert severity="warning">{t('growth.approximate')}</Alert>}
      {over5 && <Alert severity="info">{t('growth.over5')}</Alert>}
      <Card>
        <CardContent>
          <Stack direction={{ xs: 'column', sm: 'row' }} sx={{ gap: 1.5, alignItems: { sm: 'center' }, mb: 1.5 }}>
            <Typography variant="h4" component="h2" sx={{ flex: 1 }}>{t('growth.title')}</Typography>
            <ToggleButtonGroup size="small" exclusive value={ind} onChange={(_, v) => v && setInd(v)}>
              {(['WFA', 'LHFA', 'HCFA'] as const).map((k) => <ToggleButton key={k} value={k}>{t(`growth.ind.${k}`)}</ToggleButton>)}
            </ToggleButtonGroup>
            {canAdd && <Button variant="contained" startIcon={<Add />} onClick={() => setAdding(true)}>{t('growth.add')}</Button>}
          </Stack>
          {g?.canChart && g.curves[ind] && <GrowthChart curve={g.curves[ind]!} points={g.points} indicator={ind} ariaLabel={t(`growth.ind.${ind}`)} />}
          <Typography variant="caption" color="text.secondary">{t('growth.axis', { unit: UNIT[ind] })}</Typography>
        </CardContent>
      </Card>
      <Card>
        <Box sx={{ overflowX: 'auto' }}>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>{t('growth.date')}</TableCell><TableCell>{t('growth.age')}</TableCell>
                <TableCell>{t('growth.weight')}</TableCell><TableCell>{t('growth.height')}</TableCell><TableCell>{t('growth.head')}</TableCell>
                <TableCell>{t('growth.bmi')}</TableCell><TableCell />
              </TableRow>
            </TableHead>
            <TableBody>
              {(g?.points ?? []).length === 0 && <TableRow><TableCell colSpan={7} sx={{ color: 'text.secondary' }}>{t('growth.none')}</TableCell></TableRow>}
              {[...(g?.points ?? [])].reverse().map((p) => (
                <TableRow key={p.source + p.id}>
                  <TableCell>{formatDate(p.date, i18n.language)}{p.source === 'VISIT' && <Typography component="span" variant="caption" color="text.secondary"> · {t('growth.fromVisit')}</Typography>}</TableCell>
                  <TableCell>{p.ageMonths >= 0 ? t('growth.months', { n: p.ageMonths }) : '—'}</TableCell>
                  <TableCell>{cell(p.weightKg, p.percentile.WFA)}</TableCell>
                  <TableCell>{cell(p.heightCm, p.percentile.LHFA)}</TableCell>
                  <TableCell>{cell(p.headCm, p.percentile.HCFA)}</TableCell>
                  <TableCell>{p.bmi ?? '—'}</TableCell>
                  <TableCell align="right">
                    {p.source === 'ENTRY' && canRemove && (
                      <Tooltip title={t('growth.remove')}><IconButton size="small" onClick={() => remove.mutate(p.id)} aria-label={t('growth.remove')}><DeleteOutlineOutlined fontSize="small" /></IconButton></Tooltip>
                    )}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Box>
      </Card>
      {adding && <MeasureDialog patientId={patientId} onClose={() => setAdding(false)} onSaved={() => { setAdding(false); void qc.invalidateQueries({ queryKey: ['growth'] }); }} />}
    </Stack>
  );
}

function cell(v?: number, pct?: number) {
  if (v === undefined || v === null) return '—';
  const warn = pct !== undefined && (pct < 3 || pct > 97);
  return <><bdi>{v}</bdi>{pct !== undefined && <Typography component="span" variant="caption" sx={{ ms: 0.75, color: warn ? 'error.main' : 'text.secondary', fontWeight: warn ? 700 : 400 }}>P{pct}</Typography>}</>;
}

function MeasureDialog({ patientId, onClose, onSaved }: { patientId: string; onClose: () => void; onSaved: () => void }) {
  const { t } = useTranslation();
  const today = new Date().toISOString().slice(0, 10);
  const [f, setF] = useState({ measuredOn: today, weightKg: '', heightCm: '', headCm: '', note: '' });
  const num = (s: string) => (s.trim() ? Number(s.replace(',', '.')) : undefined);
  const save = useMutation({
    mutationFn: () => chartingApi.measure(patientId, { measuredOn: f.measuredOn, weightKg: num(f.weightKg), heightCm: num(f.heightCm), headCm: num(f.headCm), note: f.note || undefined }),
    onSuccess: onSaved,
  });
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>{t('growth.add')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error} />
          <TextField type="date" label={t('growth.date')} value={f.measuredOn} onChange={(e) => setF({ ...f, measuredOn: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
          <TextField label={`${t('growth.weight')} (kg)`} value={f.weightKg} onChange={(e) => setF({ ...f, weightKg: e.target.value })} slotProps={{ htmlInput: { inputMode: 'decimal' } }} />
          <TextField label={`${t('growth.height')} (cm)`} value={f.heightCm} onChange={(e) => setF({ ...f, heightCm: e.target.value })} slotProps={{ htmlInput: { inputMode: 'decimal' } }} />
          <TextField label={`${t('growth.head')} (cm)`} value={f.headCm} onChange={(e) => setF({ ...f, headCm: e.target.value })} slotProps={{ htmlInput: { inputMode: 'decimal' } }} />
          <TextField label={t('growth.note')} value={f.note} onChange={(e) => setF({ ...f, note: e.target.value })} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" disabled={!f.weightKg && !f.heightCm && !f.headCm} loading={save.isPending} onClick={() => save.mutate()}>{t('common.save')}</Button>
      </DialogActions>
    </Dialog>
  );
}
