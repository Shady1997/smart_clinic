import { useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert, Box, Card, CardContent, Chip, LinearProgress, Skeleton, Stack, Table, TableBody, TableCell, TableHead, TableRow, ToggleButton, ToggleButtonGroup,
  Tooltip, Typography, alpha, useTheme,
} from '@mui/material';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate, formatDateTime } from '@/components/format';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { platformApi, useFeature, type Risk } from './platformApi';

/** Weekday labels Monday-first, in the interface language. */
function weekdays(lang: string) {
  const monday = new Date(Date.UTC(2024, 0, 1));
  return Array.from({ length: 7 }, (_, i) => new Date(monday.getTime() + i * 86400_000).toLocaleDateString(lang, { weekday: 'short', timeZone: 'UTC' }));
}

export function DemandHeatmap({ grid, ariaLabel }: { grid: number[][]; ariaLabel: string }) {
  const theme = useTheme();
  const { i18n } = useTranslation();
  const max = Math.max(1, ...grid.flat());
  const hours = Array.from({ length: 24 }, (_, h) => h).filter((h) => grid.some((row) => row[h] > 0) || (h >= 8 && h <= 22));
  const days = weekdays(i18n.language);
  return (
    <Box sx={{ overflowX: 'auto' }} role="img" aria-label={ariaLabel}>
      <Box dir="ltr" sx={{ display: 'grid', gridTemplateColumns: `48px repeat(${hours.length}, minmax(22px, 1fr))`, gap: '2px', minWidth: 48 + hours.length * 24 }}>
        <Box />
        {hours.map((h) => <Typography key={h} variant="caption" sx={{ textAlign: 'center', color: 'text.secondary' }}>{h}</Typography>)}
        {grid.map((row, d) => (
          <Box key={d} sx={{ display: 'contents' }}>
            <Typography variant="caption" sx={{ alignSelf: 'center', color: 'text.secondary' }}>{days[d]}</Typography>
            {hours.map((h) => (
              <Tooltip key={h} title={`${days[d]} ${h}:00 — ${row[h]}`}>
                <Box sx={{ height: 22, borderRadius: 0.5, bgcolor: row[h] === 0 ? 'action.hover' : alpha(theme.palette.primary.main, 0.15 + 0.85 * (row[h] / max)) }} />
              </Tooltip>
            ))}
          </Box>
        ))}
      </Box>
    </Box>
  );
}

const LEVEL_COLOR = { HIGH: 'error', MEDIUM: 'warning', LOW: 'default' } as const;

