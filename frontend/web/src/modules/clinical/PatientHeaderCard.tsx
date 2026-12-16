import { Link as RouterLink } from 'react-router-dom';
import { Box, Chip, Stack, Typography } from '@mui/material';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { formatDate, formatDateTime } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { chartingApi } from '@/modules/charting/chartingApi';

/** The five-second view under the patient's name: age, problems, medicines, last and next visit, latest vital signs and alerts. */
export function PatientHeaderCard({ patientId, clinicId }: { patientId: string; clinicId?: string }) {
  const { t, i18n } = useTranslation();
  const canView = useCan('MEDICAL_HISTORY_VIEW');
  const q = useQuery({ queryKey: ['summary-card', clinicId, patientId], queryFn: () => chartingApi.summaryCard(patientId), enabled: canView && !!clinicId });
  if (!canView || !q.data) return null;
  const c = q.data;
  const age = c.ageText ? t(`header.age.${c.ageText.slice(-1)}`, { n: c.ageText.slice(0, -1) }) : null;
  const v = c.lastVitals;
  const vitals = v ? [
    v.systolicMmHg && v.diastolicMmHg ? `${t('header.bp')} ${v.systolicMmHg}/${v.diastolicMmHg}` : null,
    v.heartRateBpm ? `${t('header.hr')} ${v.heartRateBpm}` : null,
    v.temperatureC ? `${v.temperatureC}°C` : null,
    v.oxygenSaturationPct ? `SpO₂ ${v.oxygenSaturationPct}%` : null,
    v.weightKg ? `${v.weightKg} kg` : null,
  ].filter(Boolean) : [];
  const fact = (label: string, value: React.ReactNode) => (
    <Box sx={{ minWidth: 0 }}>
      <Typography variant="caption" color="text.secondary" sx={{ display: 'block' }}>{label}</Typography>
      <Typography variant="body2" sx={{ fontWeight: 600 }}>{value}</Typography>
    </Box>
  );
  return (
    <Box sx={{ mt: 1.5 }}>
      <Stack direction="row" sx={{ gap: 0.75, flexWrap: 'wrap', mb: 1 }}>
        {age && <Chip size="small" label={age} />}
        {c.conditions.map((x) => <Chip key={x} size="small" color="warning" variant="outlined" label={x} />)}
        {c.criticalOpen > 0 && <Chip size="small" color="error" component={RouterLink} to="/lab?critical=1" clickable label={t('header.critical', { count: c.criticalOpen })} />}
        {c.abnormalRecent > 0 && <Chip size="small" color="warning" component={RouterLink} to={`/patients/${patientId}?tab=labs`} clickable label={t('header.abnormal', { count: c.abnormalRecent })} />}
        {c.vaccinesOverdue > 0 && <Chip size="small" color="error" variant="outlined" component={RouterLink} to={`/patients/${patientId}?tab=charts&chart=vaccines`} clickable label={t('header.vaccines', { count: c.vaccinesOverdue })} />}
        {c.tasksOpen > 0 && <Chip size="small" variant="outlined" component={RouterLink} to="/tasks" clickable label={t('header.tasks', { count: c.tasksOpen })} />}
        {c.bodyMarksActive > 0 && <Chip size="small" variant="outlined" component={RouterLink} to={`/patients/${patientId}?tab=charts&chart=body`} clickable label={t('header.marks', { count: c.bodyMarksActive })} />}
      </Stack>
      <Box sx={{ display: 'grid', gap: 1.5, gridTemplateColumns: { xs: '1fr 1fr', md: 'repeat(4, minmax(0, 1fr))' } }}>
        {fact(t('header.medicines'), c.medicines.length ? c.medicines.slice(0, 3).join('، ') + (c.medicines.length > 3 ? ` +${c.medicines.length - 3}` : '') : '—')}
        {fact(t('header.lastVisit'), c.lastVisit ? <>{formatDate(c.lastVisit.at, i18n.language)}{c.lastVisit.diagnosis && ` · ${c.lastVisit.diagnosis}`}</> : '—')}
        {fact(t('header.next'), c.next ? <>{formatDateTime(c.next.at, i18n.language)}{c.next.doctorName && ` · ${c.next.doctorName}`}</> : '—')}
        {fact(t('header.vitals'), vitals.length ? <bdi>{vitals.join(' · ')}</bdi> : '—')}
      </Box>
    </Box>
  );
}
