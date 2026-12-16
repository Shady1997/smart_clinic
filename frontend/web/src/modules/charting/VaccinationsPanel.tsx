import { useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, MenuItem, Stack, Table, TableBody,
  TableCell, TableHead, TableRow, TextField, Tooltip, Typography,
} from '@mui/material';
import DeleteOutlineOutlined from '@mui/icons-material/DeleteOutlineOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { inventoryApi } from '@/modules/inventory/inventoryApi';
import { chartingApi, type DueDose, type DueState, type VaccineSite, type VaccineStatus } from './chartingApi';

const STATE_COLOR: Record<DueState, 'success' | 'error' | 'warning' | 'default' | 'info'> = {
  DONE: 'success', OVERDUE: 'error', DUE: 'warning', UPCOMING: 'default', DECLINED: 'info',
};

/** Age in days → "birth", "2 months", "18 months", "4 years" (translated). */
export function useAgeLabel() {
  const { t } = useTranslation();
  return (days: number) => (days === 0 ? t('vaccines.atBirth') : days < 730 ? t('vaccines.ageMonths', { n: Math.round(days / 30.4375) }) : t('vaccines.ageYears', { n: Math.round(days / 365.25) }));
}

export function VaccinationsPanel({ patientId, clinicId }: { patientId: string; clinicId?: string }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const canAdd = useCan('MEDICAL_HISTORY_CREATE');
  const canRemove = useCan('MEDICAL_HISTORY_UPDATE');
  const canSchedule = useCan('CLINIC_SETTINGS_UPDATE');
  const age = useAgeLabel();
  const q = useQuery({ queryKey: ['vaccines', clinicId, patientId], queryFn: () => chartingApi.vaccines(patientId), enabled: !!clinicId });
  const [recording, setRecording] = useState<Partial<DueDose> | null>(null);
  const remove = useMutation({ mutationFn: (id: string) => chartingApi.unvaccinate(patientId, id), onSuccess: () => void qc.invalidateQueries({ queryKey: ['vaccines'] }) });
  const c = q.data;
  const overdue = (c?.schedule ?? []).filter((d) => d.state === 'OVERDUE').length;
  return (
    <Stack spacing={2}>
      <ErrorAlert error={q.error ?? remove.error} onRetry={() => q.refetch()} />
      {c?.exampleSchedule && (
        <Alert severity="warning" action={canSchedule ? <Button color="inherit" size="small" component={RouterLink} to="/settings/vaccines">{t('vaccines.checkSchedule')}</Button> : undefined}>
          {t('vaccines.exampleWarning')}
        </Alert>
      )}
      {c && !c.dateOfBirth && <Alert severity="info">{t('vaccines.needDob')}</Alert>}
      <Card>
        <CardContent>
          <Stack direction="row" sx={{ alignItems: 'center', mb: 1.5, gap: 1 }}>
            <Typography variant="h4" component="h2" sx={{ flex: 1 }}>{t('vaccines.schedule')}</Typography>
            {overdue > 0 && <Chip color="error" label={t('vaccines.overdueCount', { count: overdue })} />}
            {canAdd && <Button variant="outlined" onClick={() => setRecording({ doseNumber: 1 })}>{t('vaccines.recordOther')}</Button>}
          </Stack>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead><TableRow>
                <TableCell>{t('vaccines.vaccine')}</TableCell><TableCell>{t('vaccines.dose')}</TableCell><TableCell>{t('vaccines.dueAt')}</TableCell>
                <TableCell>{t('vaccines.dueOn')}</TableCell><TableCell>{t('vaccines.state')}</TableCell><TableCell />
              </TableRow></TableHead>
              <TableBody>
                {(c?.schedule ?? []).map((d) => {
                  const rec = c!.records.find((r) => r.id === d.vaccinationId);
                  return (
                    <TableRow key={`${d.code}-${d.doseNumber}`}>
                      <TableCell><b>{d.name}</b> <Typography component="span" variant="caption" color="text.secondary"><bdi>{d.code}</bdi></Typography></TableCell>
                      <TableCell>{d.doseNumber}</TableCell>
                      <TableCell>{age(d.ageDays)}</TableCell>
                      <TableCell>{rec ? formatDate(rec.givenOn, i18n.language) : d.dueOn ? formatDate(d.dueOn, i18n.language) : '—'}</TableCell>
                      <TableCell><Chip size="small" color={STATE_COLOR[d.state]} label={rec && d.state !== 'DONE' ? t(`vaccines.status.${rec.status}`) : t(`vaccines.dueState.${d.state}`)} /></TableCell>
                      <TableCell align="right">
                        {!rec && canAdd && <Button size="small" onClick={() => setRecording(d)}>{t('vaccines.record')}</Button>}
                        {rec && canRemove && <Tooltip title={t('vaccines.remove')}><IconButton size="small" aria-label={t('vaccines.remove')} onClick={() => remove.mutate(rec.id)}><DeleteOutlineOutlined fontSize="small" /></IconButton></Tooltip>}
                      </TableCell>
                    </TableRow>
                  );
                })}
              </TableBody>
            </Table>
          </Box>
        </CardContent>
      </Card>
      {(c?.records ?? []).some((r) => !c!.schedule.some((d) => d.vaccinationId === r.id)) && (
        <Card><CardContent>
          <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('vaccines.otherRecords')}</Typography>
          <Stack spacing={0.75}>
            {c!.records.filter((r) => !c!.schedule.some((d) => d.vaccinationId === r.id)).map((r) => (
              <Stack key={r.id} direction="row" sx={{ gap: 1, alignItems: 'center' }}>
                <Typography sx={{ flex: 1 }}><b>{r.name}</b> · {t('vaccines.doseN', { n: r.doseNumber })} · {formatDate(r.givenOn, i18n.language)} · {t(`vaccines.status.${r.status}`)}</Typography>
                {canRemove && <IconButton size="small" aria-label={t('vaccines.remove')} onClick={() => remove.mutate(r.id)}><DeleteOutlineOutlined fontSize="small" /></IconButton>}
              </Stack>
            ))}
          </Stack>
        </CardContent></Card>
      )}
      {recording && <RecordDialog patientId={patientId} dose={recording} onClose={() => setRecording(null)}
        onSaved={() => { setRecording(null); void qc.invalidateQueries({ queryKey: ['vaccines'] }); void qc.invalidateQueries({ queryKey: ['inventory'] }); }} />}
    </Stack>
  );
}

