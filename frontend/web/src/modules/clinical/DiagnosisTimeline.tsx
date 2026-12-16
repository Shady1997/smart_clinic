import { useNavigate } from 'react-router-dom';
import { Box, Card, CardContent, Typography, useTheme } from '@mui/material';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { formatDate } from '@/components/format';
import { chartingApi } from '@/modules/charting/chartingApi';

/** Each diagnosis on its own line over time: a dot for every visit it was made at, a bar while a condition is active. */
export function DiagnosisTimeline({ patientId, clinicId }: { patientId: string; clinicId?: string }) {
  const { t, i18n } = useTranslation();
  const theme = useTheme();
  const navigate = useNavigate();
  const q = useQuery({ queryKey: ['diagnosis-timeline', clinicId, patientId], queryFn: () => chartingApi.diagnosisTimeline(patientId), enabled: !!clinicId });
  const lanes = (q.data ?? []).slice(0, 15);
  if (!q.data || lanes.length === 0) return null;
  const now = Date.now();
  const starts = lanes.flatMap((l) => [l.first, l.onset].filter(Boolean).map((d) => new Date(d!).getTime()));
  const t0 = Math.min(now - 180 * 86400_000, ...starts);
  const W = 720, LABEL = 200, ROW = 26, H = lanes.length * ROW + 24;
  const x = (ms: number) => LABEL + ((ms - t0) / (now - t0)) * (W - LABEL - 12);
  const years: number[] = [];
  for (let y = new Date(t0).getFullYear() + 1; y <= new Date(now).getFullYear(); y++) years.push(y);
  return (
    <Card>
      <CardContent>
        <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('dxTimeline.title')}</Typography>
        <Box dir="ltr" sx={{ overflowX: 'auto' }}>
          <svg viewBox={`0 0 ${W} ${H}`} width="100%" style={{ minWidth: 560 }} role="img" aria-label={t('dxTimeline.title')}>
            {years.map((y) => {
              const px = x(new Date(y, 0, 1).getTime());
              return <g key={y}><line x1={px} x2={px} y1={0} y2={H - 18} stroke={theme.palette.divider} /><text x={px} y={H - 4} fontSize={11} textAnchor="middle" fill={theme.palette.text.secondary}>{y}</text></g>;
            })}
            {lanes.map((l, i) => {
              const cy = i * ROW + 14;
              const color = l.active ? theme.palette.warning.main : theme.palette.primary.main;
              const start = l.onset ? new Date(l.onset).getTime() : l.first ? new Date(l.first).getTime() : null;
              return (
                <g key={l.key}>
                  <text x={4} y={cy + 4} fontSize={12} fill={theme.palette.text.primary}>
                    {(l.code ? `${l.code} ` : '') + (l.description.length > 26 ? `${l.description.slice(0, 25)}…` : l.description)}
                    <title>{l.description}</title>
                  </text>
                  {l.active && start !== null && <rect x={x(start)} y={cy - 4} width={Math.max(2, x(now) - x(start))} height={8} rx={4} fill={color} opacity={0.25} />}
                  {l.occurrences.map((o) => (
                    <circle key={o.visitId + o.at} cx={x(new Date(o.at).getTime())} cy={cy} r={5} fill={color} stroke="#fff" strokeWidth={1.5}
                      style={{ cursor: 'pointer' }} onClick={() => navigate(`/patients/${patientId}/visits/${o.visitId}`)}>
                      <title>{`${formatDate(o.at, i18n.language)}${o.doctorName ? ` · ${o.doctorName}` : ''}${o.certainty ? ` · ${t(`dxTimeline.certainty.${o.certainty}`)}` : ''}`}</title>
                    </circle>
                  ))}
                </g>
              );
            })}
          </svg>
        </Box>
        <Typography variant="caption" color="text.secondary">{t('dxTimeline.legend')}</Typography>
      </CardContent>
    </Card>
  );
}
