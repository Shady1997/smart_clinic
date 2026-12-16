import { useEffect, useState } from 'react';
import { Alert, Button, Card, CardContent, IconButton, Stack, Table, TableBody, TableCell, TableHead, TableRow, TextField, Typography } from '@mui/material';
import Add from '@mui/icons-material/Add';
import DeleteOutlineOutlined from '@mui/icons-material/DeleteOutlineOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { chartingApi, type ScheduleDose } from './chartingApi';
import { useAgeLabel } from './VaccinationsPanel';

/** The clinic's routine vaccination schedule. Starts as an example the clinic must check against its national schedule. */
export function VaccineSchedulePage() {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const age = useAgeLabel();
  const q = useQuery({ queryKey: ['vaccine-schedule', clinic?.id], queryFn: chartingApi.schedule, enabled: !!clinic });
  const [name, setName] = useState('');
  const [doses, setDoses] = useState<ScheduleDose[]>([]);
  useEffect(() => { if (q.data) { setName(q.data.name); setDoses(q.data.doses); } }, [q.data]);
  const save = useMutation({
    mutationFn: () => chartingApi.saveSchedule(name, doses.map((d) => ({ ...d, doseNumber: Number(d.doseNumber), ageDays: Number(d.ageDays) }))),
    onSuccess: (s) => { qc.setQueryData(['vaccine-schedule', clinic?.id], s); void qc.invalidateQueries({ queryKey: ['vaccines'] }); },
  });
  const upd = (i: number, k: keyof ScheduleDose, v: string) => setDoses(doses.map((d, j) => (j === i ? { ...d, [k]: k === 'doseNumber' || k === 'ageDays' ? (v === '' ? ('' as unknown as number) : Number(v)) : v } : d)));
  return (
    <>
      <Typography variant="h2" component="h1" sx={{ mb: 1 }}>{t('vaccines.settingsTitle')}</Typography>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('vaccines.settingsIntro')}</Typography>
      <ErrorAlert error={q.error ?? save.error} />
      {q.data?.example && <Alert severity="warning" sx={{ mb: 2 }}>{t('vaccines.exampleWarning')}</Alert>}
      {save.isSuccess && <Alert severity="success" sx={{ mb: 2 }}>{t('common.saved')}</Alert>}
      <Card>
        <CardContent>
          <TextField label={t('vaccines.scheduleName')} value={name} onChange={(e) => setName(e.target.value)} sx={{ mb: 2, maxWidth: 420 }} fullWidth />
          <Table size="small">
            <TableHead><TableRow>
              <TableCell>{t('vaccines.code')}</TableCell><TableCell>{t('vaccines.vaccine')}</TableCell><TableCell>{t('vaccines.dose')}</TableCell>
              <TableCell>{t('vaccines.ageDays')}</TableCell><TableCell /><TableCell />
            </TableRow></TableHead>
            <TableBody>
              {doses.map((d, i) => (
                <TableRow key={i}>
                  <TableCell><TextField size="small" value={d.code} onChange={(e) => upd(i, 'code', e.target.value)} sx={{ width: 110 }} /></TableCell>
                  <TableCell><TextField size="small" value={d.name} onChange={(e) => upd(i, 'name', e.target.value)} fullWidth /></TableCell>
                  <TableCell><TextField size="small" value={d.doseNumber} onChange={(e) => upd(i, 'doseNumber', e.target.value)} sx={{ width: 70 }} /></TableCell>
                  <TableCell><TextField size="small" value={d.ageDays} onChange={(e) => upd(i, 'ageDays', e.target.value)} sx={{ width: 90 }} /></TableCell>
                  <TableCell sx={{ color: 'text.secondary', whiteSpace: 'nowrap' }}>{Number.isFinite(Number(d.ageDays)) ? age(Number(d.ageDays)) : ''}</TableCell>
                  <TableCell><IconButton size="small" aria-label={t('common.remove')} onClick={() => setDoses(doses.filter((_, j) => j !== i))}><DeleteOutlineOutlined fontSize="small" /></IconButton></TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
          <Stack direction="row" spacing={1.5} sx={{ mt: 2 }}>
            <Button startIcon={<Add />} onClick={() => setDoses([...doses, { code: '', name: '', doseNumber: 1, ageDays: 0 }])}>{t('vaccines.addDose')}</Button>
            <Button variant="contained" loading={save.isPending} onClick={() => save.mutate()} disabled={doses.length === 0}>{t('common.save')}</Button>
          </Stack>
        </CardContent>
      </Card>
    </>
  );
}
