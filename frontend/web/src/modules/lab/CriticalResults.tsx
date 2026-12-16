import { useEffect, useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert, Box, Button, Card, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, IconButton, Paper, Stack, Switch,
  Table, TableBody, TableCell, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import Add from '@mui/icons-material/Add';
import DeleteOutlineOutlined from '@mui/icons-material/DeleteOutlineOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { chartingApi, type CriticalLimit, type CriticalRow } from '@/modules/charting/chartingApi';

/** Results past the critical limits, until a doctor records what was done about each. */
export function CriticalResults() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const canAck = useCan('VISIT_FINALIZE');
  const canLimits = useCan('CLINIC_SETTINGS_UPDATE');
  const [all, setAll] = useState(false);
  const [ack, setAck] = useState<CriticalRow | null>(null);
  const [limits, setLimits] = useState(false);
  const q = useQuery({ queryKey: ['critical', clinic?.id, all], queryFn: () => chartingApi.critical(all), enabled: !!clinic, refetchInterval: 60_000 });
  return (
    <>
      <Stack direction="row" sx={{ alignItems: 'center', gap: 1, mb: 1.5, flexWrap: 'wrap' }}>
        <Typography color="text.secondary" sx={{ flex: 1 }}>{t('critical.intro')}</Typography>
        <FormControlLabel control={<Switch checked={all} onChange={(e) => setAll(e.target.checked)} />} label={t('critical.showDone')} />
        <Button onClick={() => setLimits(true)}>{canLimits ? t('critical.editLimits') : t('critical.viewLimits')}</Button>
      </Stack>
      <ErrorAlert error={q.error} onRetry={() => q.refetch()} />
      {q.isSuccess && q.data.length === 0 && <Paper variant="outlined" sx={{ p: 4, borderRadius: 2.5, color: 'text.secondary' }}>{t('critical.none')}</Paper>}
      <Stack spacing={1.25}>
        {(q.data ?? []).map((row) => {
          const o = row.order;
          return (
            <Card key={o.id} sx={{ p: 1.75, borderInlineStart: 4, borderInlineStartColor: o.criticalAcknowledgedAt ? 'success.main' : 'error.main' }}>
              <Stack direction={{ xs: 'column', sm: 'row' }} sx={{ gap: 1.5, alignItems: { sm: 'center' } }}>
                <Box sx={{ flex: 1 }}>
                  <Stack direction="row" sx={{ gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
                    <Typography sx={{ fontWeight: 700 }}><bdi>{o.testName}</bdi></Typography>
                    {!o.criticalAcknowledgedAt && <Chip size="small" color="error" label={t('critical.open')} />}
                  </Stack>
                  <Typography variant="body2" color="text.secondary">
                    <RouterLink to={`/patients/${o.patientId}?tab=labs`} style={{ color: 'inherit', fontWeight: 600 }}>{row.patientName ?? '—'}</RouterLink>
                    {' · '}{formatDateTime(o.resultedAt, i18n.language)}{o.orderedByName && ` · ${o.orderedByName}`}
                  </Typography>
                  {(o.criticalValues ?? []).map((v) => <Typography key={v} variant="body2" sx={{ color: 'error.main', fontWeight: 600 }}><bdi>{v}</bdi></Typography>)}
                  {o.criticalAcknowledgedAt && (
                    <Typography variant="body2" sx={{ mt: 0.5 }}>
                      ✓ {o.criticalAction} — {o.criticalAcknowledgedByName}, {formatDateTime(o.criticalAcknowledgedAt, i18n.language)}
                    </Typography>
                  )}
                </Box>
                {!o.criticalAcknowledgedAt && canAck && <Button variant="contained" color="error" onClick={() => setAck(row)}>{t('critical.acknowledge')}</Button>}
              </Stack>
            </Card>
          );
        })}
      </Stack>
      {ack && <AckDialog row={ack} onClose={() => setAck(null)} onDone={() => { setAck(null); void qc.invalidateQueries({ queryKey: ['critical'] }); }} />}
      {limits && <LimitsDialog canEdit={canLimits} onClose={() => setLimits(false)} />}
    </>
  );
}

function AckDialog({ row, onClose, onDone }: { row: CriticalRow; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation();
  const [action, setAction] = useState('');
  const m = useMutation({ mutationFn: () => chartingApi.acknowledge(row.order.id, action), onSuccess: onDone });
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{t('critical.acknowledge')}: <bdi>{row.order.testName}</bdi></DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={m.error} />
          <Typography>{row.patientName}</Typography>
          <TextField label={t('critical.action')} placeholder={t('critical.actionExample')} value={action} onChange={(e) => setAction(e.target.value)} multiline minRows={2} autoFocus />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" disabled={!action.trim()} loading={m.isPending} onClick={() => m.mutate()}>{t('critical.confirm')}</Button>
      </DialogActions>
    </Dialog>
  );
}

function LimitsDialog({ canEdit, onClose }: { canEdit: boolean; onClose: () => void }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['critical-limits'], queryFn: chartingApi.limits });
  const [rows, setRows] = useState<{ names: string; unit: string; below: string; above: string }[]>([]);
  useEffect(() => {
    if (q.data) setRows(q.data.limits.map((l) => ({ names: l.names.join(', '), unit: l.unit ?? '', below: l.below?.toString() ?? '', above: l.above?.toString() ?? '' })));
  }, [q.data]);
  const save = useMutation({
    mutationFn: () => chartingApi.saveLimits(rows.map<CriticalLimit>((r) => ({
      names: r.names.split(',').map((s) => s.trim()).filter(Boolean), unit: r.unit.trim() || undefined,
      below: r.below.trim() ? Number(r.below.replace(',', '.')) : undefined, above: r.above.trim() ? Number(r.above.replace(',', '.')) : undefined,
    }))),
    onSuccess: (d) => { qc.setQueryData(['critical-limits'], d); onClose(); },
  });
  const upd = (i: number, k: 'names' | 'unit' | 'below' | 'above', v: string) => setRows(rows.map((r, j) => (j === i ? { ...r, [k]: v } : r)));
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{t('critical.limitsTitle')}</DialogTitle>
      <DialogContent>
        <ErrorAlert error={q.error ?? save.error} />
        {q.data?.starter && <Alert severity="warning" sx={{ mb: 2 }}>{t('critical.starterWarning')}</Alert>}
        <Table size="small">
          <TableHead><TableRow>
            <TableCell>{t('critical.names')}</TableCell><TableCell>{t('critical.unit')}</TableCell><TableCell>{t('critical.below')}</TableCell><TableCell>{t('critical.above')}</TableCell><TableCell />
          </TableRow></TableHead>
          <TableBody>
            {rows.map((r, i) => (
              <TableRow key={i}>
                <TableCell><TextField size="small" fullWidth value={r.names} onChange={(e) => upd(i, 'names', e.target.value)} disabled={!canEdit} /></TableCell>
                <TableCell><TextField size="small" value={r.unit} onChange={(e) => upd(i, 'unit', e.target.value)} sx={{ width: 100 }} disabled={!canEdit} /></TableCell>
                <TableCell><TextField size="small" value={r.below} onChange={(e) => upd(i, 'below', e.target.value)} sx={{ width: 90 }} disabled={!canEdit} /></TableCell>
                <TableCell><TextField size="small" value={r.above} onChange={(e) => upd(i, 'above', e.target.value)} sx={{ width: 90 }} disabled={!canEdit} /></TableCell>
                <TableCell>{canEdit && <IconButton size="small" aria-label={t('common.remove')} onClick={() => setRows(rows.filter((_, j) => j !== i))}><DeleteOutlineOutlined fontSize="small" /></IconButton>}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
        {canEdit && <Button startIcon={<Add />} sx={{ mt: 1 }} onClick={() => setRows([...rows, { names: '', unit: '', below: '', above: '' }])}>{t('critical.addLimit')}</Button>}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.close')}</Button>
        {canEdit && <Button variant="contained" loading={save.isPending} onClick={() => save.mutate()}>{t('common.save')}</Button>}
      </DialogActions>
    </Dialog>
  );
}
