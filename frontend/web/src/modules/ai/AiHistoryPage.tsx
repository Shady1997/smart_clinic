import { useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Box, Card, CardContent, Chip, LinearProgress, MenuItem, Skeleton, Stack, Table, TableBody, TableCell, TableHead, TableRow, TextField,
  ToggleButton, ToggleButtonGroup, Typography,
} from '@mui/material';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { api } from '@/services/api';

type Task = 'HISTORY_SUMMARY' | 'EXAM_SUGGESTIONS' | 'MEDICATION_SUGGESTIONS' | 'FOLLOWUP_ANSWER' | 'VISIT_SCRIBE';
interface Tally { key: string; label?: string; requests: number; accepted: number; rejected: number; pending: number; acceptanceRate?: number }
interface Row {
  id: string; at: string; task: Task; patientId?: string; patientName?: string; requestedByName?: string; status: 'PENDING_REVIEW' | 'REVIEWED' | 'FAILED';
  routing?: string; model?: string; latencyMs: number; accepted: number; rejected: number; pending: number; unsupported: number; summary?: string;
}
export interface AiHistory {
  days: number; requests: number; failed: number; items: number; accepted: number; rejected: number; pending: number; acceptanceRate?: number;
  unsupportedItems: number; averageLatencyMs: number; byTask: Tally[]; byDoctor: Tally[]; recent: Row[];
}
const TASKS: Task[] = ['HISTORY_SUMMARY', 'EXAM_SUGGESTIONS', 'MEDICATION_SUGGESTIONS', 'FOLLOWUP_ANSWER', 'VISIT_SCRIBE'];

function Rate({ value }: { value?: number }) {
  if (value === undefined || value === null) return <Typography color="text.secondary">—</Typography>;
  return (
    <Stack direction="row" sx={{ alignItems: 'center', gap: 1, minWidth: 120 }}>
      <LinearProgress variant="determinate" value={value} sx={{ flex: 1, height: 8, borderRadius: 4 }} color={value >= 60 ? 'success' : value >= 30 ? 'warning' : 'error'} />
      <Typography variant="body2" sx={{ fontWeight: 600 }}>{value}%</Typography>
    </Stack>
  );
}