export function IntelligencePage() {
  const { t, i18n } = useTranslation();
  const { clinic } = useWorkspace();
  const on = useFeature('clinic-intelligence');
  const [days, setDays] = useState(90);
  const q = useQuery({ queryKey: ['intelligence', clinic?.id, days], queryFn: () => platformApi.intelligence(days), enabled: !!clinic && on });
  const r = q.data;
  const factor = (f: Risk['factors'][number]) => t(`intel.factor.${f.code}`, { value: f.value ?? '' });
  if (!on) return <Alert severity="info">{t('intel.unavailable')}</Alert>;
  return (
    <>
      <Stack direction={{ xs: 'column', sm: 'row' }} sx={{ alignItems: { sm: 'center' }, gap: 1.5, mb: 1 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('intel.title')}</Typography>
        <ToggleButtonGroup size="small" exclusive value={days} onChange={(_, v) => v && setDays(v)}>
          {[30, 90, 180, 365].map((d) => <ToggleButton key={d} value={d}>{t('aiHistory.days', { n: d })}</ToggleButton>)}
        </ToggleButtonGroup>
      </Stack>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('intel.intro')}</Typography>
      <ErrorAlert error={q.error} onRetry={() => q.refetch()} />
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', mb: 2 }}>
        {[
          [t('intel.appointments'), r?.appointments],
          [t('intel.noShowRate'), r?.noShowRate !== undefined && r?.noShowRate !== null ? `${r.noShowRate}%` : '—'],
          [t('intel.activePatients'), r?.activePatients],
          [t('intel.highRisk'), r?.risks.filter((x) => x.level === 'HIGH').length],
        ].map(([label, value]) => (
          <Card key={String(label)}><CardContent>
            <Typography variant="body2" color="text.secondary">{label}</Typography>
            {q.isPending ? <Skeleton width={60} /> : <Typography sx={{ fontSize: 26, fontWeight: 700 }}>{value ?? 0}</Typography>}
          </CardContent></Card>
        ))}
      </Box>
      <Card sx={{ mb: 2 }}><CardContent>
        <Typography variant="h4" component="h2" sx={{ mb: 0.5 }}>{t('intel.demand')}</Typography>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 1.5 }}>{t('intel.demandHelp')}</Typography>
        {r && <DemandHeatmap grid={r.demand} ariaLabel={t('intel.demand')} />}
      </CardContent></Card>
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', lg: '1fr 1fr' }, mb: 2 }}>
        <Card><CardContent>
          <Typography variant="h4" component="h2" sx={{ mb: 0.5 }}>{t('intel.risks')}</Typography>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>{t('intel.risksHelp')}</Typography>
          {r && r.risks.length === 0 && <Typography color="text.secondary">{t('intel.noUpcoming')}</Typography>}
          <Stack spacing={1}>
            {(r?.risks ?? []).slice(0, 25).map((x) => (
              <Stack key={x.appointmentId} direction="row" sx={{ gap: 1, alignItems: 'center', borderTop: 1, borderColor: 'divider', pt: 1 }}>
                <Chip size="small" color={LEVEL_COLOR[x.level]} label={`${x.percent}%`} sx={{ minWidth: 56 }} />
                <Box sx={{ flex: 1, minWidth: 0 }}>
                  <Typography sx={{ fontWeight: 600 }}>
                    {x.patientId ? <RouterLink to={`/patients/${x.patientId}`} style={{ color: 'inherit' }}>{x.patientName ?? '—'}</RouterLink> : x.patientName}
                  </Typography>
                  <Typography variant="body2" color="text.secondary">{formatDateTime(x.startAt, i18n.language)}{x.doctorName && ` · ${x.doctorName}`}</Typography>
                  {x.factors.length > 0 && <Typography variant="caption">{x.factors.map(factor).join(' · ')}</Typography>}
                </Box>
              </Stack>
            ))}
          </Stack>
        </CardContent></Card>
        <Card><CardContent>
          <Typography variant="h4" component="h2" sx={{ mb: 0.5 }}>{t('intel.utilisation')}</Typography>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>{t('intel.utilisationHelp')}</Typography>
          <Table size="small">
            <TableHead><TableRow><TableCell>{t('intel.doctor')}</TableCell><TableCell>{t('intel.booked')}</TableCell><TableCell>{t('intel.noShows')}</TableCell></TableRow></TableHead>
            <TableBody>
              {(r?.utilisation ?? []).map((u) => (
                <TableRow key={u.doctorId}>
                  <TableCell>{u.doctorName ?? '—'}</TableCell>
                  <TableCell sx={{ minWidth: 160 }}>
                    {u.percent === undefined || u.percent === null ? <Typography variant="body2" color="text.secondary">{t('intel.noHours')}</Typography> : (
                      <Stack direction="row" sx={{ gap: 1, alignItems: 'center' }}>
                        <LinearProgress variant="determinate" value={u.percent} sx={{ flex: 1, height: 8, borderRadius: 4 }} />
                        <Typography variant="body2" sx={{ fontWeight: 600 }}>{u.percent}%</Typography>
                      </Stack>
                    )}
                    <Typography variant="caption" color="text.secondary">{t('intel.hours', { booked: Math.round(u.bookedMinutes / 60), available: Math.round(u.availableMinutes / 60) })}</Typography>
                  </TableCell>
                  <TableCell>{u.noShows}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </CardContent></Card>
      </Box>
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', lg: '1fr 1fr' } }}>
        <Card><CardContent>
          <Typography variant="h4" component="h2" sx={{ mb: 0.5 }}>{t('intel.retention')}</Typography>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>{t('intel.retentionHelp')}</Typography>
          <Table size="small">
            <TableHead><TableRow><TableCell>{t('intel.month')}</TableCell><TableCell>{t('intel.newPatients')}</TableCell><TableCell>30</TableCell><TableCell>90</TableCell><TableCell>180</TableCell></TableRow></TableHead>
            <TableBody>
              {(r?.retention ?? []).map((c) => (
                <TableRow key={c.month}>
                  <TableCell><bdi>{c.month}</bdi></TableCell><TableCell>{c.newPatients}</TableCell>
                  {[c.back30, c.back90, c.back180].map((v, i) => <TableCell key={i}>{v === undefined || v === null ? '—' : `${v}%`}</TableCell>)}
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </CardContent></Card>
        <Card><CardContent>
          <Typography variant="h4" component="h2" sx={{ mb: 0.5 }}>{t('intel.lapsed')}</Typography>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>{t('intel.lapsedHelp')}</Typography>
          {r && r.lapsedChronic.length === 0 && <Typography color="text.secondary">{t('intel.noLapsed')}</Typography>}
          <Stack spacing={0.75}>
            {(r?.lapsedChronic ?? []).map((l) => (
              <Typography key={l.patientId} variant="body2">
                <RouterLink to={`/patients/${l.patientId}`}>{l.name ?? '—'}</RouterLink> · {l.condition} · {t('intel.lastSeen', { date: formatDate(l.lastVisit, i18n.language) })}
              </Typography>
            ))}
          </Stack>
        </CardContent></Card>
      </Box>
    </>
  );
}
