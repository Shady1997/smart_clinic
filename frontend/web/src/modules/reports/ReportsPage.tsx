import { useMemo, useState } from 'react';
import {
  Box, Button, Card, CardContent, Chip, Skeleton, Stack, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, TextField, Tooltip, Typography,
} from '@mui/material';
import DownloadOutlined from '@mui/icons-material/DownloadOutlined';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatMoney, currencyDigits } from '@/modules/payments/money';
import { saveFile } from '@/services/saveFile';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { cashApi } from '@/modules/cashdesk/cashApi';
import { reportCsv } from './reportCsv';

const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
function preset(kind: 'month' | 'lastMonth' | 'week' | 'year') {
  const now = new Date();
  if (kind === 'month') return [iso(new Date(now.getFullYear(), now.getMonth(), 1)), iso(now)];
  if (kind === 'lastMonth') return [iso(new Date(now.getFullYear(), now.getMonth() - 1, 1)), iso(new Date(now.getFullYear(), now.getMonth(), 0))];
  if (kind === 'week') { const s = new Date(now); s.setDate(now.getDate() - 6); return [iso(s), iso(now)]; }
  return [iso(new Date(now.getFullYear(), 0, 1)), iso(now)];
}

/** Income (desk + online − refunds − expenses) and activity (appointments, visits, new patients) per day and per doctor. */
export function ReportsPage() {
  const { t, i18n } = useTranslation();
  const { clinic } = useWorkspace();
  const [[from, to], setRange] = useState(() => preset('month'));
  const report = useQuery({ queryKey: ['report', clinic?.id, from, to], queryFn: () => cashApi.report(from, to), enabled: !!from && !!to && from <= to });
  const r = report.data;
  const currency = r?.currency ?? clinic?.currency ?? 'EGP';
  const money = (v: number) => formatMoney(v, currency, i18n.language);
  const max = useMemo(() => Math.max(1, ...(r?.days ?? []).map((d) => d.deskIncomeMinor + d.onlineIncomeMinor)), [r]);

  const download = () => {
    if (!r) return;
    void saveFile(new Blob([reportCsv(r, t, currencyDigits(currency))], { type: 'text/csv;charset=utf-8' }), `report-${r.from}-${r.to}.csv`);
  };

  return (
    <Box>
      <Box sx={{ display: 'flex', gap: 2, alignItems: 'center', flexWrap: 'wrap', mb: 1 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('reports.title')}</Typography>
        <Button variant="outlined" startIcon={<DownloadOutlined />} disabled={!r} onClick={download}>{t('reports.downloadCsv')}</Button>
      </Box>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('reports.intro')}</Typography>

      <Stack direction="row" sx={{ gap: 1, flexWrap: 'wrap', alignItems: 'center', mb: 2 }}>
        <TextField type="date" size="small" fullWidth={false} sx={{ width: 180 }} label={t('reports.from')} value={from} onChange={(e) => setRange([e.target.value, to])} slotProps={{ inputLabel: { shrink: true } }} />
        <TextField type="date" size="small" fullWidth={false} sx={{ width: 180 }} label={t('reports.to')} value={to} onChange={(e) => setRange([from, e.target.value])} slotProps={{ inputLabel: { shrink: true } }} />
        {(['week', 'month', 'lastMonth', 'year'] as const).map((k) => (
          <Chip key={k} label={t(`reports.preset.${k}`)} onClick={() => setRange(preset(k))} variant="outlined" />
        ))}
      </Stack>

      <ErrorAlert error={report.error} onRetry={() => report.refetch()} />
      {report.isLoading && <Skeleton variant="rounded" height={200} />}
      {r && (
        <Stack spacing={2}>
          <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr 1fr', md: 'repeat(4, 1fr)' }, gap: 1.5 }}>
            <Stat label={t('reports.deskIncome')} value={money(r.totals.deskIncomeMinor)} />
            <Stat label={t('reports.onlineIncome')} value={money(r.totals.onlineIncomeMinor)} />
            <Stat label={t('reports.expensesAndRefunds')} value={money(r.totals.expenseMinor + r.totals.refundMinor)} />
            <Stat label={t('reports.net')} value={money(r.totals.netMinor)} strong />
            <Stat label={t('reports.appointments')} value={String(r.totals.appointments)}
              sub={t('reports.apptBreakdown', { completed: r.totals.completed, noShows: r.totals.noShows, cancelled: r.totals.cancelled })} />
            <Stat label={t('reports.onlineBookings')} value={String(r.totals.onlineBookings)} />
            <Stat label={t('reports.visits')} value={String(r.totals.visits)} />
            <Stat label={t('reports.newPatients')} value={String(r.totals.newPatients)} />
          </Box>

          <Card>
            <CardContent>
              <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('reports.dailyIncome')}</Typography>
              <Box sx={{ display: 'flex', alignItems: 'flex-end', gap: '2px', height: 160, overflowX: 'auto', pb: 0.5 }} role="img" aria-label={t('reports.dailyIncome')}>
                {r.days.map((d) => {
                  const total = d.deskIncomeMinor + d.onlineIncomeMinor;
                  return (
                    <Tooltip key={d.date} title={`${d.date}: ${money(total)} · ${t('reports.visitsCount', { count: d.visits })}`}>
                      <Box sx={{ flex: '1 1 0', minWidth: 4, display: 'flex', flexDirection: 'column-reverse', height: '100%' }}>
                        <Box sx={{ height: `${(d.deskIncomeMinor / max) * 100}%`, bgcolor: 'primary.main', borderRadius: '2px 2px 0 0' }} />
                        <Box sx={{ height: `${(d.onlineIncomeMinor / max) * 100}%`, bgcolor: 'info.light' }} />
                      </Box>
                    </Tooltip>
                  );
                })}
              </Box>
              <Stack direction="row" sx={{ gap: 2, mt: 1 }}>
                <Legend color="primary.main" label={t('reports.deskIncome')} />
                <Legend color="info.light" label={t('reports.onlineIncome')} />
              </Stack>
            </CardContent>
          </Card>

          <Card>
            <CardContent><Typography variant="h4" component="h2">{t('reports.byDoctor')}</Typography></CardContent>
            <TableContainer>
              <Table size="small">
                <TableHead><TableRow>
                  <TableCell>{t('reports.doctor')}</TableCell><TableCell align="right">{t('reports.income')}</TableCell>
                  <TableCell align="right">{t('reports.appointments')}</TableCell><TableCell align="right">{t('reports.completed')}</TableCell>
                  <TableCell align="right">{t('reports.visits')}</TableCell>
                </TableRow></TableHead>
                <TableBody>
                  {r.doctors.length === 0 && <TableRow><TableCell colSpan={5}><Typography color="text.secondary">{t('reports.noData')}</Typography></TableCell></TableRow>}
                  {r.doctors.map((d) => (
                    <TableRow key={d.doctorId}>
                      <TableCell>{d.doctorName ?? '—'}</TableCell><TableCell align="right"><bdi>{money(d.incomeMinor)}</bdi></TableCell>
                      <TableCell align="right">{d.appointments}</TableCell><TableCell align="right">{d.completed}</TableCell><TableCell align="right">{d.visits}</TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </TableContainer>
          </Card>

          <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' }, gap: 2 }}>
            <Card>
              <CardContent>
                <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('reports.byMethod')}</Typography>
                {r.methods.length === 0 && <Typography color="text.secondary">{t('reports.noData')}</Typography>}
                {r.methods.map((m) => (
                  <Box key={m.method} sx={{ display: 'flex', justifyContent: 'space-between', py: 0.5 }}>
                    <Typography>{t(`cash.methods.${m.method}`)}</Typography>
                    <Typography sx={{ fontWeight: 600 }}><bdi>{money(m.incomeMinor - m.refundMinor - m.expenseMinor)}</bdi></Typography>
                  </Box>
                ))}
              </CardContent>
            </Card>
            <Card>
              <CardContent>
                <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('reports.byCategory')}</Typography>
                {r.categories.length === 0 && <Typography color="text.secondary">{t('reports.noData')}</Typography>}
                {r.categories.map((c) => (
                  <Box key={`${c.type}-${c.category}`} sx={{ display: 'flex', justifyContent: 'space-between', py: 0.5, gap: 1 }}>
                    <Typography>{t(`cash.type.${c.type}`)} · {t(`cash.categories.${c.category}`, { defaultValue: c.category })} <Typography component="span" color="text.secondary">({c.count})</Typography></Typography>
                    <Typography sx={{ fontWeight: 600, color: c.type === 'INCOME' ? 'success.main' : 'error.main' }}><bdi>{money(c.amountMinor)}</bdi></Typography>
                  </Box>
                ))}
              </CardContent>
            </Card>
          </Box>

          <Card>
            <CardContent><Typography variant="h4" component="h2">{t('reports.byDay')}</Typography></CardContent>
            <TableContainer sx={{ maxHeight: 480 }}>
              <Table size="small" stickyHeader>
                <TableHead><TableRow>
                  <TableCell>{t('reports.date')}</TableCell><TableCell align="right">{t('reports.income')}</TableCell>
                  <TableCell align="right">{t('reports.expenses')}</TableCell><TableCell align="right">{t('reports.net')}</TableCell>
                  <TableCell align="right">{t('reports.appointments')}</TableCell><TableCell align="right">{t('reports.visits')}</TableCell>
                  <TableCell align="right">{t('reports.newPatients')}</TableCell>
                </TableRow></TableHead>
                <TableBody>
                  {r.days.filter((d) => d.appointments || d.visits || d.deskIncomeMinor || d.onlineIncomeMinor || d.expenseMinor || d.refundMinor || d.newPatients).reverse().map((d) => (
                    <TableRow key={d.date}>
                      <TableCell><bdi dir="ltr">{d.date}</bdi></TableCell>
                      <TableCell align="right"><bdi>{money(d.deskIncomeMinor + d.onlineIncomeMinor)}</bdi></TableCell>
                      <TableCell align="right"><bdi>{money(d.expenseMinor + d.refundMinor)}</bdi></TableCell>
                      <TableCell align="right" sx={{ fontWeight: 600 }}><bdi>{money(d.netMinor)}</bdi></TableCell>
                      <TableCell align="right">{d.appointments}</TableCell><TableCell align="right">{d.visits}</TableCell><TableCell align="right">{d.newPatients}</TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </TableContainer>
          </Card>
        </Stack>
      )}
    </Box>
  );
}

function Stat({ label, value, sub, strong }: { label: string; value: string; sub?: string; strong?: boolean }) {
  return (
    <Card variant="outlined" sx={{ borderColor: strong ? 'primary.main' : undefined }}>
      <CardContent sx={{ py: 1.5, '&:last-child': { pb: 1.5 } }}>
        <Typography variant="body2" color="text.secondary">{label}</Typography>
        <Typography variant="h4" component="p" sx={{ fontWeight: 700 }}><bdi>{value}</bdi></Typography>
        {sub && <Typography variant="caption" color="text.secondary">{sub}</Typography>}
      </CardContent>
    </Card>
  );
}

function Legend({ color, label }: { color: string; label: string }) {
  return <Stack direction="row" sx={{ gap: 0.75, alignItems: 'center' }}><Box sx={{ width: 12, height: 12, borderRadius: 0.5, bgcolor: color }} /><Typography variant="body2">{label}</Typography></Stack>;
}