function RecordDialog({ patientId, dose, onClose, onSaved }: { patientId: string; dose: Partial<DueDose>; onClose: () => void; onSaved: () => void }) {
  const { t } = useTranslation();
  const canStock = useCan('INVENTORY_MANAGE');
  const stock = useQuery({ queryKey: ['inventory-for-vaccine'], queryFn: inventoryApi.list, enabled: canStock });
  const [f, setF] = useState({
    code: dose.code ?? '', name: dose.name ?? '', doseNumber: String(dose.doseNumber ?? 1), status: 'GIVEN' as VaccineStatus,
    givenOn: new Date().toISOString().slice(0, 10), lotNumber: '', lotExpiry: '', site: '' as VaccineSite | '', note: '', stockItemId: '',
  });
  const save = useMutation({
    mutationFn: () => chartingApi.vaccinate(patientId, {
      code: f.code, name: f.name, doseNumber: Number(f.doseNumber), status: f.status, givenOn: f.givenOn, lotNumber: f.lotNumber || undefined,
      lotExpiry: f.lotExpiry || undefined, site: f.site || undefined, note: f.note || undefined, stockItemId: f.status === 'GIVEN' ? f.stockItemId || undefined : undefined,
    }),
    onSuccess: onSaved,
  });
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement>) => setF({ ...f, [k]: e.target.value });
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{dose.name ? `${dose.name} · ${t('vaccines.doseN', { n: dose.doseNumber })}` : t('vaccines.recordOther')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error} />
          {!dose.code && (
            <Stack direction="row" spacing={1.5}>
              <TextField label={t('vaccines.code')} value={f.code} onChange={set('code')} sx={{ width: 140 }} />
              <TextField label={t('vaccines.vaccine')} value={f.name} onChange={set('name')} fullWidth />
              <TextField label={t('vaccines.dose')} value={f.doseNumber} onChange={set('doseNumber')} sx={{ width: 90 }} slotProps={{ htmlInput: { inputMode: 'numeric' } }} />
            </Stack>
          )}
          <TextField select label={t('vaccines.state')} value={f.status} onChange={set('status')}>
            {(['GIVEN', 'GIVEN_ELSEWHERE', 'REFUSED', 'CONTRAINDICATED'] as const).map((s) => <MenuItem key={s} value={s}>{t(`vaccines.status.${s}`)}</MenuItem>)}
          </TextField>
          <TextField type="date" label={t('vaccines.date')} value={f.givenOn} onChange={set('givenOn')} slotProps={{ inputLabel: { shrink: true } }} />
          {(f.status === 'GIVEN' || f.status === 'GIVEN_ELSEWHERE') && (
            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1.5}>
              <TextField label={t('vaccines.lot')} value={f.lotNumber} onChange={set('lotNumber')} fullWidth />
              <TextField type="date" label={t('vaccines.lotExpiry')} value={f.lotExpiry} onChange={set('lotExpiry')} slotProps={{ inputLabel: { shrink: true } }} fullWidth />
              <TextField select label={t('vaccines.site')} value={f.site} onChange={set('site')} fullWidth>
                <MenuItem value="">—</MenuItem>
                {(['LEFT_ARM', 'RIGHT_ARM', 'LEFT_THIGH', 'RIGHT_THIGH', 'ORAL', 'OTHER'] as const).map((s) => <MenuItem key={s} value={s}>{t(`vaccines.siteValue.${s}`)}</MenuItem>)}
              </TextField>
            </Stack>
          )}
          {f.status === 'GIVEN' && canStock && (
            <TextField select label={t('vaccines.fromStock')} value={f.stockItemId} onChange={set('stockItemId')} helperText={t('vaccines.fromStockHelp')}>
              <MenuItem value="">{t('vaccines.notFromStock')}</MenuItem>
              {(stock.data?.items ?? []).filter((v) => v.available > 0).map((v) => <MenuItem key={v.item.id} value={v.item.id}>{v.item.name} ({v.available})</MenuItem>)}
            </TextField>
          )}
          <TextField label={t('vaccines.note')} value={f.note} onChange={set('note')} multiline minRows={2} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" disabled={!f.code.trim() || !f.name.trim()} loading={save.isPending} onClick={() => save.mutate()}>{t('common.save')}</Button>
      </DialogActions>
    </Dialog>
  );
}
