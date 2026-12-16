import { Box, Card, CardContent, Chip, Stack, Typography, useTheme } from '@mui/material';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { chartingApi, type LabSeries } from '@/modules/charting/chartingApi';

/** One small chart per test: the values over time, the reference range shaded, out-of-range points in red. */
export function TrendChart({ s, ariaLabel }: { s: LabSeries; ariaLabel: string }) {
  const theme = useTheme();
  const W = 320, H = 120, P = 8;
  const ref = [...s.points].reverse().find((p) => p.refLow !== undefined || p.refHigh !== undefined);
  const vals = [...s.points.map((p) => p.value), ...(ref?.refLow !== undefined ? [ref.refLow] : []), ...(ref?.refHigh !== undefined ? [ref.refHigh] : [])];
  let lo = Math.min(...vals), hi = Math.max(...vals);
  if (hi === lo) { hi += 1; lo -= 1; }
  const pad = (hi - lo) * 0.12;
  lo -= pad; hi += pad;
  const t0 = new Date(s.points[0].at).getTime(), t1 = new Date(s.points[s.points.length - 1].at).getTime();
  const x = (at: string) => (t1 === t0 ? W / 2 : P + ((new Date(at).getTime() - t0) / (t1 - t0)) * (W - 2 * P));
  const y = (v: number) => P + (1 - (v - lo) / (hi - lo)) * (H - 2 * P);
  return (
    <Box dir="ltr">
      <svg viewBox={`0 0 ${W} ${H}`} width="100%" role="img" aria-label={ariaLabel}>
        {ref && <rect x={0} width={W} y={y(ref.refHigh ?? hi)} height={Math.max(0, y(ref.refLow ?? lo) - y(ref.refHigh ?? hi))} fill={theme.palette.success.main} opacity={0.1} />}
        {s.points.length > 1 && <path d={s.points.map((p, i) => `${i ? 'L' : 'M'}${x(p.at)},${y(p.value)}`).join(' ')} fill="none" stroke={theme.palette.primary.main} strokeWidth={2} />}
        {s.points.map((p) => (
          <circle key={p.orderId + p.at} cx={x(p.at)} cy={y(p.value)} r={4}
            fill={p.flag === 'HIGH' || p.flag === 'LOW' ? theme.palette.error.main : theme.palette.primary.main} stroke="#fff" strokeWidth={1.5}>
            <title>{`${p.at.slice(0, 10)}: ${p.text}`}</title>
          </circle>
        ))}
      </svg>
    </Box>
  );
}

export function LabTrendsPanel({ patientId, clinicId }: { patientId: string; clinicId?: string }) {
  const { t, i18n } = useTranslation();
  const q = useQuery({ queryKey: ['lab-trends', clinicId, patientId], queryFn: () => chartingApi.labTrends(patientId), enabled: !!clinicId });
  return (
    <Stack spacing={2}>
      <ErrorAlert error={q.error} onRetry={() => q.refetch()} />
      {q.isSuccess && q.data.length === 0 && <Typography color="text.secondary">{t('trends.none')}</Typography>}
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: 'repeat(auto-fill, minmax(300px, 1fr))' }}>
        {(q.data ?? []).map((s) => (
          <Card key={s.name + (s.unit ?? '')}>
            <CardContent>
              <Stack direction="row" sx={{ alignItems: 'baseline', gap: 1, mb: 0.5 }}>
                <Typography sx={{ fontWeight: 700, flex: 1 }}><bdi>{s.name}</bdi></Typography>
                <Typography sx={{ fontWeight: 700, color: s.latest.flag === 'HIGH' || s.latest.flag === 'LOW' ? 'error.main' : 'text.primary' }}>
                  <bdi>{s.latest.text}{s.unit ? ` ${s.unit}` : ''}</bdi>
                </Typography>
              </Stack>
              <Stack direction="row" sx={{ gap: 1, alignItems: 'center', mb: 1 }}>
                <Typography variant="caption" color="text.secondary" sx={{ flex: 1 }}>
                  {t('trends.results', { count: s.points.length })} · {formatDate(s.latest.at, i18n.language)}
                </Typography>
                {s.change !== undefined && s.change !== null && <Chip size="small" variant="outlined" label={`${s.change > 0 ? '▲ +' : s.change < 0 ? '▼ ' : ''}${s.change}`} />}
              </Stack>
              <TrendChart s={s} ariaLabel={s.name} />
            </CardContent>
          </Card>
        ))}
      </Box>
    </Stack>
  );
}