/** How the clinic uses AI help and how often doctors accept the suggestions. */
export function AiHistoryPage() {
  const { t, i18n } = useTranslation();
  const { clinic } = useWorkspace();
  const [days, setDays] = useState(30);
  const [task, setTask] = useState<Task | ''>('');
  const q = useQuery({
    queryKey: ['ai-history', clinic?.id, days, task],
    queryFn: () => api<AiHistory>({ url: '/ai/history', params: { days, task: task || undefined } }), enabled: !!clinic,
  });
  const h = q.data;
  const stat = (label: string, value: React.ReactNode) => (
    <Card><CardContent>
      <Typography variant="body2" color="text.secondary">{label}</Typography>
      {q.isPending ? <Skeleton width={60} /> : <Typography sx={{ fontSize: 26, fontWeight: 700 }}>{value}</Typography>}
    </CardContent></Card>
  );
  return (
    <>
      <Stack direction={{ xs: 'column', sm: 'row' }} sx={{ alignItems: { sm: 'center' }, gap: 1.5, mb: 2 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('aiHistory.title')}</Typography>
        <TextField select size="small" value={task} onChange={(e) => setTask(e.target.value as Task | '')} sx={{ minWidth: 200 }} label={t('aiHistory.task')}>
          <MenuItem value="">{t('aiHistory.allTasks')}</MenuItem>
          {TASKS.map((k) => <MenuItem key={k} value={k}>{t(`aiHistory.taskName.${k}`)}</MenuItem>)}
        </TextField>
        <ToggleButtonGroup size="small" exclusive value={days} onChange={(_, v) => v && setDays(v)}>
          {[7, 30, 90, 365].map((d) => <ToggleButton key={d} value={d}>{t('aiHistory.days', { n: d })}</ToggleButton>)}
        </ToggleButtonGroup>
      </Stack>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('aiHistory.intro')}</Typography>
      <ErrorAlert error={q.error} onRetry={() => q.refetch()} />
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', mb: 2 }}>
        {stat(t('aiHistory.requests'), h?.requests ?? 0)}
        {stat(t('aiHistory.acceptance'), h?.acceptanceRate !== undefined && h?.acceptanceRate !== null ? `${h.acceptanceRate}%` : '—')}
        {stat(t('aiHistory.decided'), `${h?.accepted ?? 0} / ${(h?.accepted ?? 0) + (h?.rejected ?? 0)}`)}
        {stat(t('aiHistory.waiting'), h?.pending ?? 0)}
        {stat(t('aiHistory.unsupported'), h?.unsupportedItems ?? 0)}
        {stat(t('aiHistory.speed'), h ? `${(h.averageLatencyMs / 1000).toFixed(1)} s` : '—')}
      </Box>
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' }, mb: 2 }}>
        {(['byTask', 'byDoctor'] as const).map((k) => (
          <Card key={k}><CardContent>
            <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t(`aiHistory.${k}`)}</Typography>
            <Table size="small">
              <TableHead><TableRow><TableCell /><TableCell>{t('aiHistory.requests')}</TableCell><TableCell>{t('aiHistory.acceptance')}</TableCell></TableRow></TableHead>
              <TableBody>
                {(h?.[k] ?? []).length === 0 && <TableRow><TableCell colSpan={3} sx={{ color: 'text.secondary' }}>{t('aiHistory.none')}</TableCell></TableRow>}
                {(h?.[k] ?? []).map((r) => (
                  <TableRow key={r.key}>
                    <TableCell>{k === 'byTask' ? t(`aiHistory.taskName.${r.key}`) : r.label ?? '—'}</TableCell>
                    <TableCell>{r.requests}</TableCell>
                    <TableCell><Rate value={r.acceptanceRate} /></TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </CardContent></Card>
        ))}
      </Box>
      <Card>
        <CardContent><Typography variant="h4" component="h2">{t('aiHistory.recent')}</Typography></CardContent>
        <Box sx={{ overflowX: 'auto' }}>
          <Table size="small">
            <TableHead><TableRow>
              <TableCell>{t('aiHistory.when')}</TableCell><TableCell>{t('aiHistory.task')}</TableCell><TableCell>{t('aiHistory.patient')}</TableCell>
              <TableCell>{t('aiHistory.by')}</TableCell><TableCell>{t('aiHistory.result')}</TableCell><TableCell>{t('aiHistory.model')}</TableCell>
            </TableRow></TableHead>
            <TableBody>
              {(h?.recent ?? []).map((r) => (
                <TableRow key={r.id} hover>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>{formatDateTime(r.at, i18n.language)}</TableCell>
                  <TableCell>{t(`aiHistory.taskName.${r.task}`)}</TableCell>
                  <TableCell>{r.patientId ? <RouterLink to={`/patients/${r.patientId}?tab=p360`}>{r.patientName ?? '—'}</RouterLink> : '—'}</TableCell>
                  <TableCell>{r.requestedByName ?? '—'}</TableCell>
                  <TableCell>
                    {r.status === 'FAILED' ? <Chip size="small" color="error" label={t('aiHistory.failed')} /> : (
                      <Stack direction="row" sx={{ gap: 0.5, flexWrap: 'wrap' }}>
                        {r.accepted > 0 && <Chip size="small" color="success" label={`✓ ${r.accepted}`} />}
                        {r.rejected > 0 && <Chip size="small" label={`✗ ${r.rejected}`} />}
                        {r.pending > 0 && <Chip size="small" variant="outlined" label={t('aiHistory.pendingN', { n: r.pending })} />}
                        {r.unsupported > 0 && <Chip size="small" color="warning" variant="outlined" label={t('aiHistory.unsupportedN', { n: r.unsupported })} />}
                      </Stack>
                    )}
                  </TableCell>
                  <TableCell><Typography variant="caption"><bdi dir="ltr">{r.model ?? r.routing ?? '—'}</bdi></Typography></TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Box>
      </Card>
    </>
  );
}
