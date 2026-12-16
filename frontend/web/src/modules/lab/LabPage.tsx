import { useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import { Box, Button, Card, Chip, Paper, Skeleton, Stack, Tab, Tabs, Typography } from '@mui/material';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { clinicalApi } from '@/modules/clinical/clinicalApi';
import { chartingApi } from '@/modules/charting/chartingApi';
import type { ExamOrder } from '@/types/api';
import { LabResultDialog, LabValuesTable } from './LabResultDialog';
import { CriticalResults } from './CriticalResults';
import { useSearchParams } from 'react-router-dom';

/** Lab and imaging worklist of the clinic: what's waiting for a result (urgent first), and results of the last 30 days. */
export function LabPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const canResult = useCan('MEDICAL_HISTORY_UPDATE');
  const [params] = useSearchParams();
  const [tab, setTab] = useState<'open' | 'done' | 'critical'>(params.get('critical') ? 'critical' : 'open');
  const critical = useQuery({ queryKey: ['critical', clinic?.id, false], queryFn: () => chartingApi.critical(false), enabled: !!clinic, refetchInterval: 60_000 });
  const [resulting, setResulting] = useState<ExamOrder | null>(null);
  const q = useQuery({ queryKey: ['lab-worklist', clinic?.id, tab], queryFn: () => clinicalApi.worklist(tab === 'done'), enabled: !!clinic && tab !== 'critical', refetchInterval: 60_000 });
  const rows = q.data ?? [];
  return (
    <>
      <Stack direction="row" sx={{ alignItems: 'center', mb: 2 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('lab.title')}</Typography>
      </Stack>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('lab.intro')}</Typography>
      <Tabs value={tab} onChange={(_, v) => setTab(v)} sx={{ mb: 2, borderBottom: 1, borderColor: 'divider' }}>
        <Tab value="open" label={t('lab.open')} />
        <Tab value="done" label={t('lab.done')} />
        <Tab value="critical" label={<Stack direction="row" sx={{ gap: 1, alignItems: 'center' }}>{t('critical.tab')}
          {(critical.data?.length ?? 0) > 0 && <Chip size="small" color="error" label={critical.data!.length} />}</Stack>} />
      </Tabs>
      {tab === 'critical' ? <CriticalResults /> : <>
      <ErrorAlert error={q.error} onRetry={() => q.refetch()} />
      {q.isPending && <Stack spacing={1}>{[0, 1, 2].map((i) => <Skeleton key={i} variant="rounded" height={72} />)}</Stack>}
      {q.isSuccess && rows.length === 0 && <Paper variant="outlined" sx={{ p: 4, borderRadius: 2.5, color: 'text.secondary' }}>{tab === 'open' ? t('lab.noneOpen') : t('lab.noneDone')}</Paper>}
      <Stack spacing={1.25}>
        {rows.map(({ order: o, patientName, medicalRecordNumber }) => (
          <Card key={o.id} sx={{ p: 1.75, borderInlineStart: 4, borderInlineStartColor: o.priority === 'URGENT' ? 'error.main' : o.resultAbnormal ? 'warning.main' : 'primary.main' }}>
            <Stack direction={{ xs: 'column', sm: 'row' }} sx={{ gap: 1.5, alignItems: { sm: 'center' } }}>
              <Box sx={{ flex: 1, minWidth: 0 }}>
                <Stack direction="row" sx={{ gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
                  <Typography sx={{ fontWeight: 700 }}><bdi>{o.testName}</bdi></Typography>
                  <Chip size="small" variant="outlined" label={t(`orders.category.${o.category}`)} />
                  {o.priority === 'URGENT' && <Chip size="small" color="error" label={t('orders.priority.URGENT')} />}
                  {o.status === 'RESULTED' && <Chip size="small" color={o.resultAbnormal ? 'warning' : 'success'} label={o.resultAbnormal ? t('orders.abnormal') : t('lab.normal')} />}
                </Stack>
                <Typography variant="body2" color="text.secondary">
                  <RouterLink to={`/patients/${o.patientId}?tab=orders`} style={{ color: 'inherit', fontWeight: 600 }}>{patientName ?? '—'}</RouterLink>
                  {medicalRecordNumber && <> · <bdi>{medicalRecordNumber}</bdi></>}
                  {' · '}{o.status === 'RESULTED' ? formatDateTime(o.resultedAt, i18n.language) : t('orders.orderedBy', { name: o.orderedByName ?? '—', date: formatDateTime(o.orderedAt, i18n.language) })}
                </Typography>
                {o.clinicalIndication && <Typography variant="body2"><b>{t('orders.indication')}:</b> {o.clinicalIndication}</Typography>}
              </Box>
              {o.status === 'ORDERED' && canResult && <Button variant="contained" onClick={() => setResulting(o)}>{t('orders.recordResult')}</Button>}
              <Button component={RouterLink} to={`/patients/${o.patientId}/visits/${o.visitId}`}>{t('lab.openVisit')}</Button>
            </Stack>
            {o.status === 'RESULTED' && (o.resultValues?.length ? <LabValuesTable values={o.resultValues} />
              : <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap', mt: 1 }}>{o.resultSummary}</Typography>)}
          </Card>
        ))}
      </Stack>
      </>}
      {resulting && <LabResultDialog order={resulting} onClose={() => setResulting(null)}
        onDone={() => { setResulting(null); void qc.invalidateQueries({ queryKey: ['lab-worklist'] }); void qc.invalidateQueries({ queryKey: ['critical'] }); }} />}
    </>
  );
}
