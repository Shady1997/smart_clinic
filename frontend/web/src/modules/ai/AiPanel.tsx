import { Alert, Box, Button, CircularProgress, Stack, Typography } from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { Can } from '@/permissions/Can';
import type { AiSuggestion, AiTask } from '@/types/api';
import { aiApi } from './aiApi';
import { SuggestionCard } from './SuggestionCard';

/** Why AI can't run for this patient, in plain words. */
function Blocked({ reason }: { reason?: string }) {
  const { t } = useTranslation();
  if (!reason) return null;
  return <Alert severity="info" variant="outlined">{t(`ai.blocked.${reason}`, { defaultValue: t('ai.blocked.AI_UNAVAILABLE') })}</Alert>;
}

/** AI assistant inside a visit: summary, examination ideas, medicine options — all for the doctor to review. */
export function VisitAiPanel({ patientId, visitId, clinicId }: { patientId: string; visitId: string; clinicId?: string }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const status = useQuery({ queryKey: ['ai-status', clinicId, patientId], queryFn: () => aiApi.status(patientId), enabled: !!clinicId });
  const key = ['ai-suggestions', clinicId, patientId, visitId];
  const list = useQuery({ queryKey: key, queryFn: () => aiApi.list(patientId, visitId), enabled: !!clinicId });
  const run = useMutation({
    mutationFn: (task: AiTask) => task === 'HISTORY_SUMMARY' ? aiApi.summary(patientId, i18n.language, visitId)
      : task === 'EXAM_SUGGESTIONS' ? aiApi.exams(patientId, visitId, i18n.language) : aiApi.medications(patientId, visitId, i18n.language),
    onSuccess: () => qc.invalidateQueries({ queryKey: key }),
  });
  const changed = (s: AiSuggestion) => {
    qc.setQueryData<AiSuggestion[]>(key, (old) => old?.map((x) => (x.id === s.id ? s : x)));
    void qc.invalidateQueries({ queryKey: ['visit-orders'] });
    void qc.invalidateQueries({ queryKey: ['prescriptions'] });
  };
  const ready = status.data && !status.data.blockedReason;
  const shown = (list.data ?? []).filter((s) => s.status !== 'FAILED');

  return (
    <Stack spacing={2}>
      <Blocked reason={status.data?.blockedReason} />
      {status.data?.route === 'DEMO' && <Alert severity="warning" variant="outlined">{t('ai.demoNotice')}</Alert>}
      {status.data?.route === 'EXTERNAL' && <Alert severity="info" variant="outlined">{t('ai.externalNotice')}</Alert>}
      <Can perform="AI_ANALYSIS_REQUEST">
        <Box sx={{ display: 'flex', gap: 1, flexWrap: 'wrap', alignItems: 'center' }}>
          {(['HISTORY_SUMMARY', 'EXAM_SUGGESTIONS', 'MEDICATION_SUGGESTIONS'] as AiTask[]).map((task) => (
            <Button key={task} variant="outlined" disabled={!ready || run.isPending} loading={run.isPending} onClick={() => run.mutate(task)}>{t(`ai.run.${task}`)}</Button>
          ))}
          {run.isPending && <><CircularProgress size={20} /><Typography color="text.secondary">{t('ai.working')}</Typography></>}
        </Box>
      </Can>
      <ErrorAlert error={run.error ?? list.error} />
      {shown.map((s) => <SuggestionCard key={s.id} s={s} onChanged={changed} />)}
    </Stack>
  );
}

/** Patient overview: latest AI history summary (no visit needed). */
export function PatientAiSummary({ patientId, clinicId }: { patientId: string; clinicId?: string }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const status = useQuery({ queryKey: ['ai-status', clinicId, patientId], queryFn: () => aiApi.status(patientId), enabled: !!clinicId });
  const key = ['ai-suggestions', clinicId, patientId, 'summary'];
  const list = useQuery({ queryKey: key, queryFn: () => aiApi.list(patientId), enabled: !!clinicId,
    select: (all) => all.filter((s) => s.task === 'HISTORY_SUMMARY' && s.status !== 'FAILED').slice(0, 1) });
  const run = useMutation({ mutationFn: () => aiApi.summary(patientId, i18n.language), onSuccess: () => qc.invalidateQueries({ queryKey: key }) });
  if (status.data && !status.data.orgEnabled) return null;
  return (
    <Stack spacing={1.5}>
      <Blocked reason={status.data?.blockedReason} />
      <Can perform="AI_ANALYSIS_REQUEST">
        <Box sx={{ display: 'flex', gap: 1, alignItems: 'center' }}>
          <Button variant="outlined" disabled={!status.data || !!status.data.blockedReason || run.isPending} loading={run.isPending} onClick={() => run.mutate()}>
            {list.data?.length ? t('ai.refreshSummary') : t('ai.run.HISTORY_SUMMARY')}
          </Button>
          {run.isPending && <CircularProgress size={20} />}
        </Box>
      </Can>
      <ErrorAlert error={run.error} />
      {list.data?.map((s) => <SuggestionCard key={s.id} s={s} onChanged={() => qc.invalidateQueries({ queryKey: key })} />)}
    </Stack>
  );
}
