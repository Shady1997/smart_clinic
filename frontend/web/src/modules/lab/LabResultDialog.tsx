import { useState } from 'react';
import {
  Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, Stack, Table, TableBody, TableCell, TableHead, TableRow,
  TextField, Typography,
} from '@mui/material';
import DeleteOutline from '@mui/icons-material/DeleteOutlineOutlined';
import Add from '@mui/icons-material/Add';
import { useMutation } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { clinicalApi } from '@/modules/clinical/clinicalApi';
import type { ExamOrder, LabValue } from '@/types/api';
import { LAB_PANELS, labFlag } from './labCatalog';

/** Enter a result: values with reference ranges (flagged as you type), a written summary, or both. */
export function LabResultDialog({ order, onClose, onDone }: { order: ExamOrder; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation();
  const [values, setValues] = useState<LabValue[]>([]);
  const [summary, setSummary] = useState('');
  const set = (i: number, patch: Partial<LabValue>) => setValues((v) => v.map((x, j) => (j === i ? { ...x, ...patch } : x)));
  const num = (s: string) => (s.trim() === '' ? undefined : Number(s.replace(',', '.')));
  const filled = values.filter((v) => v.name.trim() && v.value.trim());
  const m = useMutation({ mutationFn: () => clinicalApi.resultValues(order.id, summary.trim(), filled), onSuccess: onDone });
  return (
    <Dialog open onClose={onClose} maxWidth="md" fullWidth>
      <DialogTitle>{t('orders.recordResult')}: <bdi>{order.testName}</bdi></DialogTitle>
      <DialogContent>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>{t('lab.addPanel')}</Typography>
        <Stack direction="row" sx={{ flexWrap: 'wrap', gap: 0.75, mb: 2 }}>
          {LAB_PANELS.map((p) => (
            <Chip key={p.key} label={t(`lab.panel.${p.key}`)} variant="outlined" clickable
              onClick={() => setValues((v) => [...v, ...p.values.filter((x) => !v.some((y) => y.name === x.name)).map((x) => ({ ...x }))])} />
          ))}
          <Chip icon={<Add />} label={t('lab.addRow')} clickable onClick={() => setValues((v) => [...v, { name: '', value: '' }])} />
        </Stack>
        {values.length > 0 && (
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>{t('lab.test')}</TableCell><TableCell>{t('lab.value')}</TableCell><TableCell>{t('lab.unit')}</TableCell>
                  <TableCell>{t('lab.range')}</TableCell><TableCell /><TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {values.map((v, i) => {
                  const f = labFlag(v);
                  return (
                    <TableRow key={i}>
                      <TableCell sx={{ minWidth: 150 }}><TextField size="small" value={v.name} onChange={(e) => set(i, { name: e.target.value })} slotProps={{ htmlInput: { dir: 'ltr', 'aria-label': t('lab.test') } }} /></TableCell>
                      <TableCell sx={{ width: 110 }}><TextField size="small" value={v.value} autoFocus={i === 0} onChange={(e) => set(i, { value: e.target.value })}
                        error={f === 'LOW' || f === 'HIGH'} slotProps={{ htmlInput: { dir: 'ltr', inputMode: 'decimal', 'aria-label': t('lab.value') } }} /></TableCell>
                      <TableCell sx={{ width: 100 }}><TextField size="small" value={v.unit ?? ''} onChange={(e) => set(i, { unit: e.target.value })} slotProps={{ htmlInput: { dir: 'ltr', 'aria-label': t('lab.unit') } }} /></TableCell>
                      <TableCell sx={{ width: 170 }}>
                        <Stack direction="row" spacing={0.5} dir="ltr" sx={{ alignItems: 'center' }}>
                          <TextField size="small" value={v.refLow ?? ''} onChange={(e) => set(i, { refLow: num(e.target.value) })} slotProps={{ htmlInput: { inputMode: 'decimal', 'aria-label': t('lab.low') } }} />
                          <span>–</span>
                          <TextField size="small" value={v.refHigh ?? ''} onChange={(e) => set(i, { refHigh: num(e.target.value) })} slotProps={{ htmlInput: { inputMode: 'decimal', 'aria-label': t('lab.high') } }} />
                        </Stack>
                      </TableCell>
                      <TableCell sx={{ width: 80 }}>{f && <FlagChip flag={f} />}</TableCell>
                      <TableCell sx={{ width: 40 }}><IconButton size="small" aria-label={t('visits.remove')} onClick={() => setValues((x) => x.filter((_, j) => j !== i))}><DeleteOutline fontSize="small" /></IconButton></TableCell>
                    </TableRow>
                  );
                })}
              </TableBody>
            </Table>
            <Typography variant="caption" color="text.secondary">{t('lab.rangeHint')}</Typography>
          </Box>
        )}
        <TextField sx={{ mt: 2 }} label={values.length ? t('lab.commentOptional') : t('orders.resultSummary')} value={summary} onChange={(e) => setSummary(e.target.value)} multiline minRows={values.length ? 2 : 4} slotProps={{ htmlInput: { dir: 'auto' } }} />
        <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>{t('orders.attachLater')}</Typography>
        <ErrorAlert error={m.error} />
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" onClick={() => m.mutate()} disabled={!summary.trim() && filled.length === 0} loading={m.isPending}>{t('common.save')}</Button>
      </DialogActions>
    </Dialog>
  );
}

export function FlagChip({ flag }: { flag: NonNullable<LabValue['flag']> }) {
  const { t } = useTranslation();
  return <Chip size="small" color={flag === 'NORMAL' ? 'success' : 'warning'} variant={flag === 'NORMAL' ? 'outlined' : 'filled'} label={t(`lab.flag.${flag}`)} />;
}

/** Read-only table of a result's values. */
export function LabValuesTable({ values }: { values: LabValue[] }) {
  const { t } = useTranslation();
  return (
    <Table size="small" sx={{ my: 1 }}>
      <TableHead><TableRow><TableCell>{t('lab.test')}</TableCell><TableCell>{t('lab.value')}</TableCell><TableCell>{t('lab.range')}</TableCell><TableCell /></TableRow></TableHead>
      <TableBody>
        {values.map((v, i) => (
          <TableRow key={i} sx={{ bgcolor: v.flag === 'HIGH' || v.flag === 'LOW' ? 'action.hover' : undefined }}>
            <TableCell><bdi>{v.name}</bdi></TableCell>
            <TableCell sx={{ fontWeight: v.flag === 'HIGH' || v.flag === 'LOW' ? 700 : 400 }}><bdi dir="ltr">{v.value} {v.unit}</bdi></TableCell>
            <TableCell><bdi dir="ltr">{v.refLow ?? ''}{v.refLow != null || v.refHigh != null ? ' – ' : ''}{v.refHigh ?? ''}</bdi></TableCell>
            <TableCell>{v.flag && <FlagChip flag={v.flag} />}</TableCell>
          </TableRow>
        ))}
      </TableBody>
    </Table>
  );
}
